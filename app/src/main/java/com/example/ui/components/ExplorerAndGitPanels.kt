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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Commit
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CodeFile
import com.example.data.model.CommitRecord
import com.example.data.model.IdeThemePalette
import com.example.data.model.Project
import com.example.data.model.extractFileSymbols
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.text.SimpleDateFormat
import java.util.Locale

sealed interface FlatTreeEntry {
    val key: String
    val depth: Int

    data class FolderEntry(
        override val key: String,
        val folderName: String,
        val fullPath: String,
        override val depth: Int,
        val isExpanded: Boolean,
        val fileCount: Int
    ) : FlatTreeEntry

    data class FileEntry(
        override val key: String,
        val file: CodeFile,
        val displayName: String,
        override val depth: Int
    ) : FlatTreeEntry
}

private class MutableFolderNode(
    val name: String,
    val fullPath: String,
    val depth: Int
) {
    val subfolders = linkedMapOf<String, MutableFolderNode>()
    val files = mutableListOf<CodeFile>()

    fun countTotalFiles(): Int {
        return files.size + subfolders.values.sumOf { it.countTotalFiles() }
    }
}

fun buildFlatExplorerTree(
    files: List<CodeFile>,
    customFolders: Set<String>,
    expandedFolders: Set<String>,
    searchQuery: String
): List<FlatTreeEntry> {
    val q = searchQuery.trim().lowercase()
    val filteredFiles = if (q.isEmpty()) {
        files
    } else {
        files.filter { it.path.lowercase().contains(q) || it.name.lowercase().contains(q) }
    }

    val root = MutableFolderNode(name = "", fullPath = "", depth = -1)

    for (folderPath in customFolders.sorted()) {
        val clean = folderPath.trim('/')
        if (clean.isEmpty()) continue
        if (q.isNotEmpty() && !clean.lowercase().contains(q)) continue
        val segments = clean.split('/').filter { it.isNotBlank() }
        var current = root
        var accPath = ""
        for ((idx, seg) in segments.withIndex()) {
            accPath = if (accPath.isEmpty()) seg else "$accPath/$seg"
            current = current.subfolders.getOrPut(seg) {
                MutableFolderNode(name = seg, fullPath = accPath, depth = idx)
            }
        }
    }

    for (file in filteredFiles) {
        val cleanPath = file.path.trim('/').ifEmpty { file.name }
        val segments = cleanPath.split('/').filter { it.isNotBlank() }
        if (segments.size <= 1) {
            root.files.add(file)
        } else {
            var current = root
            var accPath = ""
            for (idx in 0 until segments.size - 1) {
                val seg = segments[idx]
                accPath = if (accPath.isEmpty()) seg else "$accPath/$seg"
                current = current.subfolders.getOrPut(seg) {
                    MutableFolderNode(name = seg, fullPath = accPath, depth = idx)
                }
            }
            current.files.add(file)
        }
    }

    val result = mutableListOf<FlatTreeEntry>()

    fun traverse(node: MutableFolderNode) {
        val sortedFolders = node.subfolders.values.sortedBy { it.name.lowercase() }
        for (folder in sortedFolders) {
            val isExpanded = q.isNotEmpty() || expandedFolders.contains(folder.fullPath)
            result.add(
                FlatTreeEntry.FolderEntry(
                    key = "folder_${folder.fullPath}",
                    folderName = folder.name,
                    fullPath = folder.fullPath,
                    depth = folder.depth,
                    isExpanded = isExpanded,
                    fileCount = folder.countTotalFiles()
                )
            )
            if (isExpanded) {
                traverse(folder)
            }
        }

        val sortedFiles = node.files.sortedBy { it.name.lowercase() }
        for (file in sortedFiles) {
            val displayName = file.path.substringAfterLast('/').ifEmpty { file.name }
            result.add(
                FlatTreeEntry.FileEntry(
                    key = "file_${file.id}",
                    file = file,
                    displayName = displayName,
                    depth = node.depth + 1
                )
            )
        }
    }

    traverse(root)
    return result
}

fun extractAllFolderPaths(files: List<CodeFile>, customFolders: Set<String>): Set<String> {
    val paths = mutableSetOf<String>()
    customFolders.forEach { folder ->
        val clean = folder.trim('/')
        val parts = clean.split('/').filter { it.isNotBlank() }
        var acc = ""
        for (part in parts) {
            acc = if (acc.isEmpty()) part else "$acc/$part"
            paths.add(acc)
        }
    }
    files.forEach { file ->
        val clean = file.path.trim('/')
        val parts = clean.split('/').filter { it.isNotBlank() }
        var acc = ""
        for (i in 0 until parts.size - 1) {
            acc = if (acc.isEmpty()) parts[i] else "$acc/${parts[i]}"
            paths.add(acc)
        }
    }
    return paths
}

