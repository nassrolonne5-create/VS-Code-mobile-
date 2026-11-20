package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GroupWork
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.model.CodeFile
import com.example.data.model.CodeSnippet
import com.example.data.model.CollabEvent
import com.example.data.model.CommitRecord
import com.example.data.model.IdeThemePalette
import com.example.data.model.IdeThemes
import com.example.data.model.Project
import com.example.data.model.VsCodeExtension
import com.example.data.remote.AiProviderModel
import com.example.data.remote.AiVendorGroup
import com.example.data.remote.MultiModelAiClient
import com.example.data.remote.ProviderAuthStatus
import com.example.data.repository.WorkspaceRepository
import com.example.ui.auth.GoogleSignInButton
import com.example.ui.auth.attemptAutoSignIn
import com.example.ui.auth.signOut
import com.example.ui.components.CodeEditorPane
import com.example.ui.components.CollaborationPanel
import com.example.ui.components.CommandPaletteModal
import com.example.ui.components.ExplorerPanel
import com.example.ui.components.ExtensionsMarketplacePanel
import com.example.ui.components.GeminiCopilotPanel
import com.example.ui.components.GlobalSearchAndReplacePanel
import com.example.ui.components.IdeStatusBar
import com.example.ui.components.NewFileDialog
import com.example.ui.components.NewProjectDialog
import com.example.ui.components.QuickSnippetPickerDialog
import com.example.ui.components.RunAndDebugPanel
import com.example.ui.components.SnippetsRepositoryPanel
import com.example.ui.components.SourceControlPanel
import com.example.ui.components.ThemesAndSettingsPanel
import com.example.ui.components.VsCodeBottomPanel
import com.example.ui.theme.CodePulseTheme
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.DataUiState
import com.example.ui.viewmodel.IdeActivityTab
import com.example.ui.viewmodel.IdeViewModel
import com.example.util.configureAppCheck
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Mandatory App Check configuration with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            CodePulseTheme {
                AppNavigation()
            }
        }
    }
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    // Attempt silent Google Sign-In for returning authorized users on startup
    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    // Launch directly into the full VS Code Workbench!
    // Keyed by UID (or "" when unauthenticated so the Welcome tab inside VS Code handles Google SSO).
    val uid = currentUser?.uid.orEmpty()
    val viewModelKey = if (uid.isEmpty()) "vscode_guest_preview" else uid

    key(viewModelKey) {
        val ideViewModel: IdeViewModel = viewModel(
            key = viewModelKey,
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY]) {
                        "APPLICATION_KEY missing from CreationExtras"
                    }
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    IdeViewModel(
                        appContext = app.applicationContext,
                        repository = WorkspaceRepository(db),
                        firestore = db,
                        currentUserId = uid
                    )
                }
            }
        )
        IdeWorkspaceScreen(viewModel = ideViewModel)
    }
}

