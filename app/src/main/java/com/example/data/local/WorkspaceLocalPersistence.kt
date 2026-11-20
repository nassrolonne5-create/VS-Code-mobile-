package com.example.data.local

import android.content.Context
import android.util.Log
import com.example.data.model.CodeFile
import com.example.data.model.Project
import com.example.data.remote.AgentTurnBadge
import com.example.data.remote.AiAttachment
import com.example.data.remote.AiChatTurn
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class PersistedWorkspaceState(
    val projects: List<Project> = emptyList(),
    val files: List<CodeFile> = emptyList(),
    val selectedProjectId: String? = null,
    val activeFileId: String? = null,
    val openFileIds: List<String> = emptyList(),
    val customFolders: Set<String> = emptySet(),
    val expandedFolders: Set<String> = emptySet(),
    val localThemeId: String = "obsidian_dark",
    val localFontSizeSp: Long = 13L,
    val localWordWrap: Boolean = false,
    val localShowMinimap: Boolean = true,
    val lastSecurityAuditReport: String? = null,
    val hasSavedWorkspace: Boolean = false
)

/**
 * Durable atomic off-main-thread persistence for CodePulse Studio workspaces, files,
 * projects, editor state, and AI chat history.
 *
 * Uses a process-scoped IO CoroutineScope so saves triggered in ON_PAUSE / ON_STOP / onCleared()
 * are never cancelled when the ViewModel or Activity finishes.
 */
object WorkspaceLocalPersistence {

    private const val TAG = "WorkspaceLocalPersist"
    private const val ROOT_DIR = "codepulse_studio_state"
    private const val WORKSPACE_FILE = "workspace_state.json"
    private const val CHAT_FILE = "ai_chat_history.json"
    private const val MAX_PERSISTED_CHAT_TURNS = 60

    private val writeLock = Any()
    private val detachedIoJob = SupervisorJob()
    private val detachedIoScope = CoroutineScope(detachedIoJob + Dispatchers.IO)

    fun launchDetachedIo(block: suspend CoroutineScope.() -> Unit) {
        detachedIoScope.launch(block = block)
    }

    suspend fun awaitIdle() {
        detachedIoJob.children.toList().forEach { it.join() }
    }

    private fun scopeDir(context: Context, userId: String): File {
        val cleanScope = if (userId.isBlank()) {
            "local_guest"
        } else {
            "user_" + userId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64)
        }
        val dir = File(File(context.applicationContext.filesDir, ROOT_DIR), cleanScope)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    private fun atomicWriteText(targetFile: File, text: String) {
        synchronized(writeLock) {
            targetFile.parentFile?.mkdirs()
            val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
            tmpFile.writeText(text, Charsets.UTF_8)
            if (!tmpFile.renameTo(targetFile)) {
                targetFile.writeText(text, Charsets.UTF_8)
                runCatching { tmpFile.delete() }
            }
        }
    }