@Composable
fun ExplorerPanel(
    projects: List<Project>,
    selectedProject: Project?,
    files: List<CodeFile>,
    openFiles: List<CodeFile>,
    activeFileId: String?,
    activeBuffer: String,
    customFolders: Set<String>,
    expandedFolders: Set<String>,
    palette: IdeThemePalette,
    onSelectProject: (String) -> Unit,
    onSelectFile: (CodeFile) -> Unit,
    onCloseOpenEditor: (String) -> Unit,
    onDeleteFile: (CodeFile) -> Unit,
    onRenameOrMoveFile: (CodeFile, String) -> Unit,
    onToggleFolder: (String) -> Unit,
    onExpandAllFolders: () -> Unit,
    onCollapseAllFolders: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onNewProjectClick: () -> Unit,
    onNewFileInFolderClick: (String) -> Unit,
    onJumpToLine: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var showOpenEditorsSection by remember { mutableStateOf(true) }
    var showWorkspacesSection by remember { mutableStateOf(false) }
    var showOutlineSection by remember { mutableStateOf(true) }
    var showNewFolderDialogForParent by remember { mutableStateOf<String?>(null) }
    var fileToRenameOrMove by remember { mutableStateOf<CodeFile?>(null) }

    val treeEntries = remember(files, customFolders, expandedFolders, searchQuery) {
        buildFlatExplorerTree(
            files = files,
            customFolders = customFolders,
            expandedFolders = expandedFolders,
            searchQuery = searchQuery
        )
    }

    val outlineSymbols = remember(activeBuffer) {
        extractFileSymbols(activeBuffer)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.sidebarBg)
    ) {
        // 1. Authentic VS Code Explorer Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "EXPLORER",
                color = palette.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onNewFileInFolderClick("src/main") },
                    modifier = Modifier
                        .size(24.dp)
                        .testTag("sidebar_new_file_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.NoteAdd,
                        contentDescription = "New File",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
                IconButton(
                    onClick = { showNewFolderDialogForParent = "" },
                    modifier = Modifier
                        .size(24.dp)
                        .testTag("sidebar_new_folder_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.CreateNewFolder,
                        contentDescription = "New Folder",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
                IconButton(
                    onClick = onExpandAllFolders,
                    modifier = Modifier
                        .size(24.dp)
                        .testTag("explorer_expand_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.UnfoldMore,
                        contentDescription = "Expand All Folders",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
                IconButton(
                    onClick = onCollapseAllFolders,
                    modifier = Modifier
                        .size(24.dp)
                        .testTag("explorer_collapse_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.UnfoldLess,
                        contentDescription = "Collapse All Folders",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        // Filter Input Box
        Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
            CompactVsCodeTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Filter files & folders…",
                palette = palette,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Filter tree",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("explorer_filter_input")
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize()
        ) {
            // Accordion 1: OPEN EDITORS
            item {
                VsCodeAccordionHeader(
                    title = "OPEN EDITORS (${openFiles.size})",
                    isExpanded = showOpenEditorsSection,
                    palette = palette,
                    onClick = { showOpenEditorsSection = !showOpenEditorsSection }
                )
            }
            if (showOpenEditorsSection) {
                items(openFiles, key = { "open_${it.id}" }) { file ->
                    val isActive = file.id == activeFileId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isActive) palette.selectionBg else Color.Transparent)
                            .clickable { onSelectFile(file) }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onCloseOpenEditor(file.id) },
                                modifier = Modifier.size(18.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close ${file.name}",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            LanguageBadgeDot(language = file.language, palette = palette)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = file.name,
                                color = if (isActive) Color.White else palette.textPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = file.path.substringBeforeLast('/', ""),
                            color = palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp
                        )
                    }
                }
            }

            // Accordion 2: WORKSPACES SWITCHER
            item {
                VsCodeAccordionHeader(
                    title = "CLOUD WORKSPACES (${projects.size})",
                    isExpanded = showWorkspacesSection,
                    palette = palette,
                    actionLabel = "+ New",
                    onActionClick = onNewProjectClick,
                    onClick = { showWorkspacesSection = !showWorkspacesSection }
                )
            }
            if (showWorkspacesSection) {
                items(projects, key = { "proj_${it.id}" }) { proj ->
                    val isSelected = proj.id == selectedProject?.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isSelected) palette.selectionBg else Color.Transparent)
                            .clickable { onSelectProject(proj.id) }
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = if (isSelected) Color.White else palette.primaryAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = proj.name,
                                color = if (isSelected) Color.White else palette.textPrimary,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "⎇ ${proj.branch}",
                            color = palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp
                        )
                    }
                }
            }

            // Accordion 3: ACTIVE WORKSPACE FOLDER TREE
            item {
                VsCodeAccordionHeader(
                    title = "${selectedProject?.name?.uppercase() ?: "WORKSPACE"} (${files.size})",
                    isExpanded = true,
                    palette = palette,
                    actionLabel = "+ Workspace",
                    onActionClick = onNewProjectClick,
                    onClick = {}
                )
            }

            items(treeEntries, key = { it.key }) { entry ->
                when (entry) {
                    is FlatTreeEntry.FolderEntry -> {
                        FolderTreeRow(
                            entry = entry,
                            palette = palette,
                            onToggleExpand = { onToggleFolder(entry.fullPath) },
                            onNewFileHere = { onNewFileInFolderClick(entry.fullPath) },
                            onNewSubfolderHere = { showNewFolderDialogForParent = entry.fullPath }
                        )
                    }
                    is FlatTreeEntry.FileEntry -> {
                        FileTreeRow(
                            entry = entry,
                            isActive = entry.file.id == activeFileId,
                            canDelete = files.size > 1,
                            palette = palette,
                            onSelect = { onSelectFile(entry.file) },
                            onRenameOrMove = { fileToRenameOrMove = entry.file },
                            onDelete = { onDeleteFile(entry.file) }
                        )
                    }
                }
            }

            // Accordion 4: OUTLINE (Symbols in Active File)
            item {
                Spacer(modifier = Modifier.height(4.dp))
                VsCodeAccordionHeader(
                    title = "OUTLINE (${outlineSymbols.size})",
                    isExpanded = showOutlineSection,
                    palette = palette,
                    onClick = { showOutlineSection = !showOutlineSection }
                )
            }
            if (showOutlineSection) {
                if (outlineSymbols.isEmpty()) {
                    item {
                        Text(
                            text = "No symbols found in active editor.",
                            color = palette.textSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                } else {
                    items(outlineSymbols, key = { "${it.name}_${it.line}" }) { sym ->
                        val badgeColor = when (sym.kind) {
                            "class" -> palette.syntaxType
                            "interface" -> palette.secondaryAccent
                            "function" -> palette.syntaxFunction
                            else -> palette.syntaxKeyword
                        }
                        val badgeLetter = when (sym.kind) {
                            "class" -> "C"
                            "interface" -> "I"
                            "function" -> "ƒ"
                            else -> "v"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpToLine(sym.line) }
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = badgeLetter,
                                    color = badgeColor,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = sym.name,
                                    color = palette.textPrimary,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = sym.signature,
                                color = palette.textSecondary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderDialogForParent != null) {
        NewFolderDialog(
            parentFolder = showNewFolderDialogForParent!!,
            onDismiss = { showNewFolderDialogForParent = null },
            onCreateFolder = { folderPath ->
                onCreateFolder(folderPath)
                showNewFolderDialogForParent = null
            }
        )
    }

    if (fileToRenameOrMove != null) {
        RenameMoveFileDialog(
            file = fileToRenameOrMove!!,
            onDismiss = { fileToRenameOrMove = null },
            onConfirmNewPath = { newPath ->
                onRenameOrMoveFile(fileToRenameOrMove!!, newPath)
                fileToRenameOrMove = null
            }
        )
    }
}

@Composable
private fun VsCodeAccordionHeader(
    title: String,
    isExpanded: Boolean,
    palette: IdeThemePalette,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
            .background(palette.activityBarBg.copy(alpha = 0.55f))
            .border(width = 0.5.dp, color = palette.borderColor)
            .clickable { onClick() }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (isExpanded) {
                    Icons.Default.KeyboardArrowDown
                } else {
                    Icons.AutoMirrored.Filled.KeyboardArrowRight
                },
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
                letterSpacing = 0.4.sp
            )
        }
        if (actionLabel != null && onActionClick != null) {
            Text(
                text = actionLabel,
                color = palette.primaryAccent,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable { onActionClick() }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                    .testTag("sidebar_new_project_button")
            )
        }
    }
}