@Composable
fun IdeWorkspaceScreen(viewModel: IdeViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    // Flush workspace projects, open files, editor edits, and AI chat history whenever app goes to background or closes
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.persistAllStateImmediately()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.persistAllStateImmediately()
        }
    }

    val settings by viewModel.userSettingsState.collectAsStateWithLifecycle()
    val palette = remember(settings.themeId) { IdeThemes.fromId(settings.themeId) }

    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val isSidebarVisible by viewModel.isSidebarVisible.collectAsStateWithLifecycle()
    val isBottomPanelVisible by viewModel.isBottomPanelVisible.collectAsStateWithLifecycle()
    val isBottomPanelMaximized by viewModel.isBottomPanelMaximized.collectAsStateWithLifecycle()
    val activeBottomTab by viewModel.activeBottomTab.collectAsStateWithLifecycle()
    val isWelcomeTabOpen by viewModel.isWelcomeTabOpen.collectAsStateWithLifecycle()
    val isWelcomeTabActive by viewModel.isWelcomeTabActive.collectAsStateWithLifecycle()
    val isSplitEditorActive by viewModel.isSplitEditorActive.collectAsStateWithLifecycle()
    val isDiffModeActive by viewModel.isDiffModeActive.collectAsStateWithLifecycle()
    val isZenModeActive by viewModel.isZenModeActive.collectAsStateWithLifecycle()
    val isLivePreviewActive by viewModel.isLivePreviewActive.collectAsStateWithLifecycle()
    val isCommandPaletteOpen by viewModel.isCommandPaletteOpen.collectAsStateWithLifecycle()
    val commandPaletteInitialQuery by viewModel.commandPaletteInitialQuery.collectAsStateWithLifecycle()

    val projectsUiState by viewModel.projectsState.collectAsStateWithLifecycle()
    val selectedProjectId by viewModel.selectedProjectId.collectAsStateWithLifecycle()
    val filesUiState by viewModel.filesState.collectAsStateWithLifecycle()
    val commitsUiState by viewModel.commitsState.collectAsStateWithLifecycle()
    val collabUiState by viewModel.collabEventsState.collectAsStateWithLifecycle()
    val userSnippetsUiState by viewModel.userSnippetsState.collectAsStateWithLifecycle()

    val openFileIds by viewModel.openFileIds.collectAsStateWithLifecycle()
    val activeFileId by viewModel.activeFileId.collectAsStateWithLifecycle()
    val editorBuffer by viewModel.editorBuffer.collectAsStateWithLifecycle()
    val cursorLine by viewModel.cursorLine.collectAsStateWithLifecycle()
    val cursorColumn by viewModel.cursorColumn.collectAsStateWithLifecycle()
    val isDirtyBuffer by viewModel.isDirtyBuffer.collectAsStateWithLifecycle()
    val isOfflineMode by viewModel.isOfflineMode.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBannerMessage.collectAsStateWithLifecycle()
    val inlineSuggestion by viewModel.inlineSuggestion.collectAsStateWithLifecycle()
    val isAutoDetecting by viewModel.isAutoDetecting.collectAsStateWithLifecycle()
    val aiUiState by viewModel.aiUiState.collectAsStateWithLifecycle()
    val availableAiModels by viewModel.availableAiModels.collectAsStateWithLifecycle()
    val selectedAiProvider by viewModel.selectedAiProvider.collectAsStateWithLifecycle()
    val selectedThinkingLevel by viewModel.selectedThinkingLevel.collectAsStateWithLifecycle()
    val isAiKeysDialogOpen by viewModel.isAiKeysDialogOpen.collectAsStateWithLifecycle()
    val isVerifyingKeys by viewModel.isVerifyingKeys.collectAsStateWithLifecycle()
    val keyVerificationErrors by viewModel.keyVerificationErrors.collectAsStateWithLifecycle()
    val providerAuthStatuses by viewModel.providerAuthStatuses.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val isInlineAiCoderOpen by viewModel.isInlineAiCoderOpen.collectAsStateWithLifecycle()
    val isDirectCodingInEditor by viewModel.isDirectCodingInEditor.collectAsStateWithLifecycle()
    val aiThinkingTrace by viewModel.aiThinkingTrace.collectAsStateWithLifecycle()
    val aiActionStatus by viewModel.aiActionStatus.collectAsStateWithLifecycle()
    val aiChatMessages by viewModel.aiChatMessages.collectAsStateWithLifecycle()
    val pendingAiAttachments by viewModel.pendingAiAttachments.collectAsStateWithLifecycle()
    val undoAiBufferSnapshot by viewModel.undoAiBufferSnapshot.collectAsStateWithLifecycle()
    val customFolders by viewModel.customFolders.collectAsStateWithLifecycle()
    val expandedFolders by viewModel.expandedFolders.collectAsStateWithLifecycle()
    val breakpoints by viewModel.breakpoints.collectAsStateWithLifecycle()
    val isDebugRunning by viewModel.isDebugRunning.collectAsStateWithLifecycle()
    val installedExtensions by viewModel.installedExtensions.collectAsStateWithLifecycle()
    val outputLogs by viewModel.outputLogs.collectAsStateWithLifecycle()
    val debugLogs by viewModel.debugLogs.collectAsStateWithLifecycle()
    val terminalHistory by viewModel.terminalHistory.collectAsStateWithLifecycle()
    val problems by viewModel.problemsState.collectAsStateWithLifecycle()
    val lastVulnScanSummary by viewModel.lastVulnScanSummary.collectAsStateWithLifecycle()
    val isLivePentestingEnabled by viewModel.isLivePentestingEnabled.collectAsStateWithLifecycle()
    val lastSecurityAuditReport by viewModel.lastSecurityAuditReport.collectAsStateWithLifecycle()
    val isForceSelectedGoogleModel by viewModel.isForceSelectedGoogleModel.collectAsStateWithLifecycle()

    val projects = (projectsUiState as? DataUiState.Success<List<Project>>)?.data.orEmpty()
    val selectedProject = projects.find { it.id == selectedProjectId } ?: projects.firstOrNull()
    val allFiles = (filesUiState as? DataUiState.Success<List<CodeFile>>)?.data.orEmpty()
    val openFiles = remember(openFileIds, allFiles) {
        val mapped = openFileIds.mapNotNull { id -> allFiles.find { it.id == id } }
        if (mapped.isEmpty() && allFiles.isNotEmpty()) listOf(allFiles.first()) else mapped
    }
    val activeFile = allFiles.find { it.id == activeFileId } ?: openFiles.firstOrNull()
    val secondarySplitFile = remember(openFiles, allFiles, activeFile) {
        openFiles.firstOrNull { it.id != activeFile?.id }
            ?: allFiles.firstOrNull { it.id != activeFile?.id }
            ?: activeFile
    }
    val commits = (commitsUiState as? DataUiState.Success<List<CommitRecord>>)?.data.orEmpty()
    val collabEvents = (collabUiState as? DataUiState.Success<List<CollabEvent>>)?.data.orEmpty()
    val userSnippets = (userSnippetsUiState as? DataUiState.Success<List<CodeSnippet>>)?.data.orEmpty()
    val hasPendingWrites = allFiles.any { it.hasPendingWrites } || projects.any { it.hasPendingWrites }

    var showNewProjectDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var newFileInitialFolder by remember { mutableStateOf("src/main") }
    var showQuickSnippetDialog by remember { mutableStateOf(false) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var isCopilotExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(activeTab, isSidebarVisible) {
        if (!isSidebarVisible || activeTab != IdeActivityTab.AI_COPILOT) {
            isCopilotExpanded = false
        }
    }

    val isCopilotFullScreen = isCopilotExpanded && activeTab == IdeActivityTab.AI_COPILOT && isSidebarVisible && !isZenModeActive

    BackHandler(enabled = isCopilotFullScreen || isZenModeActive || isDiffModeActive || isCommandPaletteOpen) {
        when {
            isCommandPaletteOpen -> viewModel.closeCommandPalette()
            isCopilotFullScreen -> isCopilotExpanded = false
            isDiffModeActive -> viewModel.toggleDiffMode()
            isZenModeActive -> viewModel.toggleZenMode()
        }
    }

    CodePulseTheme(idePalette = palette) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.editorBg)
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            val isWideScreen = maxWidth >= 600.dp
            val sidebarWidth = if (isWideScreen) 270.dp else 255.dp

            Column(modifier = Modifier.fillMaxSize()) {
                // ZONE 1: Top VS Code Title & Command Center Bar (#3C3C3C)
                if (!isZenModeActive) {
                    VsCodeTitleAndCommandBar(
                        project = selectedProject,
                        activeFile = activeFile,
                        isWideScreen = isWideScreen,
                        isSidebarVisible = isSidebarVisible,
                        isBottomPanelVisible = isBottomPanelVisible,
                        isSplitEditorActive = isSplitEditorActive,
                        palette = palette,
                        onOpenCommandPalette = { viewModel.openCommandPalette("> ") },
                        onOpenQuickFileSearch = { viewModel.openCommandPalette("") },
                        onToggleSidebar = { viewModel.toggleSidebar() },
                        onToggleBottomPanel = { viewModel.toggleBottomPanel() },
                        onToggleSplitEditor = { viewModel.toggleSplitEditor() },
                        onToggleZenMode = { viewModel.toggleZenMode() }
                    )
                }

                // Auto-dismiss temporary status banners after 2.5s so they never clutter the screen
                LaunchedEffect(statusBanner) {
                    if (!statusBanner.isNullOrBlank()) {
                        kotlinx.coroutines.delay(2500L)
                        viewModel.clearStatusBanner()
                    }
                }

                // Optional VS Code Notification Banner
                AnimatedVisibility(visible = !statusBanner.isNullOrBlank()) {
                    if (!statusBanner.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.selectionBg)
                                .border(0.5.dp, palette.primaryAccent)
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = statusBanner!!,
                                color = Color.White,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.clearStatusBanner() },
                                modifier = Modifier.size(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss notification",
                                    tint = Color.White,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                    }
                }

                // ZONE 2, 3, 4: VS Code Workbench Area
                // On wide screens (>= 600.dp), Primary Side Bar docks side-by-side with Editor.
                // On compact screens (< 600.dp), Editor always gets 100% of remaining width (never squished!),
                // and Primary Side Bar slides out cleanly over the left edge of the Editor with a tap-to-dismiss scrim.
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    // ZONE 2: Left VS Code Activity Bar (#333333)
                    if (!isZenModeActive) {
                        VsCodeActivityBar(
                            activeTab = activeTab,
                            isSidebarVisible = isSidebarVisible,
                            isSignedIn = viewModel.isSignedIn,
                            palette = palette,
                            onSelectTab = { tab -> viewModel.selectActivityTab(tab) },
                            onOpenAccountDialog = { showAccountDialog = true }
                        )
                    }

                    // Wide Screen Docked Side Bar (expands to full workbench width when AI Copilot is maximized)
                    if (isWideScreen && isSidebarVisible && !isZenModeActive) {
                        Box(
                            modifier = (if (isCopilotFullScreen) Modifier.weight(1f) else Modifier.width(sidebarWidth))
                                .fillMaxHeight()
                                .border(0.5.dp, palette.borderColor)
                        ) {
                            IdeSideBarHost(
                                viewModel = viewModel,
                                activeTab = activeTab,
                                projects = projects,
                                selectedProject = selectedProject,
                                allFiles = allFiles,
                                openFiles = openFiles,
                                activeFile = activeFile,
                                customFolders = customFolders,
                                expandedFolders = expandedFolders,
                                userSnippets = userSnippets,
                                editorBuffer = editorBuffer,
                                commits = commits,
                                collabEvents = collabEvents,
                                cursorLine = cursorLine,
                                breakpoints = breakpoints,
                                isDebugRunning = isDebugRunning,
                                installedExtensions = installedExtensions,
                                settings = settings,
                                isOfflineMode = isOfflineMode,
                                availableAiModels = availableAiModels,
                                selectedAiProvider = selectedAiProvider,
                                aiUiState = aiUiState,
                                isAutoDetecting = isAutoDetecting,
                                palette = palette,
                                appLanguage = appLanguage,
                                isVerifyingKeys = isVerifyingKeys,
                                keyVerificationErrors = keyVerificationErrors,
                                selectedThinkingLevel = selectedThinkingLevel,
                                aiChatMessages = aiChatMessages,
                                pendingAiAttachments = pendingAiAttachments,
                                isLivePentestingEnabled = isLivePentestingEnabled,
                                hasLastSecurityReport = !lastSecurityAuditReport.isNullOrBlank(),
                                isForceSelectedGoogleModel = isForceSelectedGoogleModel,
                                isCopilotFullScreen = isCopilotFullScreen,
                                autoCloseOnAction = false,
                                onToggleCopilotExpanded = { isCopilotExpanded = !isCopilotExpanded },
                                onNewProjectClick = { showNewProjectDialog = true },
                                onNewFileInFolderClick = { folder ->
                                    newFileInitialFolder = folder
                                    showNewFileDialog = true
                                },
                                onSignOut = { signOut(credentialManager, scope) }
                            )
                        }
                    }

                    // ZONE 4: Full-Width Editor Group + Docked Bottom Panel + Compact Slide-Over Sidebar Drawer
                    if (!(isWideScreen && isCopilotFullScreen)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            IdeEditorGroupAndBottomPanel(
                                viewModel = viewModel,
                                projects = projects,
                                selectedProject = selectedProject,
                                allFiles = allFiles,
                                openFiles = openFiles,
                                activeFile = activeFile,
                                secondarySplitFile = secondarySplitFile,
                                isWelcomeTabOpen = isWelcomeTabOpen,
                                isWelcomeTabActive = isWelcomeTabActive,
                                isSplitEditorActive = isSplitEditorActive,
                                isDiffModeActive = isDiffModeActive,
                                isZenModeActive = isZenModeActive,
                                isLivePreviewActive = isLivePreviewActive,
                                isBottomPanelVisible = isBottomPanelVisible,
                                isBottomPanelMaximized = isBottomPanelMaximized,
                                activeBottomTab = activeBottomTab,
                                editorBuffer = editorBuffer,
                                cursorLine = cursorLine,
                                cursorColumn = cursorColumn,
                                breakpoints = breakpoints,
                                isDirtyBuffer = isDirtyBuffer,
                                isOfflineMode = isOfflineMode,
                                settings = settings,
                                palette = palette,
                                inlineSuggestion = inlineSuggestion,
                                isAutoDetecting = isAutoDetecting,
                                availableAiModels = availableAiModels,
                                selectedAiProvider = selectedAiProvider,
                                selectedThinkingLevel = selectedThinkingLevel,
                                isInlineAiCoderOpen = isInlineAiCoderOpen,
                                isDirectCodingInEditor = isDirectCodingInEditor,
                                aiThinkingTrace = aiThinkingTrace,
                                aiActionStatus = aiActionStatus,
                                aiUiState = aiUiState,
                                aiChatMessages = aiChatMessages,
                                pendingAiAttachments = pendingAiAttachments,
                                undoAiBufferSnapshot = undoAiBufferSnapshot,
                                problems = problems,
                                outputLogs = outputLogs,
                                debugLogs = debugLogs,
                                terminalHistory = terminalHistory,
                                lastVulnScanSummary = lastVulnScanSummary,
                                appLanguage = appLanguage,
                                onNewFileClicked = {
                                    newFileInitialFolder = "src/main"
                                    showNewFileDialog = true
                                },
                                onNewProjectClicked = { showNewProjectDialog = true },
                                onOpenQuickSnippets = { showQuickSnippetDialog = true }
                            )

                            // Compact Screen Slide-Over Primary Side Bar + Scrim (expands to 100% width when AI Copilot is maximized)
                            if (!isWideScreen && isSidebarVisible && !isZenModeActive) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    Box(
                                        modifier = (if (isCopilotFullScreen) Modifier.fillMaxSize() else Modifier.width(sidebarWidth).fillMaxHeight())
                                            .background(palette.sidebarBg)
                                            .border(0.5.dp, palette.borderColor)
                                    ) {
                                        IdeSideBarHost(
                                            viewModel = viewModel,
                                            activeTab = activeTab,
                                            projects = projects,
                                            selectedProject = selectedProject,
                                            allFiles = allFiles,
                                            openFiles = openFiles,
                                            activeFile = activeFile,
                                            customFolders = customFolders,
                                            expandedFolders = expandedFolders,
                                            userSnippets = userSnippets,
                                            editorBuffer = editorBuffer,
                                            commits = commits,
                                            collabEvents = collabEvents,
                                            cursorLine = cursorLine,
                                            breakpoints = breakpoints,
                                            isDebugRunning = isDebugRunning,
                                            installedExtensions = installedExtensions,
                                            settings = settings,
                                            isOfflineMode = isOfflineMode,
                                            availableAiModels = availableAiModels,
                                            selectedAiProvider = selectedAiProvider,
                                            aiUiState = aiUiState,
                                            isAutoDetecting = isAutoDetecting,
                                            palette = palette,
                                            appLanguage = appLanguage,
                                            isVerifyingKeys = isVerifyingKeys,
                                            keyVerificationErrors = keyVerificationErrors,
                                            selectedThinkingLevel = selectedThinkingLevel,
                                            aiChatMessages = aiChatMessages,
                                            pendingAiAttachments = pendingAiAttachments,
                                            isLivePentestingEnabled = isLivePentestingEnabled,
                                            hasLastSecurityReport = !lastSecurityAuditReport.isNullOrBlank(),
                                            isForceSelectedGoogleModel = isForceSelectedGoogleModel,
                                            isCopilotFullScreen = isCopilotFullScreen,
                                            autoCloseOnAction = true,
                                            onToggleCopilotExpanded = { isCopilotExpanded = !isCopilotExpanded },
                                            onNewProjectClick = { showNewProjectDialog = true },
                                            onNewFileInFolderClick = { folder ->
                                                newFileInitialFolder = folder
                                                showNewFileDialog = true
                                            },
                                            onSignOut = { signOut(credentialManager, scope) }
                                        )
                                    }

                                    // Tap-to-dismiss Scrim over the remaining right edge (hidden when Copilot is fullscreen)
                                    if (!isCopilotFullScreen) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .background(Color.Black.copy(alpha = 0.45f))
                                                .clickable { viewModel.toggleSidebar() }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ZONE 5: Bottom #007ACC VS Code Status Bar
                IdeStatusBar(
                    isSignedIn = viewModel.isSignedIn,
                    project = selectedProject,
                    activeFile = activeFile,
                    cursorLine = cursorLine,
                    cursorColumn = cursorColumn,
                    problems = problems,
                    activeAiBadge = selectedAiProvider?.let {
                        "${it.badge} • ${selectedThinkingLevel.shortBadge}"
                    },
                    isOfflineMode = isOfflineMode,
                    hasPendingWrites = hasPendingWrites,
                    palette = palette,
                    onToggleOfflineMode = { viewModel.toggleOfflineMode() },
                    onCycleAiModel = { viewModel.cycleAiProvider() },
                    onToggleBottomPanelProblems = {
                        viewModel.toggleBottomPanel(com.example.data.model.BottomPanelTab.PROBLEMS)
                    },
                    onToggleBottomPanelTerminal = {
                        viewModel.toggleBottomPanel(com.example.data.model.BottomPanelTab.TERMINAL)
                    }
                )
            }
        }

        // Modals & Overlays
        if (isCommandPaletteOpen) {
            CommandPaletteModal(
                initialQuery = commandPaletteInitialQuery,
                files = allFiles,
                palette = palette,
                onDismiss = { viewModel.closeCommandPalette() },
                onExecuteCommand = { cmdId ->
                    viewModel.executePaletteCommand(
                        commandId = cmdId,
                        onNewFileRequest = {
                            newFileInitialFolder = "src/main"
                            showNewFileDialog = true
                        },
                        onNewProjectRequest = { showNewProjectDialog = true },
                        onQuickSnippetRequest = { showQuickSnippetDialog = true },
                        activeFile = activeFile,
                        project = selectedProject,
                        allFiles = allFiles
                    )
                },
                onOpenFile = { file -> viewModel.openFile(file) }
            )
        }

        if (showNewProjectDialog) {
            NewProjectDialog(
                onDismiss = { showNewProjectDialog = false },
                onCreate = { name, desc, lang, branch ->
                    viewModel.createNewProject(name, desc, lang, branch)
                }
            )
        }

        if (showNewFileDialog && selectedProject != null) {
            NewFileDialog(
                initialFolderPrefix = newFileInitialFolder,
                onDismiss = { showNewFileDialog = false },
                onCreate = { path, name, lang ->
                    viewModel.createNewFile(selectedProject, path, name, lang)
                }
            )
        }

        if (showQuickSnippetDialog) {
            QuickSnippetPickerDialog(
                userSnippets = userSnippets,
                activeFileLanguage = activeFile?.language ?: "kotlin",
                palette = palette,
                onDismiss = { showQuickSnippetDialog = false },
                onInsertSnippet = { snippet ->
                    viewModel.insertSnippetIntoEditor(snippet, activeFile)
                }
            )
        }

        if (showAccountDialog) {
            VsCodeAccountModal(
                isSignedIn = viewModel.isSignedIn,
                currentUserId = viewModel.currentUserId,
                onDismiss = { showAccountDialog = false },
                onSignOut = {
                    showAccountDialog = false
                    signOut(credentialManager, scope)
                }
            )
        }

        if (isAiKeysDialogOpen) {
            VsCodeAiProviderKeysModal(
                isSignedIn = viewModel.isSignedIn,
                currentUserId = viewModel.currentUserId,
                isVerifying = isVerifyingKeys,
                verificationErrors = keyVerificationErrors,
                providerAuthStatuses = providerAuthStatuses,
                palette = palette,
                onDismiss = { viewModel.closeAiKeysDialog() },
                onOpenTerminal = {
                    viewModel.closeAiKeysDialog()
                    viewModel.selectBottomPanelTab(com.example.data.model.BottomPanelTab.TERMINAL)
                },
                onVerifyAndSaveKeys = { googleKey, anthropicKey, deepSeekKey, anthropicBaseUrl ->
                    viewModel.verifyAndSaveAiProviderKeys(
                        context = context,
                        googleKey = googleKey,
                        anthropicKey = anthropicKey,
                        deepSeekKey = deepSeekKey,
                        anthropicBaseUrl = anthropicBaseUrl
                    )
                }
            )
        }
    }
}