    suspend fun loadWorkspaceState(context: Context, userId: String): PersistedWorkspaceState =
        withContext(Dispatchers.IO) {
            try {
                val file = File(scopeDir(context, userId), WORKSPACE_FILE)
                if (!file.exists() || file.length() == 0L) {
                    return@withContext PersistedWorkspaceState(hasSavedWorkspace = false)
                }
                val root = JSONObject(file.readText(Charsets.UTF_8))

                val projects = mutableListOf<Project>()
                val projArr = root.optJSONArray("projects")
                if (projArr != null) {
                    for (i in 0 until projArr.length()) {
                        val obj = projArr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        if (id.isBlank()) continue
                        projects += Project(
                            id = id,
                            ownerId = obj.optString("ownerId"),
                            ownerName = obj.optString("ownerName", "Local Developer"),
                            name = obj.optString("name", "Untitled Workspace"),
                            description = obj.optString("description"),
                            branch = obj.optString("branch", "main").ifBlank { "main" },
                            language = obj.optString("language", "Kotlin").ifBlank { "Kotlin" },
                            shareCode = obj.optString("shareCode", "LOCAL"),
                            collaboratorSummary = obj.optString("collaboratorSummary", "Saved on device")
                        )
                    }
                }

                val files = mutableListOf<CodeFile>()
                val filesArr = root.optJSONArray("files")
                if (filesArr != null) {
                    for (i in 0 until filesArr.length()) {
                        val obj = filesArr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        if (id.isBlank()) continue
                        files += CodeFile(
                            id = id,
                            projectId = obj.optString("projectId", projects.firstOrNull()?.id ?: "local_workspace"),
                            path = obj.optString("path", "src/main/Main.kt"),
                            name = obj.optString("name", "Main.kt"),
                            content = obj.optString("content"),
                            language = obj.optString("language", "kotlin"),
                            cursorLine = obj.optLong("cursorLine", 1L).coerceAtLeast(1L),
                            cursorColumn = obj.optLong("cursorColumn", 1L).coerceAtLeast(1L),
                            lastModifiedByUid = obj.optString("lastModifiedByUid"),
                            lastModifiedByName = obj.optString("lastModifiedByName")
                        )
                    }
                }

                val openFileIds = mutableListOf<String>()
                val openArr = root.optJSONArray("openFileIds")
                if (openArr != null) {
                    for (i in 0 until openArr.length()) {
                        val id = openArr.optString(i).trim()
                        if (id.isNotBlank()) openFileIds += id
                    }
                }

                val customFolders = linkedSetOf<String>()
                val customArr = root.optJSONArray("customFolders")
                if (customArr != null) {
                    for (i in 0 until customArr.length()) {
                        val f = customArr.optString(i).trim()
                        if (f.isNotBlank()) customFolders += f
                    }
                }

                val expandedFolders = linkedSetOf<String>()
                val expandedArr = root.optJSONArray("expandedFolders")
                if (expandedArr != null) {
                    for (i in 0 until expandedArr.length()) {
                        val f = expandedArr.optString(i).trim()
                        if (f.isNotBlank()) expandedFolders += f
                    }
                }

                PersistedWorkspaceState(
                    projects = projects,
                    files = files,
                    selectedProjectId = root.optString("selectedProjectId").takeIf { it.isNotBlank() },
                    activeFileId = root.optString("activeFileId").takeIf { it.isNotBlank() },
                    openFileIds = openFileIds,
                    customFolders = customFolders,
                    expandedFolders = expandedFolders,
                    localThemeId = root.optString("localThemeId", "obsidian_dark").ifBlank { "obsidian_dark" },
                    localFontSizeSp = root.optLong("localFontSizeSp", 13L).coerceIn(10L, 28L),
                    localWordWrap = root.optBoolean("localWordWrap", false),
                    localShowMinimap = root.optBoolean("localShowMinimap", true),
                    lastSecurityAuditReport = root.optString("lastSecurityAuditReport").takeIf { it.isNotBlank() },
                    hasSavedWorkspace = true
                )
            } catch (err: Exception) {
                Log.w(TAG, "Failed loading workspace state", err)
                PersistedWorkspaceState(hasSavedWorkspace = false)
            }
        }

    fun saveWorkspaceStateAsync(context: Context, userId: String, state: PersistedWorkspaceState) {
        val appCtx = context.applicationContext
        detachedIoScope.launch {
            saveWorkspaceStateBlocking(appCtx, userId, state)
        }
    }

    suspend fun saveWorkspaceState(context: Context, userId: String, state: PersistedWorkspaceState) =
        withContext(Dispatchers.IO) {
            saveWorkspaceStateBlocking(context.applicationContext, userId, state)
        }

    private fun saveWorkspaceStateBlocking(context: Context, userId: String, state: PersistedWorkspaceState) {
        try {
            val root = JSONObject()
            val projArr = JSONArray()
            for (p in state.projects) {
                projArr.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("ownerId", p.ownerId)
                        put("ownerName", p.ownerName)
                        put("name", p.name)
                        put("description", p.description)
                        put("branch", p.branch)
                        put("language", p.language)
                        put("shareCode", p.shareCode)
                        put("collaboratorSummary", p.collaboratorSummary)
                    }
                )
            }
            root.put("projects", projArr)

            val filesArr = JSONArray()
            for (f in state.files) {
                filesArr.put(
                    JSONObject().apply {
                        put("id", f.id)
                        put("projectId", f.projectId)
                        put("path", f.path)
                        put("name", f.name)
                        put("content", f.content)
                        put("language", f.language)
                        put("cursorLine", f.cursorLine)
                        put("cursorColumn", f.cursorColumn)
                        put("lastModifiedByUid", f.lastModifiedByUid)
                        put("lastModifiedByName", f.lastModifiedByName)
                    }
                )
            }
            root.put("files", filesArr)

