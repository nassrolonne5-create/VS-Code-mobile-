package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.BottomPanelTab
import com.example.data.model.BuiltInExtensions
import com.example.data.model.CodeFile
import com.example.data.model.CodeSnippet
import com.example.data.model.CollabEvent
import com.example.data.model.CommitRecord
import com.example.data.model.IdeThemePalette
import com.example.data.model.IdeThemes
import com.example.data.model.Project
import com.example.data.model.TerminalEntry
import com.example.data.model.UserSettings
import com.example.data.model.VsCodeExtension
import com.example.data.model.analyzeWorkspaceProblems
import com.example.data.remote.AgentStepRawResponse
import com.example.data.remote.AgentTurnBadge
import com.example.data.remote.AiAgentAction
import com.example.data.remote.AiAttachment
import com.example.data.remote.AiAttachmentReader
import com.example.data.remote.AiChatHistoryEntry
import com.example.data.remote.AiChatTurn
import com.example.data.remote.AiProviderModel
import com.example.data.remote.AiThinkingLevel
import com.example.data.remote.AiVendorGroup
import com.example.data.remote.AiWorkspaceSnapshot
import com.example.data.remote.MultiModelAiClient
import com.example.data.remote.PendingAgentFileDeletion
import com.example.data.remote.ProviderAuthStatus
import com.example.data.remote.WorkspaceAgentProtocol
import com.example.data.repository.WorkspaceRepository
import com.example.ui.components.extractAllFolderPaths
import com.example.util.AppCheckProbeResult
import com.example.util.getAppCheckDebugToken
import com.example.util.probeAppCheckTokenStatus
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

private const val TAG = "IdeViewModel"

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