@Composable
private fun IdeSideBarHost(
    viewModel: IdeViewModel,
    activeTab: IdeActivityTab,
    projects: List<Project>,
    selectedProject: Project?,
    allFiles: List<CodeFile>,
    openFiles: List<CodeFile>,
    activeFile: CodeFile?,
    customFolders: Set<String>,
    expandedFolders: Set<String>,
    userSnippets: List<CodeSnippet>,
    editorBuffer: String,
    commits: List<CommitRecord>,
    collabEvents: List<CollabEvent>,
    cursorLine: Int,
    breakpoints: Set<Int>,
    isDebugRunning: Boolean,
    installedExtensions: Set<String>,
    settings: com.example.data.model.UserSettings,
    isOfflineMode: Boolean,
    availableAiModels: List<AiProviderModel>,
    selectedAiProvider: AiProviderModel?,
    aiUiState: com.example.ui.viewmodel.AiUiState,
    isAutoDetecting: Boolean,
    palette: IdeThemePalette,
    appLanguage: String,
    isVerifyingKeys: Boolean,
    keyVerificationErrors: List<String>,
    selectedThinkingLevel: com.example.data.remote.AiThinkingLevel,
    aiChatMessages: List<com.example.data.remote.AiChatTurn>,
    pendingAiAttachments: List<com.example.data.remote.AiAttachment>,
    isLivePentestingEnabled: Boolean,
    hasLastSecurityReport: Boolean,
    isForceSelectedGoogleModel: Boolean,
    isCopilotFullScreen: Boolean,
    autoCloseOnAction: Boolean,
    onToggleCopilotExpanded: () -> Unit,
    onNewProjectClick: () -> Unit,
    onNewFileInFolderClick: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    fun maybeCloseDrawer() {
        if (autoCloseOnAction) viewModel.toggleSidebar()
    }
    ActiveSidePanelContent(
        activeTab = activeTab,
        projects = projects,
        selectedProject = selectedProject,
        files = allFiles,
        openFiles = openFiles,
        activeFile = activeFile,
        customFolders = customFolders,
        expandedFolders = expandedFolders,
        userSnippets = userSnippets,
        currentEditorBuffer = editorBuffer,
        commits = commits,
        collabEvents = collabEvents,
        cursorLine = cursorLine,
        breakpoints = breakpoints,
        isDebugRunning = isDebugRunning,
        installedExtensions = installedExtensions,
        settings = settings,
        isOfflineMode = isOfflineMode,
        availableAiModels = availableAiModels,
        selectedAiProvider = selectedAiProvider,
        aiUiState = aiUiState,
        isAutoDetecting = isAutoDetecting,
        currentUserId = viewModel.currentUserId,
        palette = palette,
        onSelectProject = {
            viewModel.selectProject(it)
            maybeCloseDrawer()
        },
        onSelectFile = { file ->
            viewModel.openFile(file)
            maybeCloseDrawer()
        },
        onOpenFileAtLine = { file, ln ->
            viewModel.openFile(file, ln)
            maybeCloseDrawer()
        },
        onCloseOpenEditor = { fileId -> viewModel.closeFileTab(fileId, allFiles) },
        onDeleteFile = { file ->
            selectedProject?.let { viewModel.deleteFile(it.id, file, allFiles) }
        },
        onRenameOrMoveFile = { file, newPath -> viewModel.renameOrMoveFile(file, newPath) },
        onToggleFolder = { viewModel.toggleFolderExpanded(it) },
        onExpandAllFolders = { viewModel.expandAllFolders(allFiles) },
        onCollapseAllFolders = { viewModel.collapseAllFolders() },
        onCreateFolder = { viewModel.createCustomFolder(it) },
        onNewProjectClick = onNewProjectClick,
        onNewFileInFolderClick = onNewFileInFolderClick,
        onJumpToLine = { ln ->
            viewModel.jumpToLine(ln)
            maybeCloseDrawer()
        },
        onReplaceAllInWorkspace = { search, replace, matchCase ->
            viewModel.replaceAllInWorkspace(search, replace, matchCase, allFiles, activeFile)
        },
        onStartOrStopDebug = {
            viewModel.toggleDebugSession(activeFile)
            maybeCloseDrawer()
        },
        onToggleBreakpoint = { ln -> viewModel.toggleBreakpoint(ln) },
        onRunInCloudSandbox = { stdin ->
            viewModel.runInCloudSandbox(selectedProject, allFiles, activeFile, stdin)
            maybeCloseDrawer()
        },
        onToggleExtension = { ext -> viewModel.toggleExtension(ext) },
        onInsertSnippet = { snippet ->
            viewModel.insertSnippetIntoEditor(snippet, activeFile)
            maybeCloseDrawer()
        },
        onCreateSnippet = { title, prefix, lang, cat, desc, code ->
            viewModel.createSnippet(title, prefix, lang, cat, desc, code)
        },
        onDeleteSnippet = { viewModel.deleteSnippet(it) },
        onSwitchBranch = { branch ->
            selectedProject?.let { viewModel.switchBranch(it, branch) }
        },
        onCommitChanges = { msg ->
            selectedProject?.let { viewModel.commitWorkspaceChanges(it, msg, allFiles) }
        },
        onRestoreCommit = { commit ->
            selectedProject?.let { viewModel.restoreCommit(it, commit, allFiles) }
        },
        onOpenDiffViewer = {
            viewModel.toggleDiffMode()
            maybeCloseDrawer()
        },
        onSelectAiProvider = { viewModel.selectAiProvider(it) },
        onOpenAiKeysDialog = { viewModel.openAiKeysDialog() },
        onTriggerAutoComplete = {
            viewModel.triggerAutoDetectCompletion(activeFile)
            maybeCloseDrawer()
        },
        onRunAiAction = { prompt -> viewModel.runAiCodeStreamAction(prompt, activeFile) },
        onCodeDirectlyInEditor = { prompt ->
            viewModel.codeDirectlyInEditorWithAi(prompt, activeFile)
            maybeCloseDrawer()
        },
        onApplyAiOutput = { text, replace ->
            viewModel.applyAiOutputToEditor(text, replace, activeFile)
            maybeCloseDrawer()
        },
        onAddCollaborator = { uid, name ->
            selectedProject?.let { viewModel.addTeamCollaborator(it, uid, name, allFiles) }
        },
        onPostCollabEvent = { type, msg ->
            selectedProject?.let {
                viewModel.postCollaborationMessage(
                    it,
                    type,
                    activeFile?.path.orEmpty(),
                    cursorLine,
                    msg
                )
            }
        },
        onToggleCollabStatus = { viewModel.toggleCollabEventStatus(it) },
        onSelectTheme = { viewModel.updateSettings(themeId = it) },
        onFontSizeChange = { viewModel.updateSettings(fontSizeSp = it) },
        onToggleAutoCompleteSetting = { viewModel.updateSettings(autoCompleteEnabled = it) },
        onToggleWordWrap = { viewModel.updateSettings(wordWrap = it) },
        onToggleMinimap = { viewModel.updateSettings(showMinimap = it) },
        onToggleOfflineMode = { viewModel.toggleOfflineMode() },
        onSignOut = onSignOut,
        appLanguage = appLanguage,
        onChangeAppLanguage = { viewModel.setAppLanguage(context, it) },
        isSignedIn = viewModel.isSignedIn,
        isVerifyingKeys = isVerifyingKeys,
        keyVerificationErrors = keyVerificationErrors,
        onVerifySingleProviderKey = { vendor, key, baseUrl ->
            viewModel.verifyAndSaveSingleProviderKey(vendor, key, baseUrl)
        },
        onClearProviderKey = { vendor -> viewModel.clearProviderKey(vendor) },
        selectedThinkingLevel = selectedThinkingLevel,
        onSelectThinkingLevel = { viewModel.selectThinkingLevel(it) },
        aiChatMessages = aiChatMessages,
        pendingAiAttachments = pendingAiAttachments,
        onAttachAiUris = { viewModel.attachUrisToAiPrompt(it) },
        onRemovePendingAiAttachment = { viewModel.removePendingAiAttachment(it) },
        onImportAttachmentToWorkspace = {
            viewModel.importAttachmentToWorkspace(it)
            maybeCloseDrawer()
        },
        onClearAiChatHistory = { viewModel.clearAiChatHistory() },
        onOpenWorkspaceFileByPath = {
            viewModel.openWorkspaceFileByPath(it)
            maybeCloseDrawer()
        },
        onConfirmAgentDeleteFile = { turnId, fileId ->
            viewModel.confirmAgentFileDeletion(turnId, fileId)
        },
        onDismissAgentDeleteFile = { turnId, fileId ->
            viewModel.dismissAgentFileDeletion(turnId, fileId)
        },
        isLivePentestingEnabled = isLivePentestingEnabled,
        hasLastSecurityReport = hasLastSecurityReport,
        isForceSelectedGoogleModel = isForceSelectedGoogleModel,
        isCopilotExpanded = isCopilotFullScreen,
        onToggleCopilotExpanded = onToggleCopilotExpanded,
        viewModel = viewModel
    )
}

