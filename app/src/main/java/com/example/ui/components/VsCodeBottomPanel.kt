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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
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
    vulnScanSummary: String = "",
    onRunVulnerabilityScanner: () -> Unit = {},
    onCopyFixSuggestion: (IdeProblem) -> Unit = {},
    onApplyProblemFix: (IdeProblem) -> Unit = {},
    onAskAiFixProblem: (IdeProblem) -> Unit = {},
    onOpenWebsitePentest: () -> Unit = {},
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
                vulnScanSummary = vulnScanSummary,
                palette = palette,
                onClickProblem = onClickProblem,
                onRunVulnerabilityScanner = onRunVulnerabilityScanner,
                onCopyFixSuggestion = onCopyFixSuggestion,
                onApplyProblemFix = onApplyProblemFix,
                onAskAiFixProblem = onAskAiFixProblem,
                onOpenWebsitePentest = onOpenWebsitePentest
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

private enum class ProblemFilterTab(val label: String) {
    ALL("All"),
    WEB("Web"),
    CWE("CWE Security"),
    SQL("SQL"),
    SYNTAX("Syntax")
}

private fun isAutoApplicableSingleLineFix(problem: IdeProblem): Boolean {
    if (problem.fileId.startsWith("web_")) return false
    val fix = problem.quickFixCode.trim()
    if (fix.isEmpty() || fix.startsWith("//") || fix.contains('\n')) return false
    return problem.cweId in setOf("CWE-319", "CWE-327", "CWE-79", "CWE-295", "CWE-200", "CWE-732")
}

