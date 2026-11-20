package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.model.CodeFile
import com.example.data.model.IdeProblem
import com.example.data.model.IdeThemePalette
import com.example.data.model.Project
import com.example.data.model.UserSettings
import com.example.data.model.extractFileSymbols
import com.example.data.remote.AiAttachment
import com.example.data.remote.AiChatTurn
import com.example.data.remote.AiProviderModel
import com.example.data.remote.AiThinkingLevel
import com.example.data.remote.AiVendorGroup
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.AutoCompletionSuggestion
import com.example.util.getAppCheckDebugToken
import kotlinx.coroutines.delay

private val QUICK_DEV_SYMBOLS = listOf(
    "  " to "Tab",
    "{" to "{",
    "}" to "}",
    "(" to "(",
    ")" to ")",
    "[" to "[",
    "]" to "]",
    "<" to "<",
    ">" to ">",
    "=" to "=",
    ";" to ";",
    ":" to ":",
    "\"" to "\"",
    "'" to "'",
    "->" to "->",
    "// " to "//"
)

@Composable
fun CodeEditorPane(
    isSignedIn: Boolean,
    currentUserId: String,
    projects: List<Project>,
    project: Project?,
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
    editorBuffer: String,
    baselineCommittedContent: String,
    cursorLine: Int,
    cursorColumn: Int,
    breakpoints: Set<Int>,
    isDirtyBuffer: Boolean,
    isOfflineMode: Boolean,
    settings: UserSettings,
    palette: IdeThemePalette,
    inlineSuggestion: AutoCompletionSuggestion?,
    isAutoDetecting: Boolean,
    availableAiModels: List<AiProviderModel>,
    selectedAiProvider: AiProviderModel?,
    selectedThinkingLevel: AiThinkingLevel,
    isInlineAiCoderOpen: Boolean,
    isDirectCodingInEditor: Boolean,
    aiThinkingTrace: String?,
    aiActionStatus: String?,
    aiStreamingText: String = "",
    aiChatMessages: List<AiChatTurn> = emptyList(),
    pendingAiAttachments: List<AiAttachment> = emptyList(),
    hasUndoAiSnapshot: Boolean,
    onSelectAiProvider: (AiProviderModel) -> Unit,
    onSelectThinkingLevel: (AiThinkingLevel) -> Unit,
    onOpenAiKeysDialog: () -> Unit,
    onToggleInlineAiCoder: () -> Unit,
    onCodeDirectlyInEditor: (String) -> Unit,
    onAttachAiUris: (List<Uri>) -> Unit = {},
    onRemovePendingAiAttachment: (String) -> Unit = {},
    onImportAttachmentToWorkspace: (AiAttachment) -> Unit = {},
    onUndoLastAiEdit: () -> Unit,
    onClearAiActivityTrace: () -> Unit,
    onClearAiChatHistory: () -> Unit = {},
    onOpenWorkspaceFileByPath: (String) -> Unit = {},
    onConfirmAgentDeleteFile: (String, String) -> Unit = { _, _ -> },
    onDismissAgentDeleteFile: (String, String) -> Unit = { _, _ -> },
    onAuthSuccess: () -> Unit,
    onSelectWelcomeTab: () -> Unit,
    onCloseWelcomeTab: () -> Unit,
    onSelectFileTab: (CodeFile) -> Unit,
    onCloseFileTab: (String) -> Unit,
    onNewFileClicked: () -> Unit,
    onNewProjectClicked: () -> Unit,
    onSelectProject: (String) -> Unit,
    onEditorTextChanged: (String, Int, Int) -> Unit,
    onJumpToLine: (Int) -> Unit,
    onToggleBreakpoint: (Int) -> Unit,
    onInsertSymbol: (String) -> Unit,
    onSaveNow: () -> Unit,
    onRunActiveCode: () -> Unit,
    onToggleLivePreview: () -> Unit = {},
    onOpenLivePreview: () -> Unit = onToggleLivePreview,
    onOpenWebsitePentest: () -> Unit = {},
    onFormatDocument: () -> Unit = {},
    onToggleSplitEditor: () -> Unit,
    onToggleDiffMode: () -> Unit,
    onToggleZenMode: () -> Unit,
    onOpenCommandPalette: () -> Unit,
    onOpenGlobalSearch: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenAiCopilot: () -> Unit,
    onOpenRunDebug: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenThemes: () -> Unit,
    onOpenQuickSnippets: () -> Unit,
    onTriggerAutoComplete: () -> Unit,
    onAcceptSuggestion: () -> Unit,
    onDismissSuggestion: () -> Unit,
    onOpenExplorer: () -> Unit = {},
    appLanguage: String = "en",
    modifier: Modifier = Modifier
) {
    val verticalScrollState = rememberScrollState()
    val horizontalScrollState = rememberScrollState()
    val syntaxTransformation = remember(palette.id) { CodeSyntaxVisualTransformation(palette) }
    val symbols = remember(editorBuffer) { extractFileSymbols(editorBuffer) }
    var showSymbolOutlineMenu by remember { mutableStateOf(false) }
    var showProjectFilesMenu by remember { mutableStateOf(false) }
    var isInlineChatMaximized by remember { mutableStateOf(false) }

    LaunchedEffect(isInlineAiCoderOpen, isWelcomeTabActive, activeFile?.id) {
        if (!isInlineAiCoderOpen || isWelcomeTabActive || activeFile == null) {
            isInlineChatMaximized = false
        }
    }

    BackHandler(enabled = isInlineChatMaximized) {
        isInlineChatMaximized = false
    }

    val isHtmlOrWebContent = remember(activeFile?.language, activeFile?.name, editorBuffer) {
        activeFile?.language?.equals("html", ignoreCase = true) == true ||
            activeFile?.name?.endsWith(".html", ignoreCase = true) == true ||
            activeFile?.name?.endsWith(".htm", ignoreCase = true) == true ||
            editorBuffer.contains("<!DOCTYPE html", ignoreCase = true) ||
            editorBuffer.contains("<html", ignoreCase = true)
    }
    val workspaceHtmlEntry = remember(allFiles, activeFile) {
        allFiles.firstOrNull { it.name.equals("index.html", ignoreCase = true) }
            ?: allFiles.firstOrNull {
                it.language.equals("html", ignoreCase = true) ||
                    it.name.endsWith(".html", ignoreCase = true) ||
                    it.name.endsWith(".htm", ignoreCase = true)
            }
    }
    val canPreviewWeb = isHtmlOrWebContent || workspaceHtmlEntry != null

    LaunchedEffect(aiActionStatus) {
        if (aiActionStatus?.startsWith("✓") == true) {
            verticalScrollState.animateScrollTo(0)
        }
    }

    val isFullScreenInlineChat = isInlineChatMaximized && !isWelcomeTabActive && activeFile != null && isInlineAiCoderOpen

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.editorBg)
    ) {
        // 1. Authentic VS Code Editor Group Tab Bar (35dp height, #2D2D2D background)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(35.dp)
                .background(palette.tabBarBg)
                .border(width = 0.5.dp, color = palette.borderColor),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isWelcomeTabOpen) {
                    item(key = "tab_welcome") {
                        WelcomeTabItem(
                            isSelected = isWelcomeTabActive,
                            palette = palette,
                            onClick = onSelectWelcomeTab,
                            onClose = onCloseWelcomeTab
                        )
                    }
                }
                items(openFiles, key = { it.id }) { file ->
                    val isSelected = !isWelcomeTabActive && file.id == activeFile?.id
                    FileTabItem(
                        file = file,
                        isSelected = isSelected,
                        isDirty = isSelected && isDirtyBuffer,
                        palette = palette,
                        onClick = { onSelectFileTab(file) },
                        onClose = { onCloseFileTab(file.id) }
                    )
                }
            }

            // Right-Side VS Code Editor Action Toolbar (Exit Zen, Live Preview for HTML/CSS/JS, Sandbox Run, Diff, AI, New File)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 4.dp)
            ) {
                if (isZenModeActive) {
                    Box(
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .background(Color(0xFF3A2449), RoundedCornerShape(4.dp))
                            .border(0.5.dp, palette.primaryAccent, RoundedCornerShape(4.dp))
                            .clickable { onToggleZenMode() }
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                            .testTag("editor_exit_zen_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.FullscreenExit,
                                contentDescription = "Exit Zen Mode",
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Exit Zen",
                                color = Color.White,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                if (canPreviewWeb && (!isWelcomeTabActive || isLivePreviewActive)) {
                    Box(
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .background(
                                if (isLivePreviewActive) palette.primaryAccent else Color(0xFF1E3A20),
                                RoundedCornerShape(4.dp)
                            )
                            .border(
                                0.5.dp,
                                if (isLivePreviewActive) Color.White else Color(0xFF4EC9B0),
                                RoundedCornerShape(4.dp)
                            )
                            .clickable { onToggleLivePreview() }
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                            .testTag("editor_toggle_live_preview_button")
                    ) {
                        Text(
                            text = if (isLivePreviewActive) "</> Code" else "🌐 Preview",
                            color = Color.White,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                EditorActionIconButton(
                    icon = Icons.Default.PlayArrow,
                    tooltip = "Run in Cloud Sandbox (F5)",
                    tint = Color(0xFF4EC9B0),
                    isActive = isLivePreviewActive,
                    palette = palette,
                    testTag = "editor_run_code_button",
                    onClick = {
                        if (isHtmlOrWebContent) {
                            onOpenLivePreview()
                        } else {
                            onRunActiveCode()
                        }
                    }
                )
                EditorActionIconButton(
                    icon = Icons.Default.CompareArrows,
                    tooltip = "Toggle Working Tree Git Diff",
                    tint = if (isDiffModeActive) Color.White else palette.textSecondary,
                    isActive = isDiffModeActive,
                    palette = palette,
                    testTag = "editor_toggle_diff_button",
                    onClick = onToggleDiffMode
                )
                EditorActionIconButton(
                    icon = Icons.Default.AutoAwesome,
                    tooltip = "Trigger AI Inline Completion",
                    tint = palette.primaryAccent,
                    isActive = isAutoDetecting,
                    palette = palette,
                    testTag = "trigger_ai_autocomplete_button",
                    onClick = onTriggerAutoComplete
                )
                EditorActionIconButton(
                    icon = Icons.Default.Add,
                    tooltip = stringResource(R.string.new_file),
                    tint = palette.textSecondary,
                    isActive = false,
                    palette = palette,
                    testTag = "editor_new_file_button",
                    onClick = onNewFileClicked
                )
            }
        }

        // 2. Top VS Code Breadcrumb, Project Explorer Picker & AI Model Selector Bar (28dp height — places AI Model & Thinking Level at the TOP!)
        if (!isWelcomeTabActive && activeFile != null) {
            val activeSymbol = remember(symbols, cursorLine) {
                symbols.lastOrNull { it.line <= cursorLine } ?: symbols.firstOrNull()
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(palette.editorBg)
                    .border(width = 0.5.dp, color = palette.borderColor)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left: Clickable Workspace Project & File Explorer Picker + Symbol Outline
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        Row(
                            modifier = Modifier
                                .background(palette.sidebarBg, RoundedCornerShape(3.dp))
                                .border(0.5.dp, palette.borderColor, RoundedCornerShape(3.dp))
                                .clickable { showProjectFilesMenu = true }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                .testTag("breadcrumb_project_files_picker"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = "Project Files",
                                tint = Color(0xFFE8AB53),
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${project?.name ?: "Workspace"} › ${activeFile.path}",
                                color = palette.textPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "(${allFiles.size})",
                                color = palette.primaryAccent,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Switch Project File",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showProjectFilesMenu,
                            onDismissRequest = { showProjectFilesMenu = false },
                            modifier = Modifier.background(palette.sidebarBg)
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "📂 Open Full VS Code Explorer Side Bar",
                                        color = palette.primaryAccent,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                onClick = {
                                    showProjectFilesMenu = false
                                    onOpenExplorer()
                                }
                            )
                            allFiles.forEach { file ->
                                val isCurrent = file.id == activeFile.id
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            LanguageBadgeDot(language = file.language, palette = palette)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Column {
                                                Text(
                                                    text = if (isCurrent) "✓ ${file.name}" else file.name,
                                                    color = if (isCurrent) palette.primaryAccent else palette.textPrimary,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                                                )
                                                Text(
                                                    text = file.path,
                                                    color = palette.textSecondary,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 9.sp
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        showProjectFilesMenu = false
                                        onSelectFileTab(file)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "+ Create New File in Project…",
                                        color = Color(0xFF4EC9B0),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                onClick = {
                                    showProjectFilesMenu = false
                                    onNewFileClicked()
                                }
                            )
                        }
                    }

                    if (symbols.isNotEmpty()) {
                        Text(
                            text = " › ",
                            color = palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp
                        )
                        Box {
                            Row(
                                modifier = Modifier
                                    .background(palette.activeLineBg, RoundedCornerShape(2.dp))
                                    .clickable { showSymbolOutlineMenu = true }
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                    .testTag("breadcrumb_symbol_picker"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "ƒ ${activeSymbol?.name ?: "Symbols"}",
                                    color = palette.syntaxFunction,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Select Symbol",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(12.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showSymbolOutlineMenu,
                                onDismissRequest = { showSymbolOutlineMenu = false },
                                modifier = Modifier.background(palette.sidebarBg)
                            ) {
                                symbols.forEach { sym ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${sym.kind.uppercase().first()}  ${sym.name}  (Ln ${sym.line})",
                                                color = palette.textPrimary,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 11.sp
                                            )
                                        },
                                        onClick = {
                                            showSymbolOutlineMenu = false
                                            onJumpToLine(sym.line)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Right: Top AI Model & Thinking Level Selector Pills (Moved out of the bottom typing row so the bottom input box has 100% width!)
                TopAiModelAndThinkingSelector(
                    availableModels = availableAiModels,
                    selectedProvider = selectedAiProvider,
                    selectedThinkingLevel = selectedThinkingLevel,
                    palette = palette,
                    onSelectProvider = onSelectAiProvider,
                    onSelectThinkingLevel = onSelectThinkingLevel,
                    onOpenAiKeysDialog = onOpenAiKeysDialog,
                    onOpenWelcomeSso = onSelectWelcomeTab
                )
            }
        }

        // 3. Main Editor Canvas (hidden temporarily when Inline AI Chat is expanded to full-screen)
        if (!isFullScreenInlineChat) {
        if (isWelcomeTabActive || activeFile == null) {
            VsCodeWelcomeTab(
                isSignedIn = isSignedIn,
                currentUserId = currentUserId,
                projects = projects,
                files = allFiles,
                palette = palette,
                onAuthSuccess = onAuthSuccess,
                onNewFileClick = onNewFileClicked,
                onNewProjectClick = onNewProjectClicked,
                onOpenCommandPalette = onOpenCommandPalette,
                onOpenGlobalSearch = onOpenGlobalSearch,
                onOpenTerminal = onOpenTerminal,
                onOpenAiCopilot = onOpenAiCopilot,
                onOpenDiffViewer = onToggleDiffMode,
                onOpenRunDebug = onOpenRunDebug,
                onOpenExtensions = onOpenExtensions,
                onOpenThemes = onOpenThemes,
                onSelectProject = onSelectProject,
                onOpenFile = onSelectFileTab,
                onOpenAiKeysDialog = onOpenAiKeysDialog,
                connectedAiModelsCount = availableAiModels.size,
                onOpenLivePreview = onOpenLivePreview,
                onRunSandbox = onRunActiveCode,
                onOpenWebsitePentest = onOpenWebsitePentest,
                modifier = Modifier.weight(1f)
            )
        } else if (isDiffModeActive) {
            VsCodeGitDiffViewer(
                fileName = activeFile.name,
                originalContent = baselineCommittedContent,
                modifiedContent = editorBuffer,
                palette = palette,
                onCloseDiff = onToggleDiffMode,
                modifier = Modifier.weight(1f)
            )
        } else if (isLivePreviewActive && canPreviewWeb) {
            val previewEntryFile = if (isHtmlOrWebContent) activeFile else workspaceHtmlEntry ?: activeFile
            val liveWorkspaceFiles = remember(allFiles, activeFile.id, editorBuffer) {
                allFiles.map { f -> if (f.id == activeFile.id) f.copy(content = editorBuffer) else f }
            }
            val liveHtmlContent = if (previewEntryFile.id == activeFile.id) editorBuffer else previewEntryFile.content
            VsCodeLiveHtmlPreviewPane(
                filePath = previewEntryFile.path,
                htmlContent = liveHtmlContent,
                workspaceFiles = liveWorkspaceFiles,
                palette = palette,
                onClosePreview = onToggleLivePreview,
                modifier = Modifier.weight(1f)
            )
        } else {
            val lines = remember(editorBuffer) { editorBuffer.lines() }
            val lineCount = lines.size.coerceAtLeast(1)
            val fontSize = settings.fontSizeSp.toInt().coerceIn(10, 24)
            val lineHeightSp = (fontSize + 6).sp

            val density = LocalDensity.current
            val lineHeightPx = remember(lineHeightSp, density) { with(density) { lineHeightSp.toPx() } }
            val verticalPadPx = remember(density) { with(density) { 10.dp.toPx() } }
            val lineNumbersText = remember(lineCount) {
                buildString(lineCount * 4) {
                    for (i in 1..lineCount) {
                        if (i > 1) append('\n')
                        append(i)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                // Primary Editor Group
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    // O(1) Virtualized VS Code Gutter (Breakpoints + Line Numbers)
                    Box(
                        modifier = Modifier
                            .width(50.dp)
                            .fillMaxHeight()
                            .background(palette.editorBg)
                            .verticalScroll(verticalScrollState)
                            .drawBehind {
                                if (cursorLine in 1..lineCount) {
                                    drawRect(
                                        color = palette.activeLineBg,
                                        topLeft = Offset(0f, verticalPadPx + (cursorLine - 1) * lineHeightPx),
                                        size = Size(size.width, lineHeightPx)
                                    )
                                }
                                val dotRadius = 3.5.dp.toPx()
                                val dotX = 7.dp.toPx()
                                breakpoints.forEach { bp ->
                                    if (bp in 1..lineCount) {
                                        drawCircle(
                                            color = Color(0xFFE51400),
                                            radius = dotRadius,
                                            center = Offset(dotX, verticalPadPx + (bp - 0.5f) * lineHeightPx)
                                        )
                                    }
                                }
                            }
                            .pointerInput(lineCount, lineHeightPx) {
                                detectTapGestures { offset ->
                                    val clickedLine = ((offset.y - verticalPadPx) / lineHeightPx).toInt() + 1
                                    if (clickedLine in 1..lineCount) {
                                        onToggleBreakpoint(clickedLine)
                                    }
                                }
                            }
                            .padding(vertical = 10.dp, horizontal = 6.dp)
                    ) {
                        Text(
                            text = lineNumbersText,
                            color = palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = fontSize.sp,
                            lineHeight = lineHeightSp,
                            textAlign = TextAlign.End,
                            softWrap = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // 1px Gutter Divider
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(palette.borderColor.copy(alpha = 0.5f))
                    )

                    // Editable Syntax-Highlighted Code Canvas
                    val editorModifier = if (settings.wordWrap) {
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(verticalScrollState)
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    } else {
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(verticalScrollState)
                            .horizontalScroll(horizontalScrollState)
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    }

                    BasicTextField(
                        value = editorBuffer,
                        onValueChange = { updated ->
                            val estimatedLine = updated.count { it == '\n' } + 1
                            val lastLineLen = updated.substringAfterLast('\n').length + 1
                            onEditorTextChanged(updated, estimatedLine.coerceAtMost(lineCount + 5), lastLineLen)
                        },
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = fontSize.sp,
                            lineHeight = lineHeightSp,
                            color = palette.textPrimary
                        ),
                        cursorBrush = SolidColor(palette.primaryAccent),
                        visualTransformation = syntaxTransformation,
                        modifier = editorModifier.testTag("code_editor_input")
                    )

                    // VS Code Minimap
                    if (settings.showMinimap) {
                        CodeMinimapStrip(
                            lines = lines,
                            activeLine = cursorLine,
                            palette = palette,
                            modifier = Modifier
                                .width(42.dp)
                                .fillMaxHeight()
                                .background(palette.editorBg)
                                .border(0.5.dp, palette.borderColor.copy(alpha = 0.4f))
                        )
                    }
                }

                // Optional Side-by-Side Split Editor Group (Ctrl+\)
                if (isSplitEditorActive) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(palette.primaryAccent)
                    )
                    SecondarySplitEditorPane(
                        file = secondarySplitFile ?: activeFile,
                        palette = palette,
                        fontSize = fontSize,
                        onCloseSplit = onToggleSplitEditor,
                        modifier = Modifier
                            .weight(0.85f)
                            .fillMaxHeight()
                    )
                }
            }
        }

        // 4. Inline Gemini Auto-Detect Ghost Completion Banner
        AnimatedVisibility(visible = inlineSuggestion != null) {
            if (inlineSuggestion != null) {
                InlineCompletionCard(
                    suggestion = inlineSuggestion,
                    palette = palette,
                    onAccept = onAcceptSuggestion,
                    onDismiss = onDismissSuggestion
                )
            }
        }

        // 5. Ultra-Slim VS Code Developer Key & AI Toggle Strip (22dp height)
        DeveloperSymbolBar(
            palette = palette,
            isAiBarOpen = isInlineAiCoderOpen,
            isLivePreviewActive = isLivePreviewActive,
            canPreviewWeb = canPreviewWeb,
            onToggleAiBar = onToggleInlineAiCoder,
            onToggleLivePreview = onToggleLivePreview,
            onRunSandbox = onRunActiveCode,
            onFormatDocument = onFormatDocument,
            onInsertSymbol = onInsertSymbol,
            onOpenCommandPalette = onOpenCommandPalette,
            onOpenTerminal = onOpenTerminal,
            onToggleDiff = onToggleDiffMode,
            onToggleSplit = onToggleSplitEditor
        )
        }

        // 6. Full-Width Bottom AI Chat & Prompt Dock (can expand to full-screen height!)
        AnimatedVisibility(
            visible = !isWelcomeTabActive && activeFile != null && isInlineAiCoderOpen,
            modifier = if (isFullScreenInlineChat) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth()
        ) {
            if (activeFile != null) {
                BottomAiComposerDock(
                    activeFile = activeFile,
                    availableModels = availableAiModels,
                    selectedProvider = selectedAiProvider,
                    isDirectCoding = isDirectCodingInEditor,
                    thinkingTrace = aiThinkingTrace,
                    actionStatus = aiActionStatus,
                    streamingText = aiStreamingText,
                    chatMessages = aiChatMessages,
                    pendingAttachments = pendingAiAttachments,
                    hasUndoSnapshot = hasUndoAiSnapshot,
                    palette = palette,
                    onOpenAiKeysDialog = onOpenAiKeysDialog,
                    onCodeWithAi = onCodeDirectlyInEditor,
                    onAttachUris = onAttachAiUris,
                    onRemovePendingAttachment = onRemovePendingAiAttachment,
                    onImportAttachmentToWorkspace = onImportAttachmentToWorkspace,
                    onUndoAiEdit = onUndoLastAiEdit,
                    onDismissTrace = onClearAiActivityTrace,
                    onClearChatHistory = onClearAiChatHistory,
                    onOpenWorkspaceFileByPath = onOpenWorkspaceFileByPath,
                    onConfirmDeleteFile = onConfirmAgentDeleteFile,
                    onDismissDeleteFile = onDismissAgentDeleteFile,
                    onCollapseAiBar = {
                        isInlineChatMaximized = false
                        onToggleInlineAiCoder()
                    },
                    isMaximized = isFullScreenInlineChat,
                    onToggleMaximize = { isInlineChatMaximized = !isInlineChatMaximized },
                    isHtmlOrWebContent = canPreviewWeb,
                    onOpenLivePreview = onOpenLivePreview,
                    appLanguage = appLanguage,
                    modifier = if (isFullScreenInlineChat) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private fun shortModelLabel(provider: AiProviderModel?): String {
    return provider?.badge ?: "Connect AI"
}

private fun compactVendorTag(provider: AiProviderModel): String {
    return when (provider.vendor) {
        AiVendorGroup.ANTHROPIC -> when {
            provider.providerName.contains("api.mwapi.dev", ignoreCase = true) -> "mwapi"
            provider.providerName.contains("Gateway", ignoreCase = true) -> "Proxy"
            else -> "Claude"
        }
        AiVendorGroup.DEEPSEEK -> "DeepSeek"
        AiVendorGroup.GOOGLE_API -> "Gemini"
        AiVendorGroup.GOOGLE_SSO -> "SSO"
    }
}

@Composable
private fun TopAiModelAndThinkingSelector(
    availableModels: List<AiProviderModel>,
    selectedProvider: AiProviderModel?,
    selectedThinkingLevel: AiThinkingLevel,
    palette: IdeThemePalette,
    onSelectProvider: (AiProviderModel) -> Unit,
    onSelectThinkingLevel: (AiThinkingLevel) -> Unit,
    onOpenAiKeysDialog: () -> Unit,
    onOpenWelcomeSso: () -> Unit
) {
    var showModelMenu by remember { mutableStateOf(false) }
    var showThinkingLevelMenu by remember { mutableStateOf(false) }
    val hasAuthenticatedModels = availableModels.isNotEmpty()
    val activeProvider = selectedProvider?.let { sel ->
        availableModels.find { it.id == sel.id }
    } ?: availableModels.firstOrNull()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 1. Top AI Model Selector Pill
        Box {
            Row(
                modifier = Modifier
                    .background(palette.sidebarBg, RoundedCornerShape(4.dp))
                    .border(0.5.dp, palette.primaryAccent.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                    .clickable { showModelMenu = true }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .testTag("top_model_selector_pill"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = if (hasAuthenticatedModels) palette.primaryAccent else Color(0xFFCCA700),
                    modifier = Modifier.size(10.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = if (hasAuthenticatedModels) shortModelLabel(activeProvider) else "Connect AI",
                    color = palette.textPrimary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Select AI Model",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(11.dp)
                )
            }

            val listScrollState = rememberScrollState()
            DropdownMenu(
                expanded = showModelMenu,
                onDismissRequest = { showModelMenu = false },
                shape = RoundedCornerShape(10.dp),
                containerColor = palette.sidebarBg,
                border = BorderStroke(1.dp, palette.borderColor),
                modifier = Modifier
                    .width(248.dp)
                    .testTag("ai_model_picker_popup")
            ) {
                // Pinned compact header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = palette.primaryAccent,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "AI Models (${availableModels.size})",
                            color = palette.textPrimary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (availableModels.size > 4) {
                        Text(
                            text = "↕ Slide",
                            color = palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(palette.borderColor)
                )

                // Bounded, vertically-scrollable ("slide up and down") model list
                if (availableModels.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable {
                                showModelMenu = false
                                onOpenWelcomeSso()
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "🔐 Sign in with Google SSO",
                                color = palette.primaryAccent,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Unlocks Firebase Gemini models",
                                color = palette.textSecondary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 186.dp)
                            .testTag("ai_model_picker_scroll_list")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(listScrollState)
                                .padding(
                                    start = 4.dp,
                                    end = if (listScrollState.maxValue > 0) 9.dp else 4.dp,
                                    top = 4.dp,
                                    bottom = 4.dp
                                ),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            availableModels.forEach { provider ->
                                val isSelected = provider.id == activeProvider?.id
                                val showSecondaryId = !provider.displayName.equals(
                                    provider.modelId,
                                    ignoreCase = true
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 38.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            if (isSelected) palette.selectionBg.copy(alpha = 0.65f)
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            showModelMenu = false
                                            onSelectProvider(provider)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                        .testTag("ai_model_option_${provider.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = palette.primaryAccent,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.width(13.dp))
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = provider.displayName,
                                            color = if (isSelected) palette.primaryAccent else palette.textPrimary,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (showSecondaryId) {
                                            Text(
                                                text = provider.modelId,
                                                color = palette.textSecondary,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 8.5.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    if (provider.supportsThinkingLevels) {
                                        Text(
                                            text = "🧠",
                                            fontSize = 9.sp
                                        )
                                    }

                                    Surface(
                                        color = if (isSelected) {
                                            palette.primaryAccent.copy(alpha = 0.22f)
                                        } else {
                                            palette.editorBg
                                        },
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            text = compactVendorTag(provider),
                                            color = if (isSelected) palette.primaryAccent else palette.textSecondary,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (listScrollState.maxValue > 0) {
                            val trackColor = palette.borderColor.copy(alpha = 0.35f)
                            val thumbColor = palette.primaryAccent.copy(alpha = 0.75f)
                            Canvas(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .width(3.dp)
                                    .padding(vertical = 4.dp, horizontal = 0.dp)
                            ) {
                                val viewportH = size.height
                                val totalH = viewportH + listScrollState.maxValue.toFloat()
                                val thumbH = (viewportH * (viewportH / totalH)).coerceIn(18f, viewportH)
                                val scrollFraction = (listScrollState.value.toFloat() / listScrollState.maxValue.toFloat())
                                    .coerceIn(0f, 1f)
                                val thumbTop = scrollFraction * (viewportH - thumbH)
                                drawRoundRect(
                                    color = trackColor,
                                    topLeft = Offset.Zero,
                                    size = size,
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f)
                                )
                                drawRoundRect(
                                    color = thumbColor,
                                    topLeft = Offset(0f, thumbTop),
                                    size = Size(size.width, thumbH),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f)
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(palette.borderColor)
                )

                // Compact Thinking Level bar directly inside the picker window
                if (availableModels.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "🧠",
                            fontSize = 10.sp
                        )
                        AiThinkingLevel.entries.forEach { level ->
                            val isSelected = level == selectedThinkingLevel
                            val thinkingActive = activeProvider?.supportsThinkingLevels != false
                            Surface(
                                color = if (isSelected && thinkingActive) {
                                    palette.primaryAccent.copy(alpha = 0.22f)
                                } else {
                                    palette.editorBg
                                },
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .border(
                                        width = if (isSelected && thinkingActive) 1.dp else 0.5.dp,
                                        color = if (isSelected && thinkingActive) palette.primaryAccent else palette.borderColor,
                                        shape = RoundedCornerShape(4.dp)
                                    )
                                    .clickable { onSelectThinkingLevel(level) }
                                    .padding(vertical = 4.dp)
                                    .testTag("popup_thinking_${level.name.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = level.shortBadge,
                                        color = if (isSelected && thinkingActive) palette.primaryAccent else palette.textSecondary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(palette.borderColor)
                    )
                }

                // Pinned compact footer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .clickable {
                            showModelMenu = false
                            onOpenAiKeysDialog()
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("manage_ai_keys_menu_item"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "⚙ Connect / Manage AI Keys…",
                        color = palette.secondaryAccent,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 2. Top Thinking Level Selector Pill
        if (hasAuthenticatedModels) {
            Box {
                val thinkingSupported = activeProvider?.supportsThinkingLevels != false
                Row(
                    modifier = Modifier
                        .background(palette.sidebarBg, RoundedCornerShape(4.dp))
                        .border(0.5.dp, palette.borderColor, RoundedCornerShape(4.dp))
                        .clickable { showThinkingLevelMenu = true }
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                        .testTag("top_thinking_level_pill"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (thinkingSupported) "🧠 ${selectedThinkingLevel.shortBadge}" else "⚡ ${selectedThinkingLevel.shortBadge}",
                        color = if (thinkingSupported) palette.secondaryAccent else palette.textSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Select Thinking Level",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(11.dp)
                    )
                }

                DropdownMenu(
                    expanded = showThinkingLevelMenu,
                    onDismissRequest = { showThinkingLevelMenu = false },
                    modifier = Modifier.background(palette.sidebarBg)
                ) {
                    AiThinkingLevel.entries.forEach { level ->
                        val isSelected = level == selectedThinkingLevel
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = if (isSelected) "✓ ${level.label}" else "   ${level.label}",
                                        color = if (isSelected) palette.primaryAccent else palette.textPrimary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = "   ${level.description}",
                                        color = palette.textSecondary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp
                                    )
                                }
                            },
                            onClick = {
                                showThinkingLevelMenu = false
                                onSelectThinkingLevel(level)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VsCodeLiveHtmlPreviewPane(
    filePath: String,
    htmlContent: String,
    workspaceFiles: List<CodeFile> = emptyList(),
    palette: IdeThemePalette,
    onClosePreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    var reloadNonce by remember { mutableIntStateOf(0) }
    var consoleLogs by remember { mutableStateOf<List<String>>(emptyList()) }
    var showConsoleDrawer by remember { mutableStateOf(false) }

    val bundledHtml = remember(htmlContent, workspaceFiles, reloadNonce) {
        com.example.data.remote.CodeExecutionEngine.bundleWebWorkspaceHtml(
            entryHtml = htmlContent,
            workspaceFiles = workspaceFiles
        )
    }
    val linkedAssetCount = remember(workspaceFiles) {
        workspaceFiles.count {
            it.path.endsWith(".css", ignoreCase = true) ||
                it.path.endsWith(".js", ignoreCase = true)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.editorBg)
    ) {
        // VS Code Simple Browser / Live Server Address Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(palette.sidebarBg)
                .border(0.5.dp, palette.borderColor)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Language,
                    contentDescription = null,
                    tint = Color(0xFF4EC9B0),
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(palette.editorBg, RoundedCornerShape(3.dp))
                        .border(0.5.dp, palette.borderColor, RoundedCornerShape(3.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "http://localhost:5500/$filePath" +
                            if (linkedAssetCount > 0) " (bundled +$linkedAssetCount CSS/JS)" else "",
                        color = palette.textPrimary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            if (showConsoleDrawer) palette.selectionBg else palette.editorBg,
                            RoundedCornerShape(3.dp)
                        )
                        .border(0.5.dp, palette.borderColor, RoundedCornerShape(3.dp))
                        .clickable { showConsoleDrawer = !showConsoleDrawer }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("live_preview_console_toggle")
                ) {
                    Text(
                        text = "Console (${consoleLogs.size})",
                        color = if (consoleLogs.any { it.startsWith("[ERROR") }) Color(0xFFF48771) else Color(0xFF4EC9B0),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(
                    onClick = {
                        consoleLogs = emptyList()
                        reloadNonce++
                    },
                    modifier = Modifier.size(22.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reload Preview",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .background(palette.primaryAccent, RoundedCornerShape(3.dp))
                        .clickable { onClosePreview() }
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "</> Back to Code",
                        color = Color.White,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Interactive WebView Canvas
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    webViewClient = WebViewClient()
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage?): Boolean {
                            if (consoleMessage != null) {
                                val lvl = consoleMessage.messageLevel()?.name ?: "LOG"
                                val entry = "[$lvl Ln ${consoleMessage.lineNumber()}] ${consoleMessage.message()}"
                                consoleLogs = (consoleLogs + entry).takeLast(80)
                            }
                            return true
                        }
                    }
                }
            },
            update = { webView ->
                val _trigger = reloadNonce
                webView.loadDataWithBaseURL(
                    "https://localhost:5500/",
                    bundledHtml,
                    "text/html",
                    "UTF-8",
                    null
                )
            },
            modifier = Modifier
                .weight(if (showConsoleDrawer) 0.68f else 1f)
                .fillMaxWidth()
                .testTag("vscode_live_html_webview")
        )

        if (showConsoleDrawer) {
            Column(
                modifier = Modifier
                    .weight(0.32f)
                    .fillMaxWidth()
                    .background(palette.sidebarBg)
                    .border(0.5.dp, palette.borderColor)
                    .padding(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "JAVASCRIPT CONSOLE (LIVE WEBVIEW)",
                        color = palette.textSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Clear",
                        color = palette.primaryAccent,
                        fontSize = 9.5.sp,
                        modifier = Modifier.clickable { consoleLogs = emptyList() }
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    if (consoleLogs.isEmpty()) {
                        item {
                            Text(
                                text = "No console.log / console.error messages emitted yet.",
                                color = palette.textSecondary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp
                            )
                        }
                    } else {
                        items(consoleLogs) { logLine ->
                            Text(
                                text = logLine,
                                color = if (logLine.startsWith("[ERROR")) Color(0xFFF48771) else palette.textPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomAiComposerDock(
    activeFile: CodeFile,
    availableModels: List<AiProviderModel>,
    selectedProvider: AiProviderModel?,
    isDirectCoding: Boolean,
    thinkingTrace: String?,
    actionStatus: String?,
    streamingText: String = "",
    chatMessages: List<AiChatTurn>,
    pendingAttachments: List<AiAttachment> = emptyList(),
    hasUndoSnapshot: Boolean,
    palette: IdeThemePalette,
    onOpenAiKeysDialog: () -> Unit,
    onCodeWithAi: (String) -> Unit,
    onAttachUris: (List<Uri>) -> Unit = {},
    onRemovePendingAttachment: (String) -> Unit = {},
    onImportAttachmentToWorkspace: (AiAttachment) -> Unit = {},
    onUndoAiEdit: () -> Unit,
    onDismissTrace: () -> Unit,
    onClearChatHistory: () -> Unit,
    onOpenWorkspaceFileByPath: (String) -> Unit = {},
    onConfirmDeleteFile: (String, String) -> Unit = { _, _ -> },
    onDismissDeleteFile: (String, String) -> Unit = { _, _ -> },
    onCollapseAiBar: () -> Unit,
    isMaximized: Boolean = false,
    onToggleMaximize: () -> Unit = {},
    isHtmlOrWebContent: Boolean = false,
    onOpenLivePreview: () -> Unit = {},
    appLanguage: String = "en",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var instruction by remember { mutableStateOf("") }
    var isThinkingExpanded by remember { mutableStateOf(false) }
    var isChatThreadExpanded by remember { mutableStateOf(false) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var copiedTurnId by remember { mutableStateOf<String?>(null) }
    val chatListState = rememberLazyListState()

    LaunchedEffect(copiedTurnId) {
        if (copiedTurnId != null) {
            delay(1800L)
            copiedTurnId = null
        }
    }
    val hasAuthenticatedModels = availableModels.isNotEmpty()
    val activeProvider = selectedProvider?.let { sel ->
        availableModels.find { it.id == sel.id }
    } ?: availableModels.firstOrNull()

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(5)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAttachUris(uris)
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAttachUris(uris)
        }
    }

    // A. Persistent Multi-Turn Conversation Thread & Live Status Strip
    val isChatReply = actionStatus?.startsWith("💬") == true
    val isErrorStatus = actionStatus?.startsWith("⚠") == true
    val isAppCheckError = isErrorStatus && actionStatus.orEmpty().contains("App Check", ignoreCase = true)

    LaunchedEffect(isDirectCoding, isAppCheckError) {
        if (!isDirectCoding) {
            isThinkingExpanded = isAppCheckError
        }
    }

    LaunchedEffect(chatMessages.lastOrNull()?.pendingDeletions?.size) {
        if (chatMessages.lastOrNull()?.pendingDeletions?.isNotEmpty() == true) {
            isChatThreadExpanded = true
        }
    }

    LaunchedEffect(chatMessages.size, isDirectCoding) {
        val totalItems = chatMessages.size + if (isDirectCoding) 1 else 0
        if (totalItems > 0) {
            chatListState.animateScrollToItem(totalItems - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.sidebarBg)
            .border(width = 0.5.dp, color = palette.borderColor)
            .testTag("bottom_ai_composer_dock")
    ) {
        val showAddKeyQuickAction = isErrorStatus && (
            isAppCheckError ||
                actionStatus.orEmpty().contains("Gemini Key", ignoreCase = true) ||
                actionStatus.orEmpty().contains("API key", ignoreCase = true) ||
                actionStatus.orEmpty().contains("authenticated", ignoreCase = true) ||
                actionStatus.orEmpty().contains("مفتاح")
            )
        val showThreadSection = chatMessages.isNotEmpty() || isDirectCoding || !actionStatus.isNullOrBlank() || isMaximized

        AnimatedVisibility(
            visible = showThreadSection,
            modifier = if (isMaximized) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = (if (isMaximized) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                    .background(Color(0xFF1A1D21))
                    .border(width = 0.5.dp, color = if (isErrorStatus) Color(0xFFF48771) else palette.borderColor)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                // Header bar with message count, Expand/Compact toggle, Quick Actions, and New Chat
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                if (chatMessages.isNotEmpty()) {
                                    isChatThreadExpanded = !isChatThreadExpanded
                                } else if (!thinkingTrace.isNullOrBlank()) {
                                    isThinkingExpanded = !isThinkingExpanded
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isDirectCoding) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(11.dp),
                                strokeWidth = 1.5.dp,
                                color = palette.primaryAccent
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                        }
                        Text(
                            text = if (isDirectCoding) {
                                actionStatus ?: "⚡ ${activeProvider?.displayName ?: "AI"} is replying…"
                            } else if (chatMessages.isNotEmpty()) {
                                if (appLanguage == "ar") {
                                    "💬 محادثة متصلة (${chatMessages.size} رسائل) • ${activeProvider?.badge ?: "AI"}"
                                } else {
                                    "💬 Chat Thread (${chatMessages.size}) • ${activeProvider?.badge ?: "AI"}"
                                }
                            } else {
                                actionStatus.orEmpty()
                            },
                            color = if (isErrorStatus && chatMessages.isEmpty()) Color(0xFFF48771) else palette.textPrimary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (chatMessages.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = if (isChatThreadExpanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                                contentDescription = "Resize Chat Thread",
                                tint = palette.secondaryAccent,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        if (!thinkingTrace.isNullOrBlank()) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .background(palette.editorBg, RoundedCornerShape(3.dp))
                                    .clickable { isThinkingExpanded = !isThinkingExpanded }
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = if (isThinkingExpanded) "Hide Why" else "Why",
                                    color = palette.secondaryAccent,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 8.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (isAppCheckError && !isDirectCoding) {
                            Box(
                                modifier = Modifier
                                    .background(Color(0xFF2D2D30), RoundedCornerShape(3.dp))
                                    .border(0.5.dp, palette.secondaryAccent, RoundedCornerShape(3.dp))
                                    .clickable {
                                        val token = getAppCheckDebugToken(context)
                                        if (!token.isNullOrBlank()) {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("AppCheckDebugToken", token))
                                            val toastMsg = if (appLanguage == "ar") {
                                                "تم نسخ رمز App Check:\n$token"
                                            } else {
                                                "Copied App Check Token:\n$token"
                                            }
                                            Toast.makeText(context, toastMsg, Toast.LENGTH_LONG).show()
                                        } else {
                                            Toast.makeText(context, "Release build uses Play/reCAPTCHA attestation (no debug token).", Toast.LENGTH_SHORT).show()
                                        }
                                        isThinkingExpanded = true
                                    }
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                                    .testTag("copy_app_check_token_button")
                            ) {
                                Text(
                                    text = if (appLanguage == "ar") "📋 الرمز" else "📋 Token",
                                    color = palette.secondaryAccent,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        if (showAddKeyQuickAction && !isDirectCoding) {
                            Box(
                                modifier = Modifier
                                    .background(palette.primaryAccent, RoundedCornerShape(3.dp))
                                    .clickable { onOpenAiKeysDialog() }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .testTag("error_open_ai_keys_button")
                            ) {
                                Text(
                                    text = if (appLanguage == "ar") "🔑 أضف مفتاح" else "🔑 Add Key",
                                    color = Color.White,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        if (isHtmlOrWebContent && !isDirectCoding) {
                            Box(
                                modifier = Modifier
                                    .background(Color(0xFF1E3A20), RoundedCornerShape(3.dp))
                                    .border(0.5.dp, Color(0xFF4EC9B0), RoundedCornerShape(3.dp))
                                    .clickable { onOpenLivePreview() }
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "🌐 Preview",
                                    color = Color.White,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        if (hasUndoSnapshot && !isDirectCoding && !isChatReply) {
                            Box(
                                modifier = Modifier
                                    .background(Color(0xFF4B1818), RoundedCornerShape(3.dp))
                                    .clickable { onUndoAiEdit() }
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                    .testTag("undo_ai_edit_button")
                            ) {
                                Text(
                                    text = "↶ Undo",
                                    color = Color(0xFFF48771),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        // Full-Screen Expand / Restore Chat Window Button
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(
                                    if (isMaximized) palette.primaryAccent.copy(alpha = 0.25f) else palette.editorBg,
                                    RoundedCornerShape(4.dp)
                                )
                                .border(
                                    0.6.dp,
                                    if (isMaximized) palette.primaryAccent else palette.borderColor,
                                    RoundedCornerShape(4.dp)
                                )
                                .clickable { onToggleMaximize() }
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                                .testTag("inline_chat_maximize_button")
                        ) {
                            Icon(
                                imageVector = if (isMaximized) Icons.Default.CloseFullscreen else Icons.Default.OpenInFull,
                                contentDescription = if (isMaximized) "Restore chat window" else "Expand chat window",
                                tint = if (isMaximized) palette.primaryAccent else palette.textPrimary,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = if (isMaximized) {
                                    if (appLanguage == "ar") "تصغير" else "Restore"
                                } else {
                                    if (appLanguage == "ar") "تكبير" else "Expand"
                                },
                                color = if (isMaximized) palette.primaryAccent else palette.textPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        if (chatMessages.isNotEmpty() && !isDirectCoding) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .background(palette.editorBg, RoundedCornerShape(3.dp))
                                    .border(0.5.dp, palette.borderColor, RoundedCornerShape(3.dp))
                                    .clickable { onClearChatHistory() }
                                    .padding(horizontal = 5.dp, vertical = 3.dp)
                                    .testTag("inline_new_chat_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "New Chat",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(10.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = if (appLanguage == "ar") "جديد" else "New",
                                    color = palette.textSecondary,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        } else if (!isDirectCoding && !isMaximized) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss AI status",
                                tint = palette.textSecondary,
                                modifier = Modifier
                                    .size(12.dp)
                                    .clickable { onDismissTrace() }
                            )
                        }
                    }
                }

                // Scrollable Multi-Turn Messages List
                if (chatMessages.isNotEmpty() || isDirectCoding) {
                    Spacer(modifier = Modifier.height(4.dp))
                    LazyColumn(
                        state = chatListState,
                        modifier = (if (isMaximized) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth().heightIn(max = if (isChatThreadExpanded) 320.dp else 156.dp))
                            .testTag("inline_chat_history_list"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(chatMessages, key = { it.id }) { turn ->
                            val isUser = turn.role == "user"
                            val fullCopyableText = remember(turn.content, turn.codeText) {
                                if (turn.codeText.isNotBlank() && !turn.content.contains(turn.codeText)) {
                                    "${turn.content}\n\n${turn.codeText}".trim()
                                } else {
                                    turn.content.ifBlank { turn.codeText }.trim()
                                }
                            }
                            val isCopied = copiedTurnId == turn.id
                            val isCodeCopied = copiedTurnId == "${turn.id}_code"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth(if (isUser) 0.86f else 0.98f)
                                        .background(
                                            when {
                                                isUser -> palette.selectionBg.copy(alpha = 0.72f)
                                                turn.isError -> Color(0xFF3A1E1E)
                                                else -> palette.editorBg
                                            },
                                            RoundedCornerShape(6.dp)
                                        )
                                        .border(
                                            width = 0.5.dp,
                                            color = when {
                                                isUser -> palette.primaryAccent.copy(alpha = 0.5f)
                                                turn.isError -> Color(0xFFF48771)
                                                else -> palette.borderColor
                                            },
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isUser) {
                                                if (appLanguage == "ar") "أنت" else "You"
                                            } else {
                                                turn.modelBadge.ifBlank { "AI" }
                                            },
                                            color = if (isUser) palette.primaryAccent else if (turn.isError) Color(0xFFF48771) else palette.secondaryAccent,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (turn.timestampLabel.isNotBlank()) {
                                                Text(
                                                    text = turn.timestampLabel,
                                                    color = palette.textSecondary,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 7.5.sp
                                                )
                                            }
                                            if (fullCopyableText.isNotBlank()) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .background(
                                                            if (isCopied) Color(0xFF173628) else palette.sidebarBg,
                                                            RoundedCornerShape(4.dp)
                                                        )
                                                        .border(
                                                            0.5.dp,
                                                            if (isCopied) Color(0xFF4EC9B0) else palette.borderColor,
                                                            RoundedCornerShape(4.dp)
                                                        )
                                                        .clickable {
                                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                            cm?.setPrimaryClip(ClipData.newPlainText("CodePulse AI Message", fullCopyableText))
                                                            copiedTurnId = turn.id
                                                            Toast.makeText(
                                                                context,
                                                                if (appLanguage == "ar") "✓ تم نسخ الرد إلى الحافظة" else "✓ Copied response to clipboard",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                        .testTag("inline_copy_turn_${turn.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = if (isCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                                                        contentDescription = if (appLanguage == "ar") "نسخ الرد" else "Copy message",
                                                        tint = if (isCopied) Color(0xFF4EC9B0) else palette.textSecondary,
                                                        modifier = Modifier.size(11.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(3.dp))
                                                    Text(
                                                        text = if (isCopied) {
                                                            if (appLanguage == "ar") "تم النسخ" else "Copied"
                                                        } else {
                                                            if (appLanguage == "ar") "نسخ" else "Copy"
                                                        },
                                                        color = if (isCopied) Color(0xFF4EC9B0) else palette.textSecondary,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontSize = 8.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                            if (!isUser && turn.codeText.isNotBlank()) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .background(
                                                            if (isCodeCopied) Color(0xFF173628) else palette.sidebarBg,
                                                            RoundedCornerShape(4.dp)
                                                        )
                                                        .border(
                                                            0.5.dp,
                                                            if (isCodeCopied) Color(0xFF4EC9B0) else palette.primaryAccent.copy(alpha = 0.6f),
                                                            RoundedCornerShape(4.dp)
                                                        )
                                                        .clickable {
                                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                            cm?.setPrimaryClip(ClipData.newPlainText("CodePulse AI Code", turn.codeText))
                                                            copiedTurnId = "${turn.id}_code"
                                                            Toast.makeText(
                                                                context,
                                                                if (appLanguage == "ar") "✓ تم نسخ الكود" else "✓ Copied code",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                        .testTag("inline_copy_code_${turn.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = if (isCodeCopied) Icons.Default.Check else Icons.Default.Code,
                                                        contentDescription = if (appLanguage == "ar") "نسخ الكود" else "Copy code",
                                                        tint = if (isCodeCopied) Color(0xFF4EC9B0) else palette.primaryAccent,
                                                        modifier = Modifier.size(11.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(3.dp))
                                                    Text(
                                                        text = if (isCodeCopied) {
                                                            if (appLanguage == "ar") "نُسخ" else "Copied"
                                                        } else {
                                                            if (appLanguage == "ar") "الكود" else "Code"
                                                        },
                                                        color = if (isCodeCopied) Color(0xFF4EC9B0) else palette.primaryAccent,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontSize = 8.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    if (turn.attachments.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 4.dp)
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            turn.attachments.forEach { att ->
                                                Row(
                                                    modifier = Modifier
                                                        .background(palette.sidebarBg, RoundedCornerShape(5.dp))
                                                        .border(0.5.dp, palette.primaryAccent.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    if (att.isImage && att.previewBitmap != null) {
                                                        Image(
                                                            bitmap = att.previewBitmap.asImageBitmap(),
                                                            contentDescription = att.name,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier
                                                                .size(28.dp)
                                                                .clip(RoundedCornerShape(4.dp))
                                                        )
                                                    } else {
                                                        Text(
                                                            text = if (att.isImage) "🖼" else "📄",
                                                            fontSize = 11.sp
                                                        )
                                                    }
                                                    Column {
                                                        Text(
                                                            text = att.name,
                                                            color = palette.textPrimary,
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1
                                                        )
                                                        Text(
                                                            text = att.sizeLabel,
                                                            color = palette.textSecondary,
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontSize = 7.5.sp
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    SelectionContainer {
                                        Text(
                                            text = turn.content,
                                            color = if (turn.isError) Color(0xFFF48771) else palette.textPrimary,
                                            fontSize = if (isMaximized) 12.5.sp else 11.sp,
                                            lineHeight = if (isMaximized) 18.sp else 15.sp
                                        )
                                    }

                                    if (turn.agentBadges.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            turn.agentBadges.forEach { badge ->
                                                val badgePrefix = when (badge.kind) {
                                                    "web" -> "🌐"
                                                    "read" -> "🔍"
                                                    "created" -> "✨"
                                                    "edited" -> "✏"
                                                    "renamed" -> "📦"
                                                    "deleted" -> "🗑"
                                                    "project" -> "📁"
                                                    else -> "📄"
                                                }
                                                val badgeBg = when (badge.kind) {
                                                    "web" -> Color(0xFF16334A)
                                                    "created" -> Color(0xFF173628)
                                                    "edited" -> Color(0xFF1E3246)
                                                    "deleted" -> Color(0xFF421C1C)
                                                    else -> palette.sidebarBg
                                                }
                                                val isClickableBadge = when (badge.kind) {
                                                    "deleted", "project" -> false
                                                    "web" -> badge.path.startsWith("http://") || badge.path.startsWith("https://")
                                                    else -> badge.path.isNotBlank()
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .background(badgeBg, RoundedCornerShape(4.dp))
                                                        .border(0.5.dp, palette.borderColor, RoundedCornerShape(4.dp))
                                                        .clickable(enabled = isClickableBadge) {
                                                            if (badge.kind == "web") {
                                                                runCatching {
                                                                    val intent = android.content.Intent(
                                                                        android.content.Intent.ACTION_VIEW,
                                                                        Uri.parse(badge.path)
                                                                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                    context.startActivity(intent)
                                                                }
                                                            } else {
                                                                onOpenWorkspaceFileByPath(badge.path)
                                                            }
                                                        }
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = "$badgePrefix ${badge.label}",
                                                        color = palette.textPrimary,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontSize = 8.5.sp,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (turn.pendingDeletions.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        turn.pendingDeletions.forEach { pending ->
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 4.dp)
                                                    .background(Color(0xFF3A1A1A), RoundedCornerShape(5.dp))
                                                    .border(0.8.dp, Color(0xFFF48771), RoundedCornerShape(5.dp))
                                                    .padding(8.dp)
                                            ) {
                                                Text(
                                                    text = if (appLanguage == "ar") {
                                                        "⚠ تأكيد حذف الملف: ${pending.path}"
                                                    } else {
                                                        "⚠ Confirm delete: ${pending.path}"
                                                    },
                                                    color = Color(0xFFF48771),
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                if (pending.reason.isNotBlank()) {
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = pending.reason,
                                                        color = palette.textSecondary,
                                                        fontSize = 9.5.sp
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .heightIn(min = 36.dp)
                                                            .background(Color(0xFFC93C37), RoundedCornerShape(4.dp))
                                                            .clickable { onConfirmDeleteFile(turn.id, pending.fileId) }
                                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                                            .testTag("confirm_delete_file_${pending.fileId}"),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = if (appLanguage == "ar") "تأكيد الحذف" else "Confirm Delete",
                                                            color = Color.White,
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .heightIn(min = 36.dp)
                                                            .background(palette.editorBg, RoundedCornerShape(4.dp))
                                                            .border(0.5.dp, palette.borderColor, RoundedCornerShape(4.dp))
                                                            .clickable { onDismissDeleteFile(turn.id, pending.fileId) }
                                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                                            .testTag("dismiss_delete_file_${pending.fileId}"),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = if (appLanguage == "ar") "إلغاء" else "Cancel",
                                                            color = palette.textPrimary,
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontSize = 9.5.sp
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (isDirectCoding) {
                            item(key = "inline_streaming_indicator") {
                                if (streamingText.isNotBlank()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth(0.96f)
                                            .background(palette.editorBg, RoundedCornerShape(6.dp))
                                            .border(0.5.dp, palette.primaryAccent.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 8.dp, vertical = 5.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(9.dp),
                                                strokeWidth = 1.5.dp,
                                                color = palette.primaryAccent
                                            )
                                            Text(
                                                text = activeProvider?.badge ?: "AI",
                                                color = palette.secondaryAccent,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 8.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(3.dp))
                                        SelectionContainer {
                                            Text(
                                                text = streamingText,
                                                color = palette.textPrimary,
                                                fontSize = if (isMaximized) 12.5.sp else 11.sp,
                                                lineHeight = if (isMaximized) 18.sp else 15.sp
                                            )
                                        }
                                    }
                                } else {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .background(palette.editorBg, RoundedCornerShape(6.dp))
                                            .border(0.5.dp, palette.primaryAccent.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 8.dp, vertical = 5.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(10.dp),
                                            strokeWidth = 1.5.dp,
                                            color = palette.primaryAccent
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = actionStatus ?: "${activeProvider?.displayName ?: "AI"} is typing…",
                                            color = palette.textSecondary,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (isMaximized) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (appLanguage == "ar") {
                                "ابدأ المحادثة مع الذكاء الاصطناعي أدناه. يمكنك نسخ أي إجابة أو تحديد أي جزء من النص بحرية."
                            } else {
                                "Start chatting with AI below. You can copy any reply with one tap or select any text freely."
                            },
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                AnimatedVisibility(visible = isThinkingExpanded && !thinkingTrace.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = if (isAppCheckError) 130.dp else 72.dp)
                                .background(palette.editorBg, RoundedCornerShape(3.dp))
                                .border(
                                    width = 0.5.dp,
                                    color = if (isAppCheckError) Color(0xFFF48771).copy(alpha = 0.7f) else palette.borderColor,
                                    shape = RoundedCornerShape(3.dp)
                                )
                                .verticalScroll(rememberScrollState())
                                .clickable {
                                    val text = thinkingTrace.orEmpty()
                                    if (text.isNotBlank()) {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("AiDiagnosticTrace", text))
                                        Toast.makeText(
                                            context,
                                            if (appLanguage == "ar") "تم نسخ التفاصيل التقنية" else "Copied diagnostic details",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                                .padding(6.dp)
                        ) {
                            Text(
                                text = thinkingTrace.orEmpty(),
                                color = palette.textSecondary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                lineHeight = 13.sp
                            )
                        }

                        if (isAppCheckError && !isDirectCoding) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(Color(0xFF1E3246), RoundedCornerShape(4.dp))
                                        .border(0.6.dp, palette.secondaryAccent, RoundedCornerShape(4.dp))
                                        .clickable {
                                            com.example.util.openFirebaseAppCheckWhitelistInBrowser(
                                                context = context,
                                                appLanguage = appLanguage
                                            )
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                        .testTag("whitelist_in_firebase_console_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (appLanguage == "ar") {
                                            "🌐 نسخ الرمز وفتح Firebase Console"
                                        } else {
                                            "🌐 Copy Token & Open Firebase App Check"
                                        },
                                        color = palette.secondaryAccent,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .background(palette.primaryAccent, RoundedCornerShape(4.dp))
                                        .clickable { onOpenAiKeysDialog() }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                        .testTag("diagnostic_manage_keys_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (appLanguage == "ar") "🔑 المفاتيح / الرمز" else "🔑 Keys / Token",
                                        color = Color.White,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // B1. Pending Attachments Strip (Images & Files queued for the AI model)
        AnimatedVisibility(visible = pendingAttachments.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E2228))
                    .border(width = 0.5.dp, color = palette.borderColor)
                    .padding(horizontal = 8.dp, vertical = 5.dp)
                    .testTag("pending_ai_attachments_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(pendingAttachments, key = { it.id }) { attachment ->
                    Row(
                        modifier = Modifier
                            .background(palette.editorBg, RoundedCornerShape(6.dp))
                            .border(0.8.dp, palette.primaryAccent.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("pending_attachment_chip_${attachment.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (attachment.isImage && attachment.previewBitmap != null) {
                            Image(
                                bitmap = attachment.previewBitmap.asImageBitmap(),
                                contentDescription = attachment.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        } else {
                            Icon(
                                imageVector = if (attachment.isImage) Icons.Default.Image else Icons.Default.Description,
                                contentDescription = attachment.name,
                                tint = palette.primaryAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column {
                            Text(
                                text = attachment.name,
                                color = palette.textPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            Text(
                                text = "${attachment.sizeLabel} • ${if (attachment.isImage) "Image" else "File"}",
                                color = palette.textSecondary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 8.sp,
                                maxLines = 1
                            )
                        }
                        if (!attachment.extractedText.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .background(palette.selectionBg, RoundedCornerShape(4.dp))
                                    .clickable { onImportAttachmentToWorkspace(attachment) }
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                                    .testTag("import_attachment_to_workspace_${attachment.id}")
                            ) {
                                Text(
                                    text = if (appLanguage == "ar") "+ للمشروع" else "+ Project",
                                    color = Color.White,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove ${attachment.name}",
                            tint = palette.textSecondary,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { onRemovePendingAttachment(attachment.id) }
                                .testTag("remove_pending_attachment_${attachment.id}")
                        )
                    }
                }
            }
        }

        // B2. Full-Width Single-Row Prompt Input Bar with Image & File Upload Picker
        val canSendPrompt = (instruction.isNotBlank() || pendingAttachments.isNotEmpty()) && !isDirectCoding
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // 0. Attach Image / File Button (📎)
            Box {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(
                            if (pendingAttachments.isNotEmpty()) {
                                palette.primaryAccent.copy(alpha = 0.22f)
                            } else {
                                palette.editorBg
                            },
                            RoundedCornerShape(5.dp)
                        )
                        .border(
                            width = 0.5.dp,
                            color = if (pendingAttachments.isNotEmpty()) palette.primaryAccent else palette.borderColor,
                            shape = RoundedCornerShape(5.dp)
                        )
                        .clickable(enabled = !isDirectCoding) { showAttachMenu = true }
                        .testTag("inline_ai_attach_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AttachFile,
                        contentDescription = "Attach Image or File",
                        tint = if (pendingAttachments.isNotEmpty()) palette.primaryAccent else palette.textPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }

                DropdownMenu(
                    expanded = showAttachMenu,
                    onDismissRequest = { showAttachMenu = false },
                    shape = RoundedCornerShape(8.dp),
                    containerColor = palette.sidebarBg,
                    border = BorderStroke(1.dp, palette.borderColor)
                ) {
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = null,
                                    tint = palette.primaryAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column {
                                    Text(
                                        text = if (appLanguage == "ar") "رفع صورة أو لقطة شاشة" else "Upload Image / Screenshot",
                                        color = palette.textPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (appLanguage == "ar") "قراءة بيانات الصور والواجهات (Vision)" else "Multimodal AI vision analysis",
                                        color = palette.textSecondary,
                                        fontSize = 9.5.sp
                                    )
                                }
                            }
                        },
                        onClick = {
                            showAttachMenu = false
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.testTag("attach_image_menu_item")
                    )
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Description,
                                    contentDescription = null,
                                    tint = palette.secondaryAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column {
                                    Text(
                                        text = if (appLanguage == "ar") "رفع ملف أو كود أو مستند" else "Upload File / Code / PDF",
                                        color = palette.textPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = ".kt .py .js .ts .html .json .txt .md .csv .pdf",
                                        color = palette.textSecondary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp
                                    )
                                }
                            }
                        },
                        onClick = {
                            showAttachMenu = false
                            documentPickerLauncher.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.testTag("attach_file_menu_item")
                    )
                }
            }

            // 1. Full-Width Inline Prompt Input Box (Spans the entire bottom row!)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(palette.editorBg, RoundedCornerShape(5.dp))
                    .border(0.5.dp, palette.primaryAccent.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = if (hasAuthenticatedModels) palette.primaryAccent else Color(0xFFCCA700),
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (instruction.isEmpty()) {
                        val isArabic = appLanguage == "ar"
                        Text(
                            text = if (pendingAttachments.isNotEmpty()) {
                                if (isArabic) {
                                    "اسأل الذكاء عن المرفقات (${pendingAttachments.size}) أو اضغط إرسال لتحليلها…"
                                } else {
                                    "Ask AI about the ${pendingAttachments.size} attachment(s) or press Send…"
                                }
                            } else if (isArabic) {
                                if (hasAuthenticatedModels) {
                                    "اكتب سؤالك أو ارفع ملفاً/صورة 📎 في ${activeFile.name}…"
                                } else {
                                    "سجل الدخول أو أضف مفتاح API للتحدث مع الذكاء الاصطناعي…"
                                }
                            } else {
                                if (hasAuthenticatedModels) {
                                    "Ask AI to build, edit, or attach files/images in ${activeFile.name}…"
                                } else {
                                    "Sign in with Google or verify an API key to use AI…"
                                }
                            },
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = instruction,
                        onValueChange = { instruction = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = 12.sp,
                            color = palette.textPrimary
                        ),
                        cursorBrush = SolidColor(palette.primaryAccent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inline_ai_prompt_input")
                    )
                }
            }

            // 2. Send Button (28dp)
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(
                        if (canSendPrompt && hasAuthenticatedModels) {
                            palette.primaryAccent
                        } else {
                            palette.editorBg
                        },
                        CircleShape
                    )
                    .border(0.5.dp, palette.borderColor, CircleShape)
                    .clickable(enabled = !isDirectCoding) {
                        if (!hasAuthenticatedModels) {
                            onOpenAiKeysDialog()
                        } else {
                            val targetPrompt = when {
                                instruction.isNotBlank() -> instruction.trim()
                                pendingAttachments.isNotEmpty() -> ""
                                else -> "Complete and improve the implementation in ${activeFile.name}"
                            }
                            onCodeWithAi(targetPrompt)
                            instruction = ""
                        }
                    }
                    .testTag("inline_ai_code_now_button"),
                contentAlignment = Alignment.Center
            ) {
                if (isDirectCoding) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.5.dp,
                        color = palette.primaryAccent
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send to AI",
                        tint = if (canSendPrompt && hasAuthenticatedModels) Color.White else palette.textSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            // 3. Expand / Restore Chat Window Button (Always accessible even before first message!)
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .background(
                        if (isMaximized) palette.primaryAccent.copy(alpha = 0.22f) else palette.editorBg,
                        RoundedCornerShape(5.dp)
                    )
                    .border(
                        0.5.dp,
                        if (isMaximized) palette.primaryAccent else palette.borderColor,
                        RoundedCornerShape(5.dp)
                    )
                    .clickable { onToggleMaximize() }
                    .testTag("inline_composer_maximize_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isMaximized) Icons.Default.CloseFullscreen else Icons.Default.OpenInFull,
                    contentDescription = if (isMaximized) "Restore Chat Window" else "Expand Chat Window",
                    tint = if (isMaximized) palette.primaryAccent else palette.textSecondary,
                    modifier = Modifier.size(13.dp)
                )
            }

            // 4. Collapse AI Bar Button (Hides the AI bar into the 22dp symbol strip when coding with keyboard)
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clickable { onCollapseAiBar() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Minimize AI Bar",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun EditorActionIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tooltip: String,
    tint: Color,
    isActive: Boolean,
    palette: IdeThemePalette,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .background(
                if (isActive) palette.selectionBg else Color.Transparent,
                RoundedCornerShape(3.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = tooltip,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
private fun WelcomeTabItem(
    isSelected: Boolean,
    palette: IdeThemePalette,
    onClick: () -> Unit,
    onClose: () -> Unit
) {
    val bgColor = if (isSelected) palette.editorBg else palette.tabBarBg
    val topAccent = if (isSelected) palette.primaryAccent else Color.Transparent

    Column(
        modifier = Modifier
            .height(35.dp)
            .background(bgColor)
            .clickable(onClick = onClick)
            .border(width = 0.5.dp, color = palette.borderColor)
            .testTag("tab_item_welcome")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(topAccent)
        )
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Code,
                contentDescription = null,
                tint = palette.primaryAccent,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Welcome",
                color = if (isSelected) Color.White else palette.textSecondary,
                fontSize = 12.sp,
                maxLines = 1
            )
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(20.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close Welcome",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

@Composable
private fun FileTabItem(
    file: CodeFile,
    isSelected: Boolean,
    isDirty: Boolean,
    palette: IdeThemePalette,
    onClick: () -> Unit,
    onClose: () -> Unit
) {
    val bgColor = if (isSelected) palette.editorBg else palette.tabBarBg
    val topAccent = if (isSelected) palette.primaryAccent else Color.Transparent

    Column(
        modifier = Modifier
            .height(35.dp)
            .background(bgColor)
            .clickable(onClick = onClick)
            .border(width = 0.5.dp, color = palette.borderColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(topAccent)
        )
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LanguageBadgeDot(language = file.language, palette = palette)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = file.name,
                color = if (isSelected) Color.White else palette.textSecondary,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1
            )
            if (isDirty || file.hasPendingWrites) {
                Spacer(modifier = Modifier.width(5.dp))
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            if (file.hasPendingWrites) Color(0xFFE2C08D) else Color.White
                        )
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(20.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close ${file.name}",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

@Composable
fun LanguageBadgeDot(language: String, palette: IdeThemePalette) {
    val (label, color) = when (language.lowercase()) {
        "kotlin" -> "KT" to Color(0xFFB180D7)
        "html" -> "HTML" to Color(0xFFE44D26)
        "css" -> "CSS" to Color(0xFF42A5F5)
        "typescript", "javascript" -> "TS" to Color(0xFF3178C6)
        "python" -> "PY" to Color(0xFFFFD43B)
        "rust" -> "RS" to Color(0xFFDEA584)
        "json" -> "{}" to Color(0xFFCBB677)
        "markdown" -> "M↓" to Color(0xFF519ABA)
        else -> "<>" to palette.primaryAccent
    }
    Text(
        text = label,
        color = color,
        fontFamily = JetBrainsMonoFontFamily,
        fontSize = 9.sp,
        fontWeight = FontWeight.ExtraBold
    )
}

@Composable
private fun SecondarySplitEditorPane(
    file: CodeFile,
    palette: IdeThemePalette,
    fontSize: Int,
    onCloseSplit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scroll = rememberScrollState()
    Column(
        modifier = modifier.background(palette.editorBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .background(palette.sidebarBg)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LanguageBadgeDot(language = file.language, palette = palette)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${file.name} (Split Group 2)",
                    color = palette.textPrimary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp
                )
            }
            IconButton(
                onClick = onCloseSplit,
                modifier = Modifier.size(18.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close Split Pane",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
        val highlightedSplitText = remember(file.content, palette.id) {
            highlightCode(file.content, palette)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(10.dp)
        ) {
            Text(
                text = highlightedSplitText,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = fontSize.sp,
                lineHeight = (fontSize + 6).sp
            )
        }
    }
}

@Composable
private fun VsCodeGitDiffViewer(
    fileName: String,
    originalContent: String,
    modifiedContent: String,
    palette: IdeThemePalette,
    onCloseDiff: () -> Unit,
    modifier: Modifier = Modifier
) {
    val origLines = remember(originalContent) { originalContent.lines() }
    val modLines = remember(modifiedContent) { modifiedContent.lines() }
    val maxLines = maxOf(origLines.size, modLines.size).coerceAtLeast(1)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.editorBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(palette.sidebarBg)
                .border(0.5.dp, palette.borderColor)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "$fileName (HEAD Committed Snapshot)  ↔  $fileName (Working Tree)",
                color = palette.textPrimary,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Exit Diff ×",
                color = palette.primaryAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onCloseDiff() }
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 4.dp)
        ) {
            itemsIndexed((0 until maxLines).toList()) { idx, _ ->
                val lineNum = idx + 1
                val oldLine = origLines.getOrNull(idx)
                val newLine = modLines.getOrNull(idx)
                val isUnchanged = oldLine == newLine

                if (isUnchanged && oldLine != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = lineNum.toString().padStart(3),
                            color = palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            modifier = Modifier.width(34.dp)
                        )
                        Text(
                            text = "  $oldLine",
                            color = palette.textPrimary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp
                        )
                    }
                } else {
                    if (oldLine != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF4B1818).copy(alpha = 0.65f))
                                .padding(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = lineNum.toString().padStart(3),
                                color = Color(0xFFF48771),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                modifier = Modifier.width(34.dp)
                            )
                            Text(
                                text = "- $oldLine",
                                color = Color(0xFFF48771),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp
                            )
                        }
                    }
                    if (newLine != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF1E3A20).copy(alpha = 0.7f))
                                .padding(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = lineNum.toString().padStart(3),
                                color = Color(0xFF89D185),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                modifier = Modifier.width(34.dp)
                            )
                            Text(
                                text = "+ $newLine",
                                color = Color(0xFF89D185),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineCompletionCard(
    suggestion: AutoCompletionSuggestion,
    palette: IdeThemePalette,
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        color = palette.sidebarBg,
        shape = RoundedCornerShape(0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(width = 1.dp, color = palette.primaryAccent)
            .padding(10.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = palette.primaryAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Copilot Inline Suggestion: ${suggestion.completionTitle} (${suggestion.detectedLanguage})",
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(2.dp),
                        modifier = Modifier
                            .height(28.dp)
                            .testTag("dismiss_ai_suggestion_button")
                    ) {
                        Text("Esc / Dismiss", fontSize = 10.sp)
                    }
                    Button(
                        onClick = onAccept,
                        shape = RoundedCornerShape(2.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primaryAccent,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .height(28.dp)
                            .testTag("accept_ai_suggestion_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Accept",
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Tab / Accept", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.editorBg)
                    .border(0.5.dp, palette.borderColor)
                    .padding(8.dp)
            ) {
                Text(
                    text = highlightCode(suggestion.suggestedCode, palette),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun DeveloperSymbolBar(
    palette: IdeThemePalette,
    isAiBarOpen: Boolean,
    isLivePreviewActive: Boolean,
    canPreviewWeb: Boolean,
    onToggleAiBar: () -> Unit,
    onToggleLivePreview: () -> Unit,
    onRunSandbox: () -> Unit,
    onFormatDocument: () -> Unit,
    onInsertSymbol: (String) -> Unit,
    onOpenCommandPalette: () -> Unit,
    onOpenTerminal: () -> Unit,
    onToggleDiff: () -> Unit,
    onToggleSplit: () -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .background(palette.sidebarBg)
            .border(0.5.dp, palette.borderColor)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item {
            QuickShortcutKeyChip(
                label = if (isAiBarOpen) "✦ AI ▾" else "✦ AI ▴",
                accent = isAiBarOpen,
                palette = palette,
                onClick = onToggleAiBar
            )
        }
        item {
            QuickShortcutKeyChip(label = "> Cmd", accent = false, palette = palette, onClick = onOpenCommandPalette)
        }
        item {
            QuickShortcutKeyChip(
                label = if (isLivePreviewActive) "</> Code" else if (canPreviewWeb) "🌐 Preview" else "🌐 Preview",
                accent = isLivePreviewActive,
                palette = palette,
                onClick = onToggleLivePreview
            )
        }
        item {
            QuickShortcutKeyChip(label = "▶ Sandbox", accent = false, palette = palette, onClick = onRunSandbox)
        }
        item {
            QuickShortcutKeyChip(label = "Term", accent = false, palette = palette, onClick = onOpenTerminal)
        }
        item {
            QuickShortcutKeyChip(label = "Diff", accent = false, palette = palette, onClick = onToggleDiff)
        }
        item {
            QuickShortcutKeyChip(label = "Split", accent = false, palette = palette, onClick = onToggleSplit)
        }
        item {
            QuickShortcutKeyChip(label = "Fmt", accent = false, palette = palette, onClick = onFormatDocument)
        }
        items(QUICK_DEV_SYMBOLS) { (insertText, label) ->
            QuickShortcutKeyChip(
                label = label,
                accent = false,
                palette = palette,
                onClick = { onInsertSymbol(insertText) }
            )
        }
    }
}

@Composable
private fun QuickShortcutKeyChip(
    label: String,
    accent: Boolean,
    palette: IdeThemePalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .background(if (accent) palette.selectionBg else palette.editorBg, RoundedCornerShape(2.dp))
            .border(0.5.dp, if (accent) palette.primaryAccent else palette.borderColor, RoundedCornerShape(2.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (accent) Color.White else palette.textPrimary,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun CodeMinimapStrip(
    lines: List<String>,
    activeLine: Int,
    palette: IdeThemePalette,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.padding(vertical = 6.dp, horizontal = 3.dp)) {
        val maxLinesToDraw = lines.size.coerceAtMost(140)
        val rowHeight = 2.5.dp.toPx()
        val rowGap = 1.5.dp.toPx()

        for (i in 0 until maxLinesToDraw) {
            val line = lines[i]
            val trimmed = line.trimStart()
            if (trimmed.isEmpty()) continue
            val indentFraction = (line.length - trimmed.length).coerceAtMost(20) / 24f
            val lengthFraction = (trimmed.length.coerceAtMost(60)) / 65f
            val y = i * (rowHeight + rowGap)
            if (y > size.height) break

            val isCurrent = (i + 1) == activeLine
            val barColor = when {
                isCurrent -> palette.primaryAccent
                trimmed.startsWith("//") || trimmed.startsWith("#") -> palette.syntaxComment
                trimmed.startsWith("fun ") || trimmed.startsWith("class ") || trimmed.startsWith("def ") -> palette.syntaxKeyword
                else -> palette.textSecondary.copy(alpha = 0.45f)
            }

            drawRect(
                color = barColor,
                topLeft = Offset(x = size.width * indentFraction * 0.4f, y = y),
                size = Size(
                    width = (size.width * lengthFraction).coerceAtLeast(4f),
                    height = rowHeight
                )
            )
        }
    }
}

@Composable
fun IdeStatusBar(
    isSignedIn: Boolean,
    project: Project?,
    activeFile: CodeFile?,
    cursorLine: Int,
    cursorColumn: Int,
    problems: List<IdeProblem>,
    activeAiBadge: String?,
    isOfflineMode: Boolean,
    hasPendingWrites: Boolean,
    palette: IdeThemePalette,
    onToggleOfflineMode: () -> Unit,
    onCycleAiModel: () -> Unit,
    onToggleBottomPanelProblems: () -> Unit,
    onToggleBottomPanelTerminal: () -> Unit
) {
    val errorCount = remember(problems) { problems.count { it.severity == "error" } }
    val warnCount = remember(problems) { problems.count { it.severity == "warning" } }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(23.dp)
            .background(if (isOfflineMode) Color(0xFFCC6633) else palette.statusBarBg)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Remote Host Badge (><) + Git Branch + Sync + Problems Count
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Iconic VS Code Remote Green Corner Badge (><)
            Box(
                modifier = Modifier
                    .height(23.dp)
                    .background(Color(0xFF16825D))
                    .clickable { onToggleOfflineMode() }
                    .padding(horizontal = 8.dp)
                    .testTag("status_bar_sync_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when {
                        isOfflineMode -> ">< Offline"
                        !isSignedIn -> ">< Local"
                        else -> ">< Cloud"
                    },
                    color = Color.White,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "⎇ ${project?.branch ?: "main"}*",
                color = Color.White,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            )

            Row(
                modifier = Modifier.clickable { onToggleOfflineMode() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isOfflineMode || hasPendingWrites) {
                        Icons.Default.CloudQueue
                    } else {
                        Icons.Default.CloudDone
                    },
                    contentDescription = "Sync status",
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = if (hasPendingWrites) "↻ Syncing" else "↻ 0↓ 0↑",
                    color = Color.White,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp
                )
            }

            // Problems Counter (⊗ X ⚠ Y) -> Toggles Bottom Panel
            Row(
                modifier = Modifier
                    .clickable { onToggleBottomPanelProblems() }
                    .padding(horizontal = 4.dp)
                    .testTag("status_bar_problems_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = "Errors",
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = errorCount.toString(),
                    color = Color.White,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp
                )
                Spacer(modifier = Modifier.width(5.dp))
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = "Warnings",
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = warnCount.toString(),
                    color = Color.White,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp
                )
            }
        }

        // Right: Ln/Col, UTF-8, Language, AI Model Selector (Gemini/Claude/DeepSeek), Terminal/Notifications
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Ln $cursorLine, Col $cursorColumn",
                color = Color.White,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp
            )
            Text(
                text = "{ } ${(activeFile?.language ?: "Kotlin").replaceFirstChar { it.uppercase() }}",
                color = Color.White,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
            // Status Bar Active AI Model Switcher Chip (only shown once an AI model is connected; Connect AI lives prominently on the Welcome banner)
            if (!activeAiBadge.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(2.dp))
                        .clickable { onCycleAiModel() }
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                        .testTag("status_bar_ai_model_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "Switch AI Model",
                        tint = Color.White,
                        modifier = Modifier.size(10.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = activeAiBadge,
                        color = Color.White,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Row(
                modifier = Modifier
                    .clickable { onToggleBottomPanelTerminal() }
                    .testTag("status_bar_terminal_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Terminal,
                    contentDescription = "Toggle Terminal",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Default.NotificationsNone,
                    contentDescription = "Notifications",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}