            root.put("selectedProjectId", state.selectedProjectId.orEmpty())
            root.put("activeFileId", state.activeFileId.orEmpty())
            root.put("openFileIds", JSONArray(state.openFileIds))
            root.put("customFolders", JSONArray(state.customFolders.toList()))
            root.put("expandedFolders", JSONArray(state.expandedFolders.toList()))
            root.put("localThemeId", state.localThemeId)
            root.put("localFontSizeSp", state.localFontSizeSp)
            root.put("localWordWrap", state.localWordWrap)
            root.put("localShowMinimap", state.localShowMinimap)
            root.put("lastSecurityAuditReport", state.lastSecurityAuditReport.orEmpty())

            val target = File(scopeDir(context, userId), WORKSPACE_FILE)
            atomicWriteText(target, root.toString())
        } catch (err: Exception) {
            Log.w(TAG, "Failed saving workspace state", err)
        }
    }

    suspend fun loadChatHistory(context: Context, userId: String): List<AiChatTurn> =
        withContext(Dispatchers.IO) {
            try {
                val file = File(scopeDir(context, userId), CHAT_FILE)
                if (!file.exists() || file.length() == 0L) return@withContext emptyList()
                val arr = JSONArray(file.readText(Charsets.UTF_8))
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        val role = obj.optString("role").trim()
                        if (id.isBlank() || role.isBlank()) continue

                        val badges = mutableListOf<AgentTurnBadge>()
                        val badgesArr = obj.optJSONArray("agentBadges")
                        if (badgesArr != null) {
                            for (b in 0 until badgesArr.length()) {
                                val bObj = badgesArr.optJSONObject(b) ?: continue
                                badges += AgentTurnBadge(
                                    label = bObj.optString("label"),
                                    path = bObj.optString("path"),
                                    kind = bObj.optString("kind", "read")
                                )
                            }
                        }

                        val attachments = mutableListOf<AiAttachment>()
                        val attArr = obj.optJSONArray("attachments")
                        if (attArr != null) {
                            for (a in 0 until attArr.length()) {
                                val aObj = attArr.optJSONObject(a) ?: continue
                                attachments += AiAttachment(
                                    id = aObj.optString("id", "att_$a"),
                                    name = aObj.optString("name", "file"),
                                    mimeType = aObj.optString("mimeType", "text/plain"),
                                    sizeBytes = aObj.optLong("sizeBytes", 0L),
                                    isImage = aObj.optBoolean("isImage", false),
                                    base64Data = "",
                                    extractedText = aObj.optString("extractedText").takeIf { it.isNotBlank() },
                                    widthPx = aObj.optInt("widthPx", 0),
                                    heightPx = aObj.optInt("heightPx", 0)
                                )
                            }
                        }

                        add(
                            AiChatTurn(
                                id = id,
                                role = role,
                                content = obj.optString("content"),
                                modelBadge = obj.optString("modelBadge"),
                                isCodeEdit = obj.optBoolean("isCodeEdit", false),
                                codeText = obj.optString("codeText"),
                                targetFileName = obj.optString("targetFileName"),
                                targetLanguage = obj.optString("targetLanguage"),
                                thinkingText = obj.optString("thinkingText"),
                                timestampLabel = obj.optString("timestampLabel"),
                                isError = obj.optBoolean("isError", false),
                                agentBadges = badges,
                                pendingDeletions = emptyList(),
                                attachments = attachments
                            )
                        )
                    }
                }.takeLast(MAX_PERSISTED_CHAT_TURNS)
            } catch (err: Exception) {
                Log.w(TAG, "Failed loading AI chat history", err)
                emptyList()
            }
        }

    fun saveChatHistoryAsync(context: Context, userId: String, turns: List<AiChatTurn>) {
        val appCtx = context.applicationContext
        val snapshot = turns.takeLast(MAX_PERSISTED_CHAT_TURNS)
        detachedIoScope.launch {
            saveChatHistoryBlocking(appCtx, userId, snapshot)
        }
    }

    suspend fun saveChatHistory(context: Context, userId: String, turns: List<AiChatTurn>) =
        withContext(Dispatchers.IO) {
            saveChatHistoryBlocking(context.applicationContext, userId, turns.takeLast(MAX_PERSISTED_CHAT_TURNS))
        }

    private fun saveChatHistoryBlocking(context: Context, userId: String, turns: List<AiChatTurn>) {
        try {
            val arr = JSONArray()
            for (turn in turns) {
                val badgesArr = JSONArray()
                for (b in turn.agentBadges) {
                    badgesArr.put(
                        JSONObject().apply {
                            put("label", b.label)
                            put("path", b.path)
                            put("kind", b.kind)
                        }
                    )
                }
                val attArr = JSONArray()
                for (att in turn.attachments) {
                    attArr.put(
                        JSONObject().apply {
                            put("id", att.id)
                            put("name", att.name)
                            put("mimeType", att.mimeType)
                            put("sizeBytes", att.sizeBytes)
                            put("isImage", att.isImage)
                            put("widthPx", att.widthPx)
                            put("heightPx", att.heightPx)
                            // Persist text snippet metadata (capped) without bloating disk with base64 images
                            put("extractedText", att.extractedText.orEmpty().take(8_000))
                        }
                    )
                }
                arr.put(
                    JSONObject().apply {
                        put("id", turn.id)
                        put("role", turn.role)
                        put("content", turn.content)
                        put("modelBadge", turn.modelBadge)
                        put("isCodeEdit", turn.isCodeEdit)
                        put("codeText", turn.codeText.take(60_000))
                        put("targetFileName", turn.targetFileName)
                        put("targetLanguage", turn.targetLanguage)
                        put("thinkingText", turn.thinkingText.take(12_000))
                        put("timestampLabel", turn.timestampLabel)
                        put("isError", turn.isError)
                        put("agentBadges", badgesArr)
                        put("attachments", attArr)
                    }
                )
            }
            val target = File(scopeDir(context, userId), CHAT_FILE)
            atomicWriteText(target, arr.toString())
        } catch (err: Exception) {
            Log.w(TAG, "Failed saving AI chat history", err)
        }
    }

    fun getWorkspaceSourceDirectory(context: Context, userId: String, projectId: String): File {
        val safeProj = projectId.ifBlank { "default" }
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .take(48)
        val dir = File(File(scopeDir(context, userId), "workspace_src"), safeProj)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    suspend fun materializeWorkspaceSourceDirectory(
        context: Context,
        userId: String,
        projectId: String,
        files: List<CodeFile>,
        activeFileId: String? = null,
        activeBuffer: String = ""
    ): File = withContext(Dispatchers.IO) {
        val rootDir = getWorkspaceSourceDirectory(context, userId, projectId)
        val rootCanonical = rootDir.canonicalPath
        synchronized(writeLock) {
            val expectedRelativePaths = mutableSetOf<String>()
            for (file in files.take(250)) {
                val cleanRel = file.path
                    .replace('\\', '/')
                    .split('/')
                    .filter { seg -> seg.isNotBlank() && seg != "." && seg != ".." }
                    .joinToString("/")
                    .ifBlank { file.name.ifBlank { "Main.kt" } }

                val outFile = File(rootDir, cleanRel)
                val outCanonical = runCatching { outFile.canonicalPath }.getOrNull() ?: continue
                if (!outCanonical.startsWith("$rootCanonical${File.separator}") && outCanonical != rootCanonical) {
                    continue
                }
                expectedRelativePaths += cleanRel
                val content = if (file.id == activeFileId) activeBuffer else file.content
                outFile.parentFile?.mkdirs()
                if (!outFile.exists() || outFile.readText(Charsets.UTF_8) != content) {
                    outFile.writeText(content, Charsets.UTF_8)
                }
            }

            // Remove stale files no longer present in the workspace
            val stack = ArrayDeque<File>()
            stack.addLast(rootDir)
            while (stack.isNotEmpty()) {
                val current = stack.removeLast()
                val children = current.listFiles() ?: continue
                for (child in children) {
                    if (child.isDirectory) {
                        stack.addLast(child)
                    } else {
                        val rel = child.relativeTo(rootDir).invariantSeparatorsPath
                        if (rel !in expectedRelativePaths) {
                            runCatching { child.delete() }
                        }
                    }
                }
            }
        }
        rootDir
    }

    suspend fun clearScope(context: Context, userId: String) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val dir = scopeDir(context, userId)
            runCatching { File(dir, WORKSPACE_FILE).delete() }
            runCatching { File(dir, CHAT_FILE).delete() }
            runCatching { File(dir, "workspace_src").deleteRecursively() }
        }
    }
}
