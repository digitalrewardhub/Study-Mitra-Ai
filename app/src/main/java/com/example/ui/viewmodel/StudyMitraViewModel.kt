package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.GeminiAiRepository
import com.example.data.ai.ParsedValidationSummary
import com.example.data.ai.QuestionParserAndValidator
import com.example.data.model.AdminConfig
import com.example.data.model.AspectRatioOption
import com.example.data.model.BackgroundTheme
import com.example.data.model.ProjectStatus
import com.example.data.model.SlideType
import com.example.data.model.UsageLog
import com.example.data.model.UserProfile
import com.example.data.model.ValidationStatus
import com.example.data.model.VideoLanguage
import com.example.data.model.VideoMode
import com.example.data.model.VideoProject
import com.example.data.model.VideoQuality
import com.example.data.model.VideoSlide
import com.example.data.model.VoiceGender
import com.example.data.repository.FirestoreRepository
import com.example.media.RenderOutput
import com.example.media.VideoRendererEngine
import com.example.media.VoiceStudioManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.ceil

private const val TAG = "StudyMitraVM"

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface ActionState {
    data object Idle : ActionState
    data class Loading(val message: String) : ActionState
    data class Success(val message: String) : ActionState
    data class Error(val message: String) : ActionState
}

sealed interface ThumbnailState {
    data object Idle : ThumbnailState
    data object Loading : ThumbnailState
    data class Success(val bitmap: Bitmap) : ThumbnailState
    data class Error(val message: String) : ThumbnailState
}

sealed interface RenderState {
    data object Idle : RenderState
    data class Rendering(val stage: String, val fraction: Float) : RenderState
    data class Completed(val output: RenderOutput) : RenderState
    data class Error(val message: String) : RenderState
}

