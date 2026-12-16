package com.example.media

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.data.model.VideoLanguage
import com.example.data.model.VoiceGender
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceStudioManager"

class VoiceStudioManager(context: Context) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private val initDeferred = CompletableDeferred<Boolean>()

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    init {
        tts = TextToSpeech(appContext) { status ->
            val ok = status == TextToSpeech.SUCCESS
            _isReady.value = ok
            if (!initDeferred.isCompleted) {
                initDeferred.complete(ok)
            }
            if (!ok) {
                Log.w(TAG, "TextToSpeech initialization failed with status=$status")
            }
        }
    }

    suspend fun awaitReady(timeoutMs: Long = 3500L): Boolean {
        if (_isReady.value) return true
        return withTimeoutOrNull(timeoutMs) { initDeferred.await() } ?: false
    }

    private fun configureVoice(language: VideoLanguage, gender: VoiceGender, speed: Float) {
        val engine = tts ?: return
        val targetLocale = when (language) {
            VideoLanguage.HI -> Locale("hi", "IN")
            VideoLanguage.BILINGUAL -> Locale("en", "IN")
            VideoLanguage.EN -> Locale.US
        }
        val langResult = engine.setLanguage(targetLocale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }
        engine.setSpeechRate(speed.coerceIn(0.5f, 2.0f))
        engine.setPitch(if (gender == VoiceGender.FEMALE) 1.08f else 0.88f)

        val voices = engine.voices.orEmpty()
        val desiredGenderHint = if (gender == VoiceGender.FEMALE) "female" else "male"
        val matchingVoice: Voice? = voices.firstOrNull { v ->
            v.locale.language == targetLocale.language &&
                v.name.lowercase().contains(desiredGenderHint)
        } ?: voices.firstOrNull { v ->
            v.locale.language == targetLocale.language
        }
        if (matchingVoice != null) {
            engine.voice = matchingVoice
        }
    }

    fun speakPreview(
        text: String,
        language: VideoLanguage,
        gender: VoiceGender,
        speed: Float
    ) {
        val engine = tts ?: return
        if (!_isReady.value) return
        configureVoice(language, gender, speed)
        val utteranceId = "preview_${UUID.randomUUID()}"
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {
                _isSpeaking.value = true
            }

            override fun onDone(id: String?) {
                _isSpeaking.value = false
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                _isSpeaking.value = false
            }

            override fun onError(id: String?, errorCode: Int) {
                _isSpeaking.value = false
            }
        })
        engine.speak(text.take(1500), TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
    }

    fun stopSpeaking() {
        tts?.stop()
        _isSpeaking.value = false
    }

    suspend fun synthesizeToWav(
        text: String,
        language: VideoLanguage,
        gender: VoiceGender,
        speed: Float,
        outputFile: File
    ): Boolean {
        if (text.isBlank()) return false
        if (!awaitReady()) return false
        val engine = tts ?: return false

        configureVoice(language, gender, speed)
        val utteranceId = "synth_${UUID.randomUUID()}"
        val doneDeferred = CompletableDeferred<Boolean>()

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                if (id == utteranceId && !doneDeferred.isCompleted) {
                    doneDeferred.complete(outputFile.exists() && outputFile.length() > 44L)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                if (id == utteranceId && !doneDeferred.isCompleted) {
                    doneDeferred.complete(false)
                }
            }

            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId && !doneDeferred.isCompleted) {
                    doneDeferred.complete(false)
                }
            }
        })

        val res = engine.synthesizeToFile(text.take(2500), Bundle(), outputFile, utteranceId)
        if (res != TextToSpeech.SUCCESS) return false
        return withTimeoutOrNull(12_000L) { doneDeferred.await() } ?: false
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