data class AutoCompletionSuggestion(
    val detectedLanguage: String,
    val completionTitle: String,
    val suggestedCode: String,
    val explanation: String
)

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val partialText: String) : AiUiState
    data class Success(val resultText: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

enum class IdeActivityTab {
    EXPLORER,
    SEARCH,
    SOURCE_CONTROL,
    RUN_DEBUG,
    EXTENSIONS,
    SNIPPETS,
    AI_COPILOT,
    COLLABORATION,
    THEMES_SETTINGS
}

@OptIn(ExperimentalCoroutinesApi::class)
class IdeViewModel(
    private val appContext: Context,
    private val repository: WorkspaceRepository,
    private val firestore: FirebaseFirestore,
    val currentUserId: String
) : ViewModel() {

    val isSignedIn: Boolean = currentUserId.isNotBlank()

    private val multiModelAiClient = MultiModelAiClient()

    private val _availableAiModels = MutableStateFlow(
        MultiModelAiClient.getAvailableModels(isSignedIn)
    )
    val availableAiModels: StateFlow<List<AiProviderModel>> = _availableAiModels.asStateFlow()

    private val _selectedAiProvider = MutableStateFlow<AiProviderModel?>(
        _availableAiModels.value.firstOrNull { it.modelId.equals("gemini-3.8-flash", ignoreCase = true) }
            ?: _availableAiModels.value.firstOrNull()
    )
    val selectedAiProvider: StateFlow<AiProviderModel?> = _selectedAiProvider.asStateFlow()

    private val _selectedThinkingLevel = MutableStateFlow(AiThinkingLevel.MEDIUM)
    val selectedThinkingLevel: StateFlow<AiThinkingLevel> = _selectedThinkingLevel.asStateFlow()

    private val _isAiKeysDialogOpen = MutableStateFlow(false)
    val isAiKeysDialogOpen: StateFlow<Boolean> = _isAiKeysDialogOpen.asStateFlow()

    private val _isVerifyingKeys = MutableStateFlow(false)
    val isVerifyingKeys: StateFlow<Boolean> = _isVerifyingKeys.asStateFlow()

    private val _keyVerificationErrors = MutableStateFlow<List<String>>(emptyList())
    val keyVerificationErrors: StateFlow<List<String>> = _keyVerificationErrors.asStateFlow()

    private val _providerAuthStatuses = MutableStateFlow(
        MultiModelAiClient.currentProviderAuthStatuses()
    )
    val providerAuthStatuses: StateFlow<List<ProviderAuthStatus>> = _providerAuthStatuses.asStateFlow()

    private val _appLanguage = MutableStateFlow(MultiModelAiClient.runtimeAppLanguage)
    val appLanguage: StateFlow<String> = _appLanguage.asStateFlow()

    // GitHub 2-Way Sync State
    private val _githubToken = MutableStateFlow("")
    val githubToken: StateFlow<String> = _githubToken.asStateFlow()

    private val _githubUsername = MutableStateFlow("")
    val githubUsername: StateFlow<String> = _githubUsername.asStateFlow()

    private val _githubRepoSlug = MutableStateFlow("")
    val githubRepoSlug: StateFlow<String> = _githubRepoSlug.asStateFlow()

    private val _githubUserRepos = MutableStateFlow<List<com.example.data.remote.GitHubRepoSummary>>(emptyList())
    val githubUserRepos: StateFlow<List<com.example.data.remote.GitHubRepoSummary>> = _githubUserRepos.asStateFlow()

    private val _isGitHubBusy = MutableStateFlow(false)
    val isGitHubBusy: StateFlow<Boolean> = _isGitHubBusy.asStateFlow()

    private val _gitHubStatusMessage = MutableStateFlow<String?>(null)
    val gitHubStatusMessage: StateFlow<String?> = _gitHubStatusMessage.asStateFlow()

    // Live Pentesting & Security Audit Mode State
    private val _isLivePentestingEnabled = MutableStateFlow(false)
    val isLivePentestingEnabled: StateFlow<Boolean> = _isLivePentestingEnabled.asStateFlow()

    // Strict Force Selected Google Model State (disables auto-fallback to other Google models)
    private val _isForceSelectedGoogleModel = MutableStateFlow(false)
    val isForceSelectedGoogleModel: StateFlow<Boolean> = _isForceSelectedGoogleModel.asStateFlow()

    private var hasUserSelectedProvider = false

    init {
        viewModelScope.launch {
            MultiModelAiClient.loadSavedKeys(appContext)
            _appLanguage.value = MultiModelAiClient.runtimeAppLanguage
            refreshAiModelState(preferVerifiedDirectOnStartup = !hasUserSelectedProvider)
            val stored = com.example.data.local.ApiKeysDataStore.readCredentials(appContext)
            _githubToken.value = stored.githubToken
            _githubUsername.value = stored.githubUsername
            _githubRepoSlug.value = stored.githubRepo
            _isLivePentestingEnabled.value = stored.livePentestingEnabled
            _isForceSelectedGoogleModel.value = stored.forceSelectedGoogleModel
            MultiModelAiClient.setForceSelectedGoogleModel(stored.forceSelectedGoogleModel)
            if (stored.githubToken.isNotBlank()) {
                com.example.data.remote.GitHubSyncClient.fetchUserRepositories(stored.githubToken)
                    .onSuccess { _githubUserRepos.value = it }
            }
        }
    }

    // Active Navigation, Sidebar & Workbench Chrome State
    // Start with the Primary Side Bar and Bottom Panel collapsed so the Editor / Welcome tab has full width & height on launch;
    // tapping any Activity Bar icon or Status Bar button opens them cleanly on demand.
    private val _activeTab = MutableStateFlow(IdeActivityTab.EXPLORER)
    val activeTab: StateFlow<IdeActivityTab> = _activeTab.asStateFlow()

    private val _isSidebarVisible = MutableStateFlow(false)
    val isSidebarVisible: StateFlow<Boolean> = _isSidebarVisible.asStateFlow()

    private val _isBottomPanelVisible = MutableStateFlow(false)
    val isBottomPanelVisible: StateFlow<Boolean> = _isBottomPanelVisible.asStateFlow()

    private val _isBottomPanelMaximized = MutableStateFlow(false)
    val isBottomPanelMaximized: StateFlow<Boolean> = _isBottomPanelMaximized.asStateFlow()

    private val _activeBottomTab = MutableStateFlow(BottomPanelTab.TERMINAL)
    val activeBottomTab: StateFlow<BottomPanelTab> = _activeBottomTab.asStateFlow()

    private val _isWelcomeTabOpen = MutableStateFlow(true)
    val isWelcomeTabOpen: StateFlow<Boolean> = _isWelcomeTabOpen.asStateFlow()

    // Show Welcome tab prominently when unauthenticated, or let authenticated users switch between Welcome and Code
    private val _isWelcomeTabActive = MutableStateFlow(!isSignedIn)
    val isWelcomeTabActive: StateFlow<Boolean> = _isWelcomeTabActive.asStateFlow()

    private val _isSplitEditorActive = MutableStateFlow(false)
    val isSplitEditorActive: StateFlow<Boolean> = _isSplitEditorActive.asStateFlow()

    private val _isDiffModeActive = MutableStateFlow(false)
    val isDiffModeActive: StateFlow<Boolean> = _isDiffModeActive.asStateFlow()

    private val _isZenModeActive = MutableStateFlow(false)
    val isZenModeActive: StateFlow<Boolean> = _isZenModeActive.asStateFlow()

    private val _isCommandPaletteOpen = MutableStateFlow(false)
    val isCommandPaletteOpen: StateFlow<Boolean> = _isCommandPaletteOpen.asStateFlow()

    private val _commandPaletteInitialQuery = MutableStateFlow("> ")
    val commandPaletteInitialQuery: StateFlow<String> = _commandPaletteInitialQuery.asStateFlow()

    private val _selectedProjectId = MutableStateFlow<String?>(null)
    val selectedProjectId: StateFlow<String?> = _selectedProjectId.asStateFlow()

    private val _openFileIds = MutableStateFlow<List<String>>(emptyList())
    val openFileIds: StateFlow<List<String>> = _openFileIds.asStateFlow()

    private val _activeFileId = MutableStateFlow<String?>(null)
    val activeFileId: StateFlow<String?> = _activeFileId.asStateFlow()

    // Live unsaved buffer in the editor for zero-latency typing + debounced Firestore sync
    private val _editorBuffer = MutableStateFlow("")
    val editorBuffer: StateFlow<String> = _editorBuffer.asStateFlow()

    private val _cursorLine = MutableStateFlow(1)
    val cursorLine: StateFlow<Int> = _cursorLine.asStateFlow()

    private val _cursorColumn = MutableStateFlow(1)
    val cursorColumn: StateFlow<Int> = _cursorColumn.asStateFlow()

    private val _isDirtyBuffer = MutableStateFlow(false)
    val isDirtyBuffer: StateFlow<Boolean> = _isDirtyBuffer.asStateFlow()

    private val _isOfflineMode = MutableStateFlow(false)
    val isOfflineMode: StateFlow<Boolean> = _isOfflineMode.asStateFlow()

    private val _statusBannerMessage = MutableStateFlow<String?>(null)
    val statusBannerMessage: StateFlow<String?> = _statusBannerMessage.asStateFlow()

    private val _appCheckProbeStatus = MutableStateFlow<AppCheckProbeResult?>(null)
    val appCheckProbeStatus: StateFlow<AppCheckProbeResult?> = _appCheckProbeStatus.asStateFlow()

    // Hierarchical File Explorer Folder State
    private val _customFolders = MutableStateFlow<Set<String>>(
        setOf("src/main", "src/test", "docs")
    )
    val customFolders: StateFlow<Set<String>> = _customFolders.asStateFlow()

    private val _expandedFolders = MutableStateFlow<Set<String>>(
        setOf("src", "src/main", "src/test", "docs")
    )
    val expandedFolders: StateFlow<Set<String>> = _expandedFolders.asStateFlow()

    // Debugger, Breakpoints, Extensions, Output & Terminal State
    private val _breakpoints = MutableStateFlow<Set<Int>>(setOf(6))
    val breakpoints: StateFlow<Set<Int>> = _breakpoints.asStateFlow()

    private val _isDebugRunning = MutableStateFlow(false)
    val isDebugRunning: StateFlow<Boolean> = _isDebugRunning.asStateFlow()

    private val _installedExtensions = MutableStateFlow<Set<String>>(
        BuiltInExtensions.catalog.take(6).map { it.id }.toSet()
    )
    val installedExtensions: StateFlow<Set<String>> = _installedExtensions.asStateFlow()

    private val _outputLogs = MutableStateFlow<List<String>>(
        listOf(
            "[${nowTime()}] [Workbench] Visual Studio Code Android Workbench initialized (Dark+).",
            "[${nowTime()}] [Gemini AI] Model gemini-3.8-flash ready for inline completion & streaming chat.",
            if (isSignedIn) {
                "[${nowTime()}] [Cloud Sync] Authenticated as $currentUserId — Firestore real-time sync active."
            } else {
                "[${nowTime()}] [Accounts] Running in local preview mode. Sign in with Google on the Welcome tab to enable Cloud Sync."
            }
        )
    )
    val outputLogs: StateFlow<List<String>> = _outputLogs.asStateFlow()

    private val _debugLogs = MutableStateFlow<List<String>>(
        listOf(
            "CodePulse Debugger v1.92 ready. Set breakpoints in the gutter and press F5 / Run.",
            "Loaded symbol table for active workspace."
        )
    )
    val debugLogs: StateFlow<List<String>> = _debugLogs.asStateFlow()

    private val _terminalHistory = MutableStateFlow<List<TerminalEntry>>(
        listOf(
            TerminalEntry(
                id = "welcome_term",
                prompt = "",
                command = "",
                output = "Visual Studio Code Integrated Terminal (Android Cloud Shell)\nType 'help' for workspace commands (ls, tree, cat, grep, git status, run, ai <prompt>, clear)."
            )
        )
    )
    val terminalHistory: StateFlow<List<TerminalEntry>> = _terminalHistory.asStateFlow()

    // Local fallback files when unauthenticated so the user can test the full VS Code editor before signing in
    private val _localScratchFiles = MutableStateFlow<List<CodeFile>>(
        listOf(
            CodeFile(
                id = "local_main_kt",
                projectId = "local_workspace",
                path = "src/main/Main.kt",
                name = "Main.kt",
                language = "kotlin",
                content = """
                    package com.codepulse.studio

                    import kotlinx.coroutines.coroutineScope
                    import kotlinx.coroutines.launch

                    // Welcome to Visual Studio Code for Android!
                    // Sign in with Google on the Welcome tab to sync across devices.
                    suspend fun main() = coroutineScope {
                        val engine = CodePulseEngine(model = "gemini-3.8-flash")
                        launch {
                            val status = engine.initializeWorkspace()
                            println("VS Code Workbench status: ${'$'}status")
                        }
                    }

                    class CodePulseEngine(val model: String) {
                        fun initializeWorkspace(): String {
                            // TODO: Connect custom cloud pipeline
                            return "READY (${'$'}model)"
                        }
                    }
                """.trimIndent()
            ),
            CodeFile(
                id = "local_sync_ts",
                projectId = "local_workspace",
                path = "src/main/syncClient.ts",
                name = "syncClient.ts",
                language = "typescript",
                content = """
                    export interface SyncPacket {
                      projectId: string;
                      branch: string;
                      timestamp: number;
                    }

                    export async function pushDelta(packet: SyncPacket): Promise<boolean> {
                      console.log(`Syncing ${'$'}{packet.projectId} on ${'$'}{packet.branch}`);
                      return true;
                    }
                """.trimIndent()
            ),
            CodeFile(
                id = "local_readme_md",
                projectId = "local_workspace",
                path = "docs/README.md",
                name = "README.md",
                language = "markdown",
                content = """
                    # CodePulse Studio (VS Code for Android)
                    - Press `> Cmd` or tap the top Command Center to run VS Code commands.
                    - Sign in with Google on the `Welcome` tab to enable Cloud Firestore sync.
                """.trimIndent()
            )
        )
    )

    private val _localThemeId = MutableStateFlow("obsidian_dark")
    private val _localFontSizeSp = MutableStateFlow(13L)
    private val _localWordWrap = MutableStateFlow(false)
    private val _localShowMinimap = MutableStateFlow(true)

    // AI Completion & Generation State
    private val _inlineSuggestion = MutableStateFlow<AutoCompletionSuggestion?>(null)
    val inlineSuggestion: StateFlow<AutoCompletionSuggestion?> = _inlineSuggestion.asStateFlow()

    private val _isAutoDetecting = MutableStateFlow(false)
    val isAutoDetecting: StateFlow<Boolean> = _isAutoDetecting.asStateFlow()

    private val _aiUiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val aiUiState: StateFlow<AiUiState> = _aiUiState.asStateFlow()

    private val _isInlineAiCoderOpen = MutableStateFlow(true)
    val isInlineAiCoderOpen: StateFlow<Boolean> = _isInlineAiCoderOpen.asStateFlow()

    private val _isDirectCodingInEditor = MutableStateFlow(false)
    val isDirectCodingInEditor: StateFlow<Boolean> = _isDirectCodingInEditor.asStateFlow()

    private val _aiThinkingTrace = MutableStateFlow<String?>(null)
    val aiThinkingTrace: StateFlow<String?> = _aiThinkingTrace.asStateFlow()

    private val _aiActionStatus = MutableStateFlow<String?>(null)
    val aiActionStatus: StateFlow<String?> = _aiActionStatus.asStateFlow()

    private val _aiChatMessages = MutableStateFlow<List<AiChatTurn>>(emptyList())
    val aiChatMessages: StateFlow<List<AiChatTurn>> = _aiChatMessages.asStateFlow()

    private val _pendingAiAttachments = MutableStateFlow<List<AiAttachment>>(emptyList())
    val pendingAiAttachments: StateFlow<List<AiAttachment>> = _pendingAiAttachments.asStateFlow()

    private val _undoAiBufferSnapshot = MutableStateFlow<String?>(null)
    val undoAiBufferSnapshot: StateFlow<String?> = _undoAiBufferSnapshot.asStateFlow()

    private var saveDebounceJob: Job? = null
    private var autoCompleteJob: Job? = null
    private var hasBootstrappedStarter = false

    // 1. User Settings StateFlow (gated on isSignedIn to respect zero-trust Firestore rules)
    val userSettingsState: StateFlow<UserSettings> = (
        if (isSignedIn) {
            repository.observeUserSettings(currentUserId)
                .map { settings ->
                    settings ?: UserSettings(
                        id = currentUserId,
                        userId = currentUserId,
                        themeId = "obsidian_dark",
                        fontSizeSp = 13L,
                        tabSize = 2L,
                        autoCompleteEnabled = true,
                        wordWrap = false,
                        showMinimap = true
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing user settings", firestoreError ?: error)
                    emit(UserSettings(id = currentUserId, userId = currentUserId))
                }
        } else {
            kotlinx.coroutines.flow.combine(
                _localThemeId,
                _localFontSizeSp,
                _localWordWrap,
                _localShowMinimap
            ) { theme, font, wrap, minimap ->
                UserSettings(
                    id = "local",
                    userId = "local",
                    themeId = theme,
                    fontSizeSp = font,
                    wordWrap = wrap,
                    showMinimap = minimap
                )
            }
        }
        ).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UserSettings(id = currentUserId, userId = currentUserId)
        )

    // 2. Projects StateFlow
    val projectsState: StateFlow<DataUiState<List<Project>>> = (
        if (isSignedIn) {
            repository.observeProjects(currentUserId)
                .map<List<Project>, DataUiState<List<Project>>> { projects ->
                    if (projects.isNotEmpty() && _selectedProjectId.value == null) {
                        _selectedProjectId.value = projects.first().id
                    } else if (projects.isEmpty() && !hasBootstrappedStarter) {
                        hasBootstrappedStarter = true
                        bootstrapDefaultProject()
                    }
                    DataUiState.Success(projects)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing projects", rootError)
                    emit(DataUiState.Error(rootError.message ?: "Failed to load projects"))
                }
        } else {
            flowOf<DataUiState<List<Project>>>(
                DataUiState.Success(
                    listOf(
                        Project(
                            id = "local_workspace",
                            name = "vscode-local-preview",
                            description = "Local workspace preview (Sign in to sync with Cloud Firestore)",
                            branch = "main",
                            language = "Kotlin",
                            shareCode = "LOCAL"
                        )
                    )
                )
            )
        }
        ).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = DataUiState.Loading
        )

    // 3. Files for Selected Project
    val filesState: StateFlow<DataUiState<List<CodeFile>>> = (
        if (isSignedIn) {
            _selectedProjectId.flatMapLatest { projectId ->
                if (projectId == null) {
                    flowOf<DataUiState<List<CodeFile>>>(DataUiState.Success(emptyList()))
                } else {
                    repository.observeProjectFiles(projectId, currentUserId)
                        .map<List<CodeFile>, DataUiState<List<CodeFile>>> { files ->
                            handleIncomingFilesList(files)
                            DataUiState.Success(files)
                        }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            val rootError = firestoreError ?: error
                            Log.w(TAG, "Error observing files", rootError)
                            emit(DataUiState.Error(rootError.message ?: "Failed to load project files"))
                        }
                }
            }
        } else {
            _localScratchFiles.map<List<CodeFile>, DataUiState<List<CodeFile>>> { files ->
                handleIncomingFilesList(files)
                DataUiState.Success(files)
            }
        }
        ).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = DataUiState.Loading
        )

    private fun handleIncomingFilesList(files: List<CodeFile>) {
        if (files.isNotEmpty()) {
            _expandedFolders.value = _expandedFolders.value + extractAllFolderPaths(
                files = files,
                customFolders = _customFolders.value
            )
            val currentActive = _activeFileId.value
            if (currentActive == null || files.none { it.id == currentActive }) {
                val firstFile = files.first()
                _activeFileId.value = firstFile.id
                _openFileIds.value = (listOf(firstFile.id) + _openFileIds.value).distinct()
                _editorBuffer.value = firstFile.content
                _cursorLine.value = firstFile.cursorLine.toInt().coerceAtLeast(1)
                _cursorColumn.value = firstFile.cursorColumn.toInt().coerceAtLeast(1)
                _isDirtyBuffer.value = false
            } else if (!_isDirtyBuffer.value && !_isDirectCodingInEditor.value) {
                val activeObj = files.find { it.id == currentActive }
                if (activeObj != null && activeObj.content != _editorBuffer.value) {
                    if (activeObj.content.isNotBlank() || _editorBuffer.value.isBlank()) {
                        _editorBuffer.value = activeObj.content
                    }
                }
            }
        }
    }

    // 4. Version Control Commits for Selected Project
    val commitsState: StateFlow<DataUiState<List<CommitRecord>>> = (
        if (isSignedIn) {
            _selectedProjectId.flatMapLatest { projectId ->
                if (projectId == null) {
                    flowOf<DataUiState<List<CommitRecord>>>(DataUiState.Success(emptyList()))
                } else {
                    repository.observeCommits(projectId, currentUserId)
                        .map<List<CommitRecord>, DataUiState<List<CommitRecord>>> { DataUiState.Success(it) }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            val rootError = firestoreError ?: error
                            Log.w(TAG, "Error observing commits", rootError)
                            emit(DataUiState.Error(rootError.message ?: "Failed to load commit history"))
                        }
                }
            }
        } else {
            flowOf<DataUiState<List<CommitRecord>>>(
                DataUiState.Success(
                    listOf(
                        CommitRecord(
                            id = "local_commit_1",
                            projectId = "local_workspace",
                            authorName = "Developer",
                            branch = "main",
                            commitHash = "a1b2c3d",
                            message = "feat: initialize VS Code Dark+ workbench",
                            summary = "3 files • 42 lines"
                        )
                    )
                )
            )
        }
        ).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = DataUiState.Loading
        )

    // 5. Real-Time Collaboration Events
    val collabEventsState: StateFlow<DataUiState<List<CollabEvent>>> = (
        if (isSignedIn) {
            _selectedProjectId.flatMapLatest { projectId ->
                if (projectId == null) {
                    flowOf<DataUiState<List<CollabEvent>>>(DataUiState.Success(emptyList()))
                } else {
                    repository.observeCollabEvents(projectId, currentUserId)
                        .map<List<CollabEvent>, DataUiState<List<CollabEvent>>> { DataUiState.Success(it) }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            val rootError = firestoreError ?: error
                            Log.w(TAG, "Error observing collab events", rootError)
                            emit(DataUiState.Error(rootError.message ?: "Failed to load collaboration stream"))
                        }
                }
            }
        } else {
            flowOf<DataUiState<List<CollabEvent>>>(DataUiState.Success(emptyList()))
        }
        ).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = DataUiState.Loading
        )

    // 6. User Custom Code Snippets Repository StateFlow
    val userSnippetsState: StateFlow<DataUiState<List<CodeSnippet>>> = (
        if (isSignedIn) {
            repository.observeUserSnippets(currentUserId)
                .map<List<CodeSnippet>, DataUiState<List<CodeSnippet>>> { DataUiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing user snippets", rootError)
                    emit(DataUiState.Error(rootError.message ?: "Failed to load user code snippets"))
                }
        } else {
            flowOf<DataUiState<List<CodeSnippet>>>(DataUiState.Success(emptyList()))
        }
        ).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = DataUiState.Loading
        )

    private fun nowTime(): String {
        return SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
    }

    private fun appendOutputLog(category: String, message: String) {
        _outputLogs.value = (_outputLogs.value + "[${nowTime()}] [$category] $message").takeLast(80)
    }

    // Workbench Chrome Controls
    fun selectActivityTab(tab: IdeActivityTab) {
        if (_activeTab.value == tab && _isSidebarVisible.value) {
            _isSidebarVisible.value = false
        } else {
            _activeTab.value = tab
            _isSidebarVisible.value = true
        }
    }

    fun toggleSidebar() {
        _isSidebarVisible.value = !_isSidebarVisible.value
    }

    fun toggleBottomPanel(targetTab: BottomPanelTab? = null) {
        if (targetTab != null) {
            if (_isBottomPanelVisible.value && _activeBottomTab.value == targetTab) {
                _isBottomPanelVisible.value = false
            } else {
                _activeBottomTab.value = targetTab
                _isBottomPanelVisible.value = true
            }
        } else {
            _isBottomPanelVisible.value = !_isBottomPanelVisible.value
        }
    }

    fun selectBottomPanelTab(tab: BottomPanelTab) {
        _activeBottomTab.value = tab
        _isBottomPanelVisible.value = true
    }

    fun toggleBottomPanelMaximize() {
        _isBottomPanelMaximized.value = !_isBottomPanelMaximized.value
    }

    fun openWelcomeTab() {
        _isWelcomeTabOpen.value = true
        _isWelcomeTabActive.value = true
    }

    fun closeWelcomeTab() {
        _isWelcomeTabOpen.value = false
        _isWelcomeTabActive.value = false
    }

    fun toggleSplitEditor() {
        _isSplitEditorActive.value = !_isSplitEditorActive.value
        appendOutputLog("Workbench", if (_isSplitEditorActive.value) "Opened Split Editor Group 2" else "Closed Split Editor Group 2")
    }

    fun toggleDiffMode() {
        _isWelcomeTabActive.value = false
        _isDiffModeActive.value = !_isDiffModeActive.value
        appendOutputLog("Git", if (_isDiffModeActive.value) "Opened Working Tree Diff Viewer" else "Closed Working Tree Diff Viewer")
    }

    fun toggleZenMode() {
        val next = !_isZenModeActive.value
        _isZenModeActive.value = next
        if (next) {
            _isSidebarVisible.value = false
            _isBottomPanelVisible.value = false
            _statusBannerMessage.value = "Zen Mode active — tap Zen button in editor tab bar or press Back to exit"
        } else {
            _isSidebarVisible.value = true
            _isBottomPanelVisible.value = true
        }
    }

    fun openCommandPalette(initialQuery: String = "> ") {
        _commandPaletteInitialQuery.value = initialQuery
        _isCommandPaletteOpen.value = true
    }

    fun closeCommandPalette() {
        _isCommandPaletteOpen.value = false
    }

    fun executePaletteCommand(
        commandId: String,
        onNewFileRequest: () -> Unit,
        onNewProjectRequest: () -> Unit,
        onQuickSnippetRequest: () -> Unit,
        activeFile: CodeFile?
    ) {
        when (commandId) {
            "toggle_sidebar" -> toggleSidebar()
            "toggle_terminal" -> toggleBottomPanel(BottomPanelTab.TERMINAL)
            "toggle_problems" -> toggleBottomPanel(BottomPanelTab.PROBLEMS)
            "split_editor" -> toggleSplitEditor()
            "toggle_diff" -> toggleDiffMode()
            "zen_mode" -> toggleZenMode()
            "new_file" -> onNewFileRequest()
            "new_project" -> onNewProjectRequest()
            "save_sync" -> saveCurrentBufferImmediately()
            "ai_complete" -> triggerAutoDetectCompletion(activeFile)
            "ai_copilot" -> {
                _activeTab.value = IdeActivityTab.AI_COPILOT
                _isSidebarVisible.value = true
            }
            "insert_snippet" -> onQuickSnippetRequest()
            "global_search" -> {
                _activeTab.value = IdeActivityTab.SEARCH
                _isSidebarVisible.value = true
            }
            "start_debug" -> toggleDebugSession(activeFile)
            "extensions" -> {
                _activeTab.value = IdeActivityTab.EXTENSIONS
                _isSidebarVisible.value = true
            }
            "theme_dark_plus" -> updateSettings(themeId = "obsidian_dark")
            "theme_monokai" -> updateSettings(themeId = "monokai_pro")
            "theme_dracula" -> updateSettings(themeId = "dracula_night")
            "theme_github" -> updateSettings(themeId = "github_dimmed")
            "theme_onedark" -> updateSettings(themeId = "cyberpunk_neon")
            "ai_model_gemini" -> selectFirstModelMatching(
                vendorFilter = { it == AiVendorGroup.GOOGLE_API || it == AiVendorGroup.GOOGLE_SSO },
                requiredVendorLabel = "Google SSO or Google AI Studio API Key"
            )
            "ai_model_claude_sonnet" -> selectFirstModelMatching(
                vendorFilter = { it == AiVendorGroup.ANTHROPIC },
                modelMatch = { it.modelId.contains("sonnet", ignoreCase = true) },
                requiredVendorLabel = "Anthropic Claude API Key"
            )
            "ai_model_claude_haiku" -> selectFirstModelMatching(
                vendorFilter = { it == AiVendorGroup.ANTHROPIC },
                modelMatch = { it.modelId.contains("haiku", ignoreCase = true) },
                requiredVendorLabel = "Anthropic Claude API Key"
            )
            "ai_model_deepseek_coder" -> selectFirstModelMatching(
                vendorFilter = { it == AiVendorGroup.DEEPSEEK },
                modelMatch = { !it.modelId.contains("reasoner", ignoreCase = true) },
                requiredVendorLabel = "DeepSeek API Key"
            )
            "ai_model_deepseek_r1" -> selectFirstModelMatching(
                vendorFilter = { it == AiVendorGroup.DEEPSEEK },
                modelMatch = { it.modelId.contains("reasoner", ignoreCase = true) },
                requiredVendorLabel = "DeepSeek API Key"
            )
            "manage_ai_keys" -> openAiKeysDialog()
            "toggle_offline" -> toggleOfflineMode()
            "open_welcome" -> openWelcomeTab()
        }
    }

    private fun selectFirstModelMatching(
        vendorFilter: (AiVendorGroup) -> Boolean,
        modelMatch: (AiProviderModel) -> Boolean = { true },
        requiredVendorLabel: String
    ) {
        val available = MultiModelAiClient.getAvailableModels(isSignedIn)
        _availableAiModels.value = available
        val matched = available.firstOrNull { vendorFilter(it.vendor) && modelMatch(it) }
            ?: available.firstOrNull { vendorFilter(it.vendor) }
        if (matched != null) {
            selectAiProvider(matched)
        } else {
            openAiKeysDialog()
            _statusBannerMessage.value = "Authenticate $requiredVendorLabel first."
        }
    }

    fun selectAiProvider(provider: AiProviderModel) {
        val currentAvailable = MultiModelAiClient.getAvailableModels(isSignedIn)
        _availableAiModels.value = currentAvailable
        if (currentAvailable.none { it.id == provider.id }) {
            openAiKeysDialog()
            _statusBannerMessage.value = "Connect & verify your ${provider.vendor.displayName} credentials first."
            return
        }
        hasUserSelectedProvider = true
        _selectedAiProvider.value = provider
        appendOutputLog("AI Copilot", "Switched active AI model to ${provider.displayName} (${provider.modelId})")
    }

    fun selectThinkingLevel(level: AiThinkingLevel) {
        _selectedThinkingLevel.value = level
        appendOutputLog("AI Copilot", "Set AI Thinking Level to ${level.label} (${level.budgetTokens} tokens)")
    }

    fun openAiKeysDialog() {
        _keyVerificationErrors.value = emptyList()
        _isAiKeysDialogOpen.value = true
    }

    fun closeAiKeysDialog() {
        if (!_isVerifyingKeys.value) {
            _keyVerificationErrors.value = emptyList()
            _isAiKeysDialogOpen.value = false
        }
    }

    fun verifyAndSaveAiProviderKeys(
        context: Context,
        googleKey: String,
        anthropicKey: String,
        deepSeekKey: String,
        anthropicBaseUrl: String = MultiModelAiClient.runtimeAnthropicBaseUrl
    ) {
        if (_isVerifyingKeys.value) return
        viewModelScope.launch {
            _isVerifyingKeys.value = true
            _keyVerificationErrors.value = emptyList()
            try {
                val result = MultiModelAiClient.verifyAndSaveCredentials(
                    context = context,
                    googleKeyInput = googleKey,
                    anthropicKeyInput = anthropicKey,
                    deepSeekKeyInput = deepSeekKey,
                    anthropicBaseUrlInput = anthropicBaseUrl
                )
                _providerAuthStatuses.value = result.providerStatuses

                val updatedModels = MultiModelAiClient.getAvailableModels(isSignedIn)
                _availableAiModels.value = updatedModels

                val newlyVerifiedVendor = result.newlyVerifiedVendor
                val currentSelected = _selectedAiProvider.value
                _selectedAiProvider.value = when {
                    newlyVerifiedVendor != null -> {
                        updatedModels.firstOrNull { it.vendor == newlyVerifiedVendor } ?: updatedModels.firstOrNull()
                    }
                    currentSelected != null && updatedModels.any { it.id == currentSelected.id } -> currentSelected
                    else -> updatedModels.firstOrNull()
                }

                if (result.allRequestedSucceeded) {
                    _isAiKeysDialogOpen.value = false
                    val activeName = _selectedAiProvider.value?.displayName ?: "None"
                    _statusBannerMessage.value = if (updatedModels.isEmpty()) {
                        "Disconnected API keys — 0 models active."
                    } else {
                        "✓ Authenticated ${updatedModels.size} live models — Active: $activeName"
                    }
                    appendOutputLog(
                        "AI Auth",
                        "Verified live provider models (${updatedModels.size}): ${updatedModels.joinToString { it.modelId }}"
                    )
                } else {
                    _keyVerificationErrors.value = result.errorMessages
                    appendOutputLog("AI Auth", "Verification rejected: ${result.errorMessages.joinToString(" | ")}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Network error during credential verification"
                _keyVerificationErrors.value = listOf(msg)
                appendOutputLog("AI Auth", "Verification failed: $msg")
            } finally {
                _isVerifyingKeys.value = false
            }
        }
    }

    private fun refreshAiModelState(
        preferredVendor: AiVendorGroup? = null,
        preferVerifiedDirectOnStartup: Boolean = false
    ) {
        val updatedModels = MultiModelAiClient.getAvailableModels(isSignedIn)
        _availableAiModels.value = updatedModels
        _providerAuthStatuses.value = MultiModelAiClient.currentProviderAuthStatuses()
        val currentSelected = _selectedAiProvider.value
        _selectedAiProvider.value = when {
            preferredVendor != null -> {
                updatedModels.firstOrNull { it.vendor == preferredVendor && it.modelId.contains("flash", ignoreCase = true) }
                    ?: updatedModels.firstOrNull { it.vendor == preferredVendor }
                    ?: updatedModels.firstOrNull()
            }
            preferVerifiedDirectOnStartup -> {
                updatedModels.firstOrNull { it.vendor == AiVendorGroup.GOOGLE_API && it.modelId.contains("flash", ignoreCase = true) }
                    ?: updatedModels.firstOrNull { it.vendor == AiVendorGroup.GOOGLE_API }
                    ?: updatedModels.firstOrNull { it.vendor != AiVendorGroup.GOOGLE_SSO }
                    ?: updatedModels.firstOrNull { it.modelId.equals("gemini-3.8-flash", ignoreCase = true) }
                    ?: updatedModels.firstOrNull { it.modelId.contains("flash", ignoreCase = true) }
                    ?: updatedModels.firstOrNull()
            }
            currentSelected != null && updatedModels.any { it.id == currentSelected.id } -> currentSelected
            else -> updatedModels.firstOrNull { it.modelId.equals("gemini-3.8-flash", ignoreCase = true) }
                ?: updatedModels.firstOrNull()
        }
    }

    fun verifyAndSaveSingleProviderKey(
        vendor: AiVendorGroup,
        rawKey: String,
        rawBaseUrl: String = ""
    ) {
        if (_isVerifyingKeys.value) return
        viewModelScope.launch {
            _isVerifyingKeys.value = true
            _keyVerificationErrors.value = emptyList()
            try {
                val result = when (vendor) {
                    AiVendorGroup.ANTHROPIC -> MultiModelAiClient.verifyAndSaveSingleAnthropicKey(
                        context = appContext,
                        rawKey = rawKey,
                        rawBaseUrl = rawBaseUrl
                    )
                    AiVendorGroup.DEEPSEEK -> MultiModelAiClient.verifyAndSaveSingleDeepSeekKey(appContext, rawKey)
                    AiVendorGroup.GOOGLE_API -> MultiModelAiClient.verifyAndSaveSingleGoogleKey(appContext, rawKey)
                    AiVendorGroup.GOOGLE_SSO -> Result.failure(IllegalArgumentException("Use Google Sign-In for Google SSO"))
                }
                result.onSuccess { models ->
                    refreshAiModelState(preferredVendor = vendor)
                    _statusBannerMessage.value = "✓ Saved & verified ${vendor.displayName} (${models.size} models) in DataStore"
                    appendOutputLog(
                        "AI Auth",
                        "Saved & verified ${vendor.displayName} in DataStore (${models.size} models)"
                    )
                }.onFailure { err ->
                    val msg = err.message ?: "${vendor.displayName} verification failed"
                    _keyVerificationErrors.value = listOf(msg)
                    appendOutputLog("AI Auth", "Settings verification rejected: $msg")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Network error during credential verification"
                _keyVerificationErrors.value = listOf(msg)
                appendOutputLog("AI Auth", "Verification failed: $msg")
            } finally {
                _isVerifyingKeys.value = false
            }
        }
    }

    fun clearProviderKey(vendor: AiVendorGroup) {
        if (_isVerifyingKeys.value) return
        viewModelScope.launch {
            _keyVerificationErrors.value = emptyList()
            when (vendor) {
                AiVendorGroup.ANTHROPIC -> MultiModelAiClient.clearAnthropicAuth(appContext)
                AiVendorGroup.DEEPSEEK -> MultiModelAiClient.clearDeepSeekAuth(appContext)
                AiVendorGroup.GOOGLE_API -> MultiModelAiClient.clearGoogleAuth(appContext)
                AiVendorGroup.GOOGLE_SSO -> Unit
            }
            refreshAiModelState()
            _statusBannerMessage.value = "Cleared ${vendor.displayName} key from DataStore"
            appendOutputLog("AI Auth", "Cleared ${vendor.displayName} credentials from DataStore")
        }
    }

    fun setAppLanguage(context: Context, languageCode: String) {
        val clean = if (languageCode.lowercase().startsWith("ar")) "ar" else "en"
        _appLanguage.value = clean
        viewModelScope.launch {
            MultiModelAiClient.setAppLanguage(context, clean)
        }
        _statusBannerMessage.value = if (clean == "ar") {
            "تم تغيير لغة التطبيق إلى العربية"
        } else {
            "Switched app display language to English"
        }
    }

    fun setLivePentestingEnabled(enabled: Boolean) {
        _isLivePentestingEnabled.value = enabled
        viewModelScope.launch {
            com.example.data.local.ApiKeysDataStore.saveLivePentestingMode(appContext, enabled)
        }
        val msg = if (_appLanguage.value == "ar") {
            if (enabled) {
                "🛡️ تم تفعيل وضع الاختبار الأمني الحي (Live Pentesting Mode) لجميع نماذج الذكاء الاصطناعي"
            } else {
                "🛡️ تم إيقاف وضع الاختبار الأمني الحي (Live Pentesting Mode)"
            }
        } else {
            if (enabled) {
                "🛡️ Live Pentesting & Security Audit Mode ENABLED for all AI models"
            } else {
                "🛡️ Live Pentesting & Security Audit Mode DISABLED"
            }
        }
        _statusBannerMessage.value = msg
        appendOutputLog("Security Auditor", msg)
    }

    fun setForceSelectedGoogleModel(enabled: Boolean) {
        _isForceSelectedGoogleModel.value = enabled
        MultiModelAiClient.setForceSelectedGoogleModel(enabled)
        viewModelScope.launch {
            com.example.data.local.ApiKeysDataStore.saveForceSelectedGoogleModel(appContext, enabled)
        }
        val msg = if (_appLanguage.value == "ar") {
            if (enabled) {
                "🔒 تم تفعيل إجبار استخدام نموذج Google المحدد فقط (منع التحويل التلقائي)"
            } else {
                "🔓 تم إيقاف قفل نموذج Google (السماح بالتحويل التلقائي عند تعذر النموذج)"
            }
        } else {
            if (enabled) {
                "🔒 Force Selected Google Model ENABLED (auto-fallback disabled)"
            } else {
                "🔓 Force Selected Google Model DISABLED (auto-fallback allowed)"
            }
        }
        _statusBannerMessage.value = msg
        appendOutputLog("AI Routing", msg)
    }

    fun launchWebsitePentestAudit(targetUrl: String, activeFile: CodeFile?) {
        val raw = targetUrl.trim()
        if (raw.isBlank()) {
            _statusBannerMessage.value = if (_appLanguage.value == "ar") {
                "أدخل رابط موقع إلكتروني صالحاً (مثال: https://example.com)"
            } else {
                "Enter a valid website URL (e.g. https://example.com) to audit."
            }
            return
        }
        val normalizedUrl = if (raw.startsWith("http://", ignoreCase = true) ||
            raw.startsWith("https://", ignoreCase = true)
        ) {
            raw
        } else {
            "https://$raw"
        }
        if (!_isLivePentestingEnabled.value) {
            setLivePentestingEnabled(true)
        }
        selectActivityTab(IdeActivityTab.AI_COPILOT)
        val prompt = if (_appLanguage.value == "ar") {
            "نفذ فحصاً أمنياً حياً للموقع $normalizedUrl عبر <agent_security_scan>[\"$normalizedUrl\"]</agent_security_scan>، واعرض حالة شهادة TLS ورؤوس الأمان (HSTS, CSP, X-Frame-Options) وملفات تعريف الارتباط وCORS والمحتوى المختلط وsecurity.txt مع توصيات الإصلاح الدفاعية."
        } else {
            "Run a live non-intrusive website security audit (<agent_security_scan>[\"$normalizedUrl\"]</agent_security_scan>) on $normalizedUrl. Inspect TLS certificate validity, OWASP HTTP security headers (HSTS, CSP, X-Frame-Options, Referrer-Policy, Permissions-Policy), Set-Cookie flags, CORS policy, passive HTML mixed content / SRI / leaked secrets, and security.txt, then provide prioritized defensive remediation guidance."
        }
        executeWorkspaceAgentTurn(
            instruction = prompt,
            activeFile = activeFile,
            isInlineEditorMode = false
        )
    }

    fun cycleAiProvider() {
        val entries = _availableAiModels.value
        if (entries.isEmpty()) {
            openAiKeysDialog()
            return
        }
        val currentIdx = entries.indexOfFirst { it.id == _selectedAiProvider.value?.id }
        val nextIdx = if (currentIdx < 0) 0 else (currentIdx + 1) % entries.size
        selectAiProvider(entries[nextIdx])
    }

    fun clearStatusBanner() {
        _statusBannerMessage.value = null
    }

    private fun bootstrapDefaultProject() {
        if (!isSignedIn) return
        viewModelScope.launch {
            repository.createProject(
                name = "CodePulse Cloud Core",
                description = "Cross-device Kotlin & AI synchronization workspace",
                language = "Kotlin",
                branch = "main",
                seedStarterFiles = true
            ).onSuccess { projectId ->
                _selectedProjectId.value = projectId
                appendOutputLog("Cloud Sync", "Provisioned default cloud workspace 'CodePulse Cloud Core'")
            }
        }
    }

    fun selectProject(projectId: String) {
        if (_selectedProjectId.value == projectId) {
            _isWelcomeTabActive.value = false
            return
        }
        saveCurrentBufferImmediately()
        _selectedProjectId.value = projectId
        _openFileIds.value = emptyList()
        _activeFileId.value = null
        _inlineSuggestion.value = null
        _isWelcomeTabActive.value = false
        appendOutputLog("Workspace", "Switched active project to ID $projectId")
    }

    fun openFile(file: CodeFile, targetLine: Int? = null) {
        saveCurrentBufferImmediately()
        _isWelcomeTabActive.value = false
        _activeFileId.value = file.id
        if (!_openFileIds.value.contains(file.id)) {
            _openFileIds.value = _openFileIds.value + file.id
        }
        _editorBuffer.value = file.content
        _cursorLine.value = (targetLine ?: file.cursorLine.toInt()).coerceAtLeast(1)
        _cursorColumn.value = file.cursorColumn.toInt().coerceAtLeast(1)
        _isDirtyBuffer.value = false
        _inlineSuggestion.value = null
    }

    fun jumpToLine(line: Int) {
        _isWelcomeTabActive.value = false
        _cursorLine.value = line.coerceAtLeast(1)
        _cursorColumn.value = 1
        _statusBannerMessage.value = "Jumped cursor to Ln ${_cursorLine.value}"
    }

    fun closeFileTab(fileId: String, allFiles: List<CodeFile>) {
        saveCurrentBufferImmediately()
        val updatedTabs = _openFileIds.value.filterNot { it == fileId }
        _openFileIds.value = updatedTabs
        if (_activeFileId.value == fileId) {
            val nextId = updatedTabs.lastOrNull() ?: allFiles.firstOrNull { it.id != fileId }?.id
            _activeFileId.value = nextId
            val nextFile = allFiles.find { it.id == nextId }
            _editorBuffer.value = nextFile?.content.orEmpty()
            _isDirtyBuffer.value = false
            if (nextId == null) {
                _isWelcomeTabOpen.value = true
                _isWelcomeTabActive.value = true
            }
        }
    }

    fun onEditorTextChanged(newText: String, cursorLine: Int, cursorCol: Int, activeFile: CodeFile?) {
        _editorBuffer.value = newText
        _cursorLine.value = cursorLine.coerceAtLeast(1)
        _cursorColumn.value = cursorCol.coerceAtLeast(1)
        _isDirtyBuffer.value = true

        if (activeFile != null) {
            if (!isSignedIn) {
                _localScratchFiles.value = _localScratchFiles.value.map {
                    if (it.id == activeFile.id) it.copy(content = newText) else it
                }
                _isDirtyBuffer.value = false
                return
            }
            saveDebounceJob?.cancel()
            saveDebounceJob = viewModelScope.launch {
                delay(700L)
                repository.updateCodeFile(
                    file = activeFile,
                    newContent = newText,
                    cursorLine = _cursorLine.value,
                    cursorColumn = _cursorColumn.value
                ).onSuccess {
                    _isDirtyBuffer.value = false
                }
            }
        }
    }

    fun insertSymbolOrSnippetAtCursor(snippet: String, activeFile: CodeFile?) {
        val current = _editorBuffer.value
        val lines = current.lines().toMutableList()
        val targetLineIdx = (_cursorLine.value - 1).coerceIn(0, (lines.size - 1).coerceAtLeast(0))
        val updatedText = if (lines.isEmpty()) {
            snippet
        } else {
            val line = lines[targetLineIdx]
            val colIdx = (_cursorColumn.value - 1).coerceIn(0, line.length)
            val newLine = line.substring(0, colIdx) + snippet + line.substring(colIdx)
            lines[targetLineIdx] = newLine
            lines.joinToString("\n")
        }
        onEditorTextChanged(
            newText = updatedText,
            cursorLine = _cursorLine.value,
            cursorCol = _cursorColumn.value + snippet.length,
            activeFile = activeFile
        )
    }

    fun saveCurrentBufferImmediately() {
        saveDebounceJob?.cancel()
        val files = (filesState.value as? DataUiState.Success)?.data ?: return
        val activeFile = files.find { it.id == _activeFileId.value } ?: return
        if (!_isDirtyBuffer.value && activeFile.content == _editorBuffer.value) return
        val contentToSave = _editorBuffer.value
        val line = _cursorLine.value
        val col = _cursorColumn.value

        if (!isSignedIn) {
            _localScratchFiles.value = _localScratchFiles.value.map {
                if (it.id == activeFile.id) it.copy(content = contentToSave) else it
            }
            _isDirtyBuffer.value = false
            _statusBannerMessage.value = "Saved ${activeFile.name} to local buffer (Sign in on Welcome tab for Cloud Sync)"
            return
        }

        viewModelScope.launch {
            repository.updateCodeFile(activeFile, contentToSave, line, col).onSuccess {
                _isDirtyBuffer.value = false
                appendOutputLog("Cloud Sync", "Synchronized ${activeFile.path} to Firestore")
                _statusBannerMessage.value = if (_isOfflineMode.value) {
                    "Saved to local offline cache (${activeFile.name}) — will sync when online"
                } else {
                    "Synced ${activeFile.name} to cloud workspace"
                }
            }
        }
    }

    // Global Search & Replace Across All Workspace Files
    fun replaceAllInWorkspace(
        searchQuery: String,
        replaceWith: String,
        matchCase: Boolean,
        allFiles: List<CodeFile>,
        activeFile: CodeFile?
    ) {
        if (searchQuery.isBlank()) return
        var replacedFilesCount = 0
        viewModelScope.launch {
            for (file in allFiles) {
                val source = if (file.id == activeFile?.id) _editorBuffer.value else file.content
                if (source.contains(searchQuery, ignoreCase = !matchCase)) {
                    val updated = source.replace(searchQuery, replaceWith, ignoreCase = !matchCase)
                    replacedFilesCount++
                    if (file.id == activeFile?.id) {
                        _editorBuffer.value = updated
                    }
                    if (isSignedIn) {
                        repository.updateCodeFile(
                            file = file,
                            newContent = updated,
                            cursorLine = file.cursorLine.toInt(),
                            cursorColumn = file.cursorColumn.toInt()
                        )
                    } else {
                        _localScratchFiles.value = _localScratchFiles.value.map {
                            if (it.id == file.id) it.copy(content = updated) else it
                        }
                    }
                }
            }
            appendOutputLog("Search", "Replaced '$searchQuery' with '$replaceWith' across $replacedFilesCount files.")
            _statusBannerMessage.value = "Replaced occurrences across $replacedFilesCount workspace files"
        }
    }

    // Debugger, Breakpoints, Terminal & Extensions
    fun toggleBreakpoint(line: Int) {
        val current = _breakpoints.value
        _breakpoints.value = if (current.contains(line)) current - line else current + line
    }

    fun toggleDebugSession(activeFile: CodeFile?) {
        val next = !_isDebugRunning.value
        _isDebugRunning.value = next
        _activeBottomTab.value = BottomPanelTab.DEBUG_CONSOLE
        _isBottomPanelVisible.value = true
        if (next) {
            val fileName = activeFile?.name ?: "Main.kt"
            val language = activeFile?.language ?: "kotlin"
            val code = _editorBuffer.value
            val hitLine = _breakpoints.value.minOrNull()
            _debugLogs.value = _debugLogs.value + listOfNotNull(
                "[${nowTime()}] ▶ Running '$fileName' ($language) via CodePulse Sandbox...",
                hitLine?.let { "[${nowTime()}] Breakpoint registered at $fileName:Ln $it" }
            )
            appendOutputLog("Runner", "Executing $fileName ($language)...")
            viewModelScope.launch {
                val res = com.example.data.remote.CodeExecutionEngine.executeCode(
                    code = code,
                    language = language,
                    fileName = fileName
                )
                val outLines = buildList {
                    add("[${nowTime()}] Compiler: ${res.compilerName} (${res.durationMs}ms)")
                    if (res.stdout.isNotBlank()) {
                        res.stdout.lines().forEach { add("  $it") }
                    }
                    if (res.stderr.isNotBlank()) {
                        res.stderr.lines().forEach { add("  ⚠ $it") }
                    }
                    add("[${nowTime()}] Process finished with exit code ${res.exitCode}.")
                }
                _debugLogs.value = _debugLogs.value + outLines
                appendOutputLog(
                    "Runner",
                    "Finished $fileName [exit=${res.exitCode}, ${res.durationMs}ms]: ${res.stdout.lines().firstOrNull().orEmpty()}"
                )
                _isDebugRunning.value = false
            }
        } else {
            _debugLogs.value = _debugLogs.value + "[${nowTime()}] Execution stopped by user."
            appendOutputLog("Debugger", "Stopped execution session.")
        }
    }

    fun evaluateDebugExpression(expression: String, activeFile: CodeFile?) {
        val result = when {
            expression == "cursorLine" -> _cursorLine.value.toString()
            expression == "activeFile" -> "\"${activeFile?.path ?: "Welcome"}\""
            expression.contains("+") -> {
                val parts = expression.split("+").map { it.trim().toIntOrNull() }
                if (parts.size == 2 && parts[0] != null && parts[1] != null) {
                    (parts[0]!! + parts[1]!!).toString()
                } else {
                    "\"${expression.replace("+", "")}\""
                }
            }
            else -> "\"Evaluated($expression) => OK (${_editorBuffer.value.lines().size} lines in frame)\""
        }
        _debugLogs.value = _debugLogs.value + listOf(
            "> $expression",
            "← $result"
        )
    }

    fun toggleExtension(ext: VsCodeExtension) {
        val current = _installedExtensions.value
        val installing = !current.contains(ext.id)
        _installedExtensions.value = if (installing) current + ext.id else current - ext.id
        val verb = if (installing) "Enabled" else "Disabled"
        appendOutputLog("Extensions", "$verb extension '${ext.name}' (${ext.id} ${ext.version})")
        _statusBannerMessage.value = "$verb VS Code extension: ${ext.name}"
    }

    fun clearActiveBottomPanel() {
        when (_activeBottomTab.value) {
            BottomPanelTab.TERMINAL -> _terminalHistory.value = emptyList()
            BottomPanelTab.OUTPUT -> _outputLogs.value = emptyList()
            BottomPanelTab.DEBUG_CONSOLE -> _debugLogs.value = emptyList()
            BottomPanelTab.PROBLEMS -> {
                _statusBannerMessage.value = "Problems view reflects live static syntax diagnostics"
            }
        }
    }

    fun runActiveCodeInTerminal(project: Project?, allFiles: List<CodeFile>, activeFile: CodeFile?) {
        _activeBottomTab.value = BottomPanelTab.TERMINAL
        _isBottomPanelVisible.value = true
        runTerminalCommand("run", project, allFiles, activeFile)
    }

    fun runTerminalCommand(
        rawCommand: String,
        project: Project?,
        allFiles: List<CodeFile>,
        activeFile: CodeFile?
    ) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return
        val branch = project?.branch ?: "main"
        val prompt = "vscode@android:($branch)\$"

        if (cmd.equals("clear", ignoreCase = true)) {
            _terminalHistory.value = emptyList()
            return
        }

        val parts = cmd.split(Regex("\\s+"))
        val head = parts.first().lowercase()
        val arg = parts.drop(1).joinToString(" ")

        val outputText: String
        var isErr = false

        when (head) {
            "help" -> {
                outputText = """
                    Available VS Code Workspace Terminal Commands:
                      claude auth <key-or-curl-url>        Live-verify & save Anthropic / Proxy key
                      claude /doctor                       Probe active Anthropic endpoint & list models
                      claude logout                        Disconnect saved Anthropic credentials
                      claude -p "<prompt>"                 Send prompt to verified Claude model
                      curl -fsSL "<url>?key=..." | bash    Auto-extract Anthropic proxy URL & key cleanly
                      ls [-la]                             List all files in active workspace
                      tree                                 Print hierarchical directory & file tree
                      cat <file>                           Print contents of a workspace file
                      grep <pattern>                       Search for pattern across all project files
                      git status | git log | git branch    Inspect Git repository status
                      run                                  Compile & execute active editor buffer (${activeFile?.name ?: "Main.kt"})
                      ai <prompt>                          Send quick prompt to active AI Copilot
                      whoami                               Display authenticated Google SSO / UID status
                      clear                                Clear terminal scrollback
                """.trimIndent()
            }
            "curl" -> {
                val parsed = MultiModelAiClient.parseAnthropicCredentialInput(cmd)
                if (parsed.apiKey.isNotBlank() && cmd.contains("key=", ignoreCase = true)) {
                    _terminalHistory.value = _terminalHistory.value + TerminalEntry(
                        id = UUID.randomUUID().toString(),
                        prompt = prompt,
                        command = "curl ... (Anthropic Proxy Bridge)",
                        output = "Extracted gateway ${parsed.baseUrl} — verifying API key live over HTTPS (Android does not execute bash scripts directly)…",
                        isError = false
                    )
                    viewModelScope.launch {
                        val res = MultiModelAiClient.verifyAndSaveSingleAnthropicKey(
                            context = appContext,
                            rawKey = parsed.apiKey,
                            rawBaseUrl = parsed.baseUrl
                        )
                        res.onSuccess { models ->
                            refreshAiModelState(preferredVendor = AiVendorGroup.ANTHROPIC)
                            _statusBannerMessage.value = "✓ Connected ${parsed.baseUrl} (${models.size} Claude models)"
                            _terminalHistory.value = _terminalHistory.value + TerminalEntry(
                                id = UUID.randomUUID().toString(),
                                prompt = prompt,
                                command = "",
                                output = "✓ Authenticated with ${parsed.baseUrl}!\n  • Active Model: ${models.first().displayName} (${models.first().modelId})\n  • Models (${models.size}): ${models.joinToString { it.modelId }}",
                                isError = false
                            )
                        }.onFailure { err ->
                            _terminalHistory.value = _terminalHistory.value + TerminalEntry(
                                id = UUID.randomUUID().toString(),
                                prompt = prompt,
                                command = "",
                                output = "✗ Proxy authentication rejected: ${err.message ?: "Invalid key"}",
                                isError = true
                            )
                        }
                    }
                    return
                } else {
                    isErr = true
                    outputText = "curl: Shell pipe execution (`| bash`) is blocked on Android. To activate a Claude proxy gateway, paste the full `curl -fsSL \"https://.../install.sh?key=...\"` command here or in Settings -> Anthropic Claude."
                }
            }
            "npm" -> {
                isErr = true
                outputText = buildString {
                    appendLine("npm: Node.js global package installation ('npm install -g @anthropic-ai/claude-code') cannot execute natively inside an Android APK sandbox.")
                    appendLine("How to connect your real Claude account on Android:")
                    appendLine("  1. On desktop/Termux, run 'claude setup-token' OR use a Console / Proxy API key")
                    appendLine("  2. Run here:  claude auth <sk-ant-... or https://.../install.sh?key=...>")
                    append("     (or open Settings / Manage AI Accounts to set Key + optional Base URL)")
                }
            }
            "claude" -> {
                val sub = parts.getOrNull(1)?.lowercase().orEmpty()
                val activeBaseUrl = MultiModelAiClient.effectiveAnthropicBaseUrl()
                when {
                    sub.isEmpty() || sub == "/help" || sub == "--help" || sub == "-h" -> {
                        val claudeModels = MultiModelAiClient.runtimeAnthropicModels
                        outputText = """
                            Claude Authentication Bridge (Android)
                            Status: ${if (MultiModelAiClient.hasAnthropicApiKey()) "✓ Verified (${claudeModels.size} live models via $activeBaseUrl)" else "Not authenticated"}
                            Commands:
                              claude auth <key-or-url>             Verify key/token or gateway URL live
                              claude auth <key> --base-url <url>   Verify against custom Anthropic gateway
                              claude /doctor                       Run live HTTPS health & model check
                              claude logout                        Remove saved Anthropic credentials
                              claude -p "<prompt>"                 Run prompt using verified Claude model
                        """.trimIndent()
                    }
                    sub == "install" || sub == "login" -> {
                        isErr = true
                        outputText = buildString {
                            appendLine("Desktop/Termux Notice: Browser OAuth login and 'npm i -g @anthropic-ai/claude-code' require Node.js 22+ on Desktop or Termux.")
                            appendLine("To authenticate your real Claude account or proxy gateway inside this Android IDE:")
                            appendLine("  • Console/OAuth: claude auth <sk-ant-api03-... or sk-ant-oat01-...>")
                            append("  • Proxy Gateway: claude auth <sk-...> --base-url https://api.mwapi.dev")
                        }
                    }
                    sub == "logout" -> {
                        viewModelScope.launch {
                            MultiModelAiClient.clearAnthropicAuth(appContext)
                            refreshAiModelState()
                        }
                        outputText = "✓ Cleared Anthropic credentials from DataStore and removed Claude models from active session."
                        _statusBannerMessage.value = "Disconnected Anthropic Claude account"
                    }
                    sub == "/doctor" || sub == "doctor" || sub == "/status" -> {
                        _terminalHistory.value = _terminalHistory.value + TerminalEntry(
                            id = UUID.randomUUID().toString(),
                            prompt = prompt,
                            command = cmd,
                            output = "Probing $activeBaseUrl/v1/models…",
                            isError = false
                        )
                        viewModelScope.launch {
                            val probe = MultiModelAiClient.probeAnthropicHealth()
                            val report = buildString {
                                appendLine("Claude Live API Diagnostics:")
                                appendLine("  • Endpoint   : ${MultiModelAiClient.effectiveAnthropicBaseUrl()}/v1/models")
                                appendLine("  • Status     : ${if (probe.isHealthy) "✓ ${probe.details}" else "✗ ${probe.details}"}")
                                appendLine("  • Latency    : ${probe.latencyMs} ms")
                                if (probe.models.isNotEmpty()) {
                                    append("  • Live Models: ${probe.models.joinToString { it.modelId }}")
                                }
                            }
                            _terminalHistory.value = _terminalHistory.value + TerminalEntry(
                                id = UUID.randomUUID().toString(),
                                prompt = prompt,
                                command = "",
                                output = report,
                                isError = !probe.isHealthy
                            )
                        }
                        return
                    }
                    (sub == "auth") ||
                        (sub == "config" && parts.getOrNull(2)?.lowercase() == "set" && parts.getOrNull(3)?.lowercase() == "api_key") -> {
                        val rawAuthArg = if (sub == "auth") {
                            parts.drop(2).joinToString(" ").trim()
                        } else {
                            parts.drop(4).joinToString(" ").trim()
                        }
                        val baseUrlFlag = Regex("""--base-url\s+(\S+)""").find(rawAuthArg)?.groupValues?.getOrNull(1).orEmpty()
                        val cleanedArg = rawAuthArg.replace(Regex("""--base-url\s+\S+"""), "").trim()
                        val parsed = MultiModelAiClient.parseAnthropicCredentialInput(cleanedArg, baseUrlFlag)
                        if (parsed.apiKey.isBlank()) {
                            outputText = "usage: claude auth <sk-ant-... or key> [--base-url https://api.mwapi.dev]"
                            isErr = true
                        } else {
                            _terminalHistory.value = _terminalHistory.value + TerminalEntry(
                                id = UUID.randomUUID().toString(),
                                prompt = prompt,
                                command = "$head auth ***",
                                output = "Authenticating with ${parsed.baseUrl}/v1/models…",
                                isError = false
                            )
                            viewModelScope.launch {
                                val res = MultiModelAiClient.verifyAndSaveSingleAnthropicKey(
                                    context = appContext,
                                    rawKey = parsed.apiKey,
                                    rawBaseUrl = parsed.baseUrl
                                )
                                res.onSuccess { models ->
                                    refreshAiModelState(preferredVendor = AiVendorGroup.ANTHROPIC)
                                    _statusBannerMessage.value = "✓ Authenticated Anthropic (${models.size} live models)"
                                    _terminalHistory.value = _terminalHistory.value + TerminalEntry(
                                        id = UUID.randomUUID().toString(),
                                        prompt = prompt,
                                        command = "",
                                        output = "✓ Authenticated with ${parsed.baseUrl}!\n  • Active Model: ${models.first().displayName} (${models.first().modelId})\n  • Unlocked: ${models.joinToString { it.modelId }}",
                                        isError = false
                                    )
                                }.onFailure { err ->
                                    _terminalHistory.value = _terminalHistory.value + TerminalEntry(
                                        id = UUID.randomUUID().toString(),
                                        prompt = prompt,
                                        command = "",
                                        output = "✗ Verification rejected: ${err.message ?: "Invalid key"}",
                                        isError = true
                                    )
                                }
                            }
                            return
                        }
                    }
                    else -> {
                        if (!MultiModelAiClient.hasAnthropicApiKey()) {
                            outputText = "✗ Not authenticated with Anthropic. Run 'claude auth <sk-ant-...>' or verify your key in Manage AI Accounts first."
                            isErr = true
                        } else {
                            val claudeModel = MultiModelAiClient.runtimeAnthropicModels.first()
                            _selectedAiProvider.value = claudeModel
                            val cleanPrompt = arg.removePrefix("-p ").trim().removeSurrounding("\"")
                            outputText = "⚡ ${claudeModel.displayName} (${claudeModel.modelId}) executing task: \"$cleanPrompt\"…"
                            codeDirectlyInEditorWithAi(cleanPrompt, activeFile)
                        }
                    }
                }
            }
            "ls" -> {
                outputText = if (allFiles.isEmpty()) {
                    "(empty workspace)"
                } else {
                    allFiles.joinToString("\n") { f ->
                        "-rw-r--r--  1 dev  staff  ${f.content.length.toString().padStart(5)}B  ${f.path}"
                    }
                }
            }
            "tree" -> {
                val folders = extractAllFolderPaths(allFiles, _customFolders.value).sorted()
                outputText = buildString {
                    appendLine(". (${project?.name ?: "workspace"})")
                    folders.forEach { folder ->
                        val depth = folder.count { it == '/' }
                        appendLine("${"  ".repeat(depth)}├── 📁 ${folder.substringAfterLast('/')}/")
                    }
                    allFiles.sortedBy { it.path }.forEach { f ->
                        val depth = f.path.count { it == '/' }
                        appendLine("${"  ".repeat(depth)}└── 📄 ${f.path}")
                    }
                }.trimEnd()
            }
            "cat" -> {
                val target = allFiles.find {
                    it.name.equals(arg, ignoreCase = true) || it.path.equals(arg, ignoreCase = true)
                } ?: activeFile
                if (target == null) {
                    outputText = "cat: $arg: No such file in workspace"
                    isErr = true
                } else {
                    val content = if (target.id == activeFile?.id) _editorBuffer.value else target.content
                    outputText = content
                }
            }
            "grep" -> {
                if (arg.isBlank()) {
                    outputText = "usage: grep <pattern>"
                    isErr = true
                } else {
                    val matches = mutableListOf<String>()
                    allFiles.forEach { f ->
                        val content = if (f.id == activeFile?.id) _editorBuffer.value else f.content
                        content.lines().forEachIndexed { idx, line ->
                            if (line.contains(arg, ignoreCase = true)) {
                                matches.add("${f.path}:${idx + 1}: ${line.trim()}")
                            }
                        }
                    }
                    outputText = if (matches.isEmpty()) "No matches for '$arg'" else matches.joinToString("\n")
                }
            }
            "git" -> {
                when (parts.getOrNull(1)?.lowercase()) {
                    "status" -> {
                        outputText = buildString {
                            appendLine("On branch $branch")
                            appendLine(if (isSignedIn) "Your branch is synchronized with 'cloud/$branch'." else "Local workspace mode (Sign in with Google to push to cloud).")
                            if (_isDirtyBuffer.value) {
                                appendLine("Changes not staged for commit:")
                                appendLine("  modified:   ${activeFile?.path ?: "buffer"}")
                            } else {
                                appendLine("nothing to commit, working tree clean")
                            }
                        }.trimEnd()
                    }
                    "log" -> {
                        val commits = (commitsState.value as? DataUiState.Success)?.data.orEmpty()
                        outputText = if (commits.isEmpty()) {
                            "No commits yet on branch $branch."
                        } else {
                            commits.take(5).joinToString("\n\n") { c ->
                                "commit ${c.commitHash} (HEAD -> ${c.branch})\nAuthor: ${c.authorName}\n    ${c.message} (${c.summary})"
                            }
                        }
                    }
                    "branch" -> {
                        outputText = "* $branch\n  feat/ai-copilot\n  fix/offline-sync\n  dev"
                    }
                    else -> {
                        outputText = "git: supported subcommands: 'git status', 'git log', 'git branch'"
                    }
                }
            }
            "run" -> {
                val targetName = activeFile?.name ?: "Main.kt"
                val language = activeFile?.language ?: "kotlin"
                val code = _editorBuffer.value
                outputText = "> Compiling & executing $targetName ($language, ${code.lines().size} lines) in Live Sandbox..."
                viewModelScope.launch {
                    val res = com.example.data.remote.CodeExecutionEngine.executeCode(
                        code = code,
                        language = language,
                        fileName = targetName
                    )
                    val formatted = buildString {
                        appendLine("[${res.compilerName}] (${res.durationMs}ms)")
                        if (res.stdout.isNotBlank()) appendLine(res.stdout)
                        if (res.stderr.isNotBlank()) appendLine(res.stderr)
                        append("Process finished with exit code ${res.exitCode}")
                    }
                    _terminalHistory.value = _terminalHistory.value + TerminalEntry(
                        id = UUID.randomUUID().toString(),
                        prompt = prompt,
                        command = "sandbox:$targetName",
                        output = formatted,
                        isError = res.exitCode != 0
                    )
                    appendOutputLog("Runner", "Executed $targetName via ${res.compilerName} (exit=${res.exitCode}, ${res.durationMs}ms)")
                }
            }
            "whoami" -> {
                outputText = if (isSignedIn) {
                    "Authenticated Google SSO User UID: $currentUserId (Cloud Firestore Sync: ENABLED)"
                } else {
                    "local-guest (Open Welcome tab -> 'Sign in with Google' to enable Cloud Sync)"
                }
            }
            "ai" -> {
                if (arg.isBlank()) {
                    outputText = "usage: ai <prompt>"
                    isErr = true
                } else {
                    val activeModel = _selectedAiProvider.value ?: _availableAiModels.value.firstOrNull()
                    if (activeModel == null) {
                        outputText = "✗ No authenticated AI model active. Sign in with Google SSO or verify an API key first."
                        isErr = true
                        openAiKeysDialog()
                    } else {
                        outputText = "Streaming prompt '$arg' to ${activeModel.displayName} (${activeModel.modelId})... Opening Copilot panel."
                        _activeTab.value = IdeActivityTab.AI_COPILOT
                        _isSidebarVisible.value = true
                        runAiCodeStreamAction(arg, activeFile)
                    }
                }
            }
            else -> {
                outputText = "bash: $head: command not found. Type 'help' for available workspace commands."
                isErr = true
            }
        }

        _terminalHistory.value = _terminalHistory.value + TerminalEntry(
            id = UUID.randomUUID().toString(),
            prompt = prompt,
            command = cmd,
            output = outputText,
            isError = isErr
        )
    }

    // Offline Mode Control
    fun toggleOfflineMode() {
        val targetOffline = !_isOfflineMode.value
        _isOfflineMode.value = targetOffline
        viewModelScope.launch {
            try {
                if (targetOffline) {
                    firestore.disableNetwork().await()
                    appendOutputLog("Cloud Sync", "Switched to Offline Cache Mode — edits queued locally.")
                    _statusBannerMessage.value = "Offline Mode active: Editing locally with automatic cloud queue"
                } else {
                    firestore.enableNetwork().await()
                    appendOutputLog("Cloud Sync", "Restored Online Mode — flushing pending offline delta writes.")
                    _statusBannerMessage.value = "Online Mode restored: Synchronizing offline edits to cloud"
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed toggling Firestore network state", e)
            }
        }
    }

    // Project & File Actions
    fun createNewProject(name: String, description: String, language: String, branch: String) {
        if (!isSignedIn) {
            _statusBannerMessage.value = "Sign in with Google on the Welcome tab to create synced Cloud Workspaces"
            openWelcomeTab()
            return
        }
        viewModelScope.launch {
            repository.createProject(name, description, language, branch, seedStarterFiles = true)
                .onSuccess { newId ->
                    _selectedProjectId.value = newId
                    _isWelcomeTabActive.value = false
                    appendOutputLog("Workspace", "Created cloud workspace '$name' on branch '$branch'")
                    _statusBannerMessage.value = "Created workspace '$name' on branch '$branch'"
                }
                .onFailure { e ->
                    _statusBannerMessage.value = "Failed to create workspace: ${e.localizedMessage}"
                }
        }
    }

    fun createNewFile(project: Project, path: String, name: String, language: String) {
        val starterTemplate = when (language.lowercase()) {
            "python" -> "# $name\n\ndef main():\n    print(\"Ready from $name\")\n"
            "typescript" -> "// $name\n\nexport function execute(): void {\n  console.log(\"Ready from $name\");\n}\n"
            "json" -> "{\n  \"name\": \"$name\",\n  \"status\": \"active\"\n}\n"
            "markdown" -> "# $name\n\nDocumentation for ${project.name}.\n"
            else -> "package com.codepulse.workspace\n\nclass ${name.substringBefore('.').replaceFirstChar { it.uppercase() }} {\n    fun run() {\n        println(\"Executing $name\")\n    }\n}\n"
        }

        if (!isSignedIn) {
            val newLocalFile = CodeFile(
                id = "local_${UUID.randomUUID().toString().take(8)}",
                projectId = project.id,
                path = path,
                name = name,
                content = starterTemplate,
                language = language
            )
            _localScratchFiles.value = _localScratchFiles.value + newLocalFile
            openFile(newLocalFile)
            appendOutputLog("Explorer", "Created local file $path")
            return
        }

        viewModelScope.launch {
            repository.createCodeFile(project, path, name, starterTemplate, language)
                .onSuccess { fileId ->
                    _isWelcomeTabActive.value = false
                    _activeFileId.value = fileId
                    _openFileIds.value = (_openFileIds.value + fileId).distinct()
                    appendOutputLog("Explorer", "Created cloud file $path")
                    _statusBannerMessage.value = "Created file $path"
                }
                .onFailure { e ->
                    _statusBannerMessage.value = "Could not create file: ${e.localizedMessage}"
                }
        }
    }

    fun deleteFile(projectId: String, file: CodeFile, allFiles: List<CodeFile>) {
        if (!isSignedIn) {
            _localScratchFiles.value = _localScratchFiles.value.filterNot { it.id == file.id }
            closeFileTab(file.id, allFiles)
            return
        }
        viewModelScope.launch {
            repository.deleteCodeFile(projectId, file.id).onSuccess {
                closeFileTab(file.id, allFiles)
                appendOutputLog("Explorer", "Deleted file ${file.path}")
                _statusBannerMessage.value = "Deleted ${file.name}"
            }
        }
    }

    // Hierarchical Explorer Folder & File Move/Rename Actions
    fun toggleFolderExpanded(folderPath: String) {
        val current = _expandedFolders.value
        _expandedFolders.value = if (current.contains(folderPath)) {
            current - folderPath
        } else {
            current + folderPath
        }
    }

    fun expandAllFolders(allFiles: List<CodeFile>) {
        _expandedFolders.value = extractAllFolderPaths(allFiles, _customFolders.value)
    }

    fun collapseAllFolders() {
        _expandedFolders.value = emptySet()
    }

    fun createCustomFolder(folderPath: String) {
        val clean = folderPath.trim().trim('/')
        if (clean.isEmpty()) return
        _customFolders.value = _customFolders.value + clean
        val segments = clean.split('/').filter { it.isNotBlank() }
        var acc = ""
        val expanded = _expandedFolders.value.toMutableSet()
        for (seg in segments) {
            acc = if (acc.isEmpty()) seg else "$acc/$seg"
            expanded.add(acc)
        }
        _expandedFolders.value = expanded
        appendOutputLog("Explorer", "Created folder '$clean'")
        _statusBannerMessage.value = "Created workspace folder '$clean'"
    }

    fun renameOrMoveFile(file: CodeFile, newPath: String) {
        val cleanPath = newPath.trim().trim('/')
        if (cleanPath.isBlank()) return
        if (!isSignedIn) {
            val newName = cleanPath.substringAfterLast('/').ifBlank { file.name }
            _localScratchFiles.value = _localScratchFiles.value.map {
                if (it.id == file.id) it.copy(path = cleanPath, name = newName) else it
            }
            return
        }
        viewModelScope.launch {
            repository.renameOrMoveCodeFile(file, cleanPath)
                .onSuccess {
                    val parentFolder = cleanPath.substringBeforeLast('/', "")
                    if (parentFolder.isNotEmpty()) {
                        createCustomFolder(parentFolder)
                    }
                    appendOutputLog("Explorer", "Moved '${file.name}' to '$cleanPath'")
                    _statusBannerMessage.value = "Moved '${file.name}' to '$cleanPath'"
                }
                .onFailure { e ->
                    _statusBannerMessage.value = "Could not move file: ${e.localizedMessage}"
                }
        }
    }

    // Code Snippets Repository Actions
    fun createSnippet(
        title: String,
        prefix: String,
        language: String,
        category: String,
        description: String,
        code: String
    ) {
        if (!isSignedIn) {
            _statusBannerMessage.value = "Sign in with Google on the Welcome tab to save custom snippets to the cloud"
            return
        }
        viewModelScope.launch {
            repository.createCodeSnippet(
                title = title,
                prefix = prefix,
                language = language,
                category = category,
                description = description,
                code = code
            ).onSuccess {
                appendOutputLog("Snippets", "Saved snippet '$title' ($prefix) to cloud repository")
                _statusBannerMessage.value = "Saved snippet '$title' ($prefix) to cloud repository"
            }.onFailure { e ->
                _statusBannerMessage.value = "Failed saving snippet: ${e.localizedMessage}"
            }
        }
    }

    fun deleteSnippet(snippet: CodeSnippet) {
        if (snippet.isBuiltIn || !isSignedIn) return
        viewModelScope.launch {
            repository.deleteCodeSnippet(snippet.id)
                .onSuccess {
                    _statusBannerMessage.value = "Deleted custom snippet '${snippet.title}'"
                }
                .onFailure { e ->
                    _statusBannerMessage.value = "Failed deleting snippet: ${e.localizedMessage}"
                }
        }
    }

    fun insertSnippetIntoEditor(snippet: CodeSnippet, activeFile: CodeFile?) {
        _isWelcomeTabActive.value = false
        val current = _editorBuffer.value
        val lines = current.lines().toMutableList()
        val insertIndex = _cursorLine.value.coerceIn(0, lines.size)
        val updatedContent = if (current.isBlank()) {
            snippet.code
        } else {
            lines.add(insertIndex, snippet.code)
            lines.joinToString("\n")
        }
        onEditorTextChanged(
            newText = updatedContent,
            cursorLine = (insertIndex + snippet.code.lines().size).coerceAtLeast(1),
            cursorCol = 1,
            activeFile = activeFile
        )
        appendOutputLog("Snippets", "Inserted snippet '${snippet.title}' (${snippet.prefix})")
        _statusBannerMessage.value = "Inserted snippet '${snippet.title}' (${snippet.prefix}) at line ${_cursorLine.value}"
    }

    // Version Control Actions
    fun commitWorkspaceChanges(project: Project, commitMessage: String, files: List<CodeFile>) {
        saveCurrentBufferImmediately()
        if (!isSignedIn) {
            _statusBannerMessage.value = "Sign in with Google on the Welcome tab to commit snapshots to Cloud Git"
            return
        }
        viewModelScope.launch {
            repository.createCommit(project, commitMessage, files)
                .onSuccess {
                    appendOutputLog("Git", "Committed ${files.size} files to '${project.branch}': $commitMessage")
                    _statusBannerMessage.value = "Committed ${files.size} files to '${project.branch}'"
                }
                .onFailure { e ->
                    _statusBannerMessage.value = "Commit failed: ${e.localizedMessage}"
                }
        }
    }

    fun switchBranch(project: Project, newBranch: String) {
        if (!isSignedIn) {
            _statusBannerMessage.value = "Sign in with Google to switch synchronized branches"
            return
        }
        viewModelScope.launch {
            repository.switchProjectBranch(project, newBranch)
                .onSuccess {
                    appendOutputLog("Git", "Checked out branch '$newBranch'")
                    _statusBannerMessage.value = "Switched active branch to '$newBranch'"
                }
                .onFailure { e ->
                    _statusBannerMessage.value = "Branch switch failed: ${e.localizedMessage}"
                }
        }
    }

    fun restoreCommit(project: Project, commit: CommitRecord, currentFiles: List<CodeFile>) {
        if (!isSignedIn) return
        viewModelScope.launch {
            repository.restoreCommitSnapshot(project, commit, currentFiles)
                .onSuccess {
                    _isDirtyBuffer.value = false
                    appendOutputLog("Git", "Restored snapshot from commit #${commit.commitHash}")
                    _statusBannerMessage.value = "Restored workspace snapshot from commit ${commit.commitHash}"
                }
                .onFailure { e ->
                    _statusBannerMessage.value = "Snapshot restore failed: ${e.localizedMessage}"
                }
        }
    }

    // GitHub 2-Way Sync (Import/Pull from GitHub, Push/Export to GitHub, & Export Project ZIP)
    fun connectGitHubToken(rawToken: String) {
        val clean = rawToken.trim()
        if (clean.isBlank()) {
            _gitHubStatusMessage.value = if (_appLanguage.value == "ar") {
                "⚠ أدخل مفتاح GitHub Personal Access Token (ghp_... أو github_pat_...)"
            } else {
                "⚠ Enter a valid GitHub Personal Access Token (ghp_... or github_pat_...)"
            }
            return
        }
        if (_isGitHubBusy.value) return
        viewModelScope.launch {
            _isGitHubBusy.value = true
            _gitHubStatusMessage.value = if (_appLanguage.value == "ar") {
                "⏳ جاري التحقق من حساب GitHub..."
            } else {
                "⏳ Verifying GitHub account..."
            }
            com.example.data.remote.GitHubSyncClient.verifyTokenAndFetchProfile(clean)
                .onSuccess { profile ->
                    _githubToken.value = clean
                    _githubUsername.value = profile.login
                    com.example.data.local.ApiKeysDataStore.saveGitHubCredentials(
                        context = appContext,
                        token = clean,
                        username = profile.login,
                        defaultRepo = _githubRepoSlug.value
                    )
                    val repos = com.example.data.remote.GitHubSyncClient.fetchUserRepositories(clean)
                        .getOrDefault(emptyList())
                    _githubUserRepos.value = repos
                    if (_githubRepoSlug.value.isBlank() && repos.isNotEmpty()) {
                        _githubRepoSlug.value = repos.first().fullName
                    }
                    val msg = if (_appLanguage.value == "ar") {
                        "✓ متصل بحساب GitHub: @${profile.login} (${repos.size} مستودع)"
                    } else {
                        "✓ Connected to GitHub as @${profile.login} (${repos.size} repos)"
                    }
                    _gitHubStatusMessage.value = msg
                    _statusBannerMessage.value = msg
                    appendOutputLog("GitHub", msg)
                }
                .onFailure { err ->
                    val msg = "✗ ${err.localizedMessage ?: "GitHub authentication failed"}"
                    _gitHubStatusMessage.value = msg
                    _statusBannerMessage.value = msg
                    appendOutputLog("GitHub", msg)
                }
            _isGitHubBusy.value = false
        }
    }

    fun disconnectGitHubAccount() {
        viewModelScope.launch {
            com.example.data.local.ApiKeysDataStore.clearGitHubCredentials(appContext)
            _githubToken.value = ""
            _githubUsername.value = ""
            _githubUserRepos.value = emptyList()
            _gitHubStatusMessage.value = if (_appLanguage.value == "ar") {
                "تم فصل حساب GitHub"
            } else {
                "Disconnected GitHub account"
            }
        }
    }

    fun selectGitHubRepoSlug(slug: String) {
        _githubRepoSlug.value = slug.trim()
        viewModelScope.launch {
            com.example.data.local.ApiKeysDataStore.saveGitHubRepo(appContext, slug.trim())
        }
    }

    fun pullFromGitHubRepo(
        repoInput: String,
        branchInput: String,
        activeProject: Project?,
        currentFiles: List<CodeFile>
    ) {
        if (_isGitHubBusy.value) return
        saveCurrentBufferImmediately()
        val targetRepo = repoInput.trim().ifBlank { _githubRepoSlug.value }
        if (targetRepo.isBlank()) {
            _gitHubStatusMessage.value = if (_appLanguage.value == "ar") {
                "⚠ أدخل اسم المستودع مثل owner/repo أو رابط GitHub"
            } else {
                "⚠ Enter a repository like owner/repo or https://github.com/owner/repo"
            }
            return
        }
        viewModelScope.launch {
            _isGitHubBusy.value = true
            _gitHubStatusMessage.value = if (_appLanguage.value == "ar") {
                "📥 جاري جلب الملفات من GitHub ($targetRepo)..."
            } else {
                "📥 Pulling files from GitHub ($targetRepo)..."
            }
            com.example.data.remote.GitHubSyncClient.pullRepositoryFiles(
                repoInput = targetRepo,
                branchOverride = branchInput.trim(),
                token = _githubToken.value,
                defaultOwner = _githubUsername.value
            ).onSuccess { result ->
                val fullSlug = "${result.owner}/${result.repo}"
                _githubRepoSlug.value = fullSlug
                com.example.data.local.ApiKeysDataStore.saveGitHubRepo(appContext, fullSlug)

                val workingFiles = currentFiles.toMutableList()
                var firstImportedFile: CodeFile? = null

                for (pulled in result.files) {
                    val parentFolder = pulled.path.substringBeforeLast('/', "")
                    if (parentFolder.isNotBlank()) {
                        createCustomFolder(parentFolder)
                    }
                    val existing = WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(workingFiles, pulled.path)
                    if (existing != null) {
                        val updated = existing.copy(
                            content = pulled.content,
                            language = pulled.language,
                            cursorLine = 1,
                            cursorColumn = 1
                        )
                        if (!isSignedIn) {
                            _localScratchFiles.value = _localScratchFiles.value.map {
                                if (it.id == existing.id) updated else it
                            }
                        } else {
                            repository.updateCodeFile(existing, pulled.content, 1, 1)
                        }
                        val idx = workingFiles.indexOfFirst { it.id == existing.id }
                        if (idx >= 0) workingFiles[idx] = updated
                        if (firstImportedFile == null || pulled.name.equals("README.md", ignoreCase = true)) {
                            firstImportedFile = updated
                        }
                    } else {
                        if (!isSignedIn) {
                            val localFile = CodeFile(
                                id = "local_gh_${UUID.randomUUID().toString().take(8)}",
                                projectId = activeProject?.id ?: "local_default_workspace",
                                name = pulled.name,
                                path = pulled.path,
                                language = pulled.language,
                                content = pulled.content,
                                cursorLine = 1,
                                cursorColumn = 1
                            )
                            _localScratchFiles.value = _localScratchFiles.value + localFile
                            workingFiles += localFile
                            if (firstImportedFile == null || pulled.name.equals("README.md", ignoreCase = true)) {
                                firstImportedFile = localFile
                            }
                        } else if (activeProject != null) {
                            repository.createCodeFile(
                                project = activeProject,
                                name = pulled.name,
                                path = pulled.path,
                                language = pulled.language,
                                content = pulled.content
                            ).onSuccess { fileId ->
                                val created = CodeFile(
                                    id = fileId,
                                    projectId = activeProject.id,
                                    name = pulled.name,
                                    path = pulled.path,
                                    language = pulled.language,
                                    content = pulled.content
                                )
                                workingFiles += created
                                if (firstImportedFile == null || pulled.name.equals("README.md", ignoreCase = true)) {
                                    firstImportedFile = created
                                }
                            }
                        }
                    }
                }

                firstImportedFile?.let { openFile(it) }
                val msg = if (_appLanguage.value == "ar") {
                    "✓ تم جلب ${result.files.size} ملف من $fullSlug (${result.branch} @ #${result.commitSha})"
                } else {
                    "✓ Pulled ${result.files.size} files from $fullSlug (${result.branch} @ #${result.commitSha})"
                }
                _gitHubStatusMessage.value = msg
                _statusBannerMessage.value = msg
                appendOutputLog("GitHub Pull", "$msg -> ${result.htmlUrl}")
            }.onFailure { err ->
                val msg = "✗ GitHub Pull failed: ${err.localizedMessage ?: "Unknown error"}"
                _gitHubStatusMessage.value = msg
                _statusBannerMessage.value = msg
                appendOutputLog("GitHub Pull", msg)
            }
            _isGitHubBusy.value = false
        }
    }

    fun pushToGitHubRepo(
        repoInput: String,
        branchInput: String,
        commitMessage: String,
        isPrivateRepo: Boolean,
        activeProject: Project?,
        currentFiles: List<CodeFile>
    ) {
        if (_isGitHubBusy.value) return
        saveCurrentBufferImmediately()
        val targetRepo = repoInput.trim().ifBlank {
            _githubRepoSlug.value.ifBlank {
                activeProject?.name?.lowercase()?.replace(Regex("""[^a-z0-9_\-]"""), "-")?.trim('-').orEmpty()
            }
        }
        val targetBranch = branchInput.trim().ifBlank { activeProject?.branch ?: "main" }
        val activeId = _activeFileId.value
        val upToDateFiles = currentFiles.map { f ->
            if (f.id == activeId && _editorBuffer.value.isNotEmpty()) {
                f.copy(content = _editorBuffer.value)
            } else {
                f
            }
        }

        viewModelScope.launch {
            _isGitHubBusy.value = true
            _gitHubStatusMessage.value = if (_appLanguage.value == "ar") {
                "📤 جاري رفع ${upToDateFiles.size} ملف إلى GitHub ($targetRepo)..."
            } else {
                "📤 Pushing ${upToDateFiles.size} files to GitHub ($targetRepo)..."
            }
            com.example.data.remote.GitHubSyncClient.pushWorkspaceToGitHub(
                repoInput = targetRepo,
                branch = targetBranch,
                commitMessage = commitMessage,
                files = upToDateFiles,
                token = _githubToken.value,
                defaultOwner = _githubUsername.value,
                createIfMissing = true,
                isPrivate = isPrivateRepo
            ).onSuccess { res ->
                val fullSlug = "${res.owner}/${res.repo}"
                _githubRepoSlug.value = fullSlug
                com.example.data.local.ApiKeysDataStore.saveGitHubRepo(appContext, fullSlug)

                if (res.createdNewRepo && _githubToken.value.isNotBlank()) {
                    com.example.data.remote.GitHubSyncClient.fetchUserRepositories(_githubToken.value)
                        .onSuccess { _githubUserRepos.value = it }
                }
                if (isSignedIn && activeProject != null) {
                    repository.createCommit(
                        project = activeProject,
                        message = commitMessage.ifBlank { "Push to GitHub $fullSlug (${res.branch})" },
                        files = upToDateFiles
                    )
                }

                val msg = if (_appLanguage.value == "ar") {
                    "✓ تم رفع ${res.pushedFileCount} ملف إلى GitHub: $fullSlug (${res.branch} @ #${res.commitSha})"
                } else {
                    "✓ Pushed ${res.pushedFileCount} files to GitHub: $fullSlug (${res.branch} @ #${res.commitSha})"
                }
                _gitHubStatusMessage.value = msg
                _statusBannerMessage.value = msg
                appendOutputLog("GitHub Push", "$msg -> ${res.commitUrl}")
            }.onFailure { err ->
                val msg = "✗ GitHub Push failed: ${err.localizedMessage ?: "Unknown error"}"
                _gitHubStatusMessage.value = msg
                _statusBannerMessage.value = msg
                appendOutputLog("GitHub Push", msg)
            }
            _isGitHubBusy.value = false
        }
    }

    fun exportProjectAsZip(project: Project?, files: List<CodeFile>) {
        saveCurrentBufferImmediately()
        val projName = project?.name?.ifBlank { "CodePulseProject" } ?: "CodePulseProject"
        val activeId = _activeFileId.value
        val upToDateFiles = files.map { f ->
            if (f.id == activeId && _editorBuffer.value.isNotEmpty()) {
                f.copy(content = _editorBuffer.value)
            } else {
                f
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val zipBytes = com.example.data.remote.GitHubSyncClient.buildWorkspaceZipBytes(projName, upToDateFiles)
                val safeName = projName.replace(Regex("""[^a-zA-Z0-9_\-.]"""), "-").trim('-').ifBlank { "codepulse" }
                val fileName = "${safeName}-export.zip"
                val exportDir = java.io.File(appContext.cacheDir, "exports").apply { mkdirs() }
                val zipFile = java.io.File(exportDir, fileName)
                zipFile.writeBytes(zipBytes)

                // Also save to public Downloads on Android 10+ (API 29+) via MediaStore so user finds it immediately in Files/Downloads
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/zip")
                        put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = appContext.contentResolver
                    val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    if (uri != null) {
                        resolver.openOutputStream(uri)?.use { it.write(zipBytes) }
                        values.clear()
                        values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    }
                }
                fileName to zipBytes.size
            }.onSuccess { (fileName, byteSize) ->
                val kb = (byteSize / 1024).coerceAtLeast(1)
                val msg = if (_appLanguage.value == "ar") {
                    "📦 تم حفظ أرشيف المشروع في التنزيلات (Downloads): $fileName ($kb KB)"
                } else {
                    "📦 Saved project ZIP to Downloads: $fileName ($kb KB)"
                }
                _gitHubStatusMessage.value = msg
                _statusBannerMessage.value = msg
                appendOutputLog("ZIP Export", msg)
            }.onFailure { err ->
                val msg = "✗ ZIP export failed: ${err.localizedMessage}"
                _statusBannerMessage.value = msg
            }
        }
    }

    fun importProjectFromZipUri(
        uri: android.net.Uri,
        activeProject: Project?,
        currentFiles: List<CodeFile>
    ) {
        viewModelScope.launch {
            _isGitHubBusy.value = true
            _gitHubStatusMessage.value = if (_appLanguage.value == "ar") {
                "📥 جاري استيراد وفك ضغط ملف الـ ZIP إلى مساحة العمل..."
            } else {
                "📥 Extracting & importing ZIP archive into workspace..."
            }
            runCatching {
                val zipBytes = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Unable to read selected ZIP file")
                }
                val extracted = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    com.example.data.remote.GitHubSyncClient.extractWorkspaceZipBytes(zipBytes)
                }
                if (extracted.isEmpty()) {
                    throw IllegalStateException("No readable source files found inside the ZIP archive.")
                }
                val workingFiles = currentFiles.toMutableList()
                var firstFile: CodeFile? = null
                for (pulled in extracted) {
                    val parentFolder = pulled.path.substringBeforeLast('/', "")
                    if (parentFolder.isNotBlank()) {
                        createCustomFolder(parentFolder)
                    }
                    val existing = WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(workingFiles, pulled.path)
                    if (existing != null) {
                        val updated = existing.copy(content = pulled.content, language = pulled.language)
                        if (!isSignedIn) {
                            _localScratchFiles.value = _localScratchFiles.value.map {
                                if (it.id == existing.id) updated else it
                            }
                        } else {
                            repository.updateCodeFile(existing, pulled.content, 1, 1)
                        }
                        val idx = workingFiles.indexOfFirst { it.id == existing.id }
                        if (idx >= 0) workingFiles[idx] = updated
                        if (firstFile == null || pulled.name.equals("index.html", ignoreCase = true) || pulled.name.equals("README.md", ignoreCase = true)) {
                            firstFile = updated
                        }
                    } else {
                        if (!isSignedIn) {
                            val localFile = CodeFile(
                                id = "local_zip_${UUID.randomUUID().toString().take(8)}",
                                projectId = activeProject?.id ?: "local_default_workspace",
                                name = pulled.name,
                                path = pulled.path,
                                language = pulled.language,
                                content = pulled.content
                            )
                            _localScratchFiles.value = _localScratchFiles.value + localFile
                            workingFiles += localFile
                            if (firstFile == null || pulled.name.equals("index.html", ignoreCase = true) || pulled.name.equals("README.md", ignoreCase = true)) {
                                firstFile = localFile
                            }
                        } else if (activeProject != null) {
                            repository.createCodeFile(
                                project = activeProject,
                                name = pulled.name,
                                path = pulled.path,
                                language = pulled.language,
                                content = pulled.content
                            ).onSuccess { fileId ->
                                val created = CodeFile(
                                    id = fileId,
                                    projectId = activeProject.id,
                                    name = pulled.name,
                                    path = pulled.path,
                                    language = pulled.language,
                                    content = pulled.content
                                )
                                workingFiles += created
                                if (firstFile == null || pulled.name.equals("index.html", ignoreCase = true) || pulled.name.equals("README.md", ignoreCase = true)) {
                                    firstFile = created
                                }
                            }
                        }
                    }
                }
                firstFile?.let { openFile(it) }
                extracted.size
            }.onSuccess { count ->
                val msg = if (_appLanguage.value == "ar") {
                    "✓ تم استيراد $count ملف من أرشيف الـ ZIP بنجاح"
                } else {
                    "✓ Imported $count files from ZIP archive into workspace"
                }
                _gitHubStatusMessage.value = msg
                _statusBannerMessage.value = msg
                appendOutputLog("ZIP Import", msg)
            }.onFailure { err ->
                val msg = "✗ ZIP Import failed: ${err.localizedMessage}"
                _gitHubStatusMessage.value = msg
                _statusBannerMessage.value = msg
                appendOutputLog("ZIP Import", msg)
            }
            _isGitHubBusy.value = false
        }
    }

    fun compareWithGitHubRemote(
        repoInput: String,
        branchInput: String,
        currentFiles: List<CodeFile>
    ) {
        if (_isGitHubBusy.value) return
        saveCurrentBufferImmediately()
        val targetRepo = repoInput.trim().ifBlank { _githubRepoSlug.value }
        val activeId = _activeFileId.value
        val upToDateFiles = currentFiles.map { f ->
            if (f.id == activeId && _editorBuffer.value.isNotEmpty()) f.copy(content = _editorBuffer.value) else f
        }
        viewModelScope.launch {
            _isGitHubBusy.value = true
            _gitHubStatusMessage.value = if (_appLanguage.value == "ar") {
                "🔍 جاري مقارنة ملفات المشروع مع مستودع GitHub ($targetRepo)..."
            } else {
                "🔍 Comparing local workspace against GitHub ($targetRepo)..."
            }
            com.example.data.remote.GitHubSyncClient.compareWorkspaceWithGitHub(
                repoInput = targetRepo,
                branchOverride = branchInput.trim(),
                localFiles = upToDateFiles,
                token = _githubToken.value,
                defaultOwner = _githubUsername.value
            ).onSuccess { report ->
                _gitHubStatusMessage.value = report
                appendOutputLog("GitHub Diff", report)
            }.onFailure { err ->
                val msg = "✗ Remote Diff failed: ${err.localizedMessage}"
                _gitHubStatusMessage.value = msg
                appendOutputLog("GitHub Diff", msg)
            }
            _isGitHubBusy.value = false
        }
    }

    fun createGitHubPullRequest(
        repoInput: String,
        headBranch: String,
        baseBranch: String = "main",
        title: String = "",
        body: String = ""
    ) {
        if (_isGitHubBusy.value) return
        val targetRepo = repoInput.trim().ifBlank { _githubRepoSlug.value }
        viewModelScope.launch {
            _isGitHubBusy.value = true
            _gitHubStatusMessage.value = if (_appLanguage.value == "ar") {
                "🔀 جاري إنشاء طلب دمج (Pull Request) على GitHub..."
            } else {
                "🔀 Creating Pull Request on GitHub ($targetRepo)..."
            }
            com.example.data.remote.GitHubSyncClient.createPullRequest(
                repoInput = targetRepo,
                title = title.ifBlank { "Update from CodePulse Studio ($headBranch)" },
                headBranch = headBranch,
                baseBranch = baseBranch,
                body = body.ifBlank { "Created directly from CodePulse Studio Android IDE." },
                token = _githubToken.value,
                defaultOwner = _githubUsername.value
            ).onSuccess { prSummary ->
                val msg = "✓ $prSummary"
                _gitHubStatusMessage.value = msg
                _statusBannerMessage.value = msg
                appendOutputLog("GitHub PR", msg)
            }.onFailure { err ->
                val msg = "✗ Create PR failed: ${err.localizedMessage}"
                _gitHubStatusMessage.value = msg
                _statusBannerMessage.value = msg
                appendOutputLog("GitHub PR", msg)
            }
            _isGitHubBusy.value = false
        }
    }

    fun logWebPreviewConsoleMessage(level: String, message: String, lineNumber: Int) {
        appendOutputLog("WebPreview [$level:Ln $lineNumber]", message)
    }

    // Collaboration Actions
    fun addTeamCollaborator(project: Project, collaboratorUid: String, collaboratorName: String, files: List<CodeFile>) {
        if (!isSignedIn) return
        viewModelScope.launch {
            repository.addCollaboratorToProject(project, collaboratorUid, collaboratorName, files)
                .onSuccess {
                    repository.postCollabEvent(
                        project = project,
                        eventType = "presence",
                        activeFile = "",
                        lineNumber = 1,
                        message = "Added collaborator $collaboratorName ($collaboratorUid) to project"
                    )
                    _statusBannerMessage.value = "Added $collaboratorName to workspace collaborators"
                }
                .onFailure { e ->
                    _statusBannerMessage.value = "Failed adding collaborator: ${e.localizedMessage}"
                }
        }
    }

    fun postCollaborationMessage(
        project: Project,
        eventType: String,
        activeFile: String,
        lineNumber: Int,
        message: String
    ) {
        if (!isSignedIn) return
        viewModelScope.launch {
            repository.postCollabEvent(project, eventType, activeFile, lineNumber, message)
                .onSuccess {
                    _statusBannerMessage.value = "Posted $eventType to live team stream"
                }
                .onFailure { e ->
                    _statusBannerMessage.value = "Failed posting event: ${e.localizedMessage}"
                }
        }
    }

    fun toggleCollabEventStatus(event: CollabEvent) {
        if (!isSignedIn) return
        val nextStatus = if (event.status == "resolved") "open" else "resolved"
        viewModelScope.launch {
            repository.updateCollabEventStatus(event, nextStatus)
        }
    }

    // Theme & Editor Preferences
    fun updateSettings(
        themeId: String = userSettingsState.value.themeId,
        fontSizeSp: Int = userSettingsState.value.fontSizeSp.toInt(),
        tabSize: Int = userSettingsState.value.tabSize.toInt(),
        autoCompleteEnabled: Boolean = userSettingsState.value.autoCompleteEnabled,
        wordWrap: Boolean = userSettingsState.value.wordWrap,
        showMinimap: Boolean = userSettingsState.value.showMinimap
    ) {
        if (!isSignedIn) {
            _localThemeId.value = themeId
            _localFontSizeSp.value = fontSizeSp.toLong()
            _localWordWrap.value = wordWrap
            _localShowMinimap.value = showMinimap
            _statusBannerMessage.value = "Applied color theme '${IdeThemes.fromId(themeId).name}'"
            return
        }
        val current = userSettingsState.value
        viewModelScope.launch {
            repository.saveUserSettings(
                themeId = themeId,
                fontSizeSp = fontSizeSp,
                tabSize = tabSize,
                autoCompleteEnabled = autoCompleteEnabled,
                wordWrap = wordWrap,
                showMinimap = showMinimap,
                existingCreatedAt = current.createdAt
            ).onSuccess {
                appendOutputLog("Preferences", "Updated theme & editor preferences ($themeId)")
                _statusBannerMessage.value = "Synced theme & editor settings across devices"
            }
        }
    }

    fun toggleInlineAiCoder() {
        _isInlineAiCoderOpen.value = !_isInlineAiCoderOpen.value
    }

    fun clearAiActivityTrace() {
        _aiThinkingTrace.value = null
        _aiActionStatus.value = null
    }

    fun clearAiChatHistory() {
        _aiChatMessages.value = emptyList()
        _pendingAiAttachments.value = emptyList()
        _aiThinkingTrace.value = null
        _aiActionStatus.value = null
        _aiUiState.value = AiUiState.Idle
    }

    fun attachUrisToAiPrompt(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val loaded = mutableListOf<AiAttachment>()
            val errors = mutableListOf<String>()
            withContext(Dispatchers.IO) {
                for (uri in uris.take(6)) {
                    AiAttachmentReader.readFromUri(appContext, uri)
                        .onSuccess { loaded += it }
                        .onFailure { err -> errors += (err.message ?: "Failed reading file") }
                }
            }
            if (loaded.isNotEmpty()) {
                _pendingAiAttachments.value = (_pendingAiAttachments.value + loaded).takeLast(6)
                val summary = loaded.joinToString(", ") { "${it.name} (${it.sizeLabel})" }
                _statusBannerMessage.value = if (_appLanguage.value == "ar") {
                    "✓ تم إرفاق: $summary"
                } else {
                    "✓ Attached: $summary"
                }
                appendOutputLog("AI Attachments", "Attached ${loaded.size} item(s): $summary")
            }
            if (errors.isNotEmpty() && loaded.isEmpty()) {
                _statusBannerMessage.value = "⚠ ${errors.first()}"
            }
        }
    }

    fun removePendingAiAttachment(attachmentId: String) {
        _pendingAiAttachments.value = _pendingAiAttachments.value.filterNot { it.id == attachmentId }
    }

    fun clearPendingAiAttachments() {
        _pendingAiAttachments.value = emptyList()
    }

    fun importAttachmentToWorkspace(attachment: AiAttachment) {
        val textContent = attachment.extractedText
        if (textContent.isNullOrBlank()) {
            _statusBannerMessage.value = if (_appLanguage.value == "ar") {
                "هذا المرفق صورة أو ملف ثنائي — أرسله مباشرة للنموذج لقراءته"
            } else {
                "Binary/image attachment is sent directly to the AI model"
            }
            return
        }
        viewModelScope.launch {
            val projects = (projectsState.value as? DataUiState.Success)?.data.orEmpty()
            val selectedProject = projects.find { it.id == _selectedProjectId.value }
                ?: projects.firstOrNull()
                ?: Project(id = "local_default_workspace", name = "CodePulse Workspace")
            val cleanName = attachment.name.substringAfterLast('/').ifBlank { "UploadedFile.txt" }
            val targetPath = if (cleanName.contains('/')) cleanName else "src/uploaded/$cleanName"
            val lang = WorkspaceAgentProtocol.inferLanguageFromPath(targetPath)
            createCustomFolder("src/uploaded")

            val allFiles = (filesState.value as? DataUiState.Success)?.data.orEmpty()
            val existing = WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(allFiles, targetPath)
            if (existing != null) {
                openFile(existing.copy(content = textContent))
                onEditorTextChanged(textContent, 1, 1, existing)
                saveCurrentBufferImmediately()
            } else if (!isSignedIn) {
                val localFile = CodeFile(
                    id = "local_${UUID.randomUUID().toString().take(8)}",
                    projectId = selectedProject.id,
                    path = targetPath,
                    name = cleanName,
                    content = textContent,
                    language = lang
                )
                _localScratchFiles.value = _localScratchFiles.value + localFile
                openFile(localFile)
            } else {
                val newId = repository.createCodeFile(
                    project = selectedProject,
                    path = targetPath,
                    name = cleanName,
                    content = textContent,
                    language = lang
                ).getOrNull()
                if (newId != null) {
                    val created = CodeFile(
                        id = newId,
                        projectId = selectedProject.id,
                        path = targetPath,
                        name = cleanName,
                        content = textContent,
                        language = lang
                    )
                    openFile(created)
                }
            }
            _statusBannerMessage.value = if (_appLanguage.value == "ar") {
                "✓ تم استيراد الملف ${attachment.name} إلى المشروع ($targetPath)"
            } else {
                "✓ Imported ${attachment.name} into workspace ($targetPath)"
            }
            appendOutputLog("Explorer", "Imported attachment ${attachment.name} to $targetPath")
        }
    }

    private fun buildApiHistorySnapshot(): List<AiChatHistoryEntry> {
        return _aiChatMessages.value
            .filter { !it.isError }
            .takeLast(20)
            .map { turn ->
                AiChatHistoryEntry(
                    role = turn.role,
                    content = turn.toApiHistoryContent()
                )
            }
    }

    private fun appendAiChatTurn(turn: AiChatTurn) {
        val updated = (_aiChatMessages.value + turn).takeLast(40)
        _aiChatMessages.value = updated
    }

    fun undoLastAiEditorWrite(activeFile: CodeFile?) {
        val prev = _undoAiBufferSnapshot.value ?: return
        _undoAiBufferSnapshot.value = null
        onEditorTextChanged(
            newText = prev,
            cursorLine = 1,
            cursorCol = 1,
            activeFile = activeFile
        )
        _aiActionStatus.value = "↶ Reverted AI edit in ${activeFile?.name ?: "editor"}"
    }

    private suspend fun resolveOrCreateTargetFileForAiPrompt(
        instruction: String,
        currentFile: CodeFile?
    ): CodeFile? {
        val lower = instruction.lowercase()
        val isWebProjectRequest = lower.contains("موقع") ||
            lower.contains("واجهة") ||
            lower.contains("صفحة") ||
            lower.contains("html") ||
            lower.contains("website") ||
            lower.contains("web ") ||
            lower.contains("landing") ||
            lower.contains("css")
        val isPythonRequest = lower.contains("python") || lower.contains("بايثون") || lower.contains(".py")
        val isJsTsRequest = lower.contains("javascript") || lower.contains("typescript") || lower.contains("جافاسكربت")

        val currentIsReadmeOrNull = currentFile == null ||
            currentFile.name.equals("README.md", ignoreCase = true) ||
            currentFile.language.equals("markdown", ignoreCase = true)

        val desiredPathAndLang: Pair<String, String>? = when {
            isWebProjectRequest && currentFile?.language?.lowercase() != "html" -> "src/web/index.html" to "html"
            isPythonRequest && currentFile?.language?.lowercase() != "python" -> "src/main/app.py" to "python"
            isJsTsRequest && currentFile?.language?.lowercase() !in listOf("typescript", "javascript") -> "src/main/app.ts" to "typescript"
            currentIsReadmeOrNull -> "src/main/App.kt" to "kotlin"
            else -> null
        }

        if (desiredPathAndLang == null) return currentFile

        val (targetPath, targetLang) = desiredPathAndLang
        val targetName = targetPath.substringAfterLast('/')
        val allFiles = (filesState.value as? DataUiState.Success)?.data.orEmpty()
        val existingMatch = allFiles.find {
            it.path.equals(targetPath, ignoreCase = true) || it.name.equals(targetName, ignoreCase = true)
        }
        if (existingMatch != null) {
            openFile(existingMatch)
            return existingMatch
        }

        val projects = (projectsState.value as? DataUiState.Success)?.data.orEmpty()
        val activeProject = projects.find { it.id == _selectedProjectId.value }
            ?: projects.firstOrNull()
            ?: Project(id = "local_default_workspace", name = "CodePulse Workspace")

        val parentFolder = targetPath.substringBeforeLast('/', "")
        if (parentFolder.isNotEmpty()) {
            createCustomFolder(parentFolder)
        }

        if (!isSignedIn) {
            val newLocalFile = CodeFile(
                id = "local_${UUID.randomUUID().toString().take(8)}",
                projectId = activeProject.id,
                path = targetPath,
                name = targetName,
                content = "",
                language = targetLang
            )
            _localScratchFiles.value = _localScratchFiles.value + newLocalFile
            openFile(newLocalFile)
            appendOutputLog("Explorer", "AI created project file $targetPath")
            return newLocalFile
        }

        val createResult = repository.createCodeFile(
            project = activeProject,
            path = targetPath,
            name = targetName,
            content = "",
            language = targetLang
        )
        val newFileId = createResult.getOrNull() ?: return currentFile
        val createdFile = CodeFile(
            id = newFileId,
            projectId = activeProject.id,
            path = targetPath,
            name = targetName,
            content = "",
            language = targetLang
        )
        _isWelcomeTabActive.value = false
        _activeFileId.value = newFileId
        _openFileIds.value = (_openFileIds.value + newFileId).distinct()
        _editorBuffer.value = ""
        appendOutputLog("Explorer", "AI created cloud project file $targetPath")
        return createdFile
    }

    fun openWorkspaceFileByPath(path: String) {
        val allFiles = (filesState.value as? DataUiState.Success)?.data.orEmpty()
        val match = WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(allFiles, path)
        if (match != null) {
            openFile(match)
        } else {
            _statusBannerMessage.value = if (_appLanguage.value == "ar") {
                "تعذر العثور على الملف: $path"
            } else {
                "File not found in active project: $path"
            }
        }
    }

    fun confirmAgentFileDeletion(turnId: String, fileId: String) {
        val currentTurns = _aiChatMessages.value
        val targetTurn = currentTurns.find { it.id == turnId } ?: return
        val pending = targetTurn.pendingDeletions.find { it.fileId == fileId } ?: return
        val allFiles = (filesState.value as? DataUiState.Success)?.data.orEmpty()
        val fileToDelete = allFiles.find { it.id == fileId }
            ?: WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(allFiles, pending.path)

        viewModelScope.launch {
            var deleted = false
            if (fileToDelete != null) {
                if (!isSignedIn) {
                    _localScratchFiles.value = _localScratchFiles.value.filterNot { it.id == fileToDelete.id }
                    closeFileTab(fileToDelete.id, allFiles)
                    deleted = true
                } else {
                    val projects = (projectsState.value as? DataUiState.Success)?.data.orEmpty()
                    val projectId = _selectedProjectId.value ?: fileToDelete.projectId.ifBlank { projects.firstOrNull()?.id.orEmpty() }
                    repository.deleteCodeFile(projectId, fileToDelete.id)
                        .onSuccess {
                            closeFileTab(fileToDelete.id, allFiles)
                            deleted = true
                        }
                        .onFailure { e ->
                            _statusBannerMessage.value = "Failed deleting ${pending.path}: ${e.localizedMessage}"
                        }
                }
            }

            _aiChatMessages.value = _aiChatMessages.value.map { turn ->
                if (turn.id == turnId) {
                    val remaining = turn.pendingDeletions.filterNot { it.fileId == fileId }
                    val updatedBadges = if (deleted) {
                        turn.agentBadges + AgentTurnBadge(
                            label = "Deleted ${pending.name}",
                            path = pending.path,
                            kind = "deleted"
                        )
                    } else {
                        turn.agentBadges
                    }
                    turn.copy(pendingDeletions = remaining, agentBadges = updatedBadges)
                } else {
                    turn
                }
            }

            if (deleted) {
                appendOutputLog("AI Agent", "Confirmed deletion of ${pending.path}")
                _statusBannerMessage.value = if (_appLanguage.value == "ar") {
                    "تم حذف الملف ${pending.name}"
                } else {
                    "Deleted ${pending.path}"
                }
            }
        }
    }

    fun dismissAgentFileDeletion(turnId: String, fileId: String) {
        val pending = _aiChatMessages.value
            .find { it.id == turnId }
            ?.pendingDeletions
            ?.find { it.fileId == fileId }
        _aiChatMessages.value = _aiChatMessages.value.map { turn ->
            if (turn.id == turnId) {
                turn.copy(pendingDeletions = turn.pendingDeletions.filterNot { it.fileId == fileId })
            } else {
                turn
            }
        }
        if (pending != null) {
            appendOutputLog("AI Agent", "Cancelled deletion of ${pending.path}")
            _statusBannerMessage.value = if (_appLanguage.value == "ar") {
                "تم إلغاء حذف ${pending.name}"
            } else {
                "Kept ${pending.name}"
            }
        }
    }

    // Direct In-Editor Coding & Full Workspace Agent (reads, creates, edits, moves, and requests confirmed deletes)
    fun codeDirectlyInEditorWithAi(instruction: String, activeFile: CodeFile?) {
        executeWorkspaceAgentTurn(
            instruction = instruction,
            activeFile = activeFile,
            isInlineEditorMode = true
        )
    }

    private fun executeWorkspaceAgentTurn(
        instruction: String,
        activeFile: CodeFile?,
        isInlineEditorMode: Boolean
    ) {
        val currentAttachments = _pendingAiAttachments.value
        val rawInstruction = instruction.trim()
        val cleanInstruction = when {
            rawInstruction.isNotBlank() -> rawInstruction
            currentAttachments.isNotEmpty() -> {
                if (_appLanguage.value == "ar") {
                    "حلل الملفات والصور المرفقة واقرأ بياناتها واشرح محتواها بالتفصيل."
                } else {
                    "Analyze the attached files and images, read their data, and explain their contents in detail."
                }
            }
            else -> return
        }
        val available = _availableAiModels.value
        if (available.isEmpty()) {
            _isAiKeysDialogOpen.value = true
            val authMsg = "Sign in with Google SSO or add a Claude / DeepSeek API key to enable AI coding."
            _statusBannerMessage.value = authMsg
            if (!isInlineEditorMode) {
                _aiUiState.value = AiUiState.Error(authMsg)
            }
            return
        }
        _pendingAiAttachments.value = emptyList()
        if (isInlineEditorMode) {
            _isWelcomeTabActive.value = false
        }
        viewModelScope.launch {
            val requestedProvider = _selectedAiProvider.value?.let { sel ->
                available.find { it.id == sel.id }
            } ?: available.first()
            var activeProvider = requestedProvider
            val thinkingLevel = _selectedThinkingLevel.value
            val priorHistory = buildApiHistorySnapshot()
            val isChatPrompt = currentAttachments.isNotEmpty() && rawInstruction.isBlank() ||
                MultiModelAiClient.isConversationalOrQuestionPrompt(
                    instruction = cleanInstruction,
                    hasPriorHistory = priorHistory.isNotEmpty()
                )
            val isPureFastChat = isChatPrompt &&
                currentAttachments.isEmpty() &&
                !WorkspaceAgentProtocol.mentionsWorkspaceOrCode(cleanInstruction)

            appendAiChatTurn(
                AiChatTurn(
                    id = "user_${UUID.randomUUID().toString().take(8)}",
                    role = "user",
                    content = cleanInstruction,
                    timestampLabel = nowTime(),
                    attachments = currentAttachments
                )
            )
            if (isInlineEditorMode) {
                _isDirectCodingInEditor.value = true
            }
            _aiUiState.value = AiUiState.Loading

            val projects = (projectsState.value as? DataUiState.Success)?.data.orEmpty()
            val selectedProject = projects.find { it.id == _selectedProjectId.value }
                ?: projects.firstOrNull()
                ?: Project(id = "local_default_workspace", name = "CodePulse Workspace")
            val initialFiles = (filesState.value as? DataUiState.Success)?.data.orEmpty()
            val snapshotFileCount = initialFiles.size
            val livePentestActive = _isLivePentestingEnabled.value
            val systemInstruction = if (isPureFastChat) {
                WorkspaceAgentProtocol.buildFastChatSystemInstruction(
                    provider = requestedProvider,
                    thinkingLevel = thinkingLevel,
                    activeProjectName = selectedProject.name.ifBlank { "CodePulse Workspace" },
                    livePentestingMode = livePentestActive
                )
            } else {
                val initialProblems = analyzeWorkspaceProblems(initialFiles, activeFile?.id, _editorBuffer.value)
                val snapshot = WorkspaceAgentProtocol.buildSnapshot(
                    projects = projects,
                    selectedProject = selectedProject,
                    files = initialFiles,
                    activeFile = activeFile,
                    activeBuffer = _editorBuffer.value,
                    problems = initialProblems
                )
                WorkspaceAgentProtocol.buildWorkspaceAgentSystemInstruction(
                    provider = requestedProvider,
                    thinkingLevel = thinkingLevel,
                    snapshot = snapshot,
                    isChatHint = isChatPrompt,
                    livePentestingMode = livePentestActive
                )
            }

            val originalBufferSnapshot = _editorBuffer.value
            if (isInlineEditorMode && !isChatPrompt) {
                _undoAiBufferSnapshot.value = originalBufferSnapshot
            }
            _aiActionStatus.value = when {
                currentAttachments.isNotEmpty() -> "📎 ${requestedProvider.displayName} reading ${currentAttachments.size} attachment(s)…"
                isPureFastChat -> "💬 ${requestedProvider.displayName} thinking…"
                else -> "⚡ ${requestedProvider.displayName} [${thinkingLevel.shortBadge}] analyzing workspace…"
            }
            _aiThinkingTrace.value = buildString {
                appendLine("• Model: ${requestedProvider.displayName} (${requestedProvider.modelId}) • ${thinkingLevel.label}")
                appendLine("• Workspace: ${selectedProject.name.ifBlank { "CodePulse Workspace" }} ($snapshotFileCount files)")
                if (livePentestActive) {
                    appendLine("• Security Mode: 🛡️ LIVE PENTESTING & OWASP AUDIT ENABLED")
                }
                if (currentAttachments.isNotEmpty()) {
                    appendLine("• Attachments (${currentAttachments.size}): ${currentAttachments.joinToString { "${it.name} [${it.sizeLabel}]" }}")
                }
                appendLine("• History: ${priorHistory.size} prior turns in context")
                append("• Prompt: \"$cleanInstruction\"")
            }

            try {
                val loopHistory = priorHistory.toMutableList()
                var currentStepPrompt = cleanInstruction
                val readBadges = mutableListOf<AgentTurnBadge>()
                val alreadyReadPaths = mutableSetOf<String>()
                val alreadySearchedQueries = mutableSetOf<String>()
                val alreadyScannedSecurityTargets = mutableSetOf<String>()
                var finalStepResponse: AgentStepRawResponse? = null
                var finalParsed: com.example.data.remote.ParsedWorkspaceAgentOutput? = null

                var lastStreamUiEmitMs = 0L
                val liveChatStreamCallback: ((String) -> Unit)? = if (isChatPrompt || !isInlineEditorMode) {
                    { rawPartial ->
                        val now = System.currentTimeMillis()
                        if (now - lastStreamUiEmitMs >= 85L) {
                            val preview = WorkspaceAgentProtocol.extractStreamedChatPreview(rawPartial)
                            if (preview.isNotBlank()) {
                                lastStreamUiEmitMs = now
                                _aiUiState.value = AiUiState.Streaming(preview)
                            }
                        }
                    }
                } else {
                    null
                }

                for (step in 0 until 4) {
                    val stepProvider = activeProvider
                    val stepAttachments = if (step == 0) currentAttachments else emptyList()
                    val stepResponse = try {
                        withTimeout(180_000L) {
                            multiModelAiClient.generateWorkspaceAgentStep(
                                provider = stepProvider,
                                thinkingLevel = thinkingLevel,
                                systemInstruction = systemInstruction,
                                prompt = currentStepPrompt,
                                history = loopHistory,
                                attachments = stepAttachments,
                                enableExtendedThinking = !isChatPrompt && thinkingLevel == AiThinkingLevel.HIGH,
                                onLiveCodePreview = if (isInlineEditorMode && !isChatPrompt && step == 0) {
                                    { partialCode, linesNow ->
                                        if (partialCode.isNotBlank()) {
                                            _editorBuffer.value = partialCode
                                            _aiActionStatus.value = "⚡ ${activeProvider.displayName} is writing ($linesNow lines)…"
                                        }
                                    }
                                } else {
                                    null
                                },
                                onLiveTextChunk = liveChatStreamCallback
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (err: Exception) {
                        val directGoogleFallback = if (step == 0) findDirectGoogleFallback(stepProvider, err) else null
                        if (directGoogleFallback != null) {
                            activeProvider = directGoogleFallback
                            appendOutputLog("Firebase AI", "SSO unavailable or overloaded; retrying via saved ${directGoogleFallback.displayName}.")
                            val retargetedInstruction = WorkspaceAgentProtocol.retargetSystemInstruction(
                                baseInstruction = systemInstruction,
                                requestedProvider = stepProvider,
                                actualProvider = directGoogleFallback
                            )
                            withTimeout(180_000L) {
                                multiModelAiClient.generateWorkspaceAgentStep(
                                    provider = directGoogleFallback,
                                    thinkingLevel = thinkingLevel,
                                    systemInstruction = retargetedInstruction,
                                    prompt = currentStepPrompt,
                                    history = loopHistory,
                                    attachments = stepAttachments,
                                    enableExtendedThinking = !isChatPrompt && thinkingLevel == AiThinkingLevel.HIGH,
                                    onLiveCodePreview = if (isInlineEditorMode && !isChatPrompt) {
                                        { partialCode, linesNow ->
                                            if (partialCode.isNotBlank()) {
                                                _editorBuffer.value = partialCode
                                                _aiActionStatus.value = "⚡ ${activeProvider.displayName} is writing ($linesNow lines)…"
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    onLiveTextChunk = liveChatStreamCallback
                                )
                            }
                        } else {
                            throw err
                        }
                    }

                    val didFailover = !stepResponse.usedProvider.modelId.equals(requestedProvider.modelId, ignoreCase = true)
                    if (didFailover) {
                        appendOutputLog(
                            "AI Failover",
                            "Routed from ${requestedProvider.displayName} to ${stepResponse.usedProvider.displayName}."
                        )
                    }
                    activeProvider = stepResponse.usedProvider

                    val parsed = WorkspaceAgentProtocol.parseAgentResponse(
                        rawOutput = stepResponse.rawText,
                        allowLegacyCodeFallback = isInlineEditorMode && !isChatPrompt
                    )

                    val newPathsToRead = parsed.readRequests.filter { it !in alreadyReadPaths }
                    val newWebQueries = parsed.webSearchQueries.filter { it.lowercase() !in alreadySearchedQueries }
                    val newSecurityTargets = if (livePentestActive) {
                        parsed.securityScanTargets.filter { it.lowercase() !in alreadyScannedSecurityTargets }
                    } else {
                        emptyList()
                    }

                    if ((newPathsToRead.isNotEmpty() || newWebQueries.isNotEmpty() || newSecurityTargets.isNotEmpty()) && step < 3) {
                        val toolResultPrompts = mutableListOf<String>()

                        if (newPathsToRead.isNotEmpty()) {
                            alreadyReadPaths += newPathsToRead
                            _aiActionStatus.value = "🔍 ${activeProvider.displayName} reading ${newPathsToRead.joinToString(", ")}…"
                            _aiUiState.value = AiUiState.Streaming("🔍 Reading workspace files: ${newPathsToRead.joinToString(", ")}…")
                            val resolvedReads = newPathsToRead.map { reqPath ->
                                val match = WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(initialFiles, reqPath)
                                if (match != null) {
                                    val effectiveContent = if (match.id == activeFile?.id) originalBufferSnapshot else match.content
                                    readBadges += AgentTurnBadge(
                                        label = "Read ${match.name}",
                                        path = match.path,
                                        kind = "read"
                                    )
                                    appendOutputLog("AI Agent", "Read ${match.path} (${effectiveContent.lines().size} lines)")
                                    match.path to effectiveContent
                                } else {
                                    appendOutputLog("AI Agent", "Requested missing file: $reqPath")
                                    reqPath to null
                                }
                            }
                            toolResultPrompts += WorkspaceAgentProtocol.formatReadFilesToolResult(newPathsToRead, resolvedReads)
                        }

                        if (newWebQueries.isNotEmpty()) {
                            alreadySearchedQueries += newWebQueries.map { it.lowercase() }
                            val querySummary = newWebQueries.joinToString(", ") { it.take(36) }
                            _aiActionStatus.value = "🌐 ${activeProvider.displayName} searching the web: $querySummary…"
                            _aiUiState.value = AiUiState.Streaming("🌐 Searching the web: $querySummary…")
                            val webResults = com.example.data.remote.WebSearchEngine.executeQueries(newWebQueries)
                            webResults.forEach { res ->
                                val firstUrl = res.items.firstOrNull()?.url.orEmpty()
                                readBadges += AgentTurnBadge(
                                    label = "Web: ${res.query.take(26)}",
                                    path = firstUrl.ifBlank { res.query },
                                    kind = "web"
                                )
                                appendOutputLog(
                                    "Web Search",
                                    "Searched '${res.query}' -> ${res.items.size} live results" +
                                        if (firstUrl.isNotBlank()) " ($firstUrl)" else ""
                                )
                            }
                            toolResultPrompts += WorkspaceAgentProtocol.formatWebSearchToolResult(webResults)
                        }

                        if (newSecurityTargets.isNotEmpty()) {
                            alreadyScannedSecurityTargets += newSecurityTargets.map { it.lowercase() }
                            val targetSummary = newSecurityTargets.joinToString(", ") { it.take(32) }
                            _aiActionStatus.value = "🛡️ ${activeProvider.displayName} auditing security: $targetSummary…"
                            _aiUiState.value = AiUiState.Streaming("🛡️ Running live security audit on: $targetSummary…")
                            val scanResults = com.example.data.remote.SecurityAuditEngine.runTargetsScan(
                                targets = newSecurityTargets,
                                workspaceFiles = initialFiles
                            )
                            scanResults.forEach { res ->
                                readBadges += AgentTurnBadge(
                                    label = "🛡️ Audit: ${res.target.take(22)}",
                                    path = res.target,
                                    kind = "security"
                                )
                                appendOutputLog("Security Auditor", res.summary)
                            }
                            toolResultPrompts += com.example.data.remote.SecurityAuditEngine.formatScanResultsForPrompt(scanResults)
                        }

                        loopHistory += AiChatHistoryEntry(role = "user", content = currentStepPrompt)
                        loopHistory += AiChatHistoryEntry(role = "assistant", content = stepResponse.rawText)
                        currentStepPrompt = toolResultPrompts.joinToString("\n\n")
                    } else {
                        finalStepResponse = stepResponse
                        finalParsed = parsed
                        break
                    }
                }

                val parsedFinal = finalParsed ?: WorkspaceAgentProtocol.parseAgentResponse(
                    rawOutput = finalStepResponse?.rawText.orEmpty(),
                    allowLegacyCodeFallback = isInlineEditorMode && !isChatPrompt
                )

                val workingFiles = initialFiles.toMutableList()
                val mutationBadges = mutableListOf<AgentTurnBadge>()
                val pendingDeletions = mutableListOf<PendingAgentFileDeletion>()
                var primaryEditedCode = ""
                var primaryTargetFileName = activeFile?.name.orEmpty()
                var primaryTargetLanguage = activeFile?.language.orEmpty()
                var openedAnyNewFile = false
                var touchedActiveFile = false

                for (action in parsedFinal.actions) {
                    when (action) {
                        is AiAgentAction.ReadFiles -> Unit
                        is AiAgentAction.WebSearch -> Unit
                        is AiAgentAction.SwitchProject -> {
                            val match = projects.find {
                                it.id.equals(action.projectIdOrName, ignoreCase = true) ||
                                    it.name.equals(action.projectIdOrName, ignoreCase = true)
                            }
                            if (match != null) {
                                selectProject(match.id)
                                mutationBadges += AgentTurnBadge(
                                    label = "Project ${match.name}",
                                    path = match.name,
                                    kind = "project"
                                )
                                appendOutputLog("AI Agent", "Switched active project to '${match.name}'")
                            }
                        }
                        is AiAgentAction.CreateOrUpdateFile -> {
                            val cleanPath = WorkspaceAgentProtocol.cleanWorkspacePath(action.path)
                                .ifBlank { activeFile?.path ?: "src/main/App.kt" }
                            val fileName = cleanPath.substringAfterLast('/').ifBlank { "Untitled.kt" }
                            val inferredLang = action.language?.takeIf { it.isNotBlank() }
                                ?: WorkspaceAgentProtocol.inferLanguageFromPath(cleanPath)
                            val existing = WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(workingFiles, cleanPath)

                            if (existing != null) {
                                if (existing.id == _activeFileId.value || existing.id == activeFile?.id) {
                                    touchedActiveFile = true
                                    _undoAiBufferSnapshot.value = originalBufferSnapshot
                                    _editorBuffer.value = action.content
                                    _cursorLine.value = 1
                                    _cursorColumn.value = 1
                                }
                                if (!isSignedIn) {
                                    _localScratchFiles.value = _localScratchFiles.value.map {
                                        if (it.id == existing.id) it.copy(content = action.content, language = inferredLang) else it
                                    }
                                    _isDirtyBuffer.value = false
                                } else {
                                    saveDebounceJob?.cancel()
                                    repository.updateCodeFile(
                                        file = existing,
                                        newContent = action.content,
                                        cursorLine = 1,
                                        cursorColumn = 1
                                    ).onSuccess {
                                        if (existing.id == _activeFileId.value) _isDirtyBuffer.value = false
                                    }
                                }
                                val idx = workingFiles.indexOfFirst { it.id == existing.id }
                                if (idx >= 0) {
                                    workingFiles[idx] = existing.copy(content = action.content, language = inferredLang)
                                }
                                if (primaryEditedCode.isBlank()) {
                                    primaryEditedCode = action.content
                                    primaryTargetFileName = existing.name
                                    primaryTargetLanguage = inferredLang
                                }
                                mutationBadges += AgentTurnBadge(
                                    label = "Edited ${existing.name}",
                                    path = existing.path,
                                    kind = "edited"
                                )
                                appendOutputLog("AI Agent", "Edited ${existing.path} (${action.content.lines().size} lines)")
                            } else {
                                val parentFolder = cleanPath.substringBeforeLast('/', "")
                                if (parentFolder.isNotEmpty()) {
                                    createCustomFolder(parentFolder)
                                }
                                val createdFile: CodeFile? = if (!isSignedIn) {
                                    val localFile = CodeFile(
                                        id = "local_${UUID.randomUUID().toString().take(8)}",
                                        projectId = selectedProject.id,
                                        path = cleanPath,
                                        name = fileName,
                                        content = action.content,
                                        language = inferredLang
                                    )
                                    _localScratchFiles.value = _localScratchFiles.value + localFile
                                    localFile
                                } else {
                                    val newId = repository.createCodeFile(
                                        project = selectedProject,
                                        path = cleanPath,
                                        name = fileName,
                                        content = action.content,
                                        language = inferredLang
                                    ).getOrNull()
                                    newId?.let { id ->
                                        CodeFile(
                                            id = id,
                                            projectId = selectedProject.id,
                                            path = cleanPath,
                                            name = fileName,
                                            content = action.content,
                                            language = inferredLang
                                        )
                                    }
                                }
                                if (createdFile != null) {
                                    workingFiles += createdFile
                                    if (!openedAnyNewFile) {
                                        openedAnyNewFile = true
                                        _isWelcomeTabActive.value = false
                                        _activeFileId.value = createdFile.id
                                        _openFileIds.value = (_openFileIds.value + createdFile.id).distinct()
                                        _editorBuffer.value = action.content
                                        _cursorLine.value = 1
                                        _cursorColumn.value = 1
                                        _isDirtyBuffer.value = false
                                    }
                                    if (primaryEditedCode.isBlank()) {
                                        primaryEditedCode = action.content
                                        primaryTargetFileName = createdFile.name
                                        primaryTargetLanguage = inferredLang
                                    }
                                    mutationBadges += AgentTurnBadge(
                                        label = "Created ${createdFile.name}",
                                        path = createdFile.path,
                                        kind = "created"
                                    )
                                    appendOutputLog("AI Agent", "Created ${createdFile.path} (${action.content.lines().size} lines)")
                                }
                            }
                        }
                        is AiAgentAction.RenameOrMoveFile -> {
                            val existing = WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(workingFiles, action.oldPath)
                            val cleanNew = WorkspaceAgentProtocol.cleanWorkspacePath(action.newPath)
                            if (existing != null && cleanNew.isNotBlank()) {
                                val newName = cleanNew.substringAfterLast('/').ifBlank { existing.name }
                                val newLang = WorkspaceAgentProtocol.inferLanguageFromPath(cleanNew)
                                val parentFolder = cleanNew.substringBeforeLast('/', "")
                                if (parentFolder.isNotEmpty()) {
                                    createCustomFolder(parentFolder)
                                }
                                if (!isSignedIn) {
                                    _localScratchFiles.value = _localScratchFiles.value.map {
                                        if (it.id == existing.id) it.copy(path = cleanNew, name = newName, language = newLang) else it
                                    }
                                } else {
                                    repository.renameOrMoveCodeFile(existing, cleanNew)
                                }
                                val idx = workingFiles.indexOfFirst { it.id == existing.id }
                                if (idx >= 0) {
                                    workingFiles[idx] = existing.copy(path = cleanNew, name = newName, language = newLang)
                                }
                                mutationBadges += AgentTurnBadge(
                                    label = "Moved -> $newName",
                                    path = cleanNew,
                                    kind = "renamed"
                                )
                                appendOutputLog("AI Agent", "Moved '${existing.path}' -> '$cleanNew'")
                            }
                        }
                        is AiAgentAction.OpenFile -> {
                            val match = WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(workingFiles, action.path)
                            if (match != null) {
                                openFile(match)
                                mutationBadges += AgentTurnBadge(
                                    label = "Opened ${match.name}",
                                    path = match.path,
                                    kind = "opened"
                                )
                            }
                        }
                        is AiAgentAction.DeleteFile -> {
                            val existing = WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(workingFiles, action.path)
                            if (existing != null && pendingDeletions.none { it.fileId == existing.id }) {
                                pendingDeletions += PendingAgentFileDeletion(
                                    fileId = existing.id,
                                    path = existing.path,
                                    name = existing.name,
                                    reason = action.reason.ifBlank {
                                        if (_appLanguage.value == "ar") {
                                            "طلب الذكاء الاصطناعي حذف هذا الملف"
                                        } else {
                                            "Requested by AI Workspace Agent"
                                        }
                                    }
                                )
                                appendOutputLog("AI Agent", "Pending user confirmation to delete ${existing.path}")
                            }
                        }
                        is AiAgentAction.GitHubPull -> {
                            val repo = action.repo.ifBlank { _githubRepoSlug.value }
                            if (repo.isNotBlank()) {
                                pullFromGitHubRepo(
                                    repoInput = repo,
                                    branchInput = action.branch,
                                    activeProject = selectedProject,
                                    currentFiles = workingFiles
                                )
                                mutationBadges += AgentTurnBadge(
                                    label = "GitHub Pull $repo",
                                    path = repo,
                                    kind = "project"
                                )
                                appendOutputLog("AI Agent", "Triggered GitHub Pull from $repo (${action.branch.ifBlank { "default" }})")
                            }
                        }
                        is AiAgentAction.GitHubPush -> {
                            val repo = action.repo.ifBlank { _githubRepoSlug.value.ifBlank { selectedProject.name } }
                            pushToGitHubRepo(
                                repoInput = repo,
                                branchInput = action.branch.ifBlank { selectedProject.branch },
                                commitMessage = action.message.ifBlank { "AI Agent sync from CodePulse Studio" },
                                isPrivateRepo = action.isPrivate,
                                activeProject = selectedProject,
                                currentFiles = workingFiles
                            )
                            mutationBadges += AgentTurnBadge(
                                label = "GitHub Push $repo",
                                path = repo,
                                kind = "project"
                            )
                            appendOutputLog("AI Agent", "Triggered GitHub Push to $repo")
                        }
                        is AiAgentAction.GitHubCreatePr -> {
                            val repo = action.repo.ifBlank { _githubRepoSlug.value }
                            createGitHubPullRequest(
                                repoInput = repo,
                                headBranch = action.headBranch.ifBlank { selectedProject.branch },
                                baseBranch = action.baseBranch.ifBlank { "main" },
                                title = action.title,
                                body = action.body
                            )
                            mutationBadges += AgentTurnBadge(
                                label = "GitHub PR $repo",
                                path = repo,
                                kind = "project"
                            )
                            appendOutputLog("AI Agent", "Triggered GitHub PR on $repo")
                        }
                        is AiAgentAction.ExportZip -> {
                            exportProjectAsZip(selectedProject, workingFiles)
                            mutationBadges += AgentTurnBadge(
                                label = "Exported ZIP",
                                path = "${selectedProject.name}.zip",
                                kind = "created"
                            )
                            appendOutputLog("AI Agent", "Exported workspace as ZIP to Downloads")
                        }
                    }
                }

                // Legacy single-file direct edit fallback if model wrote raw code without <agent_actions>
                if (parsedFinal.actions.isEmpty() && parsedFinal.isLegacyCodeEdit && parsedFinal.legacyCodeText.isNotBlank()) {
                    val targetFile = resolveOrCreateTargetFileForAiPrompt(cleanInstruction, activeFile)
                    val fileName = targetFile?.name ?: "Main.kt"
                    val lang = targetFile?.language ?: "kotlin"
                    touchedActiveFile = true
                    _undoAiBufferSnapshot.value = originalBufferSnapshot
                    _editorBuffer.value = parsedFinal.legacyCodeText
                    _cursorLine.value = 1
                    _cursorColumn.value = 1
                    if (targetFile != null) {
                        if (!isSignedIn) {
                            _localScratchFiles.value = _localScratchFiles.value.map {
                                if (it.id == targetFile.id) it.copy(content = parsedFinal.legacyCodeText) else it
                            }
                            _isDirtyBuffer.value = false
                        } else {
                            saveDebounceJob?.cancel()
                            repository.updateCodeFile(
                                file = targetFile,
                                newContent = parsedFinal.legacyCodeText,
                                cursorLine = 1,
                                cursorColumn = 1
                            ).onSuccess {
                                _isDirtyBuffer.value = false
                            }
                        }
                    }
                    primaryEditedCode = parsedFinal.legacyCodeText
                    primaryTargetFileName = fileName
                    primaryTargetLanguage = lang
                    mutationBadges += AgentTurnBadge(
                        label = "Updated $fileName",
                        path = targetFile?.path ?: fileName,
                        kind = "edited"
                    )
                    appendOutputLog(activeProvider.displayName, "Updated ${targetFile?.path ?: fileName} (${parsedFinal.legacyCodeText.lines().size} lines)")
                } else if (!touchedActiveFile && _editorBuffer.value != originalBufferSnapshot && !openedAnyNewFile) {
                    // Restore buffer if a streaming preview touched it unnecessarily
                    _editorBuffer.value = originalBufferSnapshot
                }

                val allBadges = (readBadges + mutationBadges).distinctBy { "${it.kind}:${it.path}:${it.label}" }
                val rawReasoning = finalStepResponse?.rawReasoning.orEmpty()
                val usedFallbackModel = !activeProvider.modelId.equals(requestedProvider.modelId, ignoreCase = true)
                val turnBadgeLabel = if (usedFallbackModel) {
                    "${activeProvider.badge} (fallback from ${requestedProvider.badge})"
                } else {
                    activeProvider.badge
                }
                val traceText = buildString {
                    if (usedFallbackModel) {
                        appendLine("• Requested: ${requestedProvider.displayName} (${requestedProvider.modelId})")
                        appendLine("• Answered by: ${activeProvider.displayName} (${activeProvider.modelId}) • ${thinkingLevel.label}")
                    } else {
                        appendLine("• Model: ${activeProvider.displayName} (${activeProvider.modelId}) • ${thinkingLevel.label}")
                    }
                    if (alreadySearchedQueries.isNotEmpty()) {
                        appendLine("• Web searches: ${alreadySearchedQueries.joinToString(", ")}")
                    }
                    val fileReadBadges = readBadges.filter { it.kind == "read" }
                    if (fileReadBadges.isNotEmpty()) {
                        appendLine("• Read files: ${fileReadBadges.joinToString(", ") { it.path }}")
                    }
                    if (mutationBadges.isNotEmpty()) {
                        appendLine("• Workspace actions: ${mutationBadges.joinToString(", ") { "${it.kind} ${it.path}" }}")
                    }
                    if (pendingDeletions.isNotEmpty()) {
                        appendLine("• Pending delete approval: ${pendingDeletions.joinToString(", ") { it.path }}")
                    }
                    if (rawReasoning.isNotBlank()) {
                        val note = rawReasoning.lineSequence().map { it.trim() }.firstOrNull { it.length in 15..160 }
                        if (!note.isNullOrBlank()) append("• Reasoning: $note")
                    }
                }.trim()
                _aiThinkingTrace.value = traceText

                val defaultSummary = buildString {
                    if (mutationBadges.isNotEmpty()) {
                        append("✓ ${mutationBadges.joinToString(" • ") { it.label }}")
                    }
                    if (pendingDeletions.isNotEmpty()) {
                        if (isNotEmpty()) append("\n")
                        append(
                            if (_appLanguage.value == "ar") {
                                "⚠ يرجى تأكيد حذف: ${pendingDeletions.joinToString(", ") { it.path }}"
                            } else {
                                "⚠ Confirm deletion below for: ${pendingDeletions.joinToString(", ") { it.path }}"
                            }
                        )
                    }
                }
                val finalReplyText = parsedFinal.replyText.ifBlank { defaultSummary }

                if (finalReplyText.isBlank() && allBadges.isEmpty() && pendingDeletions.isEmpty()) {
                    val emptyMsg = "⚠ ${activeProvider.displayName} returned an empty response."
                    _aiActionStatus.value = emptyMsg
                    _aiUiState.value = AiUiState.Error(emptyMsg)
                    appendAiChatTurn(
                        AiChatTurn(
                            id = "assistant_${UUID.randomUUID().toString().take(8)}",
                            role = "assistant",
                            content = emptyMsg,
                            modelBadge = turnBadgeLabel,
                            timestampLabel = nowTime(),
                            isError = true
                        )
                    )
                } else {
                    val isHtml = primaryTargetLanguage.equals("html", ignoreCase = true) ||
                        primaryEditedCode.contains("<html", ignoreCase = true)
                    val previewHint = if (isHtml) " (Tap 🌐 Preview at top to view live!)" else ""
                    val statusHeadline = if (mutationBadges.isNotEmpty()) {
                        "✓ ${mutationBadges.joinToString(" • ") { it.label }}$previewHint"
                    } else {
                        "💬 ${activeProvider.displayName}: ${finalReplyText.lineSequence().firstOrNull().orEmpty()}"
                    }
                    _aiActionStatus.value = statusHeadline
                    _aiUiState.value = AiUiState.Success(finalReplyText.ifBlank { primaryEditedCode })
                    appendAiChatTurn(
                        AiChatTurn(
                            id = "assistant_${UUID.randomUUID().toString().take(8)}",
                            role = "assistant",
                            content = finalReplyText + previewHint,
                            modelBadge = turnBadgeLabel,
                            isCodeEdit = primaryEditedCode.isNotBlank(),
                            codeText = primaryEditedCode,
                            targetFileName = primaryTargetFileName,
                            targetLanguage = primaryTargetLanguage,
                            thinkingText = traceText,
                            timestampLabel = nowTime(),
                            agentBadges = allBadges,
                            pendingDeletions = pendingDeletions
                        )
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Workspace AI agent timed out", e)
                val timeoutMsg = "⚠ ${activeProvider.displayName} timed out after 180s."
                _aiActionStatus.value = timeoutMsg
                _aiUiState.value = AiUiState.Error(timeoutMsg)
                appendAiChatTurn(
                    AiChatTurn(
                        id = "assistant_${UUID.randomUUID().toString().take(8)}",
                        role = "assistant",
                        content = timeoutMsg,
                        modelBadge = activeProvider.badge,
                        timestampLabel = nowTime(),
                        isError = true
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Workspace AI agent failed", e)
                val baseErrMsg = e.localizedMessage ?: "Request failed"
                val isAppCheck = MultiModelAiClient.isAppCheckErrorMessage(baseErrMsg) ||
                    MultiModelAiClient.isAppCheckErrorMessage(e.cause?.message)
                val probe = if (isAppCheck) {
                    withTimeoutOrNull(4_000L) {
                        probeAppCheckTokenStatus(appContext, forceRefresh = true)
                    }?.also { _appCheckProbeStatus.value = it }
                } else {
                    null
                }
                val enrichedErrMsg = if (isAppCheck && probe != null && !probe.isValid && !baseErrMsg.contains(probe.detail)) {
                    "$baseErrMsg [${probe.providerMode}: ${probe.detail}]"
                } else {
                    baseErrMsg
                }
                if (isAppCheck) {
                    _aiThinkingTrace.value = buildAppCheckDiagnosticTrace(activeProvider, enrichedErrMsg, probe)
                }
                val formattedErr = "⚠ ${activeProvider.displayName}: $enrichedErrMsg"
                _aiActionStatus.value = formattedErr
                _aiUiState.value = AiUiState.Error(formattedErr)
                appendAiChatTurn(
                    AiChatTurn(
                        id = "assistant_${UUID.randomUUID().toString().take(8)}",
                        role = "assistant",
                        content = formattedErr,
                        modelBadge = activeProvider.badge,
                        timestampLabel = nowTime(),
                        isError = true
                    )
                )
            } finally {
                if (isInlineEditorMode) {
                    _isDirectCodingInEditor.value = false
                }
            }
        }
    }

    fun getDeviceAppCheckDebugToken(): String? = getAppCheckDebugToken(appContext)

    fun checkAppCheckStatus() {
        viewModelScope.launch {
            MultiModelAiClient.resetFirebaseAppCheckSessionCache()
            val probe = probeAppCheckTokenStatus(appContext, forceRefresh = true)
            _appCheckProbeStatus.value = probe
            appendOutputLog("App Check", "${probe.providerMode}: ${probe.detail}")
            _statusBannerMessage.value = if (probe.isValid) {
                if (_appLanguage.value == "ar") {
                    "✓ تم التحقق من App Check بنجاح — نماذج Google SSO جاهزة!"
                } else {
                    "✓ App Check verified — Google SSO AI models ready!"
                }
            } else {
                "App Check (${probe.providerMode}): ${probe.detail}"
            }
        }
    }

    private fun buildAppCheckDiagnosticTrace(
        provider: AiProviderModel,
        rawError: String,
        probe: AppCheckProbeResult? = null
    ): String {
        val deviceDebugToken = probe?.debugToken ?: getAppCheckDebugToken(appContext)
        val probeLine = probe?.let { "${it.providerMode}: ${it.detail}" }
        return if (_appLanguage.value == "ar") {
            buildString {
                appendLine("• السبب: تسجيل الدخول بـ Google SSO نجح، لكن Firebase App Check رفض طلب الذكاء (${provider.modelId}) لأن تثبيت APK يدوياً (app-debug) يتطلب تسجيل رمز التصحيح الخاص بهذا الهاتف في Firebase.")
                if (!deviceDebugToken.isNullOrBlank()) {
                    appendLine("• رمز تصحيح App Check لهذا الهاتف (Token): $deviceDebugToken")
                }
                if (!probeLine.isNullOrBlank()) {
                    appendLine("• فحص App Check المباشر: $probeLine")
                }
                appendLine("• الحل السريع (1): اضغط «Add Key» وأضف مفتاح Google AI Studio مجاني من aistudio.google.com/apikey للعمل فوراً.")
                appendLine("• الحل لتشغيل SSO بدون مفتاح (2): انسخ الرمز أعلاه (📋 Token) ثم افتح Firebase Console -> gen-lang-client-0462369681 -> App Check -> Apps -> Manage debug tokens وأضفه مرة واحدة لهذا الهاتف.")
                append("• التفاصيل التقنية: $rawError")
            }
        } else {
            buildString {
                appendLine("• Cause: Google SSO auth succeeded, but Firebase App Check blocked Firebase AI (${provider.modelId}) because a sideloaded app-debug.apk on a real phone requires its per-device debug token UUID to be whitelisted in Firebase.")
                if (!deviceDebugToken.isNullOrBlank()) {
                    appendLine("• Phone App Check Debug Token: $deviceDebugToken")
                }
                if (!probeLine.isNullOrBlank()) {
                    appendLine("• Live App Check Probe: $probeLine")
                }
                appendLine("• Fix 1 (Fastest): Tap 'Add Key' and paste a free Google AI Studio key (aistudio.google.com/apikey) for direct HTTPS Gemini access.")
                appendLine("• Fix 2 (Unlock SSO on this phone): Tap 'Token' to copy the UUID above and add it in Firebase Console -> gen-lang-client-0462369681 -> App Check -> Apps -> Manage debug tokens.")
                append("• Raw Error: $rawError")
            }
        }
    }

    // Multi-Model AI Auto-Detect Code Completion
    fun triggerAutoDetectCompletion(activeFile: CodeFile?) {
        val available = _availableAiModels.value
        if (available.isEmpty()) {
            _isAiKeysDialogOpen.value = true
            _statusBannerMessage.value = "Sign in with Google SSO or verify an API key to use AI inline completion."
            return
        }
        _isWelcomeTabActive.value = false
        autoCompleteJob?.cancel()
        autoCompleteJob = viewModelScope.launch {
            _isAutoDetecting.value = true
            val provider = _selectedAiProvider.value?.let { sel ->
                available.find { it.id == sel.id }
            } ?: available.first()
            val thinkingLevel = _selectedThinkingLevel.value
            val code = _editorBuffer.value
            val lineNum = _cursorLine.value
            val fileName = activeFile?.name ?: "Main.kt"

            val prompt = buildString {
                appendLine("You are an intelligent IDE auto-completion engine inside Visual Studio Code.")
                appendLine("Auto-detect the programming language and context of file '$fileName' around cursor line $lineNum.")
                appendLine("Provide a concise, high-value code completion or next logical method/statement to insert at line $lineNum.")
                appendLine("Current file content:")
                appendLine(code.take(6000))
            }

            try {
                var activeProvider = provider
                val json = try {
                    withTimeout(60_000L) {
                        multiModelAiClient.generateInlineCompletionJson(provider, thinkingLevel, prompt)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (err: Exception) {
                    val directGoogleFallback = findDirectGoogleFallback(provider, err)
                    if (directGoogleFallback != null) {
                        activeProvider = directGoogleFallback
                        _selectedAiProvider.value = directGoogleFallback
                        appendOutputLog("Firebase AI", "App Check blocked SSO inline completion; retrying via saved ${directGoogleFallback.displayName}.")
                        withTimeout(60_000L) {
                            multiModelAiClient.generateInlineCompletionJson(directGoogleFallback, thinkingLevel, prompt)
                        }
                    } else {
                        throw err
                    }
                }
                val suggestion = AutoCompletionSuggestion(
                    detectedLanguage = json.optString("detectedLanguage", activeFile?.language ?: "Kotlin"),
                    completionTitle = "${activeProvider.badge}: " + json.optString("completionTitle", "AI Context Completion"),
                    suggestedCode = json.optString("suggestedCode", ""),
                    explanation = json.optString("explanation", "")
                )
                if (suggestion.suggestedCode.isNotBlank()) {
                    _inlineSuggestion.value = suggestion
                    appendOutputLog(activeProvider.displayName, "Generated inline suggestion for $fileName:Ln $lineNum")
                } else {
                    _statusBannerMessage.value = "${activeProvider.displayName} returned an empty completion suggestion."
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI auto-completion timed out", e)
                _statusBannerMessage.value = "AI auto-completion timed out after 60s."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI auto-completion failed", e)
                _statusBannerMessage.value = "AI completion error: ${e.localizedMessage ?: "Failed"}"
            } finally {
                _isAutoDetecting.value = false
            }
        }
    }

    private fun findDirectGoogleFallback(provider: AiProviderModel, err: Throwable): AiProviderModel? {
        if (provider.vendor != AiVendorGroup.GOOGLE_SSO || !MultiModelAiClient.hasGoogleApiKey()) {
            return null
        }
        val forceSameModel = _isForceSelectedGoogleModel.value || MultiModelAiClient.runtimeForceSelectedGoogleModel
        val isAppCheck = MultiModelAiClient.isAppCheckErrorMessage(err.message) ||
            MultiModelAiClient.isAppCheckErrorMessage(err.cause?.message)
        val isFailoverEligible = MultiModelAiClient.isModelFailoverEligible(null, err.message) ||
            MultiModelAiClient.isModelFailoverEligible(null, err.cause?.message)
        if (!isAppCheck && !isFailoverEligible) {
            return null
        }
        if (forceSameModel) {
            return _availableAiModels.value.firstOrNull {
                it.vendor == AiVendorGroup.GOOGLE_API && it.modelId.equals(provider.modelId, ignoreCase = true)
            }
        }
        return _availableAiModels.value.firstOrNull { it.vendor == AiVendorGroup.GOOGLE_API }
    }

    fun acceptInlineSuggestion(activeFile: CodeFile?) {
        val suggestion = _inlineSuggestion.value ?: return
        val lines = _editorBuffer.value.lines().toMutableList()
        val insertIndex = _cursorLine.value.coerceIn(0, lines.size)
        lines.add(insertIndex, suggestion.suggestedCode)
        val updatedContent = lines.joinToString("\n")
        _inlineSuggestion.value = null
        onEditorTextChanged(
            newText = updatedContent,
            cursorLine = insertIndex + suggestion.suggestedCode.lines().size,
            cursorCol = 1,
            activeFile = activeFile
        )
        _statusBannerMessage.value = "Inserted ${_selectedAiProvider.value?.displayName ?: "AI"} completion"
    }

    fun dismissInlineSuggestion() {
        _inlineSuggestion.value = null
    }

    // Multi-Model AI Workspace Agent & Copilot Chat (shares full workspace awareness & multi-turn memory!)
    fun runAiCodeStreamAction(actionPrompt: String, activeFile: CodeFile?) {
        executeWorkspaceAgentTurn(
            instruction = actionPrompt,
            activeFile = activeFile,
            isInlineEditorMode = false
        )
    }

    fun applyAiOutputToEditor(rawAiOutput: String, replaceEntireFile: Boolean, activeFile: CodeFile?) {
        _isWelcomeTabActive.value = false
        _undoAiBufferSnapshot.value = _editorBuffer.value
        val extractedCode = extractCodeBlockIfPresent(rawAiOutput)
        val activeName = _selectedAiProvider.value?.displayName ?: "AI"
        if (replaceEntireFile) {
            onEditorTextChanged(
                newText = extractedCode,
                cursorLine = 1,
                cursorCol = 1,
                activeFile = activeFile
            )
            _statusBannerMessage.value = "Applied $activeName code to ${activeFile?.name ?: "buffer"}"
        } else {
            val combined = if (_editorBuffer.value.isBlank()) {
                extractedCode
            } else {
                _editorBuffer.value + "\n\n" + extractedCode
            }
            onEditorTextChanged(
                newText = combined,
                cursorLine = combined.lines().size,
                cursorCol = 1,
                activeFile = activeFile
            )
            _statusBannerMessage.value = "Appended $activeName code to ${activeFile?.name ?: "buffer"}"
        }
    }

    private fun extractCodeBlockIfPresent(text: String): String {
        val startFence = text.indexOf("```")
        if (startFence == -1) return text.trim()
        val firstNewlineAfterFence = text.indexOf('\n', startFence)
        if (firstNewlineAfterFence == -1) return text.trim()
        val endFence = text.indexOf("```", firstNewlineAfterFence)
        if (endFence == -1) return text.substring(firstNewlineAfterFence + 1).trim()
        return text.substring(firstNewlineAfterFence + 1, endFence).trim()
    }
}
