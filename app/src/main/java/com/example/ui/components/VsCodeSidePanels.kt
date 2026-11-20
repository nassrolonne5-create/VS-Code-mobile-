package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BuiltInExtensions
import com.example.data.model.CodeFile
import com.example.data.model.IdeThemePalette
import com.example.data.model.SearchMatchResult
import com.example.data.model.VsCodeExtension
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun GlobalSearchAndReplacePanel(
    files: List<CodeFile>,
    activeFileId: String?,
    activeBuffer: String,
    palette: IdeThemePalette,
    onOpenFileAtLine: (CodeFile, Int) -> Unit,
    onReplaceAllInWorkspace: (searchQuery: String, replaceWith: String, matchCase: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var matchCase by remember { mutableStateOf(false) }
    var showReplaceBox by remember { mutableStateOf(true) }

    val searchResults = remember(files, activeFileId, activeBuffer, searchQuery, matchCase) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            emptyList()
        } else {
            val list = mutableListOf<SearchMatchResult>()
            outer@ for (file in files) {
                val content = if (file.id == activeFileId) activeBuffer else file.content
                var idx = 0
                for (line in content.lineSequence()) {
                    val colIdx = line.indexOf(q, ignoreCase = !matchCase)
                    if (colIdx >= 0) {
                        list.add(
                            SearchMatchResult(
                                file = file,
                                line = idx + 1,
                                column = colIdx + 1,
                                linePreview = line.trim().take(160)
                            )
                        )
                        if (list.size >= 250) break@outer
                    }
                    idx++
                }
            }
            list
        }
    }

    val matchedFileCount = remember(searchResults) {
        searchResults.map { it.file.id }.distinct().size
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.sidebarBg)
            .padding(10.dp)
    ) {
        // VS Code Sidebar Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "SEARCH",
                color = palette.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .background(if (matchCase) palette.selectionBg else palette.editorBg)
                        .border(0.5.dp, if (matchCase) palette.primaryAccent else palette.borderColor)
                        .clickable { matchCase = !matchCase }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Aa",
                        color = palette.textPrimary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .background(if (showReplaceBox) palette.selectionBg else palette.editorBg)
                        .border(0.5.dp, palette.borderColor)
                        .clickable { showReplaceBox = !showReplaceBox }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Replace",
                        color = palette.textPrimary,
                        fontSize = 10.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        CompactVsCodeTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "Search across workspace files…",
            palette = palette,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("global_search_input")
        )

        if (showReplaceBox) {
            Spacer(modifier = Modifier.height(6.dp))
            CompactVsCodeTextField(
                value = replaceQuery,
                onValueChange = { replaceQuery = it },
                placeholder = "Replace with…",
                palette = palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("global_replace_input")
            )
            Spacer(modifier = Modifier.height(6.dp))
            CompactVsCodeButton(
                text = "⇄ Replace All (${searchResults.size} matches)",
                onClick = {
                    if (searchQuery.isNotBlank()) {
                        onReplaceAllInWorkspace(searchQuery, replaceQuery, matchCase)
                    }
                },
                enabled = searchQuery.isNotBlank() && searchResults.isNotEmpty(),
                palette = palette,
                containerColor = palette.primaryAccent,
                borderColor = palette.primaryAccent,
                contentColor = Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("replace_all_files_button")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = if (searchQuery.isBlank()) {
                "Type a symbol or string to search across ${files.size} workspace files."
            } else {
                "${searchResults.size} results in $matchedFileCount files"
            },
            color = palette.textSecondary,
            fontSize = 11.sp
        )

        Spacer(modifier = Modifier.height(6.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(searchResults, key = { "${it.file.id}_${it.line}_${it.column}" }) { match ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.editorBg)
                        .border(0.5.dp, palette.borderColor)
                        .clickable { onOpenFileAtLine(match.file, match.line) }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LanguageBadgeDot(language = match.file.language, palette = palette)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = match.file.name,
                                color = palette.textPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "Ln ${match.line}:Col ${match.column}",
                            color = palette.primaryAccent,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = match.linePreview,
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
fun RunAndDebugPanel(
    activeFile: CodeFile?,
    activeBuffer: String,
    cursorLine: Int,
    breakpoints: Set<Int>,
    isDebugRunning: Boolean,
    palette: IdeThemePalette,
    onStartOrStopDebug: () -> Unit,
    onToggleBreakpoint: (Int) -> Unit,
    onJumpToLine: (Int) -> Unit,
    onRunInCloudSandbox: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val watchExpressions = remember {
        mutableStateListOf("activeFile.language", "buffer.lines().size", "cursorLine")
    }
    var newWatchInput by remember { mutableStateOf("") }
    var sandboxStdin by remember { mutableStateOf("") }
    val resolvedSandboxEngine = remember(activeFile?.language, activeFile?.name) {
        com.example.data.remote.CodeExecutionEngine.resolveWandboxCompiler(
            language = activeFile?.language ?: "kotlin",
            fileName = activeFile?.name ?: "Main.kt"
        ) ?: "Local JVM / Expression Runner"
    }

    // Extract local variables from active buffer for realistic inspection
    val extractedVariables = remember(activeBuffer) {
        val varRegex = Regex("\\b(val|var|const|let)\\s+([A-Za-z0-9_]+)\\s*(?::\\s*[A-Za-z0-9_<>]+)?\\s*=\\s*([^;\\n]+)")
        varRegex.findAll(activeBuffer).take(10).map { m ->
            val name = m.groupValues[2]
            val valuePreview = m.groupValues[3].trim().take(36)
            name to valuePreview
        }.toList()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.sidebarBg)
            .padding(10.dp)
    ) {
        Text(
            text = "RUN AND DEBUG",
            color = palette.textSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Launch Configuration Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(
                onClick = onStartOrStopDebug,
                shape = RoundedCornerShape(3.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDebugRunning) Color(0xFFF14C4C) else Color(0xFF388A34),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .testTag("start_stop_debug_button")
            ) {
                Icon(
                    imageVector = if (isDebugRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isDebugRunning) {
                        "Stop Debug Session (Shift+F5)"
                    } else {
                        "Run & Debug ${activeFile?.name ?: "Workspace"} (F5)"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Cloud Sandbox Runner (Wandbox + Local JVM)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.editorBg, RoundedCornerShape(4.dp))
                .border(0.5.dp, palette.borderColor, RoundedCornerShape(4.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CLOUD SANDBOX RUNNER",
                    color = Color(0xFF4EC9B0),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                )
                Text(
                    text = resolvedSandboxEngine,
                    color = palette.textSecondary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            CompactVsCodeTextField(
                value = sandboxStdin,
                onValueChange = { sandboxStdin = it },
                placeholder = "Optional stdin input (for Python/C++/JS/etc.)…",
                palette = palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cloud_sandbox_stdin_input")
            )
            Button(
                onClick = { onRunInCloudSandbox(sandboxStdin) },
                shape = RoundedCornerShape(3.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryAccent,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("run_in_cloud_sandbox_button")
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Execute in Cloud Sandbox",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "▶ Execute in Cloud Sandbox",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. VARIABLES Section
            item {
                VsCodeSectionHeader(title = "VARIABLES (${extractedVariables.size + 2})", palette = palette)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.editorBg)
                        .border(0.5.dp, palette.borderColor)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    VariableRow(name = "this.file", value = "\"${activeFile?.name ?: "Welcome"}\"", palette = palette)
                    VariableRow(name = "this.cursorLine", value = cursorLine.toString(), palette = palette)
                    extractedVariables.forEach { (varName, varVal) ->
                        VariableRow(name = varName, value = varVal, palette = palette)
                    }
                }
            }

            // 2. WATCH Section
            item {
                VsCodeSectionHeader(title = "WATCH (${watchExpressions.size})", palette = palette)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.editorBg)
                        .border(0.5.dp, palette.borderColor)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    watchExpressions.forEach { expr ->
                        val evaluated = when (expr) {
                            "activeFile.language" -> "\"${activeFile?.language ?: "kotlin"}\""
                            "buffer.lines().size" -> activeBuffer.lines().size.toString()
                            "cursorLine" -> cursorLine.toString()
                            else -> "evaluated: OK"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            VariableRow(
                                name = expr,
                                value = evaluated,
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { watchExpressions.remove(expr) },
                                modifier = Modifier.size(18.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Remove watch",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        CompactVsCodeTextField(
                            value = newWatchInput,
                            onValueChange = { newWatchInput = it },
                            placeholder = "Add watch expression…",
                            palette = palette,
                            modifier = Modifier.weight(1f)
                        )
                        CompactVsCodeButton(
                            text = "+ Watch",
                            onClick = {
                                if (newWatchInput.isNotBlank()) {
                                    watchExpressions.add(newWatchInput.trim())
                                    newWatchInput = ""
                                }
                            },
                            enabled = newWatchInput.isNotBlank(),
                            palette = palette,
                            containerColor = palette.sidebarBg,
                            borderColor = palette.primaryAccent,
                            contentColor = palette.primaryAccent
                        )
                    }
                }
            }

            // 3. CALL STACK Section
            item {
                VsCodeSectionHeader(title = "CALL STACK", palette = palette)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.editorBg)
                        .border(0.5.dp, palette.borderColor)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (isDebugRunning) {
                            "● PAUSED ON BREAKPOINT / ACTIVE FRAME"
                        } else {
                            "○ READY (Press F5 / Run to attach)"
                        },
                        color = if (isDebugRunning) Color(0xFFCCA700) else palette.textSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "main() at ${activeFile?.name ?: "Main.kt"}:${ breakpoints.firstOrNull() ?: cursorLine }",
                        color = palette.textPrimary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp
                    )
                    Text(
                        text = "WorkspaceRuntime.invoke() at Runtime.kt:42",
                        color = palette.textSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp
                    )
                }
            }

            // 4. BREAKPOINTS Section
            item {
                VsCodeSectionHeader(title = "BREAKPOINTS (${breakpoints.size})", palette = palette)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.editorBg)
                        .border(0.5.dp, palette.borderColor)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (breakpoints.isEmpty()) {
                        Text(
                            text = "Tap any line number in the editor gutter to toggle a red breakpoint (●).",
                            color = palette.textSecondary,
                            fontSize = 11.sp
                        )
                    } else {
                        breakpoints.sorted().forEach { bpLine ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJumpToLine(bpLine) }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFE51400))
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = activeFile?.name ?: "ActiveFile",
                                        color = palette.textPrimary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 11.sp
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Ln $bpLine",
                                        color = palette.primaryAccent,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    IconButton(
                                        onClick = { onToggleBreakpoint(bpLine) },
                                        modifier = Modifier.size(18.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Remove breakpoint",
                                            tint = palette.textSecondary,
                                            modifier = Modifier.size(12.dp)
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
}

@Composable
private fun VariableRow(
    name: String,
    value: String,
    palette: IdeThemePalette,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$name: ",
            color = palette.syntaxKeyword,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp
        )
        Text(
            text = value,
            color = palette.syntaxString,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun VsCodeSectionHeader(title: String, palette: IdeThemePalette) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.activityBarBg.copy(alpha = 0.6f))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            tint = palette.textSecondary,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            color = palette.textPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp
        )
    }
}

@Composable
fun ExtensionsMarketplacePanel(
    installedExtensionIds: Set<String>,
    palette: IdeThemePalette,
    onToggleExtension: (VsCodeExtension) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    val categories = listOf("All", "Installed", "AI", "Languages")

    val filteredExtensions = remember(searchQuery, selectedCategory, installedExtensionIds) {
        val q = searchQuery.trim().lowercase()
        BuiltInExtensions.catalog.filter { ext ->
            val matchesQuery = q.isEmpty() ||
                ext.name.lowercase().contains(q) ||
                ext.publisher.lowercase().contains(q) ||
                ext.description.lowercase().contains(q) ||
                ext.category.lowercase().contains(q)
            val matchesCat = when (selectedCategory) {
                "Installed" -> installedExtensionIds.contains(ext.id)
                "AI" -> ext.category.contains("AI", ignoreCase = true) || ext.badge == "AI"
                "Languages" -> ext.category.contains("Language", ignoreCase = true) || ext.category.contains("Linters", ignoreCase = true)
                else -> true
            }
            matchesQuery && matchesCat
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.sidebarBg)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "EXTENSIONS: MARKETPLACE",
                color = palette.textSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .background(palette.selectionBg, RoundedCornerShape(3.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${installedExtensionIds.size} Active",
                    color = Color.White,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        CompactVsCodeTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "Search Extensions in Marketplace…",
            palette = palette,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search Extensions",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(14.dp)
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("extensions_search_input")
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Compact Category Filter Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            categories.forEach { cat ->
                val isSelected = selectedCategory == cat
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            if (isSelected) palette.selectionBg else palette.editorBg,
                            RoundedCornerShape(3.dp)
                        )
                        .border(
                            0.6.dp,
                            if (isSelected) palette.primaryAccent else palette.borderColor,
                            RoundedCornerShape(3.dp)
                        )
                        .clickable { selectedCategory = cat }
                        .padding(vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = cat,
                        color = if (isSelected) Color.White else palette.textSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        VsCodeSectionHeader(
            title = "INSTALLED & RECOMMENDED (${filteredExtensions.size})",
            palette = palette
        )

        Spacer(modifier = Modifier.height(4.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(filteredExtensions, key = { it.id }) { ext ->
                val isInstalled = installedExtensionIds.contains(ext.id)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.editorBg, RoundedCornerShape(4.dp))
                        .border(0.6.dp, palette.borderColor, RoundedCornerShape(4.dp))
                        .padding(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Extension Badge Icon
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .background(palette.selectionBg, RoundedCornerShape(4.dp))
                            .border(0.6.dp, palette.primaryAccent, RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = ext.badge,
                            color = Color.White,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        // Top Row: Title on left + Non-wrapping Enabled/Install button on right
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = ext.name,
                                color = palette.textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        if (isInstalled) palette.sidebarBg else palette.primaryAccent,
                                        RoundedCornerShape(3.dp)
                                    )
                                    .border(
                                        0.6.dp,
                                        if (isInstalled) Color(0xFF4EC9B0) else palette.primaryAccent,
                                        RoundedCornerShape(3.dp)
                                    )
                                    .clickable { onToggleExtension(ext) }
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                    .testTag("toggle_ext_${ext.id}")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (isInstalled) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = Color(0xFF4EC9B0),
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                    }
                                    Text(
                                        text = if (isInstalled) "Enabled" else "Install",
                                        color = if (isInstalled) Color(0xFF4EC9B0) else Color.White,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }

                        // Description
                        Text(
                            text = ext.description,
                            color = palette.textSecondary,
                            fontSize = 10.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 13.5.sp
                        )

                        // Bottom Metadata Row (Full width so it never collides with the button!)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Verified,
                                contentDescription = null,
                                tint = palette.primaryAccent,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${ext.publisher} • ${ext.version} • ${ext.downloads} • ★ ${ext.rating}",
                                color = palette.textSecondary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
