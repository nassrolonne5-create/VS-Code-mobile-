package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentPasteGo
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BuiltInSnippets
import com.example.data.model.CodeFile
import com.example.data.model.CodeSnippet
import com.example.data.model.IdeThemePalette
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SnippetsRepositoryPanel(
    userSnippets: List<CodeSnippet>,
    activeFile: CodeFile?,
    currentEditorBuffer: String,
    palette: IdeThemePalette,
    onInsertSnippet: (CodeSnippet) -> Unit,
    onCreateSnippet: (title: String, prefix: String, language: String, category: String, description: String, code: String) -> Unit,
    onDeleteSnippet: (CodeSnippet) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedLanguageFilter by remember { mutableStateOf("all") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var seedFromEditor by remember { mutableStateOf(false) }

    val allSnippets = remember(userSnippets) {
        userSnippets + BuiltInSnippets.defaultCatalog
    }

    val filteredSnippets = remember(allSnippets, searchQuery, selectedLanguageFilter) {
        allSnippets.filter { snippet ->
            val matchesLang = when (selectedLanguageFilter) {
                "all" -> true
                "custom" -> !snippet.isBuiltIn
                else -> snippet.language.equals(selectedLanguageFilter, ignoreCase = true)
            }
            val q = searchQuery.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                snippet.title.lowercase().contains(q) ||
                snippet.prefix.lowercase().contains(q) ||
                snippet.category.lowercase().contains(q) ||
                snippet.description.lowercase().contains(q) ||
                snippet.code.lowercase().contains(q)
            matchesLang && matchesQuery
        }
    }

    val languageChips = listOf(
        "all" to "All (${allSnippets.size})",
        "custom" to "Saved (${userSnippets.size})",
        "kotlin" to "Kotlin",
        "typescript" to "TypeScript",
        "python" to "Python",
        "rust" to "Rust"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.sidebarBg)
            .padding(14.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Code,
                    contentDescription = null,
                    tint = palette.primaryAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "CODE SNIPPETS REPOSITORY",
                    color = palette.textPrimary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }

            Button(
                onClick = {
                    seedFromEditor = false
                    showCreateDialog = true
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryAccent,
                    contentColor = palette.activityBarBg
                ),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .height(34.dp)
                    .testTag("new_snippet_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("New", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Quick Action: Save Current Editor Buffer as Reusable Snippet
        if (currentEditorBuffer.isNotBlank()) {
            OutlinedButton(
                onClick = {
                    seedFromEditor = true
                    showCreateDialog = true
                },
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_buffer_as_snippet_button")
            ) {
                Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Save Active Editor Code as Reusable Snippet",
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Search Input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search Snippets",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            },
            placeholder = {
                Text("Search by title, !prefix, category, or code…", fontSize = 12.sp)
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("snippets_search_input")
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Language & Custom Filter Chips
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            languageChips.forEach { (key, label) ->
                val selected = selectedLanguageFilter == key
                FilterChip(
                    selected = selected,
                    onClick = { selectedLanguageFilter = key },
                    label = { Text(label, fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primaryAccent.copy(alpha = 0.22f),
                        selectedLabelColor = palette.primaryAccent
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Snippets List
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filteredSnippets, key = { it.id }) { snippet ->
                SnippetItemCard(
                    snippet = snippet,
                    palette = palette,
                    onInsert = { onInsertSnippet(snippet) },
                    onDelete = if (!snippet.isBuiltIn) {
                        { onDeleteSnippet(snippet) }
                    } else {
                        null
                    }
                )
            }
        }
    }

    if (showCreateDialog) {
        CreateSnippetDialog(
            initialLanguage = activeFile?.language ?: "kotlin",
            initialCode = if (seedFromEditor) currentEditorBuffer.take(1500) else "",
            onDismiss = { showCreateDialog = false },
            onCreate = { title, prefix, lang, category, desc, code ->
                onCreateSnippet(title, prefix, lang, category, desc, code)
            }
        )
    }
}

@Composable
fun SnippetItemCard(
    snippet: CodeSnippet,
    palette: IdeThemePalette,
    onInsert: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var isExpanded by remember { mutableStateOf(false) }

    Surface(
        color = palette.editorBg,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { isExpanded = !isExpanded }
            .border(1.dp, palette.borderColor, RoundedCornerShape(12.dp))
            .testTag("snippet_card_${snippet.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LanguageBadgeDot(language = snippet.language, palette = palette)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = snippet.title,
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = palette.primaryAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = snippet.prefix,
                            color = palette.primaryAccent,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (!snippet.isBuiltIn) {
                        Surface(
                            color = palette.secondaryAccent.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "CLOUD",
                                color = palette.secondaryAccent,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${snippet.category} • ${snippet.description}",
                color = palette.textSecondary,
                fontSize = 11.sp,
                maxLines = if (isExpanded) 4 else 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Syntax-Highlighted Code Preview Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.sidebarBg)
                    .border(0.5.dp, palette.borderColor, RoundedCornerShape(8.dp))
                    .padding(8.dp)
            ) {
                val previewLines = snippet.code.lines()
                val displayedCode = if (isExpanded || previewLines.size <= 4) {
                    snippet.code
                } else {
                    previewLines.take(4).joinToString("\n") + "\n// … (${previewLines.size - 4} more lines)"
                }
                Text(
                    text = highlightCode(displayedCode, palette),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isExpanded) "Tap card to collapse" else "Tap card to expand full snippet",
                    color = palette.textSecondary.copy(alpha = 0.7f),
                    fontSize = 10.sp
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete snippet",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Button(
                        onClick = onInsert,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primaryAccent,
                            contentColor = palette.activityBarBg
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .height(34.dp)
                            .testTag("insert_snippet_${snippet.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPasteGo,
                            contentDescription = "Insert at Cursor",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Insert at Cursor", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun QuickSnippetPickerDialog(
    userSnippets: List<CodeSnippet>,
    activeFileLanguage: String,
    palette: IdeThemePalette,
    onDismiss: () -> Unit,
    onInsertSnippet: (CodeSnippet) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val allSnippets = remember(userSnippets, activeFileLanguage) {
        val combined = userSnippets + BuiltInSnippets.defaultCatalog
        combined.sortedByDescending { it.language.equals(activeFileLanguage, ignoreCase = true) }
    }
    val filtered = remember(allSnippets, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) allSnippets
        else allSnippets.filter {
            it.title.lowercase().contains(q) ||
                it.prefix.lowercase().contains(q) ||
                it.category.lowercase().contains(q) ||
                it.language.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Code,
                    contentDescription = null,
                    tint = palette.primaryAccent
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Quick Insert Code Snippet", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(380.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Type !prefix, language, or title…", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { snippet ->
                        Surface(
                            color = palette.editorBg,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onInsertSnippet(snippet)
                                    onDismiss()
                                }
                                .border(1.dp, palette.borderColor, RoundedCornerShape(10.dp))
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = snippet.title,
                                        color = palette.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${snippet.prefix} • ${snippet.language.uppercase()}",
                                        color = palette.primaryAccent,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = snippet.description,
                                    color = palette.textSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
fun CreateSnippetDialog(
    initialLanguage: String,
    initialCode: String,
    onDismiss: () -> Unit,
    onCreate: (title: String, prefix: String, language: String, category: String, description: String, code: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var prefix by remember { mutableStateOf("!custom") }
    var language by remember { mutableStateOf(initialLanguage.lowercase()) }
    var category by remember { mutableStateOf("Custom") }
    var description by remember { mutableStateOf("") }
    var code by remember { mutableStateOf(initialCode) }
    val languages = listOf("kotlin", "typescript", "python", "rust")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save Reusable Code Snippet", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Snippet Title") },
                    placeholder = { Text("e.g., Flow Retry Handler") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = prefix,
                        onValueChange = { prefix = it },
                        label = { Text("Trigger Prefix") },
                        placeholder = { Text("!retry") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Category") },
                        placeholder = { Text("Coroutines") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    languages.forEach { lang ->
                        FilterChip(
                            selected = language == lang,
                            onClick = { language = lang },
                            label = { Text(lang.uppercase(), fontSize = 10.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    placeholder = { Text("Brief summary of when to use this snippet") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Snippet Code Template") },
                    placeholder = { Text("Paste or write reusable code…") },
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        title.ifBlank { "Custom Snippet" },
                        prefix.ifBlank { "!snippet" },
                        language,
                        category.ifBlank { "Custom" },
                        description.ifBlank { "User-saved code snippet" },
                        code.ifBlank { "// Empty snippet" }
                    )
                    onDismiss()
                }
            ) {
                Text("Save to Cloud Repository")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
