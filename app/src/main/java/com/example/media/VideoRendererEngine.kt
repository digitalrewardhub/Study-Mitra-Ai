package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import com.example.data.model.AspectRatioOption
import com.example.data.model.BackgroundTheme
import com.example.data.model.SlideType
import com.example.data.model.VideoProject
import com.example.data.model.VideoQuality
import com.example.data.model.VideoSlide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val TAG = "VideoRendererEngine"
private const val VIDEO_FPS = 12
private const val AUDIO_SAMPLE_RATE = 44100
private const val AUDIO_BIT_RATE = 64_000

data class RenderProgress(
    val stage: String,
    val fraction: Float
)

data class RenderOutput(
    val mp4File: File,
    val srtFile: File,
    val durationSec: Int,
    val fileSizeBytes: Long
)

object VideoRendererEngine {

    /**
     * Queries MediaCodecList on the actual device to return only qualities supported
     * by the H.264 encoder for the chosen aspect ratio.
     */
    fun getSupportedQualities(aspectRatio: AspectRatioOption): Set<VideoQuality> {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val avcInfos = codecList.codecInfos.filter { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) }
        }
        if (avcInfos.isEmpty()) return setOf(VideoQuality.Q_480P)

        val supported = mutableSetOf<VideoQuality>()
        for (quality in VideoQuality.entries) {
            val (w, h) = aspectRatio.resolutionFor(quality)
            val isSupported = avcInfos.any { info ->
                runCatching {
                    val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
                    caps?.isSizeSupported(w, h) == true
                }.getOrDefault(false)
            }
            if (isSupported) {
                supported.add(quality)
            }
        }
        return supported.ifEmpty { setOf(VideoQuality.Q_480P) }
    }

    suspend fun renderProjectToMp4(
        context: Context,
        project: VideoProject,
        slides: List<VideoSlide>,
        voiceStudio: VoiceStudioManager,
        onProgress: (RenderProgress) -> Unit
    ): Result<RenderOutput> = withContext(Dispatchers.Default) {
        if (slides.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Cannot render video with zero slides."))
        }

        val appContext = context.applicationContext
        val outDir = File(appContext.filesDir, "videos").apply { mkdirs() }
        val safeId = project.id.ifBlank { "proj_${System.currentTimeMillis()}" }
        val tempVideoFile = File(appContext.cacheDir, "${safeId}_video_only.mp4")
        val tempAudioFile = File(appContext.cacheDir, "${safeId}_audio_only.m4a")
        val finalMp4File = File(outDir, "StudyMitra_${safeId}.mp4")
        val srtFile = File(outDir, "StudyMitra_${safeId}.srt")

        try {
            val aspect = project.aspectRatioEnum
            val supported = getSupportedQualities(aspect)
            val quality = if (project.qualityEnum in supported) project.qualityEnum else supported.first()
            val (width, height) = aspect.resolutionFor(quality)

            // 1. Write real SRT subtitles file
            onProgress(RenderProgress("Generating synced SRT subtitles...", 0.05f))
            writeSrtFile(slides, srtFile)

            // 2. Synthesize TTS WAV files per slide (where available)
            val slideWavFiles = mutableMapOf<Int, File>()
            slides.forEachIndexed { idx, slide ->
                currentCoroutineContext().ensureActive()
                val text = slide.narrationText?.takeIf { it.isNotBlank() } ?: slide.title
                val wav = File(appContext.cacheDir, "${safeId}_tts_$idx.wav")
                val ok = voiceStudio.synthesizeToWav(
                    text = text,
                    language = project.languageEnum,
                    gender = project.voiceGenderEnum,
                    speed = project.voiceSpeed.toFloat(),
                    outputFile = wav
                )
                if (ok) {
                    slideWavFiles[idx] = wav
                } else {
                    wav.delete()
                }
                val ttsFrac = 0.05f + 0.15f * ((idx + 1).toFloat() / slides.size)
                onProgress(RenderProgress("Preparing voiceover (${idx + 1}/${slides.size})...", ttsFrac))
            }

            // 3. Preload slide custom bitmaps (for Image-to-Video or AI scene images)
            val slideBitmaps = mutableMapOf<Int, Bitmap>()
            slides.forEachIndexed { idx, slide ->
                val uriStr = slide.imageUri
                if (!uriStr.isNullOrBlank()) {
                    loadScaledBitmap(appContext, uriStr, width, height)?.let { bmp ->
                        slideBitmaps[idx] = bmp
                    }
                }
            }

            // 4. Encode video frames via MediaCodec Surface input -> tempVideoFile
            val totalDurationSec = slides.sumOf { it.durationSec.toInt().coerceAtLeast(2) }
            encodeVideoTrack(
                width = width,
                height = height,
                slides = slides,
                slideBitmaps = slideBitmaps,
                projectTitle = project.title,
                outputFile = tempVideoFile,
                onProgress = { videoFrac ->
                    onProgress(
                        RenderProgress(
                            "Encoding ${quality.label} ${aspect.label} frames...",
                            0.20f + 0.55f * videoFrac
                        )
                    )
                }
            )
            slideBitmaps.values.forEach { it.recycle() }

            // 5. Encode real AAC audio track -> tempAudioFile
            onProgress(RenderProgress("Mixing narration & studio cues...", 0.78f))
            encodeAudioTrack(
                slides = slides,
                slideWavFiles = slideWavFiles,
                totalDurationSec = totalDurationSec,
                outputFile = tempAudioFile
            )
            slideWavFiles.values.forEach { it.delete() }

            // 6. Mux video + audio tracks into final MP4
            onProgress(RenderProgress("Muxing final MP4 container...", 0.92f))
            muxVideoAndAudio(tempVideoFile, tempAudioFile, finalMp4File)

            tempVideoFile.delete()
            tempAudioFile.delete()

            onProgress(RenderProgress("Export complete!", 1.0f))
            Result.success(
                RenderOutput(
                    mp4File = finalMp4File,
                    srtFile = srtFile,
                    durationSec = totalDurationSec,
                    fileSizeBytes = finalMp4File.length()
                )
            )
        } catch (e: Exception) {
            tempVideoFile.delete()
            tempAudioFile.delete()
            Log.e(TAG, "MP4 render failed", e)
            Result.failure(e)
        }
    }

    private fun writeSrtFile(slides: List<VideoSlide>, srtFile: File) {
        val sb = StringBuilder()
        var currentSec = 0L
        slides.forEachIndexed { idx, slide ->
            val dur = slide.durationSec.coerceAtLeast(2L)
            val start = formatSrtTime(currentSec)
            val end = formatSrtTime(currentSec + dur)
            val subtitle = slide.subtitleText?.takeIf { it.isNotBlank() } ?: slide.title
            sb.appendLine(idx + 1)
            sb.appendLine("$start --> $end")
            sb.appendLine(subtitle)
            if (slide.slideTypeEnum == SlideType.QUESTION && slide.correctOption.isNotBlank()) {
                sb.appendLine("Answer: ${slide.correctOption}")
            }
            sb.appendLine()
            currentSec += dur
        }
        srtFile.writeText(sb.toString())
    }

    private fun formatSrtTime(totalSeconds: Long): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return String.format(java.util.Locale.US, "%02d:%02d:%02d,000", h, m, s)
    }

    private fun loadScaledBitmap(context: Context, uriString: String, reqW: Int, reqH: Int): Bitmap? {
        return runCatching {
            val stream = if (uriString.startsWith("/")) {
                FileInputStream(File(uriString))
            } else {
                context.contentResolver.openInputStream(Uri.parse(uriString))
            } ?: return null

            stream.use { input ->
                val raw = BitmapFactory.decodeStream(input) ?: return null
                val scale = max(reqW.toFloat() / raw.width, reqH.toFloat() / raw.height)
                val targetW = max(1, (raw.width * scale).toInt())
                val targetH = max(1, (raw.height * scale).toInt())
                val scaled = Bitmap.createScaledBitmap(raw, targetW, targetH, true)
                if (scaled != raw) raw.recycle()
                scaled
            }
        }.getOrNull()
    }

    private suspend fun encodeVideoTrack(
        width: Int,
        height: Int,
        slides: List<VideoSlide>,
        slideBitmaps: Map<Int, Bitmap>,
        projectTitle: String,
        outputFile: File,
        onProgress: (Float) -> Unit
    ) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, width * height * 4)
            setInteger(MediaFormat.KEY_FRAME_RATE, VIDEO_FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = encoder.createInputSurface()
        encoder.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        val bufferInfo = MediaCodec.BufferInfo()

        val totalFrames = slides.sumOf { it.durationSec.toInt().coerceAtLeast(2) * VIDEO_FPS }
        var globalFrame = 0

        try {
            slides.forEachIndexed { slideIdx, slide ->
                val slideDurSec = slide.durationSec.toInt().coerceAtLeast(2)
                val slideFrameCount = slideDurSec * VIDEO_FPS
                val bgBitmap = slideBitmaps[slideIdx]

                for (f in 0 until slideFrameCount) {
                    currentCoroutineContext().ensureActive()
                    val elapsedSec = f.toFloat() / VIDEO_FPS
                    val canvas = inputSurface.lockCanvas(null)
                    try {
                        drawSlideToCanvas(
                            canvas = canvas,
                            width = width,
                            height = height,
                            slide = slide,
                            slideIndex = slideIdx,
                            totalSlides = slides.size,
                            projectTitle = projectTitle,
                            elapsedSec = elapsedSec,
                            slideDurationSec = slideDurSec.toFloat(),
                            bgBitmap = bgBitmap
                        )
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }

                    val drained = drainEncoder(encoder, muxer, bufferInfo, trackIndex, muxerStarted, endOfStream = false)
                    trackIndex = drained.first
                    muxerStarted = drained.second

                    globalFrame++
                    if (globalFrame % 4 == 0 || globalFrame == totalFrames) {
                        onProgress(globalFrame.toFloat() / max(1, totalFrames))
                    }
                }
            }

            encoder.signalEndOfInputStream()
            val drainedEnd = drainEncoder(encoder, muxer, bufferInfo, trackIndex, muxerStarted, endOfStream = true)
            muxerStarted = drainedEnd.second
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            runCatching { inputSurface.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }
    }

    private fun drainEncoder(
        encoder: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        initialTrackIndex: Int,
        initialMuxerStarted: Boolean,
        endOfStream: Boolean
    ): Pair<Int, Boolean> {
        var trackIndex = initialTrackIndex
        var muxerStarted = initialMuxerStarted
        val timeoutUs = if (endOfStream) 10_000L else 0L

        while (true) {
            val outIdx = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream) break
            } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (!muxerStarted) {
                    trackIndex = muxer.addTrack(encoder.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
            } else if (outIdx >= 0) {
                val encodedData = encoder.getOutputBuffer(outIdx)
                if (encodedData != null && bufferInfo.size > 0 && muxerStarted && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    encodedData.position(bufferInfo.offset)
                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                    muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                }
                encoder.releaseOutputBuffer(outIdx, false)
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
        }
        return trackIndex to muxerStarted
    }

    private fun drawSlideToCanvas(
        canvas: Canvas,
        width: Int,
        height: Int,
        slide: VideoSlide,
        slideIndex: Int,
        totalSlides: Int,
        projectTitle: String,
        elapsedSec: Float,
        slideDurationSec: Float,
        bgBitmap: Bitmap?
    ) {
        val isPortrait = height > width
        val pad = width * 0.055f

        // 1. Background (Ken Burns animated image or gradient)
        if (bgBitmap != null) {
            val progress = (elapsedSec / max(1f, slideDurationSec)).coerceIn(0f, 1f)
            val zoom = 1.0f + 0.08f * progress
            val scaledW = width * zoom
            val scaledH = height * zoom
            val dx = -(scaledW - width) * (0.2f + 0.6f * progress)
            val dy = -(scaledH - height) * 0.5f
            val dst = RectF(dx, dy, dx + scaledW, dy + scaledH)
            canvas.drawBitmap(bgBitmap, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))

            // Dark scrim for crisp text legibility
            val scrimPaint = Paint().apply {
                color = Color.argb(175, 7, 20, 38)
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)
        } else {
            val (c1, c2) = when (slide.backgroundThemeEnum) {
                BackgroundTheme.NAVY_GRID -> Color.rgb(7, 20, 38) to Color.rgb(19, 43, 82)
                BackgroundTheme.GOLDEN_DAWN -> Color.rgb(20, 27, 45) to Color.rgb(66, 45, 16)
                BackgroundTheme.ORANGE_PULSE -> Color.rgb(15, 23, 42) to Color.rgb(72, 29, 14)
                BackgroundTheme.FOREST_CHALK -> Color.rgb(14, 34, 28) to Color.rgb(24, 58, 46)
                BackgroundTheme.CUSTOM_IMAGE -> Color.rgb(11, 29, 58) to Color.rgb(24, 48, 86)
            }
            val bgPaint = Paint().apply {
                shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), c1, c2, Shader.TileMode.CLAMP)
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

            // Subtle geometric grid
            val gridPaint = Paint().apply {
                color = Color.argb(24, 245, 184, 46)
                strokeWidth = max(1f, width * 0.0015f)
            }
            val step = width / 12f
            var x = 0f
            while (x < width) {
                canvas.drawLine(x, 0f, x, height.toFloat(), gridPaint)
                x += step
            }
            var y = 0f
            while (y < height) {
                canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
                y += step
            }
        }

        // 2. Top Brand & Progress Bar
        val headerH = height * 0.09f
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(210, 15, 33, 62)
        }
        canvas.drawRoundRect(pad, pad * 0.6f, width - pad, pad * 0.6f + headerH, 24f, 24f, pillPaint)

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 107, 26)
        }
        canvas.drawRoundRect(pad + 12f, pad * 0.6f + 12f, pad + 22f, pad * 0.6f + headerH - 12f, 6f, 6f, accentPaint)

        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 184, 46)
            textSize = height * 0.028f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerText = if (slide.slideTypeEnum == SlideType.QUESTION) {
            "StudyMitra AI  •  Question ${slide.questionNumber}"
        } else {
            "StudyMitra AI  •  $projectTitle"
        }
        canvas.drawText(headerText.take(44), pad + 36f, pad * 0.6f + headerH * 0.63f, brandPaint)

        val countPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = height * 0.024f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            "${slideIndex + 1} / $totalSlides",
            width - pad - 24f,
            pad * 0.6f + headerH * 0.62f,
            countPaint
        )

        val contentTop = pad * 0.6f + headerH + height * 0.035f
        val subtitleBarH = height * 0.11f
        val contentBottom = height - subtitleBarH - pad * 0.8f

        // 3. Slide Content
        if (slide.slideTypeEnum == SlideType.QUESTION) {
            val thinkingSec = slide.thinkingTimerSec.toFloat().coerceAtLeast(1f)
            val isRevealed = elapsedSec >= thinkingSec
            val remaining = ceil((thinkingSec - elapsedSec).coerceAtLeast(0f)).toInt()

            // Timer Badge
            val timerBadgeW = width * (if (isPortrait) 0.42f else 0.24f)
            val timerBadgeH = height * 0.055f
            val timerRect = RectF(width - pad - timerBadgeW, contentTop, width - pad, contentTop + timerBadgeH)
            val timerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isRevealed) Color.rgb(16, 185, 129) else Color.rgb(255, 107, 26)
            }
            canvas.drawRoundRect(timerRect, 20f, 20f, timerPaint)

            val timerTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = height * 0.024f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val timerLabel = if (isRevealed) "Answer: ${slide.correctOption.ifBlank { "-" }}" else "Think: ${remaining}s"
            canvas.drawText(timerLabel, timerRect.centerX(), timerRect.centerY() + timerTextPaint.textSize * 0.35f, timerTextPaint)

            // Question Title
            val qPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = if (isPortrait) height * 0.032f else height * 0.044f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val qTextWidth = (width - pad * 2 - (if (isPortrait) 0f else timerBadgeW + 16f)).toInt().coerceAtLeast(100)
            val qLayout = StaticLayout.Builder.obtain(slide.title, 0, slide.title.length, qPaint, qTextWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(4f, 1.15f)
                .setMaxLines(4)
                .build()

            val qTop = if (isPortrait) contentTop + timerBadgeH + height * 0.02f else contentTop
            canvas.save()
            canvas.translate(pad, qTop)
            qLayout.draw(canvas)
            canvas.restore()

            val optionsTop = qTop + qLayout.height + height * 0.03f
            val optionsList = listOf(
                "A" to (slide.optionA ?: ""),
                "B" to (slide.optionB ?: ""),
                "C" to (slide.optionC ?: ""),
                "D" to (slide.optionD ?: "")
            )
            val explanationH = if (isRevealed && !slide.explanation.isNullOrBlank()) height * 0.13f else 0f
            val availOptH = (contentBottom - optionsTop - explanationH - height * 0.02f).coerceAtLeast(height * 0.2f)

            if (isPortrait) {
                val gap = height * 0.015f
                val cardH = (availOptH - gap * 3f) / 4f
                optionsList.forEachIndexed { idx, (letter, optText) ->
                    val top = optionsTop + idx * (cardH + gap)
                    drawOptionCard(
                        canvas = canvas,
                        rect = RectF(pad, top, width - pad, top + cardH),
                        letter = letter,
                        text = optText,
                        isCorrect = isRevealed && slide.correctOption == letter,
                        fontSize = height * 0.024f
                    )
                }
            } else {
                val colGap = width * 0.025f
                val rowGap = height * 0.022f
                val cardW = (width - pad * 2 - colGap) / 2f
                val cardH = (availOptH - rowGap) / 2f
                optionsList.forEachIndexed { idx, (letter, optText) ->
                    val col = idx % 2
                    val row = idx / 2
                    val left = pad + col * (cardW + colGap)
                    val top = optionsTop + row * (cardH + rowGap)
                    drawOptionCard(
                        canvas = canvas,
                        rect = RectF(left, top, left + cardW, top + cardH),
                        letter = letter,
                        text = optText,
                        isCorrect = isRevealed && slide.correctOption == letter,
                        fontSize = height * 0.030f
                    )
                }
            }

            if (isRevealed && !slide.explanation.isNullOrBlank()) {
                val expTop = contentBottom - explanationH
                val expRect = RectF(pad, expTop, width - pad, contentBottom)
                val expBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(225, 16, 185, 129)
                }
                canvas.drawRoundRect(expRect, 18f, 18f, expBg)
                val expPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = height * 0.023f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val expText = "Explanation: ${slide.explanation}"
                val expLayout = StaticLayout.Builder.obtain(expText, 0, expText.length, expPaint, (expRect.width() - 32f).toInt().coerceAtLeast(80))
                    .setMaxLines(3)
                    .build()
                canvas.save()
                canvas.translate(expRect.left + 16f, expRect.top + 12f)
                expLayout.draw(canvas)
                canvas.restore()
            }
        } else {
            // INTRO, SCENE, or OUTRO slide
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(245, 184, 46)
            }
            val badgeRect = RectF(pad, contentTop, pad + width * 0.25f, contentTop + height * 0.055f)
            canvas.drawRoundRect(badgeRect, 16f, 16f, badgePaint)
            val badgeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(11, 29, 58)
                textSize = height * 0.024f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(slide.slideTypeEnum.label.uppercase(), badgeRect.centerX(), badgeRect.centerY() + badgeTextPaint.textSize * 0.35f, badgeTextPaint)

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = if (isPortrait) height * 0.042f else height * 0.058f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val tLayout = StaticLayout.Builder.obtain(slide.title, 0, slide.title.length, titlePaint, (width - pad * 2).toInt().coerceAtLeast(100))
                .setLineSpacing(6f, 1.15f)
                .setMaxLines(4)
                .build()
            val tTop = contentTop + height * 0.09f
            canvas.save()
            canvas.translate(pad, tTop)
            tLayout.draw(canvas)
            canvas.restore()

            val body = slide.narrationText ?: slide.explanation.orEmpty()
            if (body.isNotBlank()) {
                val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(220, 232, 248)
                    textSize = if (isPortrait) height * 0.026f else height * 0.032f
                }
                val bLayout = StaticLayout.Builder.obtain(body, 0, body.length, bodyPaint, (width - pad * 2).toInt().coerceAtLeast(100))
                    .setLineSpacing(4f, 1.2f)
                    .setMaxLines(6)
                    .build()
                canvas.save()
                canvas.translate(pad, tTop + tLayout.height + height * 0.03f)
                bLayout.draw(canvas)
                canvas.restore()
            }
        }

        // 4. Bottom Subtitle Bar
        val subText = slide.subtitleText?.takeIf { it.isNotBlank() } ?: slide.title
        val subRect = RectF(pad, height - subtitleBarH - pad * 0.4f, width - pad, height - pad * 0.4f)
        val subBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 7, 15, 28)
        }
        canvas.drawRoundRect(subRect, 18f, 18f, subBg)
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 209, 102)
            textSize = if (isPortrait) height * 0.021f else height * 0.028f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subLayout = StaticLayout.Builder.obtain(subText, 0, subText.length, subPaint, (subRect.width() - 32f).toInt().coerceAtLeast(80))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .build()
        canvas.save()
        canvas.translate(subRect.left + 16f, subRect.centerY() - subLayout.height / 2f)
        subLayout.draw(canvas)
        canvas.restore()
    }

    private fun drawOptionCard(
        canvas: Canvas,
        rect: RectF,
        letter: String,
        text: String,
        isCorrect: Boolean,
        fontSize: Float
    ) {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isCorrect) Color.rgb(16, 185, 129) else Color.argb(230, 22, 46, 84)
        }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (isCorrect) 4f else 2f
            color = if (isCorrect) Color.rgb(167, 243, 208) else Color.argb(110, 245, 184, 46)
        }
        canvas.drawRoundRect(rect, 18f, 18f, bg)
        canvas.drawRoundRect(rect, 18f, 18f, border)

        val circleR = min(rect.height() * 0.34f, fontSize * 1.15f)
        val circleCx = rect.left + circleR + 18f
        val circleCy = rect.centerY()
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isCorrect) Color.WHITE else Color.rgb(255, 107, 26)
        }
        canvas.drawCircle(circleCx, circleCy, circleR, badgePaint)

        val letterPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isCorrect) Color.rgb(16, 185, 129) else Color.WHITE
            textSize = fontSize
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(letter, circleCx, circleCy + letterPaint.textSize * 0.35f, letterPaint)

        val textLeft = circleCx + circleR + 16f
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = fontSize
            typeface = Typeface.create(Typeface.DEFAULT, if (isCorrect) Typeface.BOLD else Typeface.NORMAL)
        }
        val availW = (rect.right - textLeft - 14f).toInt().coerceAtLeast(40)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, availW)
            .setMaxLines(2)
            .build()
        canvas.save()
        canvas.translate(textLeft, rect.centerY() - layout.height / 2f)
        layout.draw(canvas)
        canvas.restore()
    }

    private suspend fun encodeAudioTrack(
        slides: List<VideoSlide>,
        slideWavFiles: Map<Int, File>,
        totalDurationSec: Int,
        outputFile: File
    ) {
        val totalSamples = totalDurationSec * AUDIO_SAMPLE_RATE
        val pcmBuffer = ShortArray(totalSamples)

        // Mix TTS WAV per slide + soft reveal chime at answer reveal moment
        var sampleOffset = 0
        slides.forEachIndexed { idx, slide ->
            val durSec = slide.durationSec.toInt().coerceAtLeast(2)
            val slideSampleCount = durSec * AUDIO_SAMPLE_RATE

            val wavFile = slideWavFiles[idx]
            if (wavFile != null && wavFile.exists()) {
                val wavSamples = readWavAs44100Mono(wavFile)
                val copyLen = min(wavSamples.size, slideSampleCount)
                for (i in 0 until copyLen) {
                    val targetIdx = sampleOffset + i
                    if (targetIdx < pcmBuffer.size) {
                        pcmBuffer[targetIdx] = (pcmBuffer[targetIdx] + wavSamples[i])
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                }
            }

            if (slide.slideTypeEnum == SlideType.QUESTION) {
                val revealSample = sampleOffset + (slide.thinkingTimerSec.toInt() * AUDIO_SAMPLE_RATE)
                mixChime(pcmBuffer, revealSample, freqHz = 880.0, durationMs = 220, amplitude = 0.25)
            }
            sampleOffset += slideSampleCount
        }

        // Encode PCM -> AAC M4A
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, AUDIO_SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BIT_RATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        val bufferInfo = MediaCodec.BufferInfo()

        val chunkSamples = 1024
        var cursor = 0
        var eosSent = false

        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                if (!eosSent) {
                    val inIdx = encoder.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)
                        if (cursor >= pcmBuffer.size) {
                            encoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eosSent = true
                        } else if (inBuf != null) {
                            inBuf.clear()
                            val count = min(chunkSamples, pcmBuffer.size - cursor)
                            val byteBuf = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until count) {
                                byteBuf.putShort(pcmBuffer[cursor + i])
                            }
                            inBuf.put(byteBuf.array())
                            val ptsUs = (cursor.toLong() * 1_000_000L) / AUDIO_SAMPLE_RATE
                            encoder.queueInputBuffer(inIdx, 0, count * 2, ptsUs, 0)
                            cursor += count
                        }
                    }
                }

                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 5_000L)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                } else if (outIdx >= 0) {
                    val outBuf = encoder.getOutputBuffer(outIdx)
                    if (outBuf != null && bufferInfo.size > 0 && muxerStarted && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                    }
                    encoder.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }
    }

    private fun mixChime(buffer: ShortArray, startSample: Int, freqHz: Double, durationMs: Int, amplitude: Double) {
        val len = (AUDIO_SAMPLE_RATE * durationMs) / 1000
        for (i in 0 until len) {
            val idx = startSample + i
            if (idx < 0 || idx >= buffer.size) continue
            val env = 1.0 - (i.toDouble() / len)
            val sample = (sin(2.0 * PI * freqHz * i / AUDIO_SAMPLE_RATE) * env * amplitude * Short.MAX_VALUE).toInt()
            buffer[idx] = (buffer[idx] + sample).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun readWavAs44100Mono(wavFile: File): ShortArray {
        val bytes = wavFile.readBytes()
        if (bytes.size <= 44) return ShortArray(0)
        val header = ByteBuffer.wrap(bytes, 0, 44).order(ByteOrder.LITTLE_ENDIAN)
        val channels = header.getShort(22).toInt().coerceAtLeast(1)
        val sampleRate = header.getInt(24).coerceIn(8000, 48000)

        // Locate "data" chunk cleanly
        var dataOffset = 12
        var dataSize = bytes.size - 44
        while (dataOffset + 8 < bytes.size) {
            val chunkId = String(bytes, dataOffset, 4, Charsets.US_ASCII)
            val chunkSize = ByteBuffer.wrap(bytes, dataOffset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (chunkId == "data") {
                dataOffset += 8
                dataSize = min(chunkSize, bytes.size - dataOffset)
                break
            }
            dataOffset += 8 + max(0, chunkSize)
        }
        if (dataOffset >= bytes.size || dataSize <= 2) return ShortArray(0)

        val pcmBuf = ByteBuffer.wrap(bytes, dataOffset, dataSize).order(ByteOrder.LITTLE_ENDIAN)
        val frameCount = dataSize / (2 * channels)
        val monoSrc = ShortArray(frameCount)
        for (i in 0 until frameCount) {
            var sum = 0
            for (c in 0 until channels) {
                sum += pcmBuf.short.toInt()
            }
            monoSrc[i] = (sum / channels).toShort()
        }

        if (sampleRate == AUDIO_SAMPLE_RATE) return monoSrc
        val ratio = AUDIO_SAMPLE_RATE.toDouble() / sampleRate.toDouble()
        val outLen = (monoSrc.size * ratio).toInt()
        val resampled = ShortArray(outLen)
        for (i in 0 until outLen) {
            val srcIdx = min(monoSrc.size - 1, (i / ratio).toInt())
            resampled[i] = monoSrc[srcIdx]
        }
        return resampled
    }

    private fun muxVideoAndAudio(videoFile: File, audioFile: File, outFile: File) {
        val videoExtractor = MediaExtractor().apply { setDataSource(videoFile.absolutePath) }
        val audioExtractor = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        try {
            var videoTrackSrc = -1
            var videoTrackDst = -1
            for (i in 0 until videoExtractor.trackCount) {
                val fmt = videoExtractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    videoTrackSrc = i
                    videoExtractor.selectTrack(i)
                    videoTrackDst = muxer.addTrack(fmt)
                    break
                }
            }

            var audioTrackSrc = -1
            var audioTrackDst = -1
            for (i in 0 until audioExtractor.trackCount) {
                val fmt = audioExtractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    audioTrackSrc = i
                    audioExtractor.selectTrack(i)
                    audioTrackDst = muxer.addTrack(fmt)
                    break
                }
            }

            muxer.start()
            val buf = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()

            if (videoTrackSrc >= 0 && videoTrackDst >= 0) {
                while (true) {
                    val sampleSize = videoExtractor.readSampleData(buf, 0)
                    if (sampleSize < 0) break
                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = videoExtractor.sampleTime
                    info.flags = videoExtractor.sampleFlags
                    muxer.writeSampleData(videoTrackDst, buf, info)
                    videoExtractor.advance()
                }
            }

            if (audioTrackSrc >= 0 && audioTrackDst >= 0) {
                while (true) {
                    val sampleSize = audioExtractor.readSampleData(buf, 0)
                    if (sampleSize < 0) break
                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = audioExtractor.sampleTime
                    info.flags = audioExtractor.sampleFlags
                    muxer.writeSampleData(audioTrackDst, buf, info)
                    audioExtractor.advance()
                }
            }
        } finally {
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
            runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    suspend fun saveToPublicDownloads(context: Context, sourceFile: File, mimeType: String): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                if (!sourceFile.exists()) return@withContext Result.failure(IllegalStateException("File missing"))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, sourceFile.name)
                        put(MediaStore.Downloads.MIME_TYPE, mimeType)
                        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/StudyMitraAI")
                    }
                    val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext Result.failure(IllegalStateException("MediaStore insert failed"))
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { it.copyTo(out) }
                    }
                    Result.success("Saved to Downloads/StudyMitraAI/${sourceFile.name}")
                } else {
                    val destDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                    val dest = File(destDir, sourceFile.name)
                    sourceFile.inputStream().use { input ->
                        FileOutputStream(dest).use { output -> input.copyTo(output) }
                    }
                    Result.success("Saved to ${dest.absolutePath}")
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