data class CreatorDraftState(
    val mode: VideoMode = VideoMode.TEXT_TO_LONG_VIDEO,
    val title: String = "Indian GK & Current Affairs Quiz",
    val sourceText: String = "",
    val selectedImageUris: List<String> = emptyList(),
    val language: VideoLanguage = VideoLanguage.BILINGUAL,
    val aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_16_9,
    val quality: VideoQuality = VideoQuality.Q_720P,
    val supportedQualities: Set<VideoQuality> = setOf(VideoQuality.Q_480P, VideoQuality.Q_720P),
    val targetDurationSec: Int = 300,
    val requestedMcqCount: Int = 10,
    val voiceGender: VoiceGender = VoiceGender.FEMALE,
    val voiceSpeed: Float = 1.0f,
    val pauseBetweenQuestionsSec: Int = 4,
    val thinkingTimerSec: Int = 4,
    val backgroundTheme: BackgroundTheme = BackgroundTheme.NAVY_GRID,
    val musicStyle: String = "AMBIENT_STUDY",
    val thumbnailPrompt: String = "Vibrant educational quiz thumbnail with glowing golden question mark on dark navy background",
    val parsedSummary: ParsedValidationSummary? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class StudyMitraViewModel(
    private val repository: FirestoreRepository,
    private val aiRepository: GeminiAiRepository,
    val voiceStudio: VoiceStudioManager,
    val currentUserId: String
) : ViewModel() {

    private val _creatorDraft = MutableStateFlow(CreatorDraftState())
    val creatorDraft: StateFlow<CreatorDraftState> = _creatorDraft.asStateFlow()

    private val _selectedProjectId = MutableStateFlow<String?>(null)
    val selectedProjectId: StateFlow<String?> = _selectedProjectId.asStateFlow()

    private val _actionState = MutableStateFlow<ActionState>(ActionState.Idle)
    val actionState: StateFlow<ActionState> = _actionState.asStateFlow()

    private val _thumbnailState = MutableStateFlow<ThumbnailState>(ThumbnailState.Idle)
    val thumbnailState: StateFlow<ThumbnailState> = _thumbnailState.asStateFlow()

    private val _renderState = MutableStateFlow<RenderState>(RenderState.Idle)
    val renderState: StateFlow<RenderState> = _renderState.asStateFlow()

    private val _localDarkModeOverride = MutableStateFlow<Boolean?>(null)

    val adminConfig: StateFlow<AdminConfig> = repository.observeAdminConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AdminConfig())

    val userProfileState: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing profile", root)
            emit(UiState.Error(root.message ?: "Failed to load user profile"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val darkThemeEnabled: StateFlow<Boolean> = combine(userProfileState, _localDarkModeOverride) { state, local ->
        local ?: (state as? UiState.Success)?.data?.darkMode ?: true
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val projectsState: StateFlow<UiState<List<VideoProject>>> = repository.observeProjects(currentUserId)
        .map<List<VideoProject>, UiState<List<VideoProject>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing projects", root)
            emit(UiState.Error(root.message ?: "Failed to load projects"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val selectedProject: StateFlow<VideoProject?> = combine(projectsState, _selectedProjectId) { state, id ->
        if (id == null) null else (state as? UiState.Success)?.data?.firstOrNull { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val selectedSlidesState: StateFlow<UiState<List<VideoSlide>>> = _selectedProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeSlides(currentUserId, pid)
                    .map<List<VideoSlide>, UiState<List<VideoSlide>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                        val root = fsErr ?: error
                        emit(UiState.Error(root.message ?: "Failed to observe slides"))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val userUsageLogs: StateFlow<List<UsageLog>> = repository.observeUserUsageLogs(currentUserId)
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Usage logs error", error)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val adminUsers: StateFlow<List<UserProfile>> = userProfileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile?.isAdminRole == true) {
                repository.observeAllUsersAdmin().catch { e ->
                    if (e is CancellationException) throw e
                    emit(emptyList())
                }
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val adminUsageLogs: StateFlow<List<UsageLog>> = userProfileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile?.isAdminRole == true) {
                repository.observeAllUsageLogsAdmin().catch { e ->
                    if (e is CancellationException) throw e
                    emit(emptyList())
                }
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    init {
        viewModelScope.launch {
            val user = Firebase.auth.currentUser
            if (user != null && user.uid == currentUserId) {
                repository.ensureUserProfile(user, adminConfig.value.defaultStarterCredits)
            }
            refreshSupportedQualities(AspectRatioOption.RATIO_16_9)
        }
    }

    fun clearActionState() {
        _actionState.value = ActionState.Idle
    }

    fun clearRenderState() {
        _renderState.value = RenderState.Idle
    }

    fun toggleDarkMode() {
        val next = !darkThemeEnabled.value
        _localDarkModeOverride.value = next
        val lang = (userProfileState.value as? UiState.Success)?.data?.preferredLanguage ?: "bilingual"
        viewModelScope.launch {
            repository.updateUserPreferences(currentUserId, next, lang)
        }
    }

    fun updateDraft(transform: (CreatorDraftState) -> CreatorDraftState) {
        _creatorDraft.update(transform)
    }

    fun refreshSupportedQualities(aspectRatio: AspectRatioOption) {
        val supported = VideoRendererEngine.getSupportedQualities(aspectRatio)
        _creatorDraft.update { draft ->
            val nextQuality = if (draft.quality in supported) draft.quality else supported.first()
            draft.copy(aspectRatio = aspectRatio, supportedQualities = supported, quality = nextQuality)
        }
    }

    fun loadSample25Mcqs() {
        _creatorDraft.update {
            it.copy(
                mode = VideoMode.TEXT_TO_LONG_VIDEO,
                title = "25 Essential GK & Science MCQs (Bilingual)",
                sourceText = QuestionParserAndValidator.SAMPLE_25_GK_MCQS,
                targetDurationSec = 300
            )
        }
        parseBulkMcqsNow()
    }

    fun parseBulkMcqsNow() {
        val draft = _creatorDraft.value
        if (draft.sourceText.isBlank()) {
            _actionState.value = ActionState.Error("Paste MCQ questions or a topic first.")
            return
        }
        val summary = QuestionParserAndValidator.parseAndValidateBulkMcqs(
            rawText = draft.sourceText,
            thinkingTimerSec = draft.thinkingTimerSec,
            pauseBetweenQuestionsSec = draft.pauseBetweenQuestionsSec,
            backgroundTheme = draft.backgroundTheme,
            language = draft.language
        )
        _creatorDraft.update { it.copy(parsedSummary = summary) }
        _actionState.value = ActionState.Success(
            "Parsed ${summary.totalQuestions} slides (1 question/slide): ${summary.validCount} valid, ${summary.needsReviewCount} flagged."
        )
    }

    fun validateDraftQuestionsWithAi() {
        val currentSummary = _creatorDraft.value.parsedSummary
        if (currentSummary == null || currentSummary.slides.isEmpty()) {
            parseBulkMcqsNow()
        }
        val summary = _creatorDraft.value.parsedSummary ?: return
        if (summary.slides.isEmpty()) return

        viewModelScope.launch {
            _actionState.value = ActionState.Loading("Validating ${summary.totalQuestions} questions with Gemini AI...")
            val result = aiRepository.validateQuestionsWithAi(summary.slides, _creatorDraft.value.language)
            result.onSuccess { validatedSlides ->
                val rechecked = QuestionParserAndValidator.revalidateExistingSlides(validatedSlides)
                _creatorDraft.update { it.copy(parsedSummary = rechecked) }
                _actionState.value = ActionState.Success(
                    "AI Validation complete: ${rechecked.validCount} verified, ${rechecked.needsReviewCount} flagged for review."
                )
            }.onFailure { err ->
                _actionState.value = ActionState.Error(err.localizedMessage ?: "AI validation failed.")
            }
        }
    }

    fun updateParsedSlideAt(index: Int, updated: VideoSlide) {
        val current = _creatorDraft.value.parsedSummary ?: return
        if (index !in current.slides.indices) return
        val mutable = current.slides.toMutableList()
        mutable[index] = updated
        val rechecked = QuestionParserAndValidator.revalidateExistingSlides(mutable)
        _creatorDraft.update { it.copy(parsedSummary = rechecked) }
    }

    fun removeParsedSlideAt(index: Int) {
        val current = _creatorDraft.value.parsedSummary ?: return
        if (index !in current.slides.indices) return
        val mutable = current.slides.toMutableList().apply { removeAt(index) }
        val rechecked = QuestionParserAndValidator.revalidateExistingSlides(mutable)
        _creatorDraft.update { it.copy(parsedSummary = rechecked) }
    }

    fun estimatedCreditsForDraft(): Long {
        val draft = _creatorDraft.value
        val cfg = adminConfig.value
        val minutes = ceil(draft.targetDurationSec / 60.0).toLong().coerceAtLeast(1L)
        return (minutes * cfg.costPerMinuteCredits).coerceAtLeast(1L)
    }

    fun estimatedDurationDisplaySec(): Int {
        val draft = _creatorDraft.value
        val summary = draft.parsedSummary
        return when {
            summary != null && summary.slides.isNotEmpty() -> summary.slides.sumOf { it.durationSec.toInt() }
            draft.mode == VideoMode.IMAGE_TO_VIDEO && draft.selectedImageUris.isNotEmpty() ->
                draft.selectedImageUris.size * 6
            else -> draft.targetDurationSec
        }
    }

    fun createProjectAndGenerate(onCreatedOpenEditor: (String) -> Unit) {
        val draft = _creatorDraft.value
        val cfg = adminConfig.value
        val profile = (userProfileState.value as? UiState.Success)?.data

        if (cfg.maintenanceMode && profile?.isAdminRole != true) {
            _actionState.value = ActionState.Error("Platform is temporarily in maintenance mode.")
            return
        }
        if (profile?.banned == true) {
            _actionState.value = ActionState.Error("Your account has been suspended by an administrator.")
            return
        }
        val modeEnabled = when (draft.mode) {
            VideoMode.IMAGE_TO_VIDEO -> cfg.imageToVideoEnabled
            VideoMode.TEXT_TO_VIDEO -> cfg.textToVideoEnabled
            VideoMode.QUESTION_TO_VIDEO -> cfg.questionToVideoEnabled
            VideoMode.TEXT_TO_LONG_VIDEO -> cfg.textToLongVideoEnabled
        }
        if (!modeEnabled) {
            _actionState.value = ActionState.Error("${draft.mode.displayName} is currently disabled by Admin.")
            return
        }

        val today = repository.todayDateString()
        val dailyCount = if (profile?.lastUsageDate == today) profile.dailyVideosGenerated else 0L
        if (dailyCount >= cfg.dailyVideoLimit && profile?.isAdminRole != true) {
            _actionState.value = ActionState.Error("Daily generation limit (${cfg.dailyVideoLimit}) reached.")
            return
        }

        val estCredits = estimatedCreditsForDraft()
        if ((profile?.credits ?: 0L) < estCredits && profile?.isAdminRole != true) {
            _actionState.value = ActionState.Error("Insufficient credits ($estCredits required).")
            return
        }

        viewModelScope.launch {
            try {
                when (draft.mode) {
                    VideoMode.IMAGE_TO_VIDEO -> {
                        if (draft.selectedImageUris.isEmpty()) {
                            _actionState.value = ActionState.Error("Select at least 1 image using the Photo Picker.")
                            return@launch
                        }
                        _actionState.value = ActionState.Loading("Creating animated Image-to-Video scenes...")
                        val slides = draft.selectedImageUris.mapIndexed { idx, uri ->
                            VideoSlide(
                                orderIndex = idx.toLong(),
                                slideType = SlideType.SCENE.name,
                                questionNumber = 0L,
                                title = if (idx == 0) draft.title else "${draft.title} • Scene ${idx + 1}",
                                narrationText = draft.sourceText.ifBlank { "Scene ${idx + 1} of ${draft.title}" },
                                subtitleText = draft.sourceText.take(120).ifBlank { draft.title },
                                durationSec = (draft.targetDurationSec / draft.selectedImageUris.size).coerceIn(4, 30).toLong(),
                                validationStatus = ValidationStatus.VALID.name,
                                backgroundStyle = BackgroundTheme.CUSTOM_IMAGE.name,
                                imageUri = uri
                            )
                        }
                        saveNewProject(draft, draft.title, slides, estCredits, onCreatedOpenEditor)
                    }

                    VideoMode.QUESTION_TO_VIDEO, VideoMode.TEXT_TO_LONG_VIDEO -> {
                        val existingParsed = draft.parsedSummary?.slides.orEmpty()
                        if (existingParsed.isNotEmpty()) {
                            val intro = VideoSlide(
                                orderIndex = 0L,
                                slideType = SlideType.INTRO.name,
                                title = draft.title,
                                narrationText = "Welcome to StudyMitra AI. Let's begin ${draft.title}.",
                                subtitleText = draft.title,
                                durationSec = 5L,
                                validationStatus = ValidationStatus.VALID.name,
                                backgroundStyle = draft.backgroundTheme.name
                            )
                            val outro = VideoSlide(
                                orderIndex = (existingParsed.size + 1).toLong(),
                                slideType = SlideType.OUTRO.name,
                                title = "Thanks for watching! Subscribe & Keep Learning",
                                narrationText = "Great job completing all ${existingParsed.size} questions!",
                                subtitleText = "StudyMitra AI • Keep Practicing",
                                durationSec = 5L,
                                validationStatus = ValidationStatus.VALID.name,
                                backgroundStyle = draft.backgroundTheme.name
                            )
                            val fullSlides = listOf(intro) + existingParsed + listOf(outro)
                            saveNewProject(draft, draft.title, fullSlides, estCredits, onCreatedOpenEditor)
                        } else {
                            if (draft.sourceText.isBlank()) {
                                _actionState.value = ActionState.Error("Enter a topic/chapter or paste MCQ questions first.")
                                return@launch
                            }
                            _actionState.value = ActionState.Loading("Generating structured 1-question-per-slide script with Gemini...")
                            val aiRes = aiRepository.generateScriptAndSlides(
                                topicOrChapter = draft.sourceText,
                                language = draft.language,
                                targetDurationSec = draft.targetDurationSec,
                                includeMcqs = true,
                                requestedQuestionCount = draft.requestedMcqCount,
                                thinkingTimerSec = draft.thinkingTimerSec,
                                backgroundTheme = draft.backgroundTheme
                            )
                            aiRes.onSuccess { (genTitle, slides) ->
                                saveNewProject(
                                    draft,
                                    draft.title.ifBlank { genTitle },
                                    slides,
                                    estCredits,
                                    onCreatedOpenEditor
                                )
                            }.onFailure { err ->
                                logFailedGeneration(draft, err.localizedMessage ?: "AI generation failed")
                                _actionState.value = ActionState.Error(err.localizedMessage ?: "AI generation failed.")
                            }
                        }
                    }

                    VideoMode.TEXT_TO_VIDEO -> {
                        if (draft.sourceText.isBlank()) {
                            _actionState.value = ActionState.Error("Enter a topic or script first.")
                            return@launch
                        }
                        _actionState.value = ActionState.Loading("Generating scene-by-scene script with Gemini...")
                        val aiRes = aiRepository.generateScriptAndSlides(
                            topicOrChapter = draft.sourceText,
                            language = draft.language,
                            targetDurationSec = draft.targetDurationSec,
                            includeMcqs = false,
                            requestedQuestionCount = 0,
                            thinkingTimerSec = 0,
                            backgroundTheme = draft.backgroundTheme
                        )
                        aiRes.onSuccess { (genTitle, slides) ->
                            saveNewProject(
                                draft,
                                draft.title.ifBlank { genTitle },
                                slides,
                                estCredits,
                                onCreatedOpenEditor
                            )
                        }.onFailure { err ->
                            logFailedGeneration(draft, err.localizedMessage ?: "AI generation failed")
                            _actionState.value = ActionState.Error(err.localizedMessage ?: "AI script generation failed.")
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actionState.value = ActionState.Error(e.localizedMessage ?: "Project creation failed.")
            }
        }
    }

    private suspend fun saveNewProject(
        draft: CreatorDraftState,
        finalTitle: String,
        slides: List<VideoSlide>,
        estCredits: Long,
        onCreatedOpenEditor: (String) -> Unit
    ) {
        val project = VideoProject(
            userId = currentUserId,
            title = finalTitle.take(120),
            mode = draft.mode.name,
            status = ProjectStatus.DRAFT.name,
            language = draft.language.code,
            aspectRatio = draft.aspectRatio.name,
            quality = draft.quality.name,
            targetDurationSec = draft.targetDurationSec.toLong(),
            estimatedDurationSec = slides.sumOf { it.durationSec },
            estimatedCredits = estCredits,
            voiceGender = draft.voiceGender.name,
            voiceSpeed = draft.voiceSpeed.toDouble(),
            pauseBetweenQuestionsSec = draft.pauseBetweenQuestionsSec.toLong(),
            backgroundTheme = draft.backgroundTheme.name,
            musicStyle = draft.musicStyle,
            slideCount = slides.size.toLong(),
            sourcePrompt = draft.sourceText.take(20000),
            thumbnailPrompt = draft.thumbnailPrompt.take(1000)
        )
        val createRes = repository.createProjectWithSlides(project, slides)
        createRes.onSuccess { newId ->
            _selectedProjectId.value = newId
            _actionState.value = ActionState.Success("Project ready in Editor (${slides.size} slides).")
            onCreatedOpenEditor(newId)
        }.onFailure { err ->
            _actionState.value = ActionState.Error(err.localizedMessage ?: "Failed to save project.")
        }
    }

    fun generateAiThumbnail(prompt: String, aspectRatio: AspectRatioOption) {
        if (!adminConfig.value.aiImageGenEnabled) {
            _thumbnailState.value = ThumbnailState.Error("AI Image Generation is disabled by Admin.")
            return
        }
        viewModelScope.launch {
            _thumbnailState.value = ThumbnailState.Loading
            val res = aiRepository.generateThumbnailOrSceneImage(prompt, aspectRatio)
            res.onSuccess { bmp ->
                _thumbnailState.value = ThumbnailState.Success(bmp)
            }.onFailure { err ->
                _thumbnailState.value = ThumbnailState.Error(err.localizedMessage ?: "Thumbnail generation failed.")
            }
        }
    }

    fun previewVoiceSample() {
        val draft = _creatorDraft.value
        val sample = when (draft.language) {
            VideoLanguage.HI -> "नमस्ते! स्टडीमित्र एआई में आपका स्वागत है। प्रश्न 1: भारत की राजधानी क्या है? सही उत्तर है नई दिल्ली।"
            VideoLanguage.BILINGUAL -> "Welcome to StudyMitra AI! प्रश्न 1: What is the capital of India? Correct answer is B, New Delhi."
            VideoLanguage.EN -> "Welcome to StudyMitra AI! Question 1: What is the capital of India? After the timer, the correct answer is New Delhi."
        }
        voiceStudio.speakPreview(sample, draft.language, draft.voiceGender, draft.voiceSpeed)
    }

    fun openProject(projectId: String) {
        _selectedProjectId.value = projectId
        _renderState.value = RenderState.Idle
    }

    fun saveSlideEdit(slide: VideoSlide) {
        val pid = _selectedProjectId.value ?: return
        viewModelScope.launch {
            val res = repository.saveSlide(currentUserId, pid, slide)
            res.onFailure { e ->
                _actionState.value = ActionState.Error(e.localizedMessage ?: "Failed to save slide.")
            }
        }
    }

    fun moveSlide(fromIndex: Int, toIndex: Int) {
        val pid = _selectedProjectId.value ?: return
        val currentSlides = (selectedSlidesState.value as? UiState.Success)?.data ?: return
        if (fromIndex !in currentSlides.indices || toIndex !in currentSlides.indices) return
        val reordered = currentSlides.toMutableList().apply {
            val item = removeAt(fromIndex)
            add(toIndex, item)
        }
        viewModelScope.launch {
            repository.reorderSlides(currentUserId, pid, reordered)
        }
    }

    fun deleteSlide(slide: VideoSlide) {
        val pid = _selectedProjectId.value ?: return
        if (slide.id.isBlank()) return
        viewModelScope.launch {
            repository.deleteSlide(currentUserId, pid, slide.id)
        }
    }

    fun addNewQuestionSlide() {
        val pid = _selectedProjectId.value ?: return
        val currentSlides = (selectedSlidesState.value as? UiState.Success)?.data.orEmpty()
        val nextQNum = currentSlides.count { it.slideTypeEnum == SlideType.QUESTION } + 1
        val slide = VideoSlide(
            userId = currentUserId,
            orderIndex = currentSlides.size.toLong(),
            slideType = SlideType.QUESTION.name,
            questionNumber = nextQNum.toLong(),
            title = "New Question $nextQNum",
            optionA = "Option A",
            optionB = "Option B",
            optionC = "Option C",
            optionD = "Option D",
            correctOption = "A",
            explanation = "",
            narrationText = "Question $nextQNum",
            subtitleText = "Question $nextQNum",
            thinkingTimerSec = 4L,
            durationSec = 12L,
            validationStatus = ValidationStatus.VALID.name,
            backgroundStyle = BackgroundTheme.NAVY_GRID.name
        )
        viewModelScope.launch {
            repository.saveSlide(currentUserId, pid, slide)
        }
    }

    fun regenerateSlideWithAi(slide: VideoSlide) {
        val project = selectedProject.value ?: return
        viewModelScope.launch {
            _actionState.value = ActionState.Loading("Regenerating slide with Gemini...")
            val res = aiRepository.regenerateSingleSlide(project.title, slide, project.languageEnum)
            res.onSuccess { updated ->
                repository.saveSlide(currentUserId, project.id, updated)
                _actionState.value = ActionState.Success("Slide updated with AI.")
            }.onFailure { err ->
                _actionState.value = ActionState.Error(err.localizedMessage ?: "Failed to regenerate slide.")
            }
        }
    }

    fun exportCurrentProjectMp4(context: Context) {
        val project = selectedProject.value ?: return
        val slides = (selectedSlidesState.value as? UiState.Success)?.data.orEmpty()
        if (slides.isEmpty()) {
            _renderState.value = RenderState.Error("Add at least one slide before exporting.")
            return
        }
        val profile = (userProfileState.value as? UiState.Success)?.data
        val cfg = adminConfig.value
        val estCredits = project.estimatedCredits.coerceAtLeast(1L)
        if ((profile?.credits ?: 0L) < estCredits && profile?.isAdminRole != true) {
            _renderState.value = RenderState.Error("Insufficient credits ($estCredits required).")
            return
        }

        viewModelScope.launch {
            repository.updateProject(currentUserId, project.id, mapOf("status" to ProjectStatus.RENDERING.name))
            _renderState.value = RenderState.Rendering("Initializing MediaCodec encoder...", 0.02f)

            val renderRes = VideoRendererEngine.renderProjectToMp4(
                context = context,
                project = project,
                slides = slides,
                voiceStudio = voiceStudio,
                onProgress = { p ->
                    _renderState.value = RenderState.Rendering(p.stage, p.fraction)
                }
            )

            renderRes.onSuccess { output ->
                repository.updateProject(
                    currentUserId,
                    project.id,
                    mapOf(
                        "status" to ProjectStatus.COMPLETED.name,
                        "localVideoPath" to output.mp4File.absolutePath,
                        "localSubtitlePath" to output.srtFile.absolutePath,
                        "estimatedDurationSec" to output.durationSec.toLong(),
                        "slideCount" to slides.size.toLong()
                    )
                )
                if (profile != null) {
                    repository.deductCreditsAndTrackDailyUsage(
                        userId = currentUserId,
                        creditsToSpend = if (profile.isAdminRole) 0L else estCredits,
                        currentCredits = profile.credits,
                        currentDailyCount = profile.dailyVideosGenerated,
                        lastUsageDate = profile.lastUsageDate
                    )
                }
                repository.logUsage(
                    UsageLog(
                        userId = currentUserId,
                        userEmail = profile?.email,
                        projectTitle = project.title,
                        mode = project.mode,
                        modelUsed = cfg.activeTextModel,
                        creditsCharged = estCredits,
                        estimatedCostUsd = estCredits * 0.005,
                        status = "COMPLETED",
                        durationSec = output.durationSec.toLong()
                    )
                )
                _renderState.value = RenderState.Completed(output)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "MP4 export failed"
                repository.updateProject(
                    currentUserId,
                    project.id,
                    mapOf(
                        "status" to ProjectStatus.FAILED.name,
                        "errorMessage" to msg.take(1000)
                    )
                )
                repository.logUsage(
                    UsageLog(
                        userId = currentUserId,
                        userEmail = profile?.email,
                        projectTitle = project.title,
                        mode = project.mode,
                        modelUsed = cfg.activeTextModel,
                        creditsCharged = 0L,
                        estimatedCostUsd = 0.0,
                        status = "FAILED",
                        errorMessage = msg.take(1000),
                        durationSec = 0L
                    )
                )
                _renderState.value = RenderState.Error(msg)
            }
        }
    }

    private suspend fun logFailedGeneration(draft: CreatorDraftState, errorMessage: String) {
        val profile = (userProfileState.value as? UiState.Success)?.data
        repository.logUsage(
            UsageLog(
                userId = currentUserId,
                userEmail = profile?.email,
                projectTitle = draft.title.ifBlank { "Untitled Video" },
                mode = draft.mode.name,
                modelUsed = adminConfig.value.activeTextModel,
                creditsCharged = 0L,
                estimatedCostUsd = 0.0,
                status = "FAILED",
                errorMessage = errorMessage.take(1000),
                durationSec = 0L
            )
        )
    }

    fun renameProject(projectId: String, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch {
            repository.updateProject(currentUserId, projectId, mapOf("title" to newTitle.trim().take(120)))
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(currentUserId, projectId)
            if (_selectedProjectId.value == projectId) {
                _selectedProjectId.value = null
            }
        }
    }

    fun saveAdminConfig(config: AdminConfig) {
        viewModelScope.launch {
            val res = repository.updateAdminConfig(config)
            res.onSuccess {
                _actionState.value = ActionState.Success("Admin configuration saved.")
            }.onFailure { err ->
                _actionState.value = ActionState.Error(err.localizedMessage ?: "Failed to save admin config.")
            }
        }
    }

    fun updateUserByAdmin(targetUserId: String, credits: Long, role: String, banned: Boolean) {
        viewModelScope.launch {
            val res = repository.updateUserByAdmin(targetUserId, credits, role, banned)
            res.onSuccess {
                _actionState.value = ActionState.Success("Updated user account.")
            }.onFailure { err ->
                _actionState.value = ActionState.Error(err.localizedMessage ?: "Failed to update user.")
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceStudio.shutdown()
    }
}