@Composable
private fun FolderTreeRow(
    entry: FlatTreeEntry.FolderEntry,
    palette: IdeThemePalette,
    onToggleExpand: () -> Unit,
    onNewFileHere: () -> Unit,
    onNewSubfolderHere: () -> Unit
) {
    val startIndent = (8 + entry.depth * 12).dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(25.dp)
            .clickable { onToggleExpand() }
            .padding(start = startIndent, end = 6.dp)
            .testTag("folder_row_${entry.fullPath}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (entry.isExpanded) {
                    Icons.Default.KeyboardArrowDown
                } else {
                    Icons.AutoMirrored.Filled.KeyboardArrowRight
                },
                contentDescription = if (entry.isExpanded) "Collapse folder" else "Expand folder",
                tint = palette.textSecondary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Icon(
                imageVector = if (entry.isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder,
                contentDescription = null,
                tint = Color(0xFFDCB67A),
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = entry.folderName,
                color = palette.textPrimary,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onNewFileHere,
                modifier = Modifier.size(20.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.NoteAdd,
                    contentDescription = "New File in ${entry.folderName}",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(12.dp)
                )
            }
            IconButton(
                onClick = onNewSubfolderHere,
                modifier = Modifier.size(20.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CreateNewFolder,
                    contentDescription = "New Subfolder in ${entry.folderName}",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

@Composable
private fun FileTreeRow(
    entry: FlatTreeEntry.FileEntry,
    isActive: Boolean,
    canDelete: Boolean,
    palette: IdeThemePalette,
    onSelect: () -> Unit,
    onRenameOrMove: () -> Unit,
    onDelete: () -> Unit
) {
    val startIndent = (12 + entry.depth * 12).dp
    val file = entry.file

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(25.dp)
            .background(if (isActive) palette.selectionBg else Color.Transparent)
            .clickable { onSelect() }
            .padding(start = startIndent, end = 6.dp)
            .testTag("file_row_${file.path}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (entry.depth > 0) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(20.dp)
                        .background(palette.borderColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            LanguageBadgeDot(language = file.language, palette = palette)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = entry.displayName,
                color = if (isActive) Color.White else palette.textPrimary,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (file.hasPendingWrites) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "M",
                    color = Color(0xFFE2C08D),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onRenameOrMove,
                modifier = Modifier.size(20.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DriveFileRenameOutline,
                    contentDescription = "Move or Rename ${file.name}",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(12.dp)
                )
            }
            if (canDelete) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(20.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete ${file.name}",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun NewFolderDialog(
    parentFolder: String,
    onDismiss: () -> Unit,
    onCreateFolder: (String) -> Unit
) {
    var folderName by remember {
        mutableStateOf(if (parentFolder.isBlank()) "src/components" else "$parentFolder/utils")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Workspace Folder", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter the hierarchical folder path inside your workspace:",
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("Folder Path") },
                    placeholder = { Text("src/main/domain") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = folderName.trim().trim('/')
                    if (clean.isNotEmpty()) {
                        onCreateFolder(clean)
                    }
                }
            ) {
                Text("Create Folder")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun RenameMoveFileDialog(
    file: CodeFile,
    onDismiss: () -> Unit,
    onConfirmNewPath: (String) -> Unit
) {
    var newPath by remember(file.path) { mutableStateOf(file.path) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move or Rename File", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Update the relative folder path or filename to move '${file.name}' within the workspace tree:",
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = newPath,
                    onValueChange = { newPath = it },
                    label = { Text("Destination File Path") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (newPath.isNotBlank()) {
                        onConfirmNewPath(newPath.trim().trim('/'))
                    }
                }
            ) {
                Text("Move / Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun CompactVsCodeTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    palette: IdeThemePalette,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 3,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        maxLines = maxLines,
        textStyle = androidx.compose.ui.text.TextStyle(
            color = palette.textPrimary,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            lineHeight = 15.sp
        ),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.primaryAccent),
        modifier = modifier
            .background(palette.editorBg, RoundedCornerShape(4.dp))
            .border(
                width = 0.8.dp,
                color = if (value.isNotEmpty()) palette.primaryAccent.copy(alpha = 0.7f) else palette.borderColor,
                shape = RoundedCornerShape(4.dp)
            )
            .padding(horizontal = 8.dp, vertical = 7.dp),
        decorationBox = { innerTextField ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (leadingIcon != null) {
                    leadingIcon()
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = palette.textSecondary.copy(alpha = 0.75f),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
                if (trailingIcon != null) {
                    Spacer(modifier = Modifier.width(4.dp))
                    trailingIcon()
                }
            }
        }
    )
}

@Composable
fun CompactVsCodeButton(
    text: String,
    onClick: () -> Unit,
    palette: IdeThemePalette,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = palette.editorBg,
    borderColor: Color = palette.borderColor,
    contentColor: Color = palette.textPrimary
) {
    val alpha = if (enabled) 1f else 0.45f
    Box(
        modifier = modifier
            .height(29.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(containerColor.copy(alpha = alpha), RoundedCornerShape(4.dp))
            .border(0.8.dp, borderColor.copy(alpha = alpha), RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = contentColor.copy(alpha = alpha),
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceControlPanel(
    project: Project?,
    files: List<CodeFile>,
    commits: List<CommitRecord>,
    palette: IdeThemePalette,
    onSwitchBranch: (String) -> Unit,
    onCommitChanges: (String) -> Unit,
    onRestoreCommit: (CommitRecord) -> Unit,
    onOpenDiffViewer: () -> Unit = {},
    githubToken: String = "",
    githubUsername: String = "",
    githubRepoSlug: String = "",
    githubUserRepos: List<com.example.data.remote.GitHubRepoSummary> = emptyList(),
    isGitHubBusy: Boolean = false,
    gitHubStatusMessage: String? = null,
    onConnectGitHubToken: (String) -> Unit = {},
    onDisconnectGitHub: () -> Unit = {},
    onSelectGitHubRepoSlug: (String) -> Unit = {},
    onPullFromGitHub: (repo: String, branch: String) -> Unit = { _, _ -> },
    onPushToGitHub: (repo: String, branch: String, commitMsg: String, isPrivate: Boolean) -> Unit = { _, _, _, _ -> },
    onExportProjectZip: () -> Unit = {},
    onImportProjectZip: (android.net.Uri) -> Unit = {},
    onCompareGitHubRemote: (repo: String, branch: String) -> Unit = { _, _ -> },
    onCreateGitHubPr: (repo: String, head: String, base: String, title: String) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var commitMessage by remember { mutableStateOf("") }
    var customBranchName by remember { mutableStateOf("") }
    var repoInput by remember(githubRepoSlug) { mutableStateOf(githubRepoSlug) }
    var githubBranchInput by remember(project?.branch) { mutableStateOf(project?.branch ?: "main") }
    var tokenInput by remember { mutableStateOf("") }
    var showTokenInput by remember { mutableStateOf(false) }
    var isPrivateNewRepo by remember { mutableStateOf(false) }
    val zipImportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        if (uri != null) {
            onImportProjectZip(uri)
        }
    }
    val presetBranches = listOf("main", "feat/ai-copilot", "fix/offline-sync", "dev")
    val dateFormat = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.sidebarBg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Clean Top Header + Equal-Width Action Toolbar (Never wraps or clips!)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "SOURCE CONTROL: GIT & GITHUB",
                        color = palette.textSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (project != null) {
                        Box(
                            modifier = Modifier
                                .background(palette.selectionBg, RoundedCornerShape(3.dp))
                                .border(0.5.dp, palette.primaryAccent, RoundedCornerShape(3.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "⎇ ${project.branch}",
                                color = Color.White,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Equal 3-column toolbar for Import ZIP, Export ZIP, and Local Diff
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactVsCodeButton(
                        text = "📥 Import ZIP",
                        onClick = { zipImportLauncher.launch("application/zip") },
                        palette = palette,
                        borderColor = Color(0xFFDCDCAA),
                        contentColor = Color(0xFFDCDCAA),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_project_zip_button")
                    )
                    CompactVsCodeButton(
                        text = "📦 Export ZIP",
                        onClick = onExportProjectZip,
                        palette = palette,
                        borderColor = Color(0xFF4EC9B0),
                        contentColor = Color(0xFF4EC9B0),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_project_zip_button")
                    )
                    CompactVsCodeButton(
                        text = "⇄ Local Diff",
                        onClick = onOpenDiffViewer,
                        palette = palette,
                        borderColor = palette.primaryAccent,
                        contentColor = palette.primaryAccent,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("open_git_diff_button")
                    )
                }
            }
        }

        // 2. Compact, Proportional GitHub 2-Way Sync Card
        item {
            Surface(
                color = palette.editorBg,
                shape = RoundedCornerShape(5.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.8.dp, palette.borderColor, RoundedCornerShape(5.dp))
            ) {
                Column(
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Card Header Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (githubUsername.isNotBlank()) {
                                "🐙 GitHub: @$githubUsername"
                            } else {
                                "🐙 GitHub Sync"
                            },
                            color = if (githubUsername.isNotBlank()) Color(0xFF4EC9B0) else palette.textPrimary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        if (githubToken.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .background(Color(0xFF3A1D1D), RoundedCornerShape(3.dp))
                                    .border(0.5.dp, Color(0xFFF48771), RoundedCornerShape(3.dp))
                                    .clickable { onDisconnectGitHub() }
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Disconnect",
                                    color = Color(0xFFF48771),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .background(palette.sidebarBg, RoundedCornerShape(3.dp))
                                    .border(0.5.dp, palette.primaryAccent, RoundedCornerShape(3.dp))
                                    .clickable { showTokenInput = !showTokenInput }
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                    .testTag("github_toggle_token_button")
                            ) {
                                Text(
                                    text = if (showTokenInput) "✕ Hide Token" else "🔑 Connect Token",
                                    color = palette.primaryAccent,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    // Expandable Token Input
                    if (showTokenInput && githubToken.isBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            CompactVsCodeTextField(
                                value = tokenInput,
                                onValueChange = { tokenInput = it },
                                placeholder = "GitHub PAT (ghp_... or github_pat_...)",
                                palette = palette,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("github_token_input")
                            )
                            CompactVsCodeButton(
                                text = "✓ Verify & Save GitHub Token",
                                onClick = {
                                    onConnectGitHubToken(tokenInput)
                                    showTokenInput = false
                                },
                                enabled = tokenInput.isNotBlank() && !isGitHubBusy,
                                palette = palette,
                                containerColor = palette.primaryAccent,
                                borderColor = palette.primaryAccent,
                                contentColor = Color.White,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("github_connect_token_submit")
                            )
                        }
                    }

                    // Connected User Repos Quick Chips
                    if (githubUserRepos.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            githubUserRepos.take(6).forEach { repoItem ->
                                val isSelected = repoInput.equals(repoItem.fullName, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .background(
                                            if (isSelected) palette.selectionBg else palette.sidebarBg,
                                            RoundedCornerShape(3.dp)
                                        )
                                        .border(
                                            0.5.dp,
                                            if (isSelected) palette.primaryAccent else palette.borderColor,
                                            RoundedCornerShape(3.dp)
                                        )
                                        .clickable {
                                            repoInput = repoItem.fullName
                                            githubBranchInput = repoItem.defaultBranch
                                            onSelectGitHubRepoSlug(repoItem.fullName)
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = (if (repoItem.isPrivate) "🔒 " else "") + repoItem.name,
                                        color = if (isSelected) Color.White else palette.textPrimary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.5.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Compact Single-Line Repo & Branch Fields
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactVsCodeTextField(
                            value = repoInput,
                            onValueChange = {
                                repoInput = it
                                onSelectGitHubRepoSlug(it)
                            },
                            placeholder = "owner/repo or URL",
                            palette = palette,
                            modifier = Modifier
                                .weight(0.68f)
                                .testTag("github_repo_input")
                        )
                        CompactVsCodeTextField(
                            value = githubBranchInput,
                            onValueChange = { githubBranchInput = it },
                            placeholder = "main",
                            palette = palette,
                            modifier = Modifier
                                .weight(0.32f)
                                .testTag("github_branch_input")
                        )
                    }

                    // Row 1: Pull & Push Buttons (Clean, single-line, never clipped!)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactVsCodeButton(
                            text = if (isGitHubBusy) "⏳ Syncing..." else "⬇ Pull Repo",
                            onClick = { onPullFromGitHub(repoInput, githubBranchInput) },
                            enabled = !isGitHubBusy && repoInput.isNotBlank(),
                            palette = palette,
                            containerColor = palette.sidebarBg,
                            borderColor = palette.primaryAccent,
                            contentColor = palette.textPrimary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("github_pull_button")
                        )
                        CompactVsCodeButton(
                            text = if (isGitHubBusy) "⏳ Syncing..." else "⬆ Push Repo",
                            onClick = {
                                if (githubToken.isBlank()) {
                                    showTokenInput = true
                                } else {
                                    val msg = commitMessage.ifBlank { "Sync ${files.size} files from CodePulse Studio" }
                                    onPushToGitHub(repoInput, githubBranchInput, msg, isPrivateNewRepo)
                                }
                            },
                            enabled = !isGitHubBusy,
                            palette = palette,
                            containerColor = Color(0xFF238636),
                            borderColor = Color(0xFF2EA043),
                            contentColor = Color.White,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("github_push_button")
                        )
                    }

                    // Row 2: Remote Diff & Create Pull Request Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactVsCodeButton(
                            text = "🔍 Remote Diff",
                            onClick = { onCompareGitHubRemote(repoInput, githubBranchInput) },
                            enabled = !isGitHubBusy && repoInput.isNotBlank(),
                            palette = palette,
                            containerColor = palette.sidebarBg,
                            borderColor = palette.borderColor,
                            contentColor = palette.textPrimary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("github_remote_diff_button")
                        )
                        CompactVsCodeButton(
                            text = "🔀 Create PR",
                            onClick = {
                                if (githubToken.isBlank()) {
                                    showTokenInput = true
                                } else {
                                    val prTitle = commitMessage.ifBlank { "Update from CodePulse Studio ($githubBranchInput)" }
                                    onCreateGitHubPr(repoInput, githubBranchInput, "main", prTitle)
                                }
                            },
                            enabled = !isGitHubBusy && repoInput.isNotBlank(),
                            palette = palette,
                            containerColor = palette.sidebarBg,
                            borderColor = palette.borderColor,
                            contentColor = palette.textPrimary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("github_create_pr_button")
                        )
                    }

                    // Visibility Toggle & Hint Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .background(palette.sidebarBg, RoundedCornerShape(3.dp))
                                .border(0.5.dp, palette.borderColor, RoundedCornerShape(3.dp))
                                .clickable { isPrivateNewRepo = !isPrivateNewRepo }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isPrivateNewRepo) "🔒 New Repo: Private" else "🌐 New Repo: Public",
                                color = palette.textPrimary,
                                fontSize = 9.sp,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Public repos pull without token",
                            color = palette.textSecondary,
                            fontSize = 8.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Status / Remote Diff Output Box
                    if (!gitHubStatusMessage.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.sidebarBg, RoundedCornerShape(4.dp))
                                .border(0.5.dp, palette.borderColor, RoundedCornerShape(4.dp))
                                .padding(6.dp)
                        ) {
                            Text(
                                text = gitHubStatusMessage,
                                color = when {
                                    gitHubStatusMessage.startsWith("✗") || gitHubStatusMessage.startsWith("⚠") -> Color(0xFFF48771)
                                    gitHubStatusMessage.startsWith("✓") || gitHubStatusMessage.startsWith("📦") -> Color(0xFF4EC9B0)
                                    else -> palette.textPrimary
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                lineHeight = 13.sp
                            )
                        }
                    }
                }
            }
        }

        // 3. Local Git Commit, Branch Switcher & Commit History (All smoothly scrollable!)
        if (project == null) {
            item {
                Text("Select a project first.", color = palette.textSecondary, fontSize = 11.sp)
            }
        } else {
            item {
                Surface(
                    color = palette.editorBg,
                    shape = RoundedCornerShape(5.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.8.dp, palette.borderColor, RoundedCornerShape(5.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "LOCAL SNAPSHOTS & BRANCHES (${files.size} staged)",
                            color = palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )

                        CompactVsCodeTextField(
                            value = commitMessage,
                            onValueChange = { commitMessage = it },
                            placeholder = "Commit message on '${project.branch}'...",
                            palette = palette,
                            singleLine = false,
                            maxLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("commit_message_input")
                        )

                        CompactVsCodeButton(
                            text = "✓ Commit Snapshot (${files.size} Staged)",
                            onClick = {
                                val msg = commitMessage.ifBlank { "chore: update ${files.size} workspace files" }
                                onCommitChanges(msg)
                                commitMessage = ""
                            },
                            palette = palette,
                            containerColor = palette.primaryAccent,
                            borderColor = palette.primaryAccent,
                            contentColor = Color.White,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("commit_submit_button")
                        )

                        Spacer(modifier = Modifier.height(2.dp))

                        Text(
                            text = "SWITCH OR CREATE BRANCH (ACTIVE: ⎇ ${project.branch})",
                            color = palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            presetBranches.forEach { branch ->
                                val selected = project.branch == branch
                                Box(
                                    modifier = Modifier
                                        .background(
                                            if (selected) palette.selectionBg else palette.sidebarBg,
                                            RoundedCornerShape(3.dp)
                                        )
                                        .border(
                                            0.5.dp,
                                            if (selected) palette.primaryAccent else palette.borderColor,
                                            RoundedCornerShape(3.dp)
                                        )
                                        .clickable { onSwitchBranch(branch) }
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "⎇ $branch",
                                        color = if (selected) Color.White else palette.textPrimary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            CompactVsCodeTextField(
                                value = customBranchName,
                                onValueChange = { customBranchName = it },
                                placeholder = "Create/checkout branch...",
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            )
                            CompactVsCodeButton(
                                text = "Checkout",
                                onClick = {
                                    if (customBranchName.isNotBlank()) {
                                        onSwitchBranch(customBranchName.trim())
                                        customBranchName = ""
                                    }
                                },
                                enabled = customBranchName.isNotBlank(),
                                palette = palette,
                                containerColor = palette.sidebarBg,
                                borderColor = palette.primaryAccent,
                                contentColor = palette.primaryAccent
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "COMMITS HISTORY (${commits.size})",
                        color = palette.textSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            items(commits, key = { it.id }) { commit ->
                Surface(
                    color = palette.editorBg,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.5.dp, palette.borderColor, RoundedCornerShape(4.dp))
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "#${commit.commitHash} • ${commit.branch}",
                                color = palette.primaryAccent,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            val formattedDate = commit.createdAt?.toDate()?.let { dateFormat.format(it) } ?: "Now"
                            Text(
                                text = formattedDate,
                                color = palette.textSecondary,
                                fontSize = 9.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = commit.message,
                            color = palette.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${commit.authorName} • ${commit.summary}",
                            color = palette.textSecondary,
                            fontSize = 9.5.sp
                        )

                        Spacer(modifier = Modifier.height(5.dp))
                        CompactVsCodeButton(
                            text = "↺ Checkout Snapshot",
                            onClick = { onRestoreCommit(commit) },
                            palette = palette,
                            containerColor = palette.sidebarBg,
                            borderColor = palette.borderColor,
                            contentColor = palette.textPrimary,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun NewProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, description: String, language: String, branch: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("Kotlin") }
    var branch by remember { mutableStateOf("main") }
    val languages = listOf("Kotlin", "TypeScript", "Python", "Rust")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Cloud Workspace", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Workspace Name") },
                    placeholder = { Text("e.g., Neural Edge SDK") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    placeholder = { Text("Cross-device synchronized repository") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = branch,
                    onValueChange = { branch = it },
                    label = { Text("Default Git Branch") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Template Language:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    languages.forEach { lang ->
                        FilterChip(
                            selected = language == lang,
                            onClick = { language = lang },
                            label = { Text(lang, fontSize = 11.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        name.ifBlank { "Cloud Project" },
                        description,
                        language,
                        branch.ifBlank { "main" }
                    )
                    onDismiss()
                }
            ) {
                Text("Create & Sync")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun NewFileDialog(
    initialFolderPrefix: String = "src/main",
    onDismiss: () -> Unit,
    onCreate: (path: String, name: String, language: String) -> Unit
) {
    val cleanPrefix = initialFolderPrefix.trim('/')
    var filePath by remember(cleanPrefix) {
        mutableStateOf(if (cleanPrefix.isEmpty()) "Feature.kt" else "$cleanPrefix/Feature.kt")
    }
    val inferredName = filePath.substringAfterLast('/').ifBlank { "Feature.kt" }
    val inferredLang = when (inferredName.substringAfterLast('.', "").lowercase()) {
        "py" -> "python"
        "ts", "tsx", "js" -> "typescript"
        "rs" -> "rust"
        "json" -> "json"
        "md" -> "markdown"
        else -> "kotlin"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Source File", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = filePath,
                    onValueChange = { filePath = it },
                    label = { Text("Relative File Path") },
                    placeholder = { Text("src/main/Router.kt") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Detected File: $inferredName (${inferredLang.uppercase()})",
                    fontSize = 12.sp,
                    fontFamily = JetBrainsMonoFontFamily
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(filePath.trim().trim('/'), inferredName, inferredLang)
                    onDismiss()
                }
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Create File")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
