package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BottomPanelTab
import com.example.data.model.IdeProblem
import com.example.data.model.IdeThemePalette
import com.example.data.model.TerminalEntry
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun VsCodeBottomPanel(
    activeTab: BottomPanelTab,
    isMaximized: Boolean,
    problems: List<IdeProblem>,
    outputLogs: List<String>,
    debugLogs: List<String>,
    terminalHistory: List<TerminalEntry>,
    branchName: String,
    palette: IdeThemePalette,
    onSelectTab: (BottomPanelTab) -> Unit,
    onToggleMaximize: () -> Unit,
    onClosePanel: () -> Unit,
    onClearActivePanel: () -> Unit,
    onClickProblem: (IdeProblem) -> Unit,
    onRunTerminalCommand: (String) -> Unit,
    onEvaluateDebugExpression: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(if (isMaximized) 320.dp else 185.dp)
            .background(palette.editorBg)
            .border(width = 1.dp, color = palette.borderColor)
            .testTag("vscode_bottom_panel")
    ) {
        // 1. Panel Header Tab Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .background(palette.sidebarBg)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                BottomPanelTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Column(
                        modifier = Modifier
                            .clickable { onSelectTab(tab) }
                            .padding(top = 6.dp)
                            .testTag("bottom_panel_tab_${tab.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = tab.label,
                                color = if (selected) palette.textPrimary else palette.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                letterSpacing = 0.4.sp
                            )
                            if (tab == BottomPanelTab.PROBLEMS && problems.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(5.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(palette.primaryAccent)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = problems.size.toString(),
                                        color = Color.White,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .width(54.dp)
                                .height(1.5.dp)
                                .background(if (selected) palette.primaryAccent else Color.Transparent)
                        )
                    }
                }
            }

            // Right Panel Actions (bash badge, Clear, Maximize, Close)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (activeTab == BottomPanelTab.TERMINAL) {
                    Text(
                        text = "bash",
                        color = palette.textSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
                IconButton(
                    onClick = onClearActivePanel,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Clear Panel",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
                IconButton(
                    onClick = onToggleMaximize,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = if (isMaximized) {
                            Icons.Default.KeyboardArrowDown
                        } else {
                            Icons.Default.KeyboardArrowUp
                        },
                        contentDescription = "Maximize or Restore Panel",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(
                    onClick = onClosePanel,
                    modifier = Modifier
                        .size(24.dp)
                        .testTag("close_bottom_panel_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Panel",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        // 1px Divider
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.borderColor)
        )

        // 2. Panel Body
        when (activeTab) {
            BottomPanelTab.PROBLEMS -> ProblemsTabContent(
                problems = problems,
                palette = palette,
                onClickProblem = onClickProblem
            )
            BottomPanelTab.OUTPUT -> OutputTabContent(
                logs = outputLogs,
                palette = palette
            )
            BottomPanelTab.DEBUG_CONSOLE -> DebugConsoleTabContent(
                logs = debugLogs,
                palette = palette,
                onEvaluate = onEvaluateDebugExpression
            )
            BottomPanelTab.TERMINAL -> TerminalTabContent(
                history = terminalHistory,
                branchName = branchName,
                palette = palette,
                onRunCommand = onRunTerminalCommand
            )
        }
    }
}

@Composable
private fun ProblemsTabContent(
    problems: List<IdeProblem>,
    palette: IdeThemePalette,
    onClickProblem: (IdeProblem) -> Unit
) {
    if (problems.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            contentAlignment = Alignment.TopStart
        ) {
            Text(
                text = "No problems have been detected in the workspace.",
                color = palette.textSecondary,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 12.sp
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 4.dp)
        ) {
            items(problems, key = { it.id }) { problem ->
                val iconAndColor = when (problem.severity) {
                    "error" -> Icons.Default.ErrorOutline to Color(0xFFF14C4C)
                    "warning" -> Icons.Default.WarningAmber to Color(0xFFCCA700)
                    else -> Icons.Default.Info to Color(0xFF3794FF)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onClickProblem(problem) }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = iconAndColor.first,
                        contentDescription = problem.severity,
                        tint = iconAndColor.second,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = problem.message,
                        color = palette.textPrimary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${problem.fileName} [Ln ${problem.line}, Col ${problem.column}]",
                        color = palette.textSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun OutputTabContent(
    logs: List<String>,
    palette: IdeThemePalette
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        items(logs) { line ->
            Text(
                text = line,
                color = palette.textPrimary,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun DebugConsoleTabContent(
    logs: List<String>,
    palette: IdeThemePalette,
    onEvaluate: (String) -> Unit
) {
    var expr by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            items(logs) { line ->
                val color = when {
                    line.startsWith(">") -> palette.secondaryAccent
                    line.startsWith("←") -> Color(0xFF4EC9B0)
                    line.contains("Breakpoint") -> Color(0xFFCCA700)
                    else -> palette.textPrimary
                }
                Text(
                    text = line,
                    color = color,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.sidebarBg)
                .border(0.5.dp, palette.borderColor)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "> ",
                color = palette.primaryAccent,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            BasicTextField(
                value = expr,
                onValueChange = { expr = it },
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    color = palette.textPrimary
                ),
                cursorBrush = SolidColor(palette.primaryAccent),
                decorationBox = { inner ->
                    if (expr.isEmpty()) {
                        Text(
                            text = "Evaluate expression in active debug frame (e.g. 2 + 2, cursorLine, activeFile)…",
                            color = palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp
                        )
                    }
                    inner()
                },
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    if (expr.isNotBlank()) {
                        onEvaluate(expr.trim())
                        expr = ""
                    }
                },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Evaluate",
                    tint = palette.primaryAccent,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun TerminalTabContent(
    history: List<TerminalEntry>,
    branchName: String,
    palette: IdeThemePalette,
    onRunCommand: (String) -> Unit
) {
    var commandInput by remember { mutableStateOf("") }
    val quickCommands = listOf("git status", "ls -la", "tree", "run", "git log", "help", "clear")

    Column(modifier = Modifier.fillMaxSize()) {
        // Quick Terminal Command Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.sidebarBg.copy(alpha = 0.7f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            quickCommands.forEach { cmd ->
                Surface(
                    color = palette.editorBg,
                    shape = RoundedCornerShape(3.dp),
                    modifier = Modifier
                        .border(0.5.dp, palette.borderColor, RoundedCornerShape(3.dp))
                        .clickable { onRunCommand(cmd) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color(0xFF4EC9B0),
                            modifier = Modifier.size(10.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = cmd,
                            color = palette.textPrimary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        // Scrollback Output
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(history, key = { it.id }) { entry ->
                Column {
                    if (entry.command.isNotBlank()) {
                        Row {
                            Text(
                                text = entry.prompt,
                                color = Color(0xFF4EC9B0),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = entry.command,
                                color = palette.textPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (entry.output.isNotBlank()) {
                        Text(
                            text = entry.output,
                            color = if (entry.isError) Color(0xFFF14C4C) else palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        }

        // Interactive Prompt Input Line
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.sidebarBg)
                .border(0.5.dp, palette.borderColor)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "vscode@android:($branchName)\$ ",
                color = Color(0xFF4EC9B0),
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            BasicTextField(
                value = commandInput,
                onValueChange = { commandInput = it },
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    color = palette.textPrimary
                ),
                cursorBrush = SolidColor(palette.primaryAccent),
                decorationBox = { inner ->
                    if (commandInput.isEmpty()) {
                        Text(
                            text = "Enter command (ls, tree, cat, grep, git status, run, ai <prompt>, clear)…",
                            color = palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp
                        )
                    }
                    inner()
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("terminal_command_input")
            )
            IconButton(
                onClick = {
                    if (commandInput.isNotBlank()) {
                        onRunCommand(commandInput.trim())
                        commandInput = ""
                    }
                },
                modifier = Modifier
                    .size(24.dp)
                    .testTag("terminal_send_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Execute Command",
                    tint = palette.primaryAccent,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
