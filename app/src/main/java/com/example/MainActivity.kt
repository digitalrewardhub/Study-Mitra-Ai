package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.configureAppCheck
import com.example.data.ai.GeminiAiRepository
import com.example.data.repository.FirestoreRepository
import com.example.media.VoiceStudioManager
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.screens.AdminAndSettingsScreen
import com.example.ui.screens.CreateStudioScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.Mp4VideoPlayerDialog
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.VideoEditorScreen
import com.example.ui.theme.StudyMitraTheme
import com.example.ui.viewmodel.StudyMitraViewModel
import com.example.ui.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

enum class AppTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    STUDIO("Create", Icons.Filled.AddCircle, Icons.Outlined.AddCircleOutline),
    EDITOR("Editor", Icons.Filled.Edit, Icons.Outlined.Edit),
    PROJECTS("Projects", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary),
    ADMIN("Settings", Icons.Filled.AdminPanelSettings, Icons.Outlined.AdminPanelSettings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before UI or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            AppRootNavigation()
        }
    }
}

@Composable
private fun AppRootNavigation() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        StudyMitraTheme(darkTheme = true) {
            AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
        }
    } else {
        key(user.uid) {
            AuthenticatedStudyMitraShell(currentUserId = user.uid)
        }
    }
}

@Composable
private fun AuthenticatedStudyMitraShell(currentUserId: String) {
    val viewModel: StudyMitraViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                StudyMitraViewModel(
                    repository = FirestoreRepository(app),
                    aiRepository = GeminiAiRepository(),
                    voiceStudio = VoiceStudioManager(app),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val darkTheme by viewModel.darkThemeEnabled.collectAsStateWithLifecycle()
    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val userProfile = (profileState as? UiState.Success)?.data
    val adminConfig by viewModel.adminConfig.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val projects = (projectsState as? UiState.Success)?.data.orEmpty()
    val selectedProject by viewModel.selectedProject.collectAsStateWithLifecycle()
    val selectedSlidesState by viewModel.selectedSlidesState.collectAsStateWithLifecycle()
    val draft by viewModel.creatorDraft.collectAsStateWithLifecycle()
    val actionState by viewModel.actionState.collectAsStateWithLifecycle()
    val thumbnailState by viewModel.thumbnailState.collectAsStateWithLifecycle()
    val renderState by viewModel.renderState.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.voiceStudio.isSpeaking.collectAsStateWithLifecycle()
    val userUsageLogs by viewModel.userUsageLogs.collectAsStateWithLifecycle()
    val adminUsers by viewModel.adminUsers.collectAsStateWithLifecycle()
    val adminUsageLogs by viewModel.adminUsageLogs.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AppTab.HOME) }
    var playingVideo by remember { mutableStateOf<Pair<String, String>?>(null) }

    if (currentTab != AppTab.HOME) {
        BackHandler { currentTab = AppTab.HOME }
    }

    val todayDate = remember {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    }

    StudyMitraTheme(darkTheme = darkTheme) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!useRail) {
                        NavigationBar {
                            AppTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail {
                            AppTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        when (currentTab) {
                            AppTab.HOME -> DashboardScreen(
                                userProfile = userProfile,
                                adminConfig = adminConfig,
                                projects = projects,
                                darkMode = darkTheme,
                                todayDate = todayDate,
                                onToggleTheme = { viewModel.toggleDarkMode() },
                                onSelectMode = { mode ->
                                    viewModel.updateDraft { it.copy(mode = mode) }
                                    currentTab = AppTab.STUDIO
                                },
                                onLoadSampleMcqs = {
                                    viewModel.loadSample25Mcqs()
                                    currentTab = AppTab.STUDIO
                                },
                                onOpenProject = { id ->
                                    viewModel.openProject(id)
                                    currentTab = AppTab.EDITOR
                                },
                                onNavigateToProjects = { currentTab = AppTab.PROJECTS }
                            )

                            AppTab.STUDIO -> CreateStudioScreen(
                                draft = draft,
                                adminConfig = adminConfig,
                                userProfile = userProfile,
                                actionState = actionState,
                                thumbnailState = thumbnailState,
                                isSpeakingPreview = isSpeaking,
                                estimatedCredits = viewModel.estimatedCreditsForDraft(),
                                estimatedDurationSec = viewModel.estimatedDurationDisplaySec(),
                                onUpdateDraft = { viewModel.updateDraft(it) },
                                onSelectAspectRatio = { viewModel.refreshSupportedQualities(it) },
                                onLoadSample25 = { viewModel.loadSample25Mcqs() },
                                onParseMcqs = { viewModel.parseBulkMcqsNow() },
                                onAiValidateMcqs = { viewModel.validateDraftQuestionsWithAi() },
                                onUpdateParsedSlide = { idx, slide -> viewModel.updateParsedSlideAt(idx, slide) },
                                onPreviewVoice = { viewModel.previewVoiceSample() },
                                onStopVoice = { viewModel.voiceStudio.stopSpeaking() },
                                onGenerateThumbnail = { prompt, ratio -> viewModel.generateAiThumbnail(prompt, ratio) },
                                onCreateProject = {
                                    viewModel.createProjectAndGenerate {
                                        currentTab = AppTab.EDITOR
                                    }
                                },
                                onDismissAction = { viewModel.clearActionState() }
                            )

                            AppTab.EDITOR -> VideoEditorScreen(
                                project = selectedProject,
                                slidesState = selectedSlidesState,
                                renderState = renderState,
                                voiceStudio = viewModel.voiceStudio,
                                onSaveSlide = { viewModel.saveSlideEdit(it) },
                                onMoveSlide = { from, to -> viewModel.moveSlide(from, to) },
                                onDeleteSlide = { viewModel.deleteSlide(it) },
                                onAddSlide = { viewModel.addNewQuestionSlide() },
                                onRegenerateSlide = { viewModel.regenerateSlideWithAi(it) },
                                onExportMp4 = { viewModel.exportCurrentProjectMp4(context) },
                                onPlayExportedVideo = { path, title -> playingVideo = path to title }
                            )

                            AppTab.PROJECTS -> ProjectsScreen(
                                projects = projects,
                                onOpenInEditor = { id ->
                                    viewModel.openProject(id)
                                    currentTab = AppTab.EDITOR
                                },
                                onRenameProject = { id, newTitle -> viewModel.renameProject(id, newTitle) },
                                onDeleteProject = { id -> viewModel.deleteProject(id) },
                                onPlayVideo = { path, title -> playingVideo = path to title }
                            )

                            AppTab.ADMIN -> AdminAndSettingsScreen(
                                userProfile = userProfile,
                                adminConfig = adminConfig,
                                darkMode = darkTheme,
                                userUsageLogs = userUsageLogs,
                                adminUsers = adminUsers,
                                adminUsageLogs = adminUsageLogs,
                                onToggleTheme = { viewModel.toggleDarkMode() },
                                onSaveAdminConfig = { viewModel.saveAdminConfig(it) },
                                onUpdateUserByAdmin = { uid, cr, role, banned ->
                                    viewModel.updateUserByAdmin(uid, cr, role, banned)
                                },
                                onSignOut = {
                                    signOutUser(credentialManager, scope)
                                }
                            )
                        }
                    }
                }
            }
        }

        playingVideo?.let { (path, title) ->
            Mp4VideoPlayerDialog(
                videoPath = path,
                title = title,
                onDismiss = { playingVideo = null }
            )
        }
    }
}
