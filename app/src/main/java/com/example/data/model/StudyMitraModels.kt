package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class VideoMode(val displayName: String, val subtitle: String) {
    IMAGE_TO_VIDEO("Image to Video", "Turn images into narrated animated scenes"),
    TEXT_TO_VIDEO("Text to Video", "Convert any topic or script into visual scenes"),
    QUESTION_TO_VIDEO("Question to Video", "Strictly 1 MCQ per slide with timer & reveal"),
    TEXT_TO_LONG_VIDEO("Text to Long Video", "5–30 min exam marathons (up to 200 MCQs)");

    companion object {
        fun fromString(raw: String?): VideoMode =
            entries.firstOrNull { it.name == raw } ?: QUESTION_TO_VIDEO
    }
}

enum class ProjectStatus(val label: String) {
    DRAFT("Draft"),
    VALIDATING("Validating"),
    GENERATING("AI Generating"),
    RENDERING("Rendering MP4"),
    COMPLETED("Completed"),
    FAILED("Failed");

    companion object {
        fun fromString(raw: String?): ProjectStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

enum class VideoLanguage(val code: String, val label: String) {
    EN("en", "English"),
    HI("hi", "हिन्दी (Hindi)"),
    BILINGUAL("bilingual", "Bilingual (Hindi + English)");

    companion object {
        fun fromCode(raw: String?): VideoLanguage =
            entries.firstOrNull { it.code == raw || it.name == raw } ?: BILINGUAL
    }
}

enum class AspectRatioOption(
    val label: String,
    val description: String,
    val ratioFloat: Float
) {
    RATIO_9_16("9:16", "YouTube Shorts & Reels", 9f / 16f),
    RATIO_16_9("16:9", "YouTube Long Video", 16f / 9f),
    RATIO_1_1("1:1", "Social Feed", 1f);

    fun resolutionFor(quality: VideoQuality): Pair<Int, Int> {
        return when (this) {
            RATIO_16_9 -> when (quality) {
                VideoQuality.Q_480P -> 848 to 480
                VideoQuality.Q_720P -> 1280 to 720
                VideoQuality.Q_1080P -> 1920 to 1080
            }
            RATIO_9_16 -> when (quality) {
                VideoQuality.Q_480P -> 480 to 848
                VideoQuality.Q_720P -> 720 to 1280
                VideoQuality.Q_1080P -> 1088 to 1920
            }
            RATIO_1_1 -> when (quality) {
                VideoQuality.Q_480P -> 480 to 480
                VideoQuality.Q_720P -> 720 to 720
                VideoQuality.Q_1080P -> 1088 to 1088
            }
        }
    }

    companion object {
        fun fromString(raw: String?): AspectRatioOption =
            entries.firstOrNull { it.name == raw } ?: RATIO_16_9
    }
}

enum class VideoQuality(val label: String, val shortEdge: Int) {
    Q_480P("480p", 480),
    Q_720P("720p", 720),
    Q_1080P("1080p", 1080);

    companion object {
        fun fromString(raw: String?): VideoQuality =
            entries.firstOrNull { it.name == raw } ?: Q_720P
    }
}

enum class VoiceGender(val label: String) {
    FEMALE("Female Voice"),
    MALE("Male Voice");

    companion object {
        fun fromString(raw: String?): VoiceGender =
            entries.firstOrNull { it.name == raw } ?: FEMALE
    }
}

enum class SlideType(val label: String) {
    INTRO("Intro"),
    QUESTION("Question Slide"),
    SCENE("Scene"),
    OUTRO("Outro");

    companion object {
        fun fromString(raw: String?): SlideType =
            entries.firstOrNull { it.name == raw } ?: QUESTION
    }
}

enum class ValidationStatus(val label: String) {
    VALID("Verified"),
    NEEDS_REVIEW("Needs Review"),
    DUPLICATE("Duplicate"),
    MISSING_OPTIONS("Missing Options"),
    AMBIGUOUS("Ambiguous Answer");

    companion object {
        fun fromString(raw: String?): ValidationStatus =
            entries.firstOrNull { it.name == raw } ?: NEEDS_REVIEW
    }
}

enum class BackgroundTheme(val label: String) {
    NAVY_GRID("Navy Studio"),
    GOLDEN_DAWN("Golden Scholar"),
    ORANGE_PULSE("Vibrant Orange"),
    FOREST_CHALK("Chalkboard"),
    CUSTOM_IMAGE("Custom Image");

    companion object {
        fun fromString(raw: String?): BackgroundTheme =
            entries.firstOrNull { it.name == raw } ?: NAVY_GRID
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val role: String = "user",
    val credits: Long = 50L,
    val dailyVideosGenerated: Long = 0L,
    val lastUsageDate: String = "",
    val banned: Boolean = false,
    val preferredLanguage: String = "bilingual",
    val darkMode: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val isAdminRole: Boolean
        get() = role == "admin" || email.equals("shymji919@gmail.com", ignoreCase = true)

    fun toCreateMap(): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to userId,
            "displayName" to displayName.take(100).ifBlank { "Creator" },
            "email" to email.take(160).ifBlank { "user@studymitra.app" },
            "photoUrl" to photoUrl?.take(600),
            "role" to role,
            "credits" to credits.coerceIn(0L, 100L),
            "dailyVideosGenerated" to 0L,
            "lastUsageDate" to lastUsageDate.take(20),
            "banned" to false,
            "preferredLanguage" to preferredLanguage,
            "darkMode" to darkMode,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class VideoProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val mode: String = VideoMode.QUESTION_TO_VIDEO.name,
    val status: String = ProjectStatus.DRAFT.name,
    val language: String = VideoLanguage.BILINGUAL.code,
    val aspectRatio: String = AspectRatioOption.RATIO_16_9.name,
    val quality: String = VideoQuality.Q_720P.name,
    val targetDurationSec: Long = 300L,
    val estimatedDurationSec: Long = 60L,
    val estimatedCredits: Long = 2L,
    val voiceGender: String = VoiceGender.FEMALE.name,
    val voiceSpeed: Double = 1.0,
    val pauseBetweenQuestionsSec: Long = 4L,
    val backgroundTheme: String = BackgroundTheme.NAVY_GRID.name,
    val musicStyle: String = "AMBIENT_STUDY",
    val slideCount: Long = 0L,
    val sourcePrompt: String? = null,
    val thumbnailPrompt: String? = null,
    val localVideoPath: String? = null,
    val localSubtitlePath: String? = null,
    val errorMessage: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val modeEnum: VideoMode get() = VideoMode.fromString(mode)
    val statusEnum: ProjectStatus get() = ProjectStatus.fromString(status)
    val languageEnum: VideoLanguage get() = VideoLanguage.fromCode(language)
    val aspectRatioEnum: AspectRatioOption get() = AspectRatioOption.fromString(aspectRatio)
    val qualityEnum: VideoQuality get() = VideoQuality.fromString(quality)
    val voiceGenderEnum: VoiceGender get() = VoiceGender.fromString(voiceGender)
    val backgroundThemeEnum: BackgroundTheme get() = BackgroundTheme.fromString(backgroundTheme)

    fun toCreateMap(ownerUid: String): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to ownerUid,
            "title" to title.trim().take(120).ifBlank { "Untitled Study Video" },
            "mode" to modeEnum.name,
            "status" to statusEnum.name,
            "language" to languageEnum.code,
            "aspectRatio" to aspectRatioEnum.name,
            "quality" to qualityEnum.name,
            "targetDurationSec" to targetDurationSec.coerceIn(15L, 1800L),
            "estimatedDurationSec" to estimatedDurationSec.coerceIn(0L, 3600L),
            "estimatedCredits" to estimatedCredits.coerceIn(0L, 5000L),
            "voiceGender" to voiceGenderEnum.name,
            "voiceSpeed" to voiceSpeed.coerceIn(0.5, 2.0),
            "pauseBetweenQuestionsSec" to pauseBetweenQuestionsSec.coerceIn(1L, 15L),
            "backgroundTheme" to backgroundTheme.take(60).ifBlank { "NAVY_GRID" },
            "musicStyle" to musicStyle.take(60).ifBlank { "AMBIENT_STUDY" },
            "slideCount" to slideCount.coerceIn(0L, 500L),
            "sourcePrompt" to sourcePrompt?.take(25000),
            "thumbnailPrompt" to thumbnailPrompt?.take(1000),
            "localVideoPath" to localVideoPath?.take(600),
            "localSubtitlePath" to localSubtitlePath?.take(600),
            "errorMessage" to errorMessage?.take(1000),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class VideoSlide(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderIndex: Long = 0L,
    val slideType: String = SlideType.QUESTION.name,
    val questionNumber: Long = 0L,
    val title: String = "",
    val optionA: String? = null,
    val optionB: String? = null,
    val optionC: String? = null,
    val optionD: String? = null,
    val correctOption: String = "",
    val explanation: String? = null,
    val narrationText: String? = null,
    val subtitleText: String? = null,
    val thinkingTimerSec: Long = 4L,
    val durationSec: Long = 12L,
    val validationStatus: String = ValidationStatus.VALID.name,
    val validationNote: String? = null,
    val backgroundStyle: String = BackgroundTheme.NAVY_GRID.name,
    val graphicTag: String? = null,
    val imageUri: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val slideTypeEnum: SlideType get() = SlideType.fromString(slideType)
    val validationStatusEnum: ValidationStatus get() = ValidationStatus.fromString(validationStatus)
    val backgroundThemeEnum: BackgroundTheme get() = BackgroundTheme.fromString(backgroundStyle)

    fun toCreateMap(ownerUid: String): Map<String, Any> {
        val cleanCorrect = if (correctOption in listOf("A", "B", "C", "D")) correctOption else ""
        val raw = mutableMapOf<String, Any?>(
            "userId" to ownerUid,
            "orderIndex" to orderIndex.coerceIn(0L, 500L),
            "slideType" to slideTypeEnum.name,
            "questionNumber" to questionNumber.coerceIn(0L, 500L),
            "title" to title.trim().take(1000).ifBlank { "Untitled Slide" },
            "optionA" to optionA?.take(400),
            "optionB" to optionB?.take(400),
            "optionC" to optionC?.take(400),
            "optionD" to optionD?.take(400),
            "correctOption" to cleanCorrect,
            "explanation" to explanation?.take(1200),
            "narrationText" to narrationText?.take(2500),
            "subtitleText" to subtitleText?.take(1200),
            "thinkingTimerSec" to thinkingTimerSec.coerceIn(0L, 15L),
            "durationSec" to durationSec.coerceIn(2L, 180L),
            "validationStatus" to validationStatusEnum.name,
            "validationNote" to validationNote?.take(500),
            "backgroundStyle" to backgroundStyle.take(60).ifBlank { "NAVY_GRID" },
            "graphicTag" to graphicTag?.take(100),
            "imageUri" to imageUri?.take(600),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }

    fun toUpdateMap(): Map<String, Any> {
        val cleanCorrect = if (correctOption in listOf("A", "B", "C", "D")) correctOption else ""
        val raw = mutableMapOf<String, Any?>(
            "orderIndex" to orderIndex.coerceIn(0L, 500L),
            "slideType" to slideTypeEnum.name,
            "questionNumber" to questionNumber.coerceIn(0L, 500L),
            "title" to title.trim().take(1000).ifBlank { "Untitled Slide" },
            "optionA" to optionA?.take(400),
            "optionB" to optionB?.take(400),
            "optionC" to optionC?.take(400),
            "optionD" to optionD?.take(400),
            "correctOption" to cleanCorrect,
            "explanation" to explanation?.take(1200),
            "narrationText" to narrationText?.take(2500),
            "subtitleText" to subtitleText?.take(1200),
            "thinkingTimerSec" to thinkingTimerSec.coerceIn(0L, 15L),
            "durationSec" to durationSec.coerceIn(2L, 180L),
            "validationStatus" to validationStatusEnum.name,
            "validationNote" to validationNote?.take(500),
            "backgroundStyle" to backgroundStyle.take(60).ifBlank { "NAVY_GRID" },
            "graphicTag" to graphicTag?.take(100),
            "imageUri" to imageUri?.take(600),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class AdminConfig(
    @DocumentId val id: String = "global",
    val dailyVideoLimit: Long = 15L,
    val defaultStarterCredits: Long = 50L,
    val costPerMinuteCredits: Long = 2L,
    val costPerAiImageCredits: Long = 3L,
    val imageToVideoEnabled: Boolean = true,
    val textToVideoEnabled: Boolean = true,
    val questionToVideoEnabled: Boolean = true,
    val textToLongVideoEnabled: Boolean = true,
    val aiImageGenEnabled: Boolean = true,
    val activeTextModel: String = "gemini-4-hydrogen",
    val activeImageModel: String = "gemini-nano-banana-2.1",
    val maintenanceMode: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toWriteMap(): Map<String, Any> = mapOf(
        "dailyVideoLimit" to dailyVideoLimit.coerceIn(1L, 500L),
        "defaultStarterCredits" to defaultStarterCredits.coerceIn(0L, 10000L),
        "costPerMinuteCredits" to costPerMinuteCredits.coerceIn(1L, 100L),
        "costPerAiImageCredits" to costPerAiImageCredits.coerceIn(1L, 100L),
        "imageToVideoEnabled" to imageToVideoEnabled,
        "textToVideoEnabled" to textToVideoEnabled,
        "questionToVideoEnabled" to questionToVideoEnabled,
        "textToLongVideoEnabled" to textToLongVideoEnabled,
        "aiImageGenEnabled" to aiImageGenEnabled,
        "activeTextModel" to activeTextModel.take(80).ifBlank { "gemini-4-hydrogen" },
        "activeImageModel" to activeImageModel.take(80).ifBlank { "gemini-nano-banana-2.1" },
        "maintenanceMode" to maintenanceMode,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class UsageLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userEmail: String? = null,
    val projectTitle: String = "",
    val mode: String = VideoMode.QUESTION_TO_VIDEO.name,
    val modelUsed: String = "gemini-4-hydrogen",
    val creditsCharged: Long = 0L,
    val estimatedCostUsd: Double = 0.0,
    val status: String = "COMPLETED",
    val errorMessage: String? = null,
    val durationSec: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toCreateMap(ownerUid: String): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to ownerUid,
            "userEmail" to userEmail?.take(160),
            "projectTitle" to projectTitle.take(120).ifBlank { "Untitled Video" },
            "mode" to VideoMode.fromString(mode).name,
            "modelUsed" to modelUsed.take(80).ifBlank { "gemini-4-hydrogen" },
            "creditsCharged" to creditsCharged.coerceIn(0L, 5000L),
            "estimatedCostUsd" to estimatedCostUsd.coerceIn(0.0, 1000.0),
            "status" to if (status == "FAILED") "FAILED" else "COMPLETED",
            "errorMessage" to errorMessage?.take(1000),
            "durationSec" to durationSec.coerceIn(0L, 3600L),
            "createdAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}