@Composable
private fun ProblemsTabContent(
    problems: List<IdeProblem>,
    vulnScanSummary: String,
    palette: IdeThemePalette,
    onClickProblem: (IdeProblem) -> Unit,
    onRunVulnerabilityScanner: () -> Unit,
    onCopyFixSuggestion: (IdeProblem) -> Unit,
    onApplyProblemFix: (IdeProblem) -> Unit,
    onAskAiFixProblem: (IdeProblem) -> Unit,
    onOpenWebsitePentest: () -> Unit = {}
) {
    var selectedFilter by remember { mutableStateOf(ProblemFilterTab.ALL) }
    var expandedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val webProblems = remember(problems) {
        problems.filter { it.fileId.startsWith("web_") }
    }
    val cweProblems = remember(problems) {
        problems.filter {
            it.cweId.isNotBlank() ||
                it.source.contains("Vulnerability", ignoreCase = true) ||
                it.source.contains("Website Pentest", ignoreCase = true)
        }
    }
    val sqlProblems = remember(problems) {
        problems.filter {
            it.cweId in setOf("CWE-89", "CWE-564", "CWE-943", "CWE-209") ||
                it.message.contains("SQL", ignoreCase = true)
        }
    }
    val syntaxProblems = remember(problems) {
        problems.filter {
            !it.fileId.startsWith("web_") &&
                it.cweId.isBlank() &&
                !it.source.contains("Vulnerability", ignoreCase = true)
        }
    }

    val filteredProblems = remember(problems, selectedFilter, webProblems, cweProblems, sqlProblems, syntaxProblems) {
        when (selectedFilter) {
            ProblemFilterTab.ALL -> problems
            ProblemFilterTab.WEB -> webProblems
            ProblemFilterTab.CWE -> cweProblems
            ProblemFilterTab.SQL -> sqlProblems
            ProblemFilterTab.SYNTAX -> syntaxProblems
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Problems Toolbar: Filter Pills + Scan Directory (CWE) CTA
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.sidebarBg.copy(alpha = 0.65f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProblemFilterTab.entries.forEach { tab ->
                    val count = when (tab) {
                        ProblemFilterTab.ALL -> problems.size
                        ProblemFilterTab.WEB -> webProblems.size
                        ProblemFilterTab.CWE -> cweProblems.size
                        ProblemFilterTab.SQL -> sqlProblems.size
                        ProblemFilterTab.SYNTAX -> syntaxProblems.size
                    }
                    val selected = selectedFilter == tab
                    Surface(
                        color = if (selected) palette.selectionBg else palette.editorBg,
                        shape = RoundedCornerShape(5.dp),
                        modifier = Modifier
                            .border(
                                width = if (selected) 1.dp else 0.5.dp,
                                color = if (selected) palette.primaryAccent else palette.borderColor,
                                shape = RoundedCornerShape(5.dp)
                            )
                            .clip(RoundedCornerShape(5.dp))
                            .clickable { selectedFilter = tab }
                            .testTag("problems_filter_${tab.name.lowercase()}")
                    ) {
                        Text(
                            text = "${tab.label} ($count)",
                            color = if (selected) Color.White else palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Surface(
                color = Color(0xFF16825D),
                shape = RoundedCornerShape(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .clickable { onOpenWebsitePentest() }
                    .testTag("problems_open_website_pentest_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "🌐 Audit URL",
                        color = Color.White,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Surface(
                color = palette.primaryAccent,
                shape = RoundedCornerShape(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .clickable { onRunVulnerabilityScanner() }
                    .testTag("run_vulnerability_scanner_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = "Run Recursive CWE Vulnerability Scanner",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Scan CWEs",
                        color = Color.White,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (vulnScanSummary.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF16825D).copy(alpha = 0.16f))
                    .padding(horizontal = 12.dp, vertical = 3.dp)
            ) {
                Text(
                    text = vulnScanSummary,
                    color = Color(0xFF4EC9B0),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("vuln_scan_summary_text")
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(palette.borderColor)
        )

        if (filteredProblems.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircleOutline,
                    contentDescription = null,
                    tint = Color(0xFF4EC9B0),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (problems.isEmpty()) {
                        "No problems or CWE patterns detected in workspace. Tap 'Scan CWEs' to crawl directories recursively."
                    } else {
                        "No items match the '${selectedFilter.label}' filter."
                    },
                    color = palette.textSecondary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(filteredProblems, key = { it.id }) { problem ->
                    val iconAndColor = when (problem.severity) {
                        "error" -> Icons.Default.ErrorOutline to Color(0xFFF14C4C)
                        "warning" -> Icons.Default.WarningAmber to Color(0xFFCCA700)
                        else -> Icons.Default.Info to Color(0xFF3794FF)
                    }
                    val hasFixInfo = problem.fixSuggestion.isNotBlank() || problem.quickFixCode.isNotBlank()
                    val isExpanded = expandedIds.contains(problem.id) ||
                        (filteredProblems.size <= 2 && hasFixInfo && !expandedIds.contains("collapsed_${problem.id}"))
                    val cweTag = problem.cweId.ifBlank { problem.code }
                    val canApply = isAutoApplicableSingleLineFix(problem)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .background(palette.sidebarBg.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                            .border(0.5.dp, palette.borderColor, RoundedCornerShape(6.dp))
                            .clickable {
                                if (hasFixInfo) {
                                    expandedIds = if (isExpanded) {
                                        (expandedIds - problem.id) + "collapsed_${problem.id}"
                                    } else {
                                        (expandedIds - "collapsed_${problem.id}") + problem.id
                                    }
                                } else {
                                    onClickProblem(problem)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("problem_item_${problem.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = iconAndColor.first,
                                contentDescription = problem.severity,
                                tint = iconAndColor.second,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            if (cweTag.isNotBlank()) {
                                val badgeBg = when (problem.severity) {
                                    "error" -> Color(0xFF5A1D1D)
                                    "warning" -> Color(0xFF4D3B00)
                                    else -> Color(0xFF1E3A5F)
                                }
                                Surface(
                                    color = badgeBg,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = cweTag,
                                        color = iconAndColor.second,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = problem.message,
                                color = palette.textPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f),
                                maxLines = if (isExpanded) 3 else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${problem.fileName}:${problem.line}:${problem.column}",
                                color = palette.secondaryAccent,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                modifier = Modifier
                                    .clickable { onClickProblem(problem) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                            if (hasFixInfo) {
                                Icon(
                                    imageVector = if (isExpanded) {
                                        Icons.Default.KeyboardArrowUp
                                    } else {
                                        Icons.Default.KeyboardArrowDown
                                    },
                                    contentDescription = if (isExpanded) "Collapse Fix Details" else "Expand Fix Suggestion",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        if (!isExpanded && problem.fixSuggestion.isNotBlank()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "Fix: ${problem.fixSuggestion}",
                                color = Color(0xFF4EC9B0),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (isExpanded && hasFixInfo) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(palette.editorBg, RoundedCornerShape(5.dp))
                                    .border(0.5.dp, palette.borderColor, RoundedCornerShape(5.dp))
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = buildString {
                                            append("💡 Actionable Fix")
                                            if (problem.owaspCategory.isNotBlank()) append(" • ${problem.owaspCategory}")
                                        },
                                        color = Color(0xFF4EC9B0),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = problem.filePath,
                                        color = palette.textSecondary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (problem.fixSuggestion.isNotBlank()) {
                                    Text(
                                        text = problem.fixSuggestion,
                                        color = palette.textPrimary,
                                        fontSize = 10.5.sp,
                                        lineHeight = 14.sp
                                    )
                                }
                                if (problem.quickFixCode.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFF14181F), RoundedCornerShape(4.dp))
                                            .border(0.5.dp, palette.borderColor, RoundedCornerShape(4.dp))
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 8.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = problem.quickFixCode,
                                            color = Color(0xFF9CDCFE),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ProblemActionChip(
                                        label = if (problem.fileId.startsWith("web_")) "Endpoint" else "Go to Line",
                                        icon = Icons.Default.PlayArrow,
                                        containerColor = palette.sidebarBg,
                                        borderColor = palette.borderColor,
                                        contentColor = palette.textPrimary,
                                        onClick = { onClickProblem(problem) },
                                        testTag = "problem_goto_${problem.id}"
                                    )
                                    if (problem.quickFixCode.isNotBlank() || problem.fixSuggestion.isNotBlank()) {
                                        ProblemActionChip(
                                            label = "Copy Fix",
                                            icon = Icons.Default.ContentCopy,
                                            containerColor = palette.sidebarBg,
                                            borderColor = palette.borderColor,
                                            contentColor = palette.textPrimary,
                                            onClick = { onCopyFixSuggestion(problem) },
                                            testTag = "problem_copy_fix_${problem.id}"
                                        )
                                    }
                                    if (canApply) {
                                        ProblemActionChip(
                                            label = "Apply Fix",
                                            icon = Icons.Default.Build,
                                            containerColor = Color(0xFF16825D),
                                            borderColor = Color(0xFF4EC9B0),
                                            contentColor = Color.White,
                                            onClick = { onApplyProblemFix(problem) },
                                            testTag = "problem_apply_fix_${problem.id}"
                                        )
                                    }
                                    ProblemActionChip(
                                        label = "Ask AI Fix",
                                        icon = Icons.Default.AutoAwesome,
                                        containerColor = palette.selectionBg,
                                        borderColor = palette.primaryAccent,
                                        contentColor = Color.White,
                                        onClick = { onAskAiFixProblem(problem) },
                                        testTag = "problem_ai_fix_${problem.id}"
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

@Composable
private fun ProblemActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: Color,
    borderColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier
            .border(0.8.dp, borderColor, RoundedCornerShape(4.dp))
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = label,
                color = contentColor,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold
            )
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
    val quickCommands = listOf("sandbox", "run", "vulnscan", "git status", "ls -la", "tree", "git log", "help", "clear")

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