@Composable
private fun IdeEditorGroupAndBottomPanel(
    viewModel: IdeViewModel,
    projects: List<Project>,
    selectedProject: Project?,
    allFiles: List<CodeFile>,
    openFiles: List<CodeFile>,
    activeFile: CodeFile?,
    secondarySplitFile: CodeFile?,
    isWelcomeTabOpen: Boolean,
    isWelcomeTabActive: Boolean,
    isSplitEditorActive: Boolean,
    isDiffModeActive: Boolean,
    isZenModeActive: Boolean,
    isLivePreviewActive: Boolean = false,
    isBottomPanelVisible: Boolean,
    isBottomPanelMaximized: Boolean,
    activeBottomTab: com.example.data.model.BottomPanelTab,
    editorBuffer: String,
    cursorLine: Int,
    cursorColumn: Int,
    breakpoints: Set<Int>,
    isDirtyBuffer: Boolean,
    isOfflineMode: Boolean,
    settings: com.example.data.model.UserSettings,
    palette: IdeThemePalette,
    inlineSuggestion: com.example.ui.viewmodel.AutoCompletionSuggestion?,
    isAutoDetecting: Boolean,
    availableAiModels: List<AiProviderModel>,
    selectedAiProvider: AiProviderModel?,
    selectedThinkingLevel: com.example.data.remote.AiThinkingLevel,
    isInlineAiCoderOpen: Boolean,
    isDirectCodingInEditor: Boolean,
    aiThinkingTrace: String?,
    aiActionStatus: String?,
    aiUiState: com.example.ui.viewmodel.AiUiState,
    aiChatMessages: List<com.example.data.remote.AiChatTurn>,
    pendingAiAttachments: List<com.example.data.remote.AiAttachment>,
    undoAiBufferSnapshot: String?,
    problems: List<com.example.data.model.IdeProblem>,
    outputLogs: List<String>,
    debugLogs: List<String>,
    terminalHistory: List<com.example.data.model.TerminalEntry>,
    lastVulnScanSummary: String,
    appLanguage: String,
    onNewFileClicked: () -> Unit,
    onNewProjectClicked: () -> Unit,
    onOpenQuickSnippets: () -> Unit
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxSize()) {
        CodeEditorPane(
            isSignedIn = viewModel.isSignedIn,
            currentUserId = viewModel.currentUserId,
            projects = projects,
            project = selectedProject,
            allFiles = allFiles,
            openFiles = openFiles,
            activeFile = activeFile,
            secondarySplitFile = secondarySplitFile,
            isWelcomeTabOpen = isWelcomeTabOpen,
            isWelcomeTabActive = isWelcomeTabActive,
            isSplitEditorActive = isSplitEditorActive,
            isDiffModeActive = isDiffModeActive,
            isZenModeActive = isZenModeActive,
            isLivePreviewActive = isLivePreviewActive,
            editorBuffer = editorBuffer,
            baselineCommittedContent = activeFile?.content.orEmpty(),
            cursorLine = cursorLine,
            cursorColumn = cursorColumn,
            breakpoints = breakpoints,
            isDirtyBuffer = isDirtyBuffer,
            isOfflineMode = isOfflineMode,
            settings = settings,
            palette = palette,
            inlineSuggestion = inlineSuggestion,
            isAutoDetecting = isAutoDetecting,
            availableAiModels = availableAiModels,
            selectedAiProvider = selectedAiProvider,
            selectedThinkingLevel = selectedThinkingLevel,
            isInlineAiCoderOpen = isInlineAiCoderOpen,
            isDirectCodingInEditor = isDirectCodingInEditor,
            aiThinkingTrace = aiThinkingTrace,
            aiActionStatus = aiActionStatus,
            aiStreamingText = (aiUiState as? com.example.ui.viewmodel.AiUiState.Streaming)?.partialText.orEmpty(),
            aiChatMessages = aiChatMessages,
            pendingAiAttachments = pendingAiAttachments,
            hasUndoAiSnapshot = undoAiBufferSnapshot != null,
            onSelectAiProvider = { viewModel.selectAiProvider(it) },
            onSelectThinkingLevel = { viewModel.selectThinkingLevel(it) },
            onOpenAiKeysDialog = { viewModel.openAiKeysDialog() },
            onToggleInlineAiCoder = { viewModel.toggleInlineAiCoder() },
            onCodeDirectlyInEditor = { prompt -> viewModel.codeDirectlyInEditorWithAi(prompt, activeFile) },
            onAttachAiUris = { viewModel.attachUrisToAiPrompt(it) },
            onRemovePendingAiAttachment = { viewModel.removePendingAiAttachment(it) },
            onImportAttachmentToWorkspace = { viewModel.importAttachmentToWorkspace(it) },
            onUndoLastAiEdit = { viewModel.undoLastAiEditorWrite(activeFile) },
            onClearAiActivityTrace = { viewModel.clearAiActivityTrace() },
            onClearAiChatHistory = { viewModel.clearAiChatHistory() },
            onOpenWorkspaceFileByPath = { viewModel.openWorkspaceFileByPath(it) },
            onConfirmAgentDeleteFile = { turnId, fileId -> viewModel.confirmAgentFileDeletion(turnId, fileId) },
            onDismissAgentDeleteFile = { turnId, fileId -> viewModel.dismissAgentFileDeletion(turnId, fileId) },
            onAuthSuccess = { viewModel.closeWelcomeTab() },
            onSelectWelcomeTab = { viewModel.openWelcomeTab() },
            onCloseWelcomeTab = { viewModel.closeWelcomeTab() },
            onSelectFileTab = { viewModel.openFile(it) },
            onCloseFileTab = { viewModel.closeFileTab(it, allFiles) },
            onNewFileClicked = onNewFileClicked,
            onNewProjectClicked = onNewProjectClicked,
            onSelectProject = { viewModel.selectProject(it) },
            onEditorTextChanged = { text, ln, col -> viewModel.onEditorTextChanged(text, ln, col, activeFile) },
            onJumpToLine = { ln -> viewModel.jumpToLine(ln) },
            onToggleBreakpoint = { ln -> viewModel.toggleBreakpoint(ln) },
            onInsertSymbol = { sym -> viewModel.insertSymbolOrSnippetAtCursor(sym, activeFile) },
            onSaveNow = { viewModel.saveCurrentBufferImmediately() },
            onRunActiveCode = { viewModel.runActiveCodeInTerminal(selectedProject, allFiles, activeFile) },
            onToggleLivePreview = {
                viewModel.toggleLivePreview(selectedProject, allFiles, activeFile, createStarterIfMissing = false)
            },
            onOpenLivePreview = {
                viewModel.toggleLivePreview(selectedProject, allFiles, activeFile, createStarterIfMissing = true)
            },
            onOpenWebsitePentest = { viewModel.openWebsitePentestPanel() },
            onFormatDocument = { viewModel.formatActiveDocument(activeFile) },
            onToggleSplitEditor = { viewModel.toggleSplitEditor() },
            onToggleDiffMode = { viewModel.toggleDiffMode() },
            onToggleZenMode = { viewModel.toggleZenMode() },
            onOpenCommandPalette = { viewModel.openCommandPalette("> ") },
            onOpenGlobalSearch = { viewModel.selectActivityTab(IdeActivityTab.SEARCH) },
            onOpenTerminal = { viewModel.selectBottomPanelTab(com.example.data.model.BottomPanelTab.TERMINAL) },
            onOpenAiCopilot = { viewModel.selectActivityTab(IdeActivityTab.AI_COPILOT) },
            onOpenRunDebug = { viewModel.selectActivityTab(IdeActivityTab.RUN_DEBUG) },
            onOpenExtensions = { viewModel.selectActivityTab(IdeActivityTab.EXTENSIONS) },
            onOpenThemes = { viewModel.selectActivityTab(IdeActivityTab.THEMES_SETTINGS) },
            onOpenQuickSnippets = onOpenQuickSnippets,
            onTriggerAutoComplete = { viewModel.triggerAutoDetectCompletion(activeFile) },
            onAcceptSuggestion = { viewModel.acceptInlineSuggestion(activeFile) },
            onDismissSuggestion = { viewModel.dismissInlineSuggestion() },
            onOpenExplorer = { viewModel.selectActivityTab(IdeActivityTab.EXPLORER) },
            appLanguage = appLanguage,
            modifier = Modifier.weight(1f)
        )

        if (isBottomPanelVisible && !isZenModeActive) {
            VsCodeBottomPanel(
                activeTab = activeBottomTab,
                isMaximized = isBottomPanelMaximized,
                problems = problems,
                outputLogs = outputLogs,
                debugLogs = debugLogs,
                terminalHistory = terminalHistory,
                branchName = selectedProject?.branch ?: "main",
                palette = palette,
                onSelectTab = { viewModel.selectBottomPanelTab(it) },
                onToggleMaximize = { viewModel.toggleBottomPanelMaximize() },
                onClosePanel = { viewModel.toggleBottomPanel() },
                onClearActivePanel = { viewModel.clearActiveBottomPanel() },
                onClickProblem = { prob ->
                    if (prob.fileId.startsWith("web_")) {
                        viewModel.showWebsiteProblemBanner(prob)
                    } else {
                        val targetFile = allFiles.find { it.id == prob.fileId }
                            ?: allFiles.find { it.path.equals(prob.filePath, ignoreCase = true) }
                        if (targetFile != null) {
                            viewModel.openFile(targetFile, prob.line)
                        }
                    }
                },
                onRunTerminalCommand = { cmd ->
                    viewModel.runTerminalCommand(cmd, selectedProject, allFiles, activeFile)
                },
                onEvaluateDebugExpression = { expr ->
                    viewModel.evaluateDebugExpression(expr, activeFile)
                },
                vulnScanSummary = lastVulnScanSummary,
                onRunVulnerabilityScanner = {
                    viewModel.runVulnerabilityScanner(openProblemsPanel = true)
                },
                onCopyFixSuggestion = { prob ->
                    val textToCopy = buildString {
                        if (prob.cweId.isNotBlank()) appendLine("[${prob.cweId}] ${prob.message}")
                        if (prob.fixSuggestion.isNotBlank()) appendLine("Fix: ${prob.fixSuggestion}")
                        if (prob.quickFixCode.isNotBlank()) append(prob.quickFixCode)
                    }.trim()
                    if (textToCopy.isNotBlank()) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("CWE Fix Suggestion", textToCopy))
                        Toast.makeText(
                            context,
                            "Copied fix suggestion for ${prob.cweId.ifBlank { prob.code }}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onApplyProblemFix = { prob -> viewModel.applyProblemQuickFix(prob) },
                onAskAiFixProblem = { prob -> viewModel.askAiToFixProblem(prob, activeFile) },
                onOpenWebsitePentest = { viewModel.openWebsitePentestPanel() }
            )
        }
    }
}

