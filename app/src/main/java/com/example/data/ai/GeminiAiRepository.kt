package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.AspectRatioOption
import com.example.data.model.BackgroundTheme
import com.example.data.model.SlideType
import com.example.data.model.ValidationStatus
import com.example.data.model.VideoLanguage
import com.example.data.model.VideoSlide
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "GeminiAiRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class GeminiAiRepository {

    private val scenePlanSchema = Schema.obj(
        properties = mapOf(
            "videoTitle" to Schema.string(description = "Concise title for the educational video"),
            "slides" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "slideType" to Schema.enumeration(listOf("INTRO", "SCENE", "QUESTION", "OUTRO")),
                        "title" to Schema.string(description = "Slide headline or single question"),
                        "optionA" to Schema.string(nullable = true),
                        "optionB" to Schema.string(nullable = true),
                        "optionC" to Schema.string(nullable = true),
                        "optionD" to Schema.string(nullable = true),
                        "correctOption" to Schema.enumeration(listOf("", "A", "B", "C", "D")),
                        "explanation" to Schema.string(nullable = true),
                        "narrationText" to Schema.string(description = "Voiceover script for this slide"),
                        "subtitleText" to Schema.string(description = "Short readable on-screen subtitle"),
                        "durationSec" to Schema.integer(description = "Duration in seconds between 4 and 30"),
                        "graphicTag" to Schema.string(description = "Short visual icon/theme keyword")
                    ),
                    optionalProperties = listOf("optionA", "optionB", "optionC", "optionD", "explanation")
                ),
                description = "Sequential list of slides. Strictly ONE question per QUESTION slide."
            )
        )
    )

    private val validationSchema = Schema.obj(
        properties = mapOf(
            "results" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "orderIndex" to Schema.integer(),
                        "validationStatus" to Schema.enumeration(
                            listOf("VALID", "NEEDS_REVIEW", "DUPLICATE", "MISSING_OPTIONS", "AMBIGUOUS")
                        ),
                        "validationNote" to Schema.string(),
                        "verifiedCorrectOption" to Schema.enumeration(listOf("", "A", "B", "C", "D")),
                        "shortExplanation" to Schema.string(nullable = true)
                    ),
                    optionalProperties = listOf("shortExplanation")
                )
            )
        )
    )

    private fun sceneConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = scenePlanSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun validationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = validationSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primarySceneModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = sceneConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackSceneModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = sceneConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryValidationModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = validationConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackValidationModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = validationConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; falling back to gemini-3.5-flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private suspend fun streamStructuredJson(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        prompt: String
    ): String = runWithFallback(primary, fallback) { model ->
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        buffer.toString()
    }

    suspend fun generateScriptAndSlides(
        topicOrChapter: String,
        language: VideoLanguage,
        targetDurationSec: Int,
        includeMcqs: Boolean,
        requestedQuestionCount: Int,
        thinkingTimerSec: Int,
        backgroundTheme: BackgroundTheme
    ): Result<Pair<String, List<VideoSlide>>> {
        return try {
            val langInstruction = when (language) {
                VideoLanguage.EN -> "Write all text, narration, options, and explanations in clear English."
                VideoLanguage.HI -> "Write all text, narration, options, and explanations in natural Hindi (Devanagari script)."
                VideoLanguage.BILINGUAL -> "Write questions and explanations bilingually (Hindi + English) so competitive exam students in India understand easily."
            }
            val slideTargetCount = if (includeMcqs) {
                requestedQuestionCount.coerceIn(3, 30)
            } else {
                (targetDurationSec / 12).coerceIn(4, 24)
            }
            val prompt = buildString {
                appendLine("You are StudyMitra AI, an expert educational video script & quiz architect.")
                appendLine(langInstruction)
                appendLine("Topic / Source Material:")
                appendLine(topicOrChapter.take(8000))
                appendLine()
                appendLine("Requirements:")
                appendLine("- Generate 1 INTRO slide, $slideTargetCount content/QUESTION slides, and 1 OUTRO slide.")
                if (includeMcqs) {
                    appendLine("- STRICT RULE: Every QUESTION slide MUST contain EXACTLY ONE MCQ question, 4 distinct options (optionA, optionB, optionC, optionD), the verified single correctOption ('A','B','C', or 'D'), and a short factual explanation.")
                    appendLine("- NEVER combine two questions onto the same slide.")
                } else {
                    appendLine("- Break the topic into clear visual educational SCENE slides with engaging narration and concise subtitles.")
                }
                appendLine("- Target total duration around $targetDurationSec seconds.")
            }

            val jsonStr = streamStructuredJson(primarySceneModel, fallbackSceneModel, prompt)
            if (jsonStr.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned an empty response."))
            }

            val root = JSONObject(jsonStr)
            val title = root.optString("videoTitle", topicOrChapter.take(60)).ifBlank { "StudyMitra Video" }
            val arr = root.getJSONArray("slides")
            var qNum = 0
            val slides = (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val typeStr = obj.optString("slideType", "SCENE")
                val slideType = SlideType.fromString(typeStr)
                if (slideType == SlideType.QUESTION) qNum++
                VideoSlide(
                    orderIndex = i.toLong(),
                    slideType = slideType.name,
                    questionNumber = if (slideType == SlideType.QUESTION) qNum.toLong() else 0L,
                    title = obj.optString("title", "Slide ${i + 1}"),
                    optionA = obj.optString("optionA").takeIf { it.isNotBlank() && it != "null" },
                    optionB = obj.optString("optionB").takeIf { it.isNotBlank() && it != "null" },
                    optionC = obj.optString("optionC").takeIf { it.isNotBlank() && it != "null" },
                    optionD = obj.optString("optionD").takeIf { it.isNotBlank() && it != "null" },
                    correctOption = obj.optString("correctOption", ""),
                    explanation = obj.optString("explanation").takeIf { it.isNotBlank() && it != "null" },
                    narrationText = obj.optString("narrationText", obj.optString("title")),
                    subtitleText = obj.optString("subtitleText", obj.optString("title")),
                    thinkingTimerSec = if (slideType == SlideType.QUESTION) thinkingTimerSec.toLong() else 0L,
                    durationSec = obj.optInt("durationSec", 10).coerceIn(4, 60).toLong(),
                    validationStatus = ValidationStatus.VALID.name,
                    validationNote = "AI generated & structured",
                    backgroundStyle = backgroundTheme.name,
                    graphicTag = obj.optString("graphicTag", "study_card")
                )
            }
            Result.success(title to slides)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI script generation timed out", e)
            Result.failure(Exception("AI generation timed out. Please try a shorter batch or retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI script generation failed", e)
            Result.failure(e)
        }
    }

    suspend fun validateQuestionsWithAi(
        slides: List<VideoSlide>,
        language: VideoLanguage
    ): Result<List<VideoSlide>> {
        val questionSlides = slides.filter { it.slideTypeEnum == SlideType.QUESTION }
        if (questionSlides.isEmpty()) return Result.success(slides)

        return try {
            val updatedByOrder = slides.associateBy { it.orderIndex }.toMutableMap()
            // Validate in chunks of 20 so large 100-200 MCQ decks stay within token & timeout limits
            questionSlides.chunked(20).forEach { chunk ->
                val payloadArr = JSONArray()
                chunk.forEach { s ->
                    payloadArr.put(
                        JSONObject().apply {
                            put("orderIndex", s.orderIndex)
                            put("question", s.title)
                            put("optionA", s.optionA.orEmpty())
                            put("optionB", s.optionB.orEmpty())
                            put("optionC", s.optionC.orEmpty())
                            put("optionD", s.optionD.orEmpty())
                            put("providedAnswer", s.correctOption)
                        }
                    )
                }
                val prompt = """
                    Validate each MCQ question below. Rules:
                    1. Never silently invent an answer if options are missing or the question is genuinely ambiguous or has multiple correct answers; mark validationStatus = "AMBIGUOUS" or "MISSING_OPTIONS" or "NEEDS_REVIEW".
                    2. If a question is clear, has 4 valid options, and has a single undisputed answer, verify whether providedAnswer matches or supply verifiedCorrectOption ('A'..'D') ONLY if factually certain; otherwise set verifiedCorrectOption = "" and validationStatus = "AMBIGUOUS".
                    3. Language preference for shortExplanation: ${language.label}.
                    Questions JSON:
                    $payloadArr
                """.trimIndent()

                val jsonStr = streamStructuredJson(primaryValidationModel, fallbackValidationModel, prompt)
                if (jsonStr.isNotBlank()) {
                    val resArr = JSONObject(jsonStr).optJSONArray("results") ?: JSONArray()
                    for (i in 0 until resArr.length()) {
                        val item = resArr.getJSONObject(i)
                        val orderIdx = item.optLong("orderIndex", -1L)
                        val existing = updatedByOrder[orderIdx] ?: continue
                        val aiStatus = ValidationStatus.fromString(item.optString("validationStatus"))
                        val aiNote = item.optString("validationNote", existing.validationNote.orEmpty())
                        val verifiedOpt = item.optString("verifiedCorrectOption", "")
                        val shortExp = item.optString("shortExplanation").takeIf { it.isNotBlank() && it != "null" }

                        val finalStatus = if (existing.validationStatusEnum == ValidationStatus.DUPLICATE) {
                            ValidationStatus.DUPLICATE
                        } else if (listOf(existing.optionA, existing.optionB, existing.optionC, existing.optionD).any { it.isNullOrBlank() }) {
                            ValidationStatus.MISSING_OPTIONS
                        } else {
                            aiStatus
                        }

                        val finalCorrect = if (existing.correctOption in listOf("A", "B", "C", "D")) {
                            existing.correctOption
                        } else if (finalStatus == ValidationStatus.VALID && verifiedOpt in listOf("A", "B", "C", "D")) {
                            verifiedOpt
                        } else {
                            existing.correctOption
                        }

                        updatedByOrder[orderIdx] = existing.copy(
                            validationStatus = finalStatus.name,
                            validationNote = aiNote.take(500),
                            correctOption = finalCorrect,
                            explanation = existing.explanation ?: shortExp
                        )
                    }
                }
            }
            Result.success(updatedByOrder.values.sortedBy { it.orderIndex })
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI question validation timed out", e)
            Result.failure(Exception("AI question validation timed out. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI question validation failed", e)
            Result.failure(e)
        }
    }

    suspend fun regenerateSingleSlide(
        projectTitle: String,
        slide: VideoSlide,
        language: VideoLanguage
    ): Result<VideoSlide> {
        return try {
            val prompt = """
                Improve and regenerate this single educational slide for the video "$projectTitle".
                Language: ${language.label}.
                Slide Type: ${slide.slideType}
                Current Title/Question: ${slide.title}
                Options: A=${slide.optionA}, B=${slide.optionB}, C=${slide.optionC}, D=${slide.optionD}
                Return exactly 1 improved slide in the slides array. Keep strictly 1 question if slideType is QUESTION.
            """.trimIndent()
            val jsonStr = streamStructuredJson(primarySceneModel, fallbackSceneModel, prompt)
            val arr = JSONObject(jsonStr).getJSONArray("slides")
            val obj = arr.getJSONObject(0)
            Result.success(
                slide.copy(
                    title = obj.optString("title", slide.title),
                    optionA = obj.optString("optionA").takeIf { it.isNotBlank() && it != "null" } ?: slide.optionA,
                    optionB = obj.optString("optionB").takeIf { it.isNotBlank() && it != "null" } ?: slide.optionB,
                    optionC = obj.optString("optionC").takeIf { it.isNotBlank() && it != "null" } ?: slide.optionC,
                    optionD = obj.optString("optionD").takeIf { it.isNotBlank() && it != "null" } ?: slide.optionD,
                    correctOption = obj.optString("correctOption", slide.correctOption).ifBlank { slide.correctOption },
                    explanation = obj.optString("explanation").takeIf { it.isNotBlank() && it != "null" } ?: slide.explanation,
                    narrationText = obj.optString("narrationText", slide.narrationText.orEmpty()),
                    subtitleText = obj.optString("subtitleText", slide.subtitleText.orEmpty()),
                    graphicTag = obj.optString("graphicTag", slide.graphicTag ?: "study_card")
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Slide regeneration failed", e)
            Result.failure(e)
        }
    }

    suspend fun generateThumbnailOrSceneImage(
        prompt: String,
        aspectRatio: AspectRatioOption
    ): Result<Bitmap> {
        return try {
            val targetAspect = when (aspectRatio) {
                AspectRatioOption.RATIO_16_9 -> AspectRatio.LANDSCAPE_16x9
                AspectRatioOption.RATIO_9_16 -> AspectRatio.PORTRAIT_9x16
                AspectRatioOption.RATIO_1_1 -> AspectRatio.SQUARE_1x1
            }
            val config = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(targetAspect)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
            val imageModel = Firebase.ai.generativeModel(
                modelName = "gemini-nano-banana-2.1",
                generationConfig = config
            )
            val bitmap = withTimeout(IMAGE_TIMEOUT_MS) {
                val response = imageModel.generateContent(prompt)
                response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
            }
            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("No image was returned by gemini-nano-banana-2.1."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Image generation timed out", e)
            Result.failure(Exception("AI image generation timed out after 60 seconds."))
        } catch (e: QuotaExceededException) {
            Log.e(TAG, "Image generation quota exceeded", e)
            Result.failure(Exception("Image generation quota exceeded (requires Firebase Blaze plan or try later)."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image generation failed", e)
            Result.failure(e)
        }
    }
}
