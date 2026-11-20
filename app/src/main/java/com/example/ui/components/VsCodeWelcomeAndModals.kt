package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.example.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CodeFile
import com.example.data.model.CommandPaletteItem
import com.example.data.model.IdeThemePalette
import com.example.data.model.Project
import com.example.ui.auth.GoogleSignInButton
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun VsCodeWelcomeTab(
    isSignedIn: Boolean,
    currentUserId: String,
    projects: List<Project>,
    files: List<CodeFile>,
    palette: IdeThemePalette,
    onAuthSuccess: () -> Unit,
    onNewFileClick: () -> Unit,
    onNewProjectClick: () -> Unit,
    onOpenCommandPalette: () -> Unit,
    onOpenGlobalSearch: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenAiCopilot: () -> Unit,
    onOpenDiffViewer: () -> Unit,
    onOpenRunDebug: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenThemes: () -> Unit,
    onSelectProject: (String) -> Unit,
    onOpenFile: (CodeFile) -> Unit,
    onOpenAiKeysDialog: () -> Unit = {},
    connectedAiModelsCount: Int = 0,
    onOpenLivePreview: () -> Unit = {},
    onRunSandbox: () -> Unit = {},
    onOpenWebsitePentest: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var authError by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(palette.editorBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        val isTwoColumn = maxWidth >= 560.dp

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 980.dp)
        ) {
            // VS Code Welcome Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(palette.primaryAccent, RoundedCornerShape(4.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Code,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Visual Studio Code",
                        color = palette.textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Light,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Editing Evolved • Gemini, Claude & DeepSeek AI Workbench",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Cloud Account & Google SSO Sync Banner (Integrated directly inside VS Code Welcome Tab)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.sidebarBg)
                    .border(1.dp, if (isSignedIn) palette.borderColor else palette.primaryAccent)
                    .padding(12.dp)
            ) {
                if (!isSignedIn) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = palette.primaryAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Turn on Cloud Settings & Workspace Sync (Google SSO)",
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Sign in with Google to synchronize your projects, files, Git commits, custom code snippets, and Dark+ theme preferences across all connected devices with offline caching.",
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                        if (!authError.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = authError!!,
                                color = Color(0xFFF48771),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 520.dp)
                        ) {
                            val sideBySide = maxWidth >= 380.dp
                            val connectAiLabel = if (connectedAiModelsCount > 0) {
                                stringResource(R.string.ai_keys_connected, connectedAiModelsCount)
                            } else {
                                stringResource(R.string.connect_ai)
                            }
                            if (sideBySide) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    GoogleSignInButton(
                                        onAuthSuccess = {
                                            authError = null
                                            onAuthSuccess()
                                        },
                                        onAuthError = { msg -> authError = msg },
                                        modifier = Modifier.weight(1.25f)
                                    )
                                    Button(
                                        onClick = onOpenAiKeysDialog,
                                        shape = RoundedCornerShape(4.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF16825D),
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("welcome_connect_ai_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = stringResource(R.string.connect_ai),
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = connectAiLabel,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 2
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    GoogleSignInButton(
                                        onAuthSuccess = {
                                            authError = null
                                            onAuthSuccess()
                                        },
                                        onAuthError = { msg -> authError = msg },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = onOpenAiKeysDialog,
                                        shape = RoundedCornerShape(4.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF16825D),
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("welcome_connect_ai_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = stringResource(R.string.connect_ai),
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = connectAiLabel,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 2
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CloudDone,
                                    contentDescription = null,
                                    tint = Color(0xFF4EC9B0),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "Settings & Cloud Workspace Sync is ON",
                                        color = palette.textPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Authenticated UID: $currentUserId • Firestore Offline Persistence Enabled",
                                        color = palette.textSecondary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = onOpenAiKeysDialog,
                            shape = RoundedCornerShape(4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF16825D),
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 320.dp)
                                .heightIn(min = 48.dp)
                                .testTag("welcome_connect_ai_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = stringResource(R.string.connect_ai),
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (connectedAiModelsCount > 0) {
                                    stringResource(R.string.ai_keys_connected, connectedAiModelsCount)
                                } else {
                                    stringResource(R.string.connect_ai)
                                },
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 2
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            if (isTwoColumn) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(32.dp)
                ) {
                    WelcomeLeftColumn(
                        projects = projects,
                        files = files,
                        palette = palette,
                        onNewFileClick = onNewFileClick,
                        onNewProjectClick = onNewProjectClick,
                        onOpenCommandPalette = onOpenCommandPalette,
                        onOpenGlobalSearch = onOpenGlobalSearch,
                        onOpenTerminal = onOpenTerminal,
                        onOpenAiCopilot = onOpenAiCopilot,
                        onOpenLivePreview = onOpenLivePreview,
                        onRunSandbox = onRunSandbox,
                        onSelectProject = onSelectProject,
                        onOpenFile = onOpenFile,
                        modifier = Modifier.weight(1f)
                    )
                    WelcomeRightColumn(
                        palette = palette,
                        onOpenAiCopilot = onOpenAiCopilot,
                        onOpenLivePreview = onOpenLivePreview,
                        onRunSandbox = onRunSandbox,
                        onOpenWebsitePentest = onOpenWebsitePentest,
                        onOpenDiffViewer = onOpenDiffViewer,
                        onOpenRunDebug = onOpenRunDebug,
                        onOpenExtensions = onOpenExtensions,
                        onOpenThemes = onOpenThemes,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    WelcomeLeftColumn(
                        projects = projects,
                        files = files,
                        palette = palette,
                        onNewFileClick = onNewFileClick,
                        onNewProjectClick = onNewProjectClick,
                        onOpenCommandPalette = onOpenCommandPalette,
                        onOpenGlobalSearch = onOpenGlobalSearch,
                        onOpenTerminal = onOpenTerminal,
                        onOpenAiCopilot = onOpenAiCopilot,
                        onOpenLivePreview = onOpenLivePreview,
                        onRunSandbox = onRunSandbox,
                        onSelectProject = onSelectProject,
                        onOpenFile = onOpenFile,
                        modifier = Modifier.fillMaxWidth()
                    )
                    WelcomeRightColumn(
                        palette = palette,
                        onOpenAiCopilot = onOpenAiCopilot,
                        onOpenLivePreview = onOpenLivePreview,
                        onRunSandbox = onRunSandbox,
                        onOpenWebsitePentest = onOpenWebsitePentest,
                        onOpenDiffViewer = onOpenDiffViewer,
                        onOpenRunDebug = onOpenRunDebug,
                        onOpenExtensions = onOpenExtensions,
                        onOpenThemes = onOpenThemes,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeLeftColumn(
    projects: List<Project>,
    files: List<CodeFile>,
    palette: IdeThemePalette,
    onNewFileClick: () -> Unit,
    onNewProjectClick: () -> Unit,
    onOpenCommandPalette: () -> Unit,
    onOpenGlobalSearch: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenAiCopilot: () -> Unit,
    onOpenLivePreview: () -> Unit,
    onRunSandbox: () -> Unit,
    onSelectProject: (String) -> Unit,
    onOpenFile: (CodeFile) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = "Start",
            color = palette.textPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(10.dp))

        WelcomeActionLink(
            icon = Icons.AutoMirrored.Filled.NoteAdd,
            label = "New File...",
            shortcut = "Ctrl+N",
            palette = palette,
            onClick = onNewFileClick
        )
        WelcomeActionLink(
            icon = Icons.Default.CreateNewFolder,
            label = "New Cloud Workspace...",
            shortcut = "Ctrl+K Ctrl+O",
            palette = palette,
            onClick = onNewProjectClick
        )
        WelcomeActionLink(
            icon = Icons.Default.Language,
            label = "Live Web Preview (HTML/CSS/JS)...",
            shortcut = "Alt+L",
            palette = palette,
            onClick = onOpenLivePreview
        )
        WelcomeActionLink(
            icon = Icons.Default.PlayArrow,
            label = "Run Code in Cloud Sandbox...",
            shortcut = "F5",
            palette = palette,
            onClick = onRunSandbox
        )
        WelcomeActionLink(
            icon = Icons.Default.Code,
            label = "Show All Commands...",
            shortcut = "Ctrl+Shift+P",
            palette = palette,
            onClick = onOpenCommandPalette
        )
        WelcomeActionLink(
            icon = Icons.Default.Search,
            label = "Search & Replace Across Files...",
            shortcut = "Ctrl+Shift+F",
            palette = palette,
            onClick = onOpenGlobalSearch
        )
        WelcomeActionLink(
            icon = Icons.Default.Terminal,
            label = "Open Integrated Terminal...",
            shortcut = "Ctrl+`",
            palette = palette,
            onClick = onOpenTerminal
        )
        WelcomeActionLink(
            icon = Icons.Default.AutoAwesome,
            label = "Open Gemini AI Copilot...",
            shortcut = "Ctrl+I",
            palette = palette,
            onClick = onOpenAiCopilot
        )

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = "Recent",
            color = palette.textPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (projects.isEmpty() && files.isEmpty()) {
            Text(
                text = "No recent workspaces yet. Create a file or sign in to sync your cloud repositories.",
                color = palette.textSecondary,
                fontSize = 12.sp
            )
        } else {
            projects.take(4).forEach { project ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectProject(project.id) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = palette.secondaryAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = project.name,
                        color = palette.secondaryAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "~/workspaces/${project.name.lowercase().replace(' ', '-')} [${project.branch}]",
                        color = palette.textSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            files.take(5).forEach { file ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenFile(file) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LanguageBadgeDot(language = file.language, palette = palette)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = file.name,
                        color = palette.secondaryAccent,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = file.path,
                        color = palette.textSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeRightColumn(
    palette: IdeThemePalette,
    onOpenAiCopilot: () -> Unit,
    onOpenLivePreview: () -> Unit,
    onRunSandbox: () -> Unit,
    onOpenWebsitePentest: () -> Unit,
    onOpenDiffViewer: () -> Unit,
    onOpenRunDebug: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenThemes: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Walkthroughs",
            color = palette.textPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(2.dp))

        WalkthroughCard(
            icon = Icons.Default.Language,
            title = "Live Web Preview & JS Console",
            description = "Render multi-file HTML, CSS & JS inside localhost WebView with live JS Console inspection.",
            progress = 1f,
            badgeText = "PREVIEW",
            palette = palette,
            onClick = onOpenLivePreview
        )
        WalkthroughCard(
            icon = Icons.Default.PlayArrow,
            title = "Multi-Language Cloud Sandbox",
            description = "Compile & execute Python, Node.js, TypeScript, C++, Rust, Go, Java, PHP & SQL remotely.",
            progress = 1f,
            badgeText = "SANDBOX",
            palette = palette,
            onClick = onRunSandbox
        )
        WalkthroughCard(
            icon = Icons.Default.Security,
            title = "Passive Website Security Pentest",
            description = "Audit external website TLS, CSP, HTTP headers, cookies, JS DOM sinks, RFC metadata & DNS.",
            progress = 1f,
            badgeText = "WEBSITES",
            palette = palette,
            onClick = onOpenWebsitePentest
        )
        WalkthroughCard(
            icon = Icons.Default.AutoAwesome,
            title = "Get Started with Gemini Copilot",
            description = "Trigger inline ghost-text completions and stream multi-file code generation.",
            progress = 1f,
            badgeText = "AI READY",
            palette = palette,
            onClick = onOpenAiCopilot
        )
        WalkthroughCard(
            icon = Icons.Default.CompareArrows,
            title = "Side-by-Side Git Diff & Snapshots",
            description = "Compare live working buffer edits against committed Git snapshots with line highlights.",
            progress = 0.85f,
            badgeText = "SCM",
            palette = palette,
            onClick = onOpenDiffViewer
        )
        WalkthroughCard(
            icon = Icons.Default.BugReport,
            title = "Run & Debug with Breakpoints",
            description = "Toggle gutter breakpoints, inspect local variables, and evaluate debug expressions.",
            progress = 0.75f,
            badgeText = "DEBUG",
            palette = palette,
            onClick = onOpenRunDebug
        )
        WalkthroughCard(
            icon = Icons.Default.Extension,
            title = "Explore Extensions Marketplace",
            description = "Enable language servers, GitLens, Prettier formatter, and Live Share extensions.",
            progress = 0.9f,
            badgeText = "8 EXTENSIONS",
            palette = palette,
            onClick = onOpenExtensions
        )
        WalkthroughCard(
            icon = Icons.Default.Palette,
            title = "Customize VS Code Color Themes",
            description = "Switch between Dark+ (Default), Monokai Pro, Dracula, GitHub Dark, and One Dark Pro.",
            progress = 1f,
            badgeText = "THEMES",
            palette = palette,
            onClick = onOpenThemes
        )
    }
}

@Composable
private fun WelcomeActionLink(
    icon: ImageVector,
    label: String,
    shortcut: String,
    palette: IdeThemePalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = palette.secondaryAccent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                color = palette.secondaryAccent,
                fontSize = 13.sp
            )
        }
        Text(
            text = shortcut,
            color = palette.textSecondary,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun WalkthroughCard(
    icon: ImageVector,
    title: String,
    description: String,
    progress: Float,
    badgeText: String,
    palette: IdeThemePalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.sidebarBg)
            .border(1.dp, palette.borderColor)
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = palette.primaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF4EC9B0),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = badgeText,
                        color = palette.textSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                color = palette.textSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress },
                color = palette.primaryAccent,
                trackColor = palette.editorBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }
    }
}

val DEFAULT_VSCODE_COMMANDS = listOf(
    CommandPaletteItem("toggle_live_preview", "Preview", "Live Web Preview: Toggle Browser Preview (HTML/CSS/JS)", "Alt+L"),
    CommandPaletteItem("run_cloud_sandbox", "Sandbox", "Cloud Sandbox: Execute Active File (Python/JS/TS/C++/Rust/Go/Java)", "F5"),
    CommandPaletteItem("open_website_pentest", "Security", "Website Pentest: Open Passive Website Security Audit", "Alt+P"),
    CommandPaletteItem("toggle_sidebar", "View", "Toggle Primary Side Bar Visibility", "Ctrl+B"),
    CommandPaletteItem("toggle_terminal", "View", "Toggle Integrated Terminal Panel", "Ctrl+`"),
    CommandPaletteItem("toggle_problems", "View", "Focus Problems & Diagnostics View", "Ctrl+Shift+M"),
    CommandPaletteItem("run_vuln_scan", "Security", "Vulnerability Scanner: Crawl Source Directory for CWEs", "Ctrl+Shift+V"),
    CommandPaletteItem("split_editor", "View", "Split Editor Right (Side-by-Side)", "Ctrl+\\"),
    CommandPaletteItem("toggle_diff", "Git", "Open Working Tree Side-by-Side Diff", "Alt+D"),
    CommandPaletteItem("zen_mode", "View", "Toggle Zen Mode (Full Screen Editor)", "Ctrl+K Z"),
    CommandPaletteItem("format_document", "Format", "Prettier: Format Active Document", "Shift+Alt+F"),
    CommandPaletteItem("new_file", "File", "New Source File in Workspace...", "Ctrl+N"),
    CommandPaletteItem("new_project", "File", "Create New Cloud Workspace...", "Ctrl+K Ctrl+O"),
    CommandPaletteItem("save_sync", "File", "Save Active Buffer & Sync to Cloud", "Ctrl+S"),
    CommandPaletteItem("ai_complete", "AI Copilot", "Trigger Inline Auto-Detect Code Completion", "Alt+\\"),
    CommandPaletteItem("ai_copilot", "AI Copilot", "Open Multi-Model AI Copilot Hub (Gemini / Claude / DeepSeek)", "Ctrl+I"),
    CommandPaletteItem("manage_ai_keys", "AI Accounts", "Connect / Verify AI Provider Accounts & API Keys (Google SSO, Claude, DeepSeek)...", "Ctrl+Alt+K"),
    CommandPaletteItem("ai_model_gemini", "AI Model", "Switch AI Model: Google Gemini (Google SSO / AI Studio)", "Ctrl+Alt+1"),
    CommandPaletteItem("ai_model_claude_sonnet", "AI Model", "Switch AI Model: Anthropic Claude Sonnet (Verified Key)", "Ctrl+Alt+2"),
    CommandPaletteItem("ai_model_claude_haiku", "AI Model", "Switch AI Model: Anthropic Claude Haiku (Verified Key)", "Ctrl+Alt+3"),
    CommandPaletteItem("ai_model_deepseek_coder", "AI Model", "Switch AI Model: DeepSeek Chat / Coder (Verified Key)", "Ctrl+Alt+4"),
    CommandPaletteItem("ai_model_deepseek_r1", "AI Model", "Switch AI Model: DeepSeek R1 Reasoner (Verified Key)", "Ctrl+Alt+5"),
    CommandPaletteItem("insert_snippet", "Snippets", "Insert Code Snippet at Cursor...", "Ctrl+Shift+I"),
    CommandPaletteItem("open_snippets", "Snippets", "Open Code Snippets Repository", "Ctrl+Alt+S"),
    CommandPaletteItem("global_search", "Search", "Find & Replace in All Files", "Ctrl+Shift+F"),
    CommandPaletteItem("start_debug", "Debug", "Start Debugging Active File", "F5"),
    CommandPaletteItem("extensions", "Preferences", "Open Extensions Marketplace", "Ctrl+Shift+X"),
    CommandPaletteItem("theme_dark_plus", "Preferences", "Color Theme: Dark+ (Default Dark)", "Ctrl+K Ctrl+T"),
    CommandPaletteItem("theme_monokai", "Preferences", "Color Theme: Monokai Pro", "Ctrl+K Ctrl+T"),
    CommandPaletteItem("theme_dracula", "Preferences", "Color Theme: Dracula Official", "Ctrl+K Ctrl+T"),
    CommandPaletteItem("theme_github", "Preferences", "Color Theme: GitHub Dark Default", "Ctrl+K Ctrl+T"),
    CommandPaletteItem("theme_onedark", "Preferences", "Color Theme: One Dark Pro", "Ctrl+K Ctrl+T"),
    CommandPaletteItem("toggle_offline", "Cloud", "Toggle Offline Local Cache Mode", "Alt+O"),
    CommandPaletteItem("open_welcome", "Help", "Welcome / Get Started Tab", "F1")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandPaletteModal(
    initialQuery: String,
    files: List<CodeFile>,
    palette: IdeThemePalette,
    onDismiss: () -> Unit,
    onExecuteCommand: (String) -> Unit,
    onOpenFile: (CodeFile) -> Unit
) {
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    val isCommandMode = query.trimStart().startsWith(">")
    val cleanFilter = query.trimStart().removePrefix(">").trim().lowercase()

    val filteredCommands = remember(cleanFilter) {
        if (cleanFilter.isEmpty()) {
            DEFAULT_VSCODE_COMMANDS
        } else {
            DEFAULT_VSCODE_COMMANDS.filter {
                it.title.lowercase().contains(cleanFilter) ||
                    it.category.lowercase().contains(cleanFilter)
            }
        }
    }

    val filteredFiles = remember(files, cleanFilter) {
        if (cleanFilter.isEmpty()) {
            files
        } else {
            files.filter {
                it.name.lowercase().contains(cleanFilter) ||
                    it.path.lowercase().contains(cleanFilter)
            }
        }
    }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.sidebarBg,
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 620.dp)
                .border(1.dp, palette.primaryAccent, RoundedCornerShape(4.dp))
                .testTag("command_palette_modal")
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                // Mode Switcher Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .background(if (isCommandMode) palette.selectionBg else palette.editorBg)
                                .border(0.5.dp, palette.borderColor)
                                .clickable { query = "> " }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "> Commands (${DEFAULT_VSCODE_COMMANDS.size})",
                                color = palette.textPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .background(if (!isCommandMode) palette.selectionBg else palette.editorBg)
                                .border(0.5.dp, palette.borderColor)
                                .clickable { query = "" }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "Quick Open Files (${files.size})",
                                color = palette.textPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(22.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Command Palette",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            text = "Type '>' for VS Code commands or type a file name to open…",
                            fontSize = 12.sp,
                            color = palette.textSecondary
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.primaryAccent,
                        unfocusedBorderColor = palette.borderColor,
                        focusedContainerColor = palette.editorBg,
                        unfocusedContainerColor = palette.editorBg,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("command_palette_input")
                )

                Spacer(modifier = Modifier.height(6.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp)
                ) {
                    if (isCommandMode) {
                        items(filteredCommands, key = { it.id }) { cmd ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onExecuteCommand(cmd.id)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${cmd.category}: ${cmd.title}",
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(
                                    modifier = Modifier
                                        .background(palette.editorBg)
                                        .border(0.5.dp, palette.borderColor)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = cmd.shortcut,
                                        color = palette.textSecondary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredFiles, key = { it.id }) { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onOpenFile(file)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    LanguageBadgeDot(language = file.language, palette = palette)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = file.name,
                                        color = palette.textPrimary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = file.path,
                                        color = palette.textSecondary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