@Composable
private fun VsCodeTitleAndCommandBar(
    project: Project?,
    activeFile: CodeFile?,
    isWideScreen: Boolean,
    isSidebarVisible: Boolean,
    isBottomPanelVisible: Boolean,
    isSplitEditorActive: Boolean,
    palette: IdeThemePalette,
    onOpenCommandPalette: () -> Unit,
    onOpenQuickFileSearch: () -> Unit,
    onToggleSidebar: () -> Unit,
    onToggleBottomPanel: () -> Unit,
    onToggleSplitEditor: () -> Unit,
    onToggleZenMode: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .background(Color(0xFF3C3C3C))
            .border(0.5.dp, palette.borderColor)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: VS Code Icon + Menu Bar items
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .background(palette.primaryAccent, RoundedCornerShape(3.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Code,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (isWideScreen) {
                listOf("File", "Edit", "Selection", "View", "Go", "Run", "Terminal", "Help").forEach { menu ->
                    Text(
                        text = menu,
                        color = Color(0xFFCCCCCC),
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clickable { onOpenCommandPalette() }
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            } else {
                Text(
                    text = activeFile?.name ?: project?.name ?: "Visual Studio Code",
                    color = Color(0xFFCCCCCC),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(92.dp)
                )
            }
        }

        // Center: Authentic VS Code Command Center Search Box
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                .height(23.dp)
                .background(Color(0xFF2A2D2E), RoundedCornerShape(4.dp))
                .border(0.5.dp, Color(0xFF555555), RoundedCornerShape(4.dp))
                .clickable { onOpenCommandPalette() }
                .padding(horizontal = 8.dp)
                .testTag("title_bar_command_center"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Command Center",
                tint = Color(0xFFCCCCCC),
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "${project?.name ?: "vscode"} — Search or > Command Palette",
                color = Color(0xFFCCCCCC),
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Right: VS Code Workbench Layout Controls (Sidebar, Panel, Split, Zen)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(
                onClick = onToggleSidebar,
                modifier = Modifier
                    .size(26.dp)
                    .testTag("toggle_sidebar_button")
            ) {
                Icon(
                    imageVector = Icons.Default.ViewSidebar,
                    contentDescription = "Toggle Primary Side Bar (Ctrl+B)",
                    tint = if (isSidebarVisible) Color.White else Color(0xFF858585),
                    modifier = Modifier.size(15.dp)
                )
            }
            IconButton(
                onClick = onToggleBottomPanel,
                modifier = Modifier
                    .size(26.dp)
                    .testTag("toggle_bottom_panel_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Terminal,
                    contentDescription = "Toggle Panel (Ctrl+J)",
                    tint = if (isBottomPanelVisible) Color.White else Color(0xFF858585),
                    modifier = Modifier.size(15.dp)
                )
            }
            IconButton(
                onClick = onToggleSplitEditor,
                modifier = Modifier.size(26.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Splitscreen,
                    contentDescription = "Split Editor Right",
                    tint = if (isSplitEditorActive) Color.White else Color(0xFF858585),
                    modifier = Modifier.size(15.dp)
                )
            }
            IconButton(
                onClick = onToggleZenMode,
                modifier = Modifier.size(26.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Fullscreen,
                    contentDescription = "Zen Mode",
                    tint = Color(0xFFCCCCCC),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun VsCodeActivityBar(
    activeTab: IdeActivityTab,
    isSidebarVisible: Boolean,
    isSignedIn: Boolean,
    palette: IdeThemePalette,
    onSelectTab: (IdeActivityTab) -> Unit,
    onOpenAccountDialog: () -> Unit
) {
    val topItems = listOf(
        Triple(IdeActivityTab.EXPLORER, Icons.Default.FileCopy, "Explorer (Ctrl+Shift+E)"),
        Triple(IdeActivityTab.SEARCH, Icons.Default.Search, "Search & Replace (Ctrl+Shift+F)"),
        Triple(IdeActivityTab.SOURCE_CONTROL, Icons.Default.Source, "Source Control (Ctrl+Shift+G)"),
        Triple(IdeActivityTab.RUN_DEBUG, Icons.Default.BugReport, "Run and Debug (Ctrl+Shift+D)"),
        Triple(IdeActivityTab.EXTENSIONS, Icons.Default.Extension, "Extensions (Ctrl+Shift+X)"),
        Triple(IdeActivityTab.SNIPPETS, Icons.Default.DataObject, "Code Snippets Repository"),
        Triple(IdeActivityTab.AI_COPILOT, Icons.Default.AutoAwesome, "Gemini AI Copilot"),
        Triple(IdeActivityTab.COLLABORATION, Icons.Default.GroupWork, "Live Share Team")
    )

    Column(
        modifier = Modifier
            .width(44.dp)
            .fillMaxHeight()
            .background(palette.activityBarBg)
            .border(0.5.dp, palette.borderColor),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Activity Bar Icons (Scrollable on smaller vertical heights)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            topItems.forEach { (tab, icon, label) ->
                val selected = isSidebarVisible && activeTab == tab
                ActivityBarIconItem(
                    icon = icon,
                    label = label,
                    selected = selected,
                    palette = palette,
                    testTag = "rail_tab_${tab.name.lowercase()}",
                    onClick = { onSelectTab(tab) }
                )
            }
        }

        // Bottom Pinned Icons: Accounts (Google SSO) + Settings Gear
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable { onOpenAccountDialog() }
                    .testTag("activity_bar_accounts_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AccountCircle,
                    contentDescription = "Accounts & Cloud Sync",
                    tint = if (isSignedIn) Color.White else Color(0xFF858585),
                    modifier = Modifier.size(22.dp)
                )
                // Status badge dot
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 9.dp, bottom = 9.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isSignedIn) Color(0xFF4EC9B0) else palette.primaryAccent)
                )
            }

            ActivityBarIconItem(
                icon = Icons.Default.Settings,
                label = "Manage / Color Themes & Settings",
                selected = isSidebarVisible && activeTab == IdeActivityTab.THEMES_SETTINGS,
                palette = palette,
                testTag = "rail_tab_themes_settings",
                onClick = { onSelectTab(IdeActivityTab.THEMES_SETTINGS) }
            )
        }
    }
}

@Composable
private fun ActivityBarIconItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    palette: IdeThemePalette,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .width(44.dp)
            .height(42.dp)
            .clickable(onClick = onClick)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Authentic 2dp Left Active Indicator Line
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(if (selected) Color.White else Color.Transparent)
        )
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) Color.White else Color(0xFF858585),
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun VsCodeAccountModal(
    isSignedIn: Boolean,
    currentUserId: String,
    onDismiss: () -> Unit,
    onSignOut: () -> Unit
) {
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Accounts & Cloud Settings Sync",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isSignedIn) {
                    Text(
                        text = "Signed in with Google Identity SSO",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Account UID: $currentUserId\nCloud Firestore workspace, file, snippet, and theme synchronization is active.",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp
                    )
                } else {
                    Text(
                        text = "Sign in with Google to synchronize your workspaces, files, Git commits, custom snippets, and VS Code Dark+ settings across all connected devices.",
                        fontSize = 12.sp
                    )
                    if (!errorMessage.isNullOrBlank()) {
                        Text(
                            text = errorMessage!!,
                            color = Color(0xFFF48771),
                            fontSize = 11.sp
                        )
                    }
                    GoogleSignInButton(
                        onAuthSuccess = onDismiss,
                        onAuthError = { msg -> errorMessage = msg }
                    )
                }
            }
        },
        confirmButton = {
            if (isSignedIn) {
                TextButton(onClick = onSignOut) {
                    Text("Sign Out", color = Color(0xFFF48771))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun VsCodeAiProviderKeysModal(
    isSignedIn: Boolean,
    currentUserId: String,
    isVerifying: Boolean,
    verificationErrors: List<String>,
    providerAuthStatuses: List<ProviderAuthStatus>,
    palette: IdeThemePalette,
    onDismiss: () -> Unit,
    onOpenTerminal: () -> Unit,
    onVerifyAndSaveKeys: (String, String, String, String) -> Unit
) {
    var googleApiKey by remember {
        mutableStateOf(MultiModelAiClient.effectiveGoogleApiKey())
    }
    var anthropicApiKey by remember {
        mutableStateOf(MultiModelAiClient.effectiveAnthropicApiKey())
    }
    var anthropicBaseUrl by remember {
        mutableStateOf(MultiModelAiClient.effectiveAnthropicBaseUrl())
    }
    var anthropicAuthMethod by remember {
        mutableIntStateOf(
            when {
                MultiModelAiClient.effectiveAnthropicApiKey().startsWith("sk-ant-oat") -> 1
                MultiModelAiClient.effectiveAnthropicBaseUrl() != MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL -> 2
                else -> 0
            }
        )
    }
    var deepSeekApiKey by remember {
        mutableStateOf(MultiModelAiClient.effectiveDeepSeekApiKey())
    }
    val context = LocalContext.current
    val modalScope = rememberCoroutineScope()
    var showGoogleKey by remember { mutableStateOf(false) }
    var showAnthropicKey by remember { mutableStateOf(false) }
    var showDeepSeekKey by remember { mutableStateOf(false) }
    var ssoError by remember { mutableStateOf<String?>(null) }
    var appCheckProbe by remember { mutableStateOf<com.example.util.AppCheckProbeResult?>(null) }
    var isTestingAppCheck by remember { mutableStateOf(false) }
    var deviceDebugToken by remember(isSignedIn) {
        mutableStateOf(com.example.util.getAppCheckDebugToken(context))
    }
    var customDebugTokenDraft by remember { mutableStateOf("") }

    val googleVerified = MultiModelAiClient.hasGoogleApiKey()
    val anthropicVerified = MultiModelAiClient.hasAnthropicApiKey()
    val deepSeekVerified = MultiModelAiClient.hasDeepSeekApiKey()

    AlertDialog(
        onDismissRequest = { if (!isVerifying) onDismiss() },
        title = {
            Text(
                text = "AI Accounts & Live API Verification",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Every key or token is verified live over HTTPS against the provider's /models endpoint. Invalid keys are rejected, and only models authorized by your real account are unlocked.",
                    fontSize = 11.sp,
                    color = palette.textSecondary
                )

                if (verificationErrors.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF4B1818), RoundedCornerShape(6.dp))
                            .border(0.8.dp, Color(0xFFF48771), RoundedCornerShape(6.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Authentication Failed — Credential Rejected",
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = Color(0xFFF48771)
                        )
                        verificationErrors.forEach { err ->
                            Text(
                                text = "• $err",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = Color(0xFFFFD6D1)
                            )
                        }
                    }
                }

                // 1. Google Account SSO & Google AI Studio API Key Section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.editorBg, RoundedCornerShape(6.dp))
                        .border(0.5.dp, palette.borderColor, RoundedCornerShape(6.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = when {
                            isSignedIn && googleVerified ->
                                "✓ 1. Google SSO + AI Studio (${MultiModelAiClient.runtimeGoogleModels.size} models)"
                            isSignedIn ->
                                "✓ 1. Google SSO Connected (UID: ${currentUserId.take(12)}…)"
                            googleVerified ->
                                "✓ 1. Google AI Studio Verified (${MultiModelAiClient.runtimeGoogleModels.size} models)"
                            else ->
                                "1. Google Gemini (Google SSO or AI Studio Key)"
                        },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = if (isSignedIn || googleVerified) Color(0xFF4EC9B0) else palette.textPrimary
                    )
                    Text(
                        text = "Sign in with Google SSO (Firebase AI) or enter a Google AI Studio key (AIza…) to load live authorized Gemini models.",
                        fontSize = 10.sp,
                        color = palette.textSecondary
                    )
                    if (!isSignedIn) {
                        if (!ssoError.isNullOrBlank()) {
                            Text(text = ssoError!!, color = Color(0xFFF48771), fontSize = 10.sp)
                        }
                        GoogleSignInButton(
                            onAuthSuccess = onDismiss,
                            onAuthError = { ssoError = it }
                        )
                    } else if (!googleVerified) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.sidebarBg, RoundedCornerShape(5.dp))
                                .border(0.5.dp, palette.borderColor, RoundedCornerShape(5.dp))
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Firebase App Check (Sideloaded Debug APK)",
                                color = palette.secondaryAccent,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (!deviceDebugToken.isNullOrBlank()) {
                                Text(
                                    text = "Device Token: $deviceDebugToken",
                                    color = Color(0xFF9CDCFE),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 9.sp
                                )
                            }
                            Text(
                                text = "For security, Android apps cannot self-whitelist their own token silently. Tap below to copy this phone's token & open Firebase Console (Manage debug tokens -> Add debug token), or paste a whitelisted token / AI Studio key:",
                                color = palette.textSecondary,
                                fontSize = 9.sp,
                                lineHeight = 12.sp
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 38.dp)
                                    .background(Color(0xFF1E3246), RoundedCornerShape(4.dp))
                                    .border(0.7.dp, palette.secondaryAccent, RoundedCornerShape(4.dp))
                                    .clickable {
                                        com.example.util.openFirebaseAppCheckWhitelistInBrowser(context)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                                    .testTag("modal_open_firebase_appcheck_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "🌐 Copy Token & Open Firebase App Check",
                                    color = palette.secondaryAccent,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (!deviceDebugToken.isNullOrBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 36.dp)
                                            .background(palette.editorBg, RoundedCornerShape(4.dp))
                                            .border(0.5.dp, palette.secondaryAccent, RoundedCornerShape(4.dp))
                                            .clickable {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("AppCheckDebugToken", deviceDebugToken))
                                                Toast.makeText(context, "Copied Token: $deviceDebugToken", Toast.LENGTH_LONG).show()
                                            }
                                            .padding(horizontal = 6.dp, vertical = 6.dp)
                                            .testTag("modal_copy_app_check_token_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "📋 Copy Token",
                                            color = palette.secondaryAccent,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 36.dp)
                                        .background(palette.editorBg, RoundedCornerShape(4.dp))
                                        .border(0.5.dp, palette.primaryAccent, RoundedCornerShape(4.dp))
                                        .clickable(enabled = !isTestingAppCheck) {
                                            isTestingAppCheck = true
                                            modalScope.launch {
                                                appCheckProbe = com.example.util.probeAppCheckTokenStatus(context, forceRefresh = true)
                                                isTestingAppCheck = false
                                            }
                                        }
                                        .padding(horizontal = 6.dp, vertical = 6.dp)
                                        .testTag("modal_test_app_check_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (isTestingAppCheck) "Testing…" else "⚡ Test SSO",
                                        color = palette.primaryAccent,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedTextField(
                                    value = customDebugTokenDraft,
                                    onValueChange = { customDebugTokenDraft = it },
                                    enabled = !isVerifying && !isTestingAppCheck,
                                    singleLine = true,
                                    label = { Text("Paste Console Debug Token UUID", fontSize = 9.5.sp) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("modal_custom_debug_token_input")
                                )
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .background(
                                            if (customDebugTokenDraft.trim().length >= 16) palette.primaryAccent else palette.editorBg,
                                            RoundedCornerShape(4.dp)
                                        )
                                        .border(0.5.dp, palette.borderColor, RoundedCornerShape(4.dp))
                                        .clickable(enabled = customDebugTokenDraft.trim().length >= 16 && !isTestingAppCheck) {
                                            val ok = com.example.util.setAppCheckDebugToken(context, customDebugTokenDraft)
                                            if (ok) {
                                                MultiModelAiClient.resetFirebaseAppCheckSessionCache()
                                                deviceDebugToken = com.example.util.getAppCheckDebugToken(context)
                                                customDebugTokenDraft = ""
                                                isTestingAppCheck = true
                                                modalScope.launch {
                                                    appCheckProbe = com.example.util.probeAppCheckTokenStatus(context, forceRefresh = true)
                                                    isTestingAppCheck = false
                                                }
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                        .testTag("modal_apply_debug_token_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Apply",
                                        color = Color.White,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            appCheckProbe?.let { probe ->
                                Text(
                                    text = if (probe.isValid) {
                                        "✓ ${probe.providerMode}: ${probe.detail}"
                                    } else {
                                        "⚠ ${probe.providerMode}: ${probe.detail}"
                                    },
                                    color = if (probe.isValid) Color(0xFF4EC9B0) else Color(0xFFF48771),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 8.5.sp,
                                    lineHeight = 12.sp
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = googleApiKey,
                        onValueChange = { googleApiKey = it },
                        enabled = !isVerifying,
                        label = { Text("Google AI Studio API Key (AIza…)", fontSize = 11.sp) },
                        singleLine = true,
                        visualTransformation = if (showGoogleKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(
                                onClick = { showGoogleKey = !showGoogleKey },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (showGoogleKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showGoogleKey) "Hide Google API key" else "Show Google API key",
                                    tint = palette.textSecondary
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("google_api_key_input")
                    )
                }

                // 2. Anthropic Claude API / Claude Code Setup Token Section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.editorBg, RoundedCornerShape(6.dp))
                        .border(0.5.dp, palette.borderColor, RoundedCornerShape(6.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (anthropicVerified) {
                                "✓ 2. Anthropic Claude (${MultiModelAiClient.runtimeAnthropicModels.size} live models)"
                            } else {
                                "2. Anthropic Claude (API Key / Token / Proxy)"
                            },
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (anthropicVerified) Color(0xFF4EC9B0) else palette.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if ((anthropicApiKey.isNotBlank() || anthropicBaseUrl != MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL) && !isVerifying) {
                            Text(
                                text = "Clear",
                                color = Color(0xFFF48771),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clickable {
                                        anthropicApiKey = ""
                                        anthropicBaseUrl = MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL
                                        anthropicAuthMethod = 0
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // 3 Authentication Methods Side-by-Side
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            0 to "API Key",
                            1 to "Setup Token",
                            2 to "Proxy / curl"
                        ).forEach { (methodIdx, label) ->
                            val selected = anthropicAuthMethod == methodIdx
                            val tagSuffix = when (methodIdx) {
                                0 -> "api_key"
                                1 -> "setup_token"
                                else -> "custom_proxy"
                            }
                            Surface(
                                color = if (selected) palette.selectionBg else palette.sidebarBg,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(
                                        width = if (selected) 1.2.dp else 0.5.dp,
                                        color = if (selected) palette.primaryAccent else palette.borderColor,
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable(enabled = !isVerifying) {
                                        anthropicAuthMethod = methodIdx
                                        if (methodIdx == 0 || methodIdx == 1) {
                                            anthropicBaseUrl = MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL
                                        }
                                    }
                                    .testTag("anthropic_method_$tagSuffix")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = if (selected) "✓ $label" else label,
                                        color = if (selected) Color.White else palette.textSecondary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = when (anthropicAuthMethod) {
                            0 -> "Official Anthropic Console API key (sk-ant-api03-…). Verified live against api.anthropic.com/v1/models via x-api-key."
                            1 -> "Claude Code OAuth token (sk-ant-oat01-…) from `claude setup-token`. Verified live via Bearer + OAuth header."
                            else -> "Custom Anthropic gateway URL + key (e.g. https://api.mwapi.dev), OR paste `curl … install.sh?key=…` below."
                        },
                        fontSize = 10.sp,
                        color = palette.textSecondary
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.sidebarBg, RoundedCornerShape(4.dp))
                            .border(0.5.dp, palette.borderColor, RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = when (anthropicAuthMethod) {
                                0 -> "Endpoint: https://api.anthropic.com • Header: x-api-key"
                                1 -> "Desktop/Termux: `claude setup-token` -> `claude auth <token>`"
                                else -> "Proxy / CLI: Paste `curl … install.sh?key=…` below or in Terminal"
                            },
                            color = Color(0xFF9CDCFE),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp
                        )
                    }

                    if (anthropicAuthMethod == 2) {
                        OutlinedTextField(
                            value = anthropicBaseUrl,
                            onValueChange = { anthropicBaseUrl = it },
                            enabled = !isVerifying,
                            label = { Text("Custom Base URL (e.g. https://api.mwapi.dev)", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("anthropic_base_url_input")
                        )
                    }

                    OutlinedTextField(
                        value = anthropicApiKey,
                        onValueChange = { newValue ->
                            if (newValue.contains("install.sh", ignoreCase = true) ||
                                newValue.contains("key=", ignoreCase = true) ||
                                newValue.contains("ANTHROPIC_BASE_URL", ignoreCase = true) ||
                                newValue.contains("ANTHROPIC_AUTH_TOKEN", ignoreCase = true)
                            ) {
                                val parsed = MultiModelAiClient.parseAnthropicCredentialInput(newValue)
                                anthropicApiKey = parsed.apiKey
                                anthropicBaseUrl = parsed.baseUrl
                                anthropicAuthMethod = 2
                            } else {
                                anthropicApiKey = newValue
                                if (newValue.trim().startsWith("sk-ant-oat")) {
                                    anthropicAuthMethod = 1
                                    anthropicBaseUrl = MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL
                                } else if (newValue.trim().startsWith("sk-ant-api")) {
                                    anthropicAuthMethod = 0
                                    anthropicBaseUrl = MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL
                                }
                            }
                        },
                        enabled = !isVerifying,
                        label = {
                            Text(
                                text = when (anthropicAuthMethod) {
                                    0 -> "Anthropic Console API Key (sk-ant-api03-…)"
                                    1 -> "Claude Setup Token (sk-ant-oat01-…)"
                                    else -> "Proxy Key or full `curl … install.sh?key=…`"
                                },
                                fontSize = 11.sp
                            )
                        },
                        singleLine = true,
                        visualTransformation = if (showAnthropicKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(
                                onClick = { showAnthropicKey = !showAnthropicKey },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (showAnthropicKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showAnthropicKey) "Hide Anthropic API key" else "Show Anthropic API key",
                                    tint = palette.textSecondary
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("anthropic_api_key_input")
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.sidebarBg, RoundedCornerShape(5.dp))
                            .border(0.5.dp, palette.borderColor, RoundedCornerShape(5.dp))
                            .clickable(enabled = !isVerifying) { onOpenTerminal() }
                            .padding(vertical = 8.dp, horizontal = 10.dp)
                            .testTag("open_claude_terminal_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = ">_ Open Terminal (`claude auth` / `curl … install.sh`)",
                            color = palette.textPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // 3. DeepSeek API Key Section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.editorBg, RoundedCornerShape(6.dp))
                        .border(0.5.dp, palette.borderColor, RoundedCornerShape(6.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (deepSeekVerified) {
                            "✓ 3. DeepSeek Verified (${MultiModelAiClient.runtimeDeepSeekModels.size} models)"
                        } else {
                            "3. DeepSeek API Key"
                        },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = if (deepSeekVerified) Color(0xFF4EC9B0) else palette.textPrimary
                    )
                    Text(
                        text = "Verified live against api.deepseek.com/models (deepseek-chat, deepseek-reasoner).",
                        fontSize = 10.sp,
                        color = palette.textSecondary
                    )
                    OutlinedTextField(
                        value = deepSeekApiKey,
                        onValueChange = { deepSeekApiKey = it },
                        enabled = !isVerifying,
                        label = { Text("DeepSeek Key (sk-…)", fontSize = 11.sp) },
                        singleLine = true,
                        visualTransformation = if (showDeepSeekKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(
                                onClick = { showDeepSeekKey = !showDeepSeekKey },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (showDeepSeekKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showDeepSeekKey) "Hide DeepSeek API key" else "Show DeepSeek API key",
                                    tint = palette.textSecondary
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("deepseek_api_key_input")
                    )
                }

                if (providerAuthStatuses.isNotEmpty() && verificationErrors.isEmpty()) {
                    providerAuthStatuses.filter { it.isConnected }.forEach { status ->
                        Text(
                            text = "✓ ${status.vendor.displayName}: ${status.message}",
                            fontSize = 10.sp,
                            color = Color(0xFF4EC9B0),
                            fontFamily = JetBrainsMonoFontFamily
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isVerifying,
                onClick = {
                    val effectiveAnthropicBase = if (anthropicAuthMethod == 2) {
                        anthropicBaseUrl
                    } else {
                        MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL
                    }
                    onVerifyAndSaveKeys(
                        googleApiKey,
                        anthropicApiKey,
                        deepSeekApiKey,
                        effectiveAnthropicBase
                    )
                },
                modifier = Modifier.testTag("verify_ai_keys_button")
            ) {
                if (isVerifying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Verifying…", fontWeight = FontWeight.Bold)
                } else {
                    Text("Verify & Authenticate", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isVerifying,
                onClick = onDismiss
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ActiveSidePanelContent(
    activeTab: IdeActivityTab,
    projects: List<Project>,
    selectedProject: Project?,
    files: List<CodeFile>,
    openFiles: List<CodeFile>,
    activeFile: CodeFile?,
    customFolders: Set<String>,
    expandedFolders: Set<String>,
    userSnippets: List<CodeSnippet>,
    currentEditorBuffer: String,
    commits: List<CommitRecord>,
    collabEvents: List<CollabEvent>,
    cursorLine: Int,
    breakpoints: Set<Int>,
    isDebugRunning: Boolean,
    installedExtensions: Set<String>,
    settings: com.example.data.model.UserSettings,
    isOfflineMode: Boolean,
    availableAiModels: List<AiProviderModel>,
    selectedAiProvider: AiProviderModel?,
    aiUiState: com.example.ui.viewmodel.AiUiState,
    isAutoDetecting: Boolean,
    currentUserId: String,
    palette: IdeThemePalette,
    onSelectProject: (String) -> Unit,
    onSelectFile: (CodeFile) -> Unit,
    onOpenFileAtLine: (CodeFile, Int) -> Unit,
    onCloseOpenEditor: (String) -> Unit,
    onDeleteFile: (CodeFile) -> Unit,
    onRenameOrMoveFile: (CodeFile, String) -> Unit,
    onToggleFolder: (String) -> Unit,
    onExpandAllFolders: () -> Unit,
    onCollapseAllFolders: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onNewProjectClick: () -> Unit,
    onNewFileInFolderClick: (String) -> Unit,
    onJumpToLine: (Int) -> Unit,
    onReplaceAllInWorkspace: (String, String, Boolean) -> Unit,
    onStartOrStopDebug: () -> Unit,
    onToggleBreakpoint: (Int) -> Unit,
    onRunInCloudSandbox: (String) -> Unit = {},
    onToggleExtension: (VsCodeExtension) -> Unit,
    onInsertSnippet: (CodeSnippet) -> Unit,
    onCreateSnippet: (String, String, String, String, String, String) -> Unit,
    onDeleteSnippet: (CodeSnippet) -> Unit,
    onSwitchBranch: (String) -> Unit,
    onCommitChanges: (String) -> Unit,
    onRestoreCommit: (CommitRecord) -> Unit,
    onOpenDiffViewer: () -> Unit,
    onSelectAiProvider: (AiProviderModel) -> Unit,
    onOpenAiKeysDialog: () -> Unit,
    onTriggerAutoComplete: () -> Unit,
    onRunAiAction: (String) -> Unit,
    onCodeDirectlyInEditor: (String) -> Unit,
    onApplyAiOutput: (String, Boolean) -> Unit,
    onAddCollaborator: (String, String) -> Unit,
    onPostCollabEvent: (String, String) -> Unit,
    onToggleCollabStatus: (CollabEvent) -> Unit,
    onSelectTheme: (String) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onToggleAutoCompleteSetting: (Boolean) -> Unit,
    onToggleWordWrap: (Boolean) -> Unit,
    onToggleMinimap: (Boolean) -> Unit,
    onToggleOfflineMode: () -> Unit,
    onSignOut: () -> Unit,
    appLanguage: String = "en",
    onChangeAppLanguage: (String) -> Unit = {},
    isSignedIn: Boolean = false,
    isVerifyingKeys: Boolean = false,
    keyVerificationErrors: List<String> = emptyList(),
    onVerifySingleProviderKey: (AiVendorGroup, String, String) -> Unit = { _, _, _ -> },
    onClearProviderKey: (AiVendorGroup) -> Unit = {},
    selectedThinkingLevel: com.example.data.remote.AiThinkingLevel = com.example.data.remote.AiThinkingLevel.MEDIUM,
    onSelectThinkingLevel: (com.example.data.remote.AiThinkingLevel) -> Unit = {},
    aiChatMessages: List<com.example.data.remote.AiChatTurn> = emptyList(),
    pendingAiAttachments: List<com.example.data.remote.AiAttachment> = emptyList(),
    onAttachAiUris: (List<android.net.Uri>) -> Unit = {},
    onRemovePendingAiAttachment: (String) -> Unit = {},
    onImportAttachmentToWorkspace: (com.example.data.remote.AiAttachment) -> Unit = {},
    onClearAiChatHistory: () -> Unit = {},
    onOpenWorkspaceFileByPath: (String) -> Unit = {},
    onConfirmAgentDeleteFile: (String, String) -> Unit = { _, _ -> },
    onDismissAgentDeleteFile: (String, String) -> Unit = { _, _ -> },
    isLivePentestingEnabled: Boolean = false,
    hasLastSecurityReport: Boolean = false,
    isForceSelectedGoogleModel: Boolean = false,
    isCopilotExpanded: Boolean = false,
    onToggleCopilotExpanded: () -> Unit = {},
    viewModel: IdeViewModel? = null
) {
    when (activeTab) {
        IdeActivityTab.EXPLORER -> ExplorerPanel(
            projects = projects,
            selectedProject = selectedProject,
            files = files,
            openFiles = openFiles,
            activeFileId = activeFile?.id,
            activeBuffer = currentEditorBuffer,
            customFolders = customFolders,
            expandedFolders = expandedFolders,
            palette = palette,
            onSelectProject = onSelectProject,
            onSelectFile = onSelectFile,
            onCloseOpenEditor = onCloseOpenEditor,
            onDeleteFile = onDeleteFile,
            onRenameOrMoveFile = onRenameOrMoveFile,
            onToggleFolder = onToggleFolder,
            onExpandAllFolders = onExpandAllFolders,
            onCollapseAllFolders = onCollapseAllFolders,
            onCreateFolder = onCreateFolder,
            onNewProjectClick = onNewProjectClick,
            onNewFileInFolderClick = onNewFileInFolderClick,
            onJumpToLine = onJumpToLine
        )
        IdeActivityTab.SEARCH -> GlobalSearchAndReplacePanel(
            files = files,
            activeFileId = activeFile?.id,
            activeBuffer = currentEditorBuffer,
            palette = palette,
            onOpenFileAtLine = onOpenFileAtLine,
            onReplaceAllInWorkspace = onReplaceAllInWorkspace
        )
        IdeActivityTab.SOURCE_CONTROL -> {
            val ghToken = viewModel?.githubToken?.collectAsStateWithLifecycle()?.value.orEmpty()
            val ghUser = viewModel?.githubUsername?.collectAsStateWithLifecycle()?.value.orEmpty()
            val ghSlug = viewModel?.githubRepoSlug?.collectAsStateWithLifecycle()?.value.orEmpty()
            val ghRepos = viewModel?.githubUserRepos?.collectAsStateWithLifecycle()?.value.orEmpty()
            val ghBusy = viewModel?.isGitHubBusy?.collectAsStateWithLifecycle()?.value ?: false
            val ghStatus = viewModel?.gitHubStatusMessage?.collectAsStateWithLifecycle()?.value
            SourceControlPanel(
                project = selectedProject,
                files = files,
                commits = commits,
                palette = palette,
                onSwitchBranch = onSwitchBranch,
                onCommitChanges = onCommitChanges,
                onRestoreCommit = onRestoreCommit,
                onOpenDiffViewer = onOpenDiffViewer,
                githubToken = ghToken,
                githubUsername = ghUser,
                githubRepoSlug = ghSlug,
                githubUserRepos = ghRepos,
                isGitHubBusy = ghBusy,
                gitHubStatusMessage = ghStatus,
                onConnectGitHubToken = { viewModel?.connectGitHubToken(it) },
                onDisconnectGitHub = { viewModel?.disconnectGitHubAccount() },
                onSelectGitHubRepoSlug = { viewModel?.selectGitHubRepoSlug(it) },
                onPullFromGitHub = { repo, branch ->
                    viewModel?.pullFromGitHubRepo(repo, branch, selectedProject, files)
                },
                onPushToGitHub = { repo, branch, msg, isPrivate ->
                    viewModel?.pushToGitHubRepo(repo, branch, msg, isPrivate, selectedProject, files)
                },
                onExportProjectZip = {
                    viewModel?.exportProjectAsZip(selectedProject, files)
                },
                onImportProjectZip = { uri ->
                    viewModel?.importProjectFromZipUri(uri, selectedProject, files)
                },
                onCompareGitHubRemote = { repo, branch ->
                    viewModel?.compareWithGitHubRemote(repo, branch, files)
                },
                onCreateGitHubPr = { repo, head, base, title ->
                    viewModel?.createGitHubPullRequest(repo, head, base, title)
                }
            )
        }
        IdeActivityTab.RUN_DEBUG -> RunAndDebugPanel(
            activeFile = activeFile,
            activeBuffer = currentEditorBuffer,
            cursorLine = cursorLine,
            breakpoints = breakpoints,
            isDebugRunning = isDebugRunning,
            palette = palette,
            onStartOrStopDebug = onStartOrStopDebug,
            onToggleBreakpoint = onToggleBreakpoint,
            onJumpToLine = onJumpToLine,
            onRunInCloudSandbox = onRunInCloudSandbox
        )
        IdeActivityTab.EXTENSIONS -> ExtensionsMarketplacePanel(
            installedExtensionIds = installedExtensions,
            palette = palette,
            onToggleExtension = onToggleExtension
        )
        IdeActivityTab.SNIPPETS -> SnippetsRepositoryPanel(
            userSnippets = userSnippets,
            activeFile = activeFile,
            currentEditorBuffer = currentEditorBuffer,
            palette = palette,
            onInsertSnippet = onInsertSnippet,
            onCreateSnippet = onCreateSnippet,
            onDeleteSnippet = onDeleteSnippet
        )
        IdeActivityTab.AI_COPILOT -> GeminiCopilotPanel(
            activeFile = activeFile,
            cursorLine = cursorLine,
            availableModels = availableAiModels,
            selectedProvider = selectedAiProvider,
            aiUiState = aiUiState,
            isAutoDetecting = isAutoDetecting,
            palette = palette,
            onSelectProvider = onSelectAiProvider,
            onOpenAiKeysDialog = onOpenAiKeysDialog,
            onTriggerAutoComplete = onTriggerAutoComplete,
            onRunAiAction = onRunAiAction,
            onCodeDirectlyInEditor = onCodeDirectlyInEditor,
            onApplyAiOutput = onApplyAiOutput,
            selectedThinkingLevel = selectedThinkingLevel,
            onSelectThinkingLevel = onSelectThinkingLevel,
            aiChatMessages = aiChatMessages,
            pendingAiAttachments = pendingAiAttachments,
            onAttachAiUris = onAttachAiUris,
            onRemovePendingAiAttachment = onRemovePendingAiAttachment,
            onImportAttachmentToWorkspace = onImportAttachmentToWorkspace,
            onClearAiChatHistory = onClearAiChatHistory,
            onOpenWorkspaceFileByPath = onOpenWorkspaceFileByPath,
            onConfirmAgentDeleteFile = onConfirmAgentDeleteFile,
            onDismissAgentDeleteFile = onDismissAgentDeleteFile,
            isExpanded = isCopilotExpanded,
            onToggleExpand = onToggleCopilotExpanded,
            appLanguage = appLanguage
        )
        IdeActivityTab.COLLABORATION -> CollaborationPanel(
            project = selectedProject,
            activeFile = activeFile,
            cursorLine = cursorLine,
            events = collabEvents,
            currentUserId = currentUserId,
            palette = palette,
            onAddCollaborator = onAddCollaborator,
            onPostEvent = onPostCollabEvent,
            onToggleStatus = onToggleCollabStatus
        )
        IdeActivityTab.THEMES_SETTINGS -> {
            ThemesAndSettingsPanel(
                settings = settings,
                isOfflineMode = isOfflineMode,
                palette = palette,
                onSelectTheme = onSelectTheme,
                onFontSizeChange = onFontSizeChange,
                onToggleAutoComplete = onToggleAutoCompleteSetting,
                onToggleWordWrap = onToggleWordWrap,
                onToggleMinimap = onToggleMinimap,
                onToggleOfflineMode = onToggleOfflineMode,
                onSignOut = onSignOut,
                appLanguage = appLanguage,
                onChangeAppLanguage = onChangeAppLanguage,
                onOpenAiKeysDialog = onOpenAiKeysDialog,
                isSignedIn = isSignedIn,
                isVerifyingKeys = isVerifyingKeys,
                keyVerificationErrors = keyVerificationErrors,
                availableAiModels = availableAiModels,
                onVerifySingleProviderKey = onVerifySingleProviderKey,
                onClearProviderKey = onClearProviderKey,
                isLivePentestingEnabled = isLivePentestingEnabled,
                onToggleLivePentestingMode = { enabled ->
                    viewModel?.setLivePentestingEnabled(enabled)
                },
                onLaunchWebsitePentestAudit = { targetUrl, profile ->
                    viewModel?.launchWebsitePentestAudit(targetUrl, activeFile, profile)
                },
                onScanWebsiteToProblems = { targetUrl, profile ->
                    viewModel?.scanWebsiteSecurityToProblems(targetUrl, profile, openProblemsPanel = true)
                    if (viewModel?.isSidebarVisible?.value == true) {
                        viewModel.toggleSidebar()
                    }
                },
                hasLastSecurityReport = hasLastSecurityReport,
                onSaveLastSecurityReport = {
                    viewModel?.saveLastSecurityReportToWorkspace()
                },
                onRunDirectoryVulnScanner = {
                    viewModel?.runVulnerabilityScanner(openProblemsPanel = true)
                    if (viewModel?.isSidebarVisible?.value == true) {
                        viewModel.toggleSidebar()
                    }
                },
                isForceSelectedGoogleModel = isForceSelectedGoogleModel,
                onToggleForceSelectedGoogleModel = { enabled ->
                    viewModel?.setForceSelectedGoogleModel(enabled)
                }
            )
        }
    }
}
