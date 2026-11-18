package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.CodeFile
import com.example.data.model.CodeSnippet
import com.example.data.model.CollabEvent
import com.example.data.model.CommitRecord
import com.example.data.model.Project
import com.example.data.model.UserSettings
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class WorkspaceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        Firebase.auth
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun currentUserName(): String {
        val user = auth.currentUser
        val name = user?.displayName?.takeIf { it.isNotBlank() }
            ?: user?.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
            ?: "Developer"
        return name.take(100)
    }

    // 1. User Settings (Cross-Device Dark Theme & IDE Preferences)
    fun observeUserSettings(userId: String): Flow<UserSettings?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserSettings::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveUserSettings(
        themeId: String,
        fontSizeSp: Int,
        tabSize: Int,
        autoCompleteEnabled: Boolean,
        wordWrap: Boolean,
        showMinimap: Boolean,
        existingCreatedAt: Timestamp? = null
    ): Result<Unit> = runCatching {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
        val displayName = currentUserName()
        try {
            if (existingCreatedAt != null) {
                val updatePayload = mapOf(
                    "displayName" to displayName,
                    "themeId" to themeId,
                    "fontSizeSp" to fontSizeSp.toLong(),
                    "tabSize" to tabSize.toLong(),
                    "autoCompleteEnabled" to autoCompleteEnabled,
                    "wordWrap" to wordWrap,
                    "showMinimap" to showMinimap,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "themeId" to themeId,
                    "fontSizeSp" to fontSizeSp.toLong(),
                    "tabSize" to tabSize.toLong(),
                    "autoCompleteEnabled" to autoCompleteEnabled,
                    "wordWrap" to wordWrap,
                    "showMinimap" to showMinimap,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            throw e
        }
    }

    // 2. Projects (Cross-Device & Team Workspaces)
    fun observeProjects(userId: String): Flow<List<Project>> = flow {
        val path = "projects"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { querySnapshot ->
                    querySnapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            Project::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
                    }.sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun getProjectById(projectId: String): Result<Project?> = runCatching {
        val docRef = db.collection("projects").document(projectId)
        try {
            val snap = docRef.get().await()
            snap.toObject(Project::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docRef.path)
            throw e
        }
    }

    suspend fun createProject(
        name: String,
        description: String,
        language: String,
        branch: String = "main",
        seedStarterFiles: Boolean = true
    ): Result<String> = runCatching {
        val uid = requireUserId()
        val ownerName = currentUserName()
        val projectId = "proj_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val shareCode = UUID.randomUUID().toString().replace("-", "").take(8).uppercase()
        val docRef = db.collection("projects").document(projectId)

        val payload = mapOf(
            "ownerId" to uid,
            "ownerName" to ownerName,
            "name" to name.trim().take(80).ifEmpty { "Untitled Workspace" },
            "description" to description.trim().take(500),
            "branch" to branch.trim().take(60).ifEmpty { "main" },
            "language" to language.trim().take(40).ifEmpty { "Kotlin" },
            "shareCode" to shareCode,
            "memberUids" to listOf(uid),
            "collaboratorSummary" to "$ownerName (Owner)",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        try {
            docRef.set(payload).await()
            if (seedStarterFiles) {
                val createdProject = Project(
                    id = projectId,
                    ownerId = uid,
                    ownerName = ownerName,
                    name = name.trim().take(80).ifEmpty { "Untitled Workspace" },
                    description = description.trim().take(500),
                    branch = branch.trim().take(60).ifEmpty { "main" },
                    language = language.trim().take(40).ifEmpty { "Kotlin" },
                    shareCode = shareCode,
                    memberUids = listOf(uid),
                    collaboratorSummary = "$ownerName (Owner)"
                )
                seedDefaultFilesForProject(createdProject)
            }
            projectId
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    private suspend fun seedDefaultFilesForProject(project: Project) {
        val starterFiles = when (project.language.lowercase()) {
            "python" -> listOf(
                Triple(
                    "src/main.py",
                    "main.py",
                    """
                    import asyncio
                    from dataclasses import dataclass
                    from typing import List

                    @dataclass
                    class InferenceNode:
                        node_id: str
                        latency_ms: float
                        is_healthy: bool = True

                    class NeuralRouter:
                        def __init__(self, nodes: List[InferenceNode]):
                            self.nodes = nodes

                        def select_optimal_node(self) -> InferenceNode:
                            healthy = [n for n in self.nodes if n.is_healthy]
                            if not healthy:
                                raise RuntimeError("No healthy inference nodes available")
                            return min(healthy, key=lambda n: n.latency_ms)

                    async def main():
                        cluster = [
                            InferenceNode("edge-eu-west-1", 14.2),
                            InferenceNode("edge-us-east-2", 9.8),
                            InferenceNode("edge-ap-south-1", 21.5),
                        ]
                        router = NeuralRouter(cluster)
                        best = router.select_optimal_node()
                        print(f"Selected node: {best.node_id} ({best.latency_ms} ms)")

                    if __name__ == "__main__":
                        asyncio.run(main())
                    """.trimIndent()
                ),
                Triple(
                    "README.md",
                    "README.md",
                    """
                    # ${project.name}
                    ${project.description.ifBlank { "Cloud-synchronized workspace in CodePulse Studio." }}

                    ## Features
                    - Cross-device Firestore cloud sync + offline cache
                    - Gemini AI auto-detect completion & code generation
                    - Git-style commit snapshots & real-time collaboration
                    """.trimIndent()
                )
            )
            "typescript" -> listOf(
                Triple(
                    "src/index.ts",
                    "index.ts",
                    """
                    export interface SyncPacket<T> {
                      readonly id: string;
                      readonly revision: number;
                      readonly payload: T;
                      readonly updatedAt: number;
                    }

                    export class ReplicatedStore<T> {
                      private state = new Map<string, SyncPacket<T>>();

                      public upsert(packet: SyncPacket<T>): boolean {
                        const current = this.state.get(packet.id);
                        if (!current || packet.revision > current.revision) {
                          this.state.set(packet.id, packet);
                          return true;
                        }
                        return false;
                      }

                      public values(): SyncPacket<T>[] {
                        return Array.from(this.state.values());
                      }
                    }
                    """.trimIndent()
                ),
                Triple(
                    "package.json",
                    "package.json",
                    """
                    {
                      "name": "${project.name.lowercase().replace(" ", "-")}",
                      "version": "1.0.0",
                      "private": true,
                      "scripts": {
                        "build": "tsc",
                        "test": "vitest run"
                      }
                    }
                    """.trimIndent()
                )
            )
            else -> listOf(
                Triple(
                    "src/main/SyncEngine.kt",
                    "SyncEngine.kt",
                    """
                    package com.codepulse.engine

                    import kotlinx.coroutines.flow.MutableStateFlow
                    import kotlinx.coroutines.flow.StateFlow
                    import kotlinx.coroutines.flow.asStateFlow

                    data class EditorDocument(
                        val path: String,
                        val content: String,
                        val version: Long,
                        val isSynced: Boolean = true
                    )

                    class SyncEngine {
                        private val _documents = MutableStateFlow<Map<String, EditorDocument>>(emptyMap())
                        val documents: StateFlow<Map<String, EditorDocument>> = _documents.asStateFlow()

                        fun applyLocalEdit(path: String, updatedContent: String) {
                            val current = _documents.value[path]
                            val nextVersion = (current?.version ?: 0L) + 1L
                            _documents.value = _documents.value + (
                                path to EditorDocument(
                                    path = path,
                                    content = updatedContent,
                                    version = nextVersion,
                                    isSynced = false
                                )
                            )
                        }

                        fun markCloudSynced(path: String) {
                            val current = _documents.value[path] ?: return
                            _documents.value = _documents.value + (
                                path to current.copy(isSynced = true)
                            )
                        }
                    }
                    """.trimIndent()
                ),
                Triple(
                    "src/main/AiCompletionPipeline.kt",
                    "AiCompletionPipeline.kt",
                    """
                    package com.codepulse.engine

                    data class CompletionCandidate(
                        val label: String,
                        val insertText: String,
                        val detail: String,
                        val confidence: Float
                    )

                    object ContextAnalyzer {
                        fun extractCursorContext(source: String, cursorLine: Int): String {
                            val lines = source.lines()
                            val start = (cursorLine - 8).coerceAtLeast(0)
                            val end = (cursorLine + 4).coerceAtMost(lines.size)
                            return lines.subList(start, end).joinToString("\n")
                        }
                    }
                    """.trimIndent()
                ),
                Triple(
                    "README.md",
                    "README.md",
                    """
                    # ${project.name}
                    ${project.description.ifBlank { "Cloud-synchronized multi-device workspace." }}

                    - **Branch:** `${project.branch}`
                    - **Share Code:** `${project.shareCode}`
                    - **Offline Mode:** Enabled via Firestore local cache + real-time delta sync
                    """.trimIndent()
                )
            )
        }

        val createdFiles = mutableListOf<CodeFile>()
        for ((path, fileName, content) in starterFiles) {
            val lang = inferLanguageFromName(fileName)
            createCodeFile(
                project = project,
                path = path,
                name = fileName,
                content = content,
                language = lang
            ).onSuccess { fileId ->
                createdFiles.add(
                    CodeFile(
                        id = fileId,
                        projectId = project.id,
                        path = path,
                        name = fileName,
                        content = content,
                        language = lang,
                        memberUids = project.memberUids
                    )
                )
            }
        }

        if (createdFiles.isNotEmpty()) {
            createCommit(
                project = project,
                message = "chore: initialize ${project.name} workspace with starter files",
                files = createdFiles
            )
            postCollabEvent(
                project = project,
                eventType = "presence",
                activeFile = createdFiles.first().path,
                lineNumber = 1,
                message = "Initialized workspace on branch '${project.branch}' (Share code: ${project.shareCode})"
            )
        }
    }

    suspend fun switchProjectBranch(project: Project, newBranch: String): Result<Unit> = runCatching {
        val docRef = db.collection("projects").document(project.id)
        val cleanBranch = newBranch.trim().take(60).ifEmpty { "main" }
        try {
            docRef.update(
                mapOf(
                    "branch" to cleanBranch,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            throw e
        }
    }

    suspend fun addCollaboratorToProject(
        project: Project,
        collaboratorUid: String,
        collaboratorLabel: String,
        currentFiles: List<CodeFile>
    ): Result<Unit> = runCatching {
        val cleanUid = collaboratorUid.trim().take(128)
        require(cleanUid.isNotBlank()) { "Collaborator UID cannot be empty" }
        val updatedMembers = (project.memberUids + cleanUid).distinct().take(20)
        val updatedSummary = if (project.collaboratorSummary.contains(collaboratorLabel)) {
            project.collaboratorSummary
        } else {
            "${project.collaboratorSummary}, $collaboratorLabel".take(300)
        }

        val docRef = db.collection("projects").document(project.id)
        try {
            docRef.update(
                mapOf(
                    "memberUids" to updatedMembers,
                    "collaboratorSummary" to updatedSummary,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Propagate denormalized memberUids to existing files so the collaborator has instant access
            for (file in currentFiles) {
                if (file.id.isNotBlank()) {
                    db.collection("projects").document(project.id)
                        .collection("files").document(file.id)
                        .update(
                            mapOf(
                                "memberUids" to updatedMembers,
                                "lastModifiedByUid" to requireUserId(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            throw e
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> = runCatching {
        val docRef = db.collection("projects").document(projectId)
        try {
            docRef.delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            throw e
        }
    }

    // 3. Code Files (Offline-First Editing & Live Cursor Sync)
    fun observeProjectFiles(projectId: String, userId: String): Flow<List<CodeFile>> = flow {
        val path = "projects/$projectId/files"
        emitAll(
            db.collection("projects").document(projectId).collection("files")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { querySnapshot ->
                    querySnapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            CodeFile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
                    }.sortedBy { it.path }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createCodeFile(
        project: Project,
        path: String,
        name: String,
        content: String,
        language: String
    ): Result<String> = runCatching {
        val uid = requireUserId()
        val userName = currentUserName()
        val fileId = "file_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val docRef = db.collection("projects").document(project.id)
            .collection("files").document(fileId)

        val cleanName = name.trim().take(80).ifEmpty { "Untitled.kt" }
        val cleanPath = path.trim().take(160).ifEmpty { "src/$cleanName" }
        val members = project.memberUids.ifEmpty { listOf(uid) }

        val payload = mapOf(
            "projectId" to project.id,
            "path" to cleanPath,
            "name" to cleanName,
            "content" to content.take(100000),
            "language" to language.trim().take(40).ifEmpty { inferLanguageFromName(cleanName) },
            "cursorLine" to 1L,
            "cursorColumn" to 1L,
            "lastModifiedByUid" to uid,
            "lastModifiedByName" to userName,
            "memberUids" to members,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        try {
            docRef.set(payload).await()
            fileId
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    suspend fun updateCodeFile(
        file: CodeFile,
        newContent: String,
        cursorLine: Int,
        cursorColumn: Int
    ): Result<Unit> = runCatching {
        val uid = requireUserId()
        val userName = currentUserName()
        require(file.id.isNotBlank()) { "File ID must not be blank" }
        val docRef = db.collection("projects").document(file.projectId)
            .collection("files").document(file.id)

        val updateMap = mapOf(
            "content" to newContent.take(100000),
            "cursorLine" to cursorLine.coerceIn(1, 100000).toLong(),
            "cursorColumn" to cursorColumn.coerceIn(1, 10000).toLong(),
            "lastModifiedByUid" to uid,
            "lastModifiedByName" to userName,
            "updatedAt" to FieldValue.serverTimestamp()
        )

        try {
            docRef.update(updateMap).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            throw e
        }
    }

    suspend fun deleteCodeFile(projectId: String, fileId: String): Result<Unit> = runCatching {
        val docRef = db.collection("projects").document(projectId)
            .collection("files").document(fileId)
        try {
            docRef.delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            throw e
        }
    }

    // 4. Version Control Commits
    fun observeCommits(projectId: String, userId: String): Flow<List<CommitRecord>> = flow {
        val path = "projects/$projectId/commits"
        emitAll(
            db.collection("projects").document(projectId).collection("commits")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { querySnapshot ->
                    querySnapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            CommitRecord::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createCommit(
        project: Project,
        message: String,
        files: List<CodeFile>
    ): Result<String> = runCatching {
        val uid = requireUserId()
        val authorName = currentUserName()
        val commitId = "commit_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val commitHash = UUID.randomUUID().toString().replace("-", "").take(7)
        val docRef = db.collection("projects").document(project.id)
            .collection("commits").document(commitId)

        val totalLines = files.sumOf { it.content.lines().size }
        val summary = "${files.size} files snapshot, $totalLines total lines on ${project.branch}".take(500)
        val snapshotBundle = files.joinToString("\n===FILE_BOUNDARY===\n") { f ->
            "${f.path}:::${f.name}:::${f.language}\n${f.content}"
        }.take(95000)

        val payload = mapOf(
            "projectId" to project.id,
            "authorUid" to uid,
            "authorName" to authorName,
            "branch" to project.branch,
            "commitHash" to commitHash,
            "message" to message.trim().take(300).ifEmpty { "Update workspace files" },
            "summary" to summary,
            "snapshotContent" to snapshotBundle,
            "memberUids" to project.memberUids.ifEmpty { listOf(uid) },
            "createdAt" to FieldValue.serverTimestamp()
        )

        try {
            docRef.set(payload).await()
            commitId
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    suspend fun restoreCommitSnapshot(
        project: Project,
        commit: CommitRecord,
        currentFiles: List<CodeFile>
    ): Result<Unit> = runCatching {
        val entries = commit.snapshotContent.split("\n===FILE_BOUNDARY===\n")
            .filter { it.isNotBlank() }

        for (entry in entries) {
            val firstNewline = entry.indexOf('\n')
            if (firstNewline <= 0) continue
            val header = entry.substring(0, firstNewline)
            val body = entry.substring(firstNewline + 1)
            val parts = header.split(":::")
            if (parts.size < 3) continue
            val path = parts[0]
            val name = parts[1]
            val lang = parts[2]

            val existingFile = currentFiles.find { it.path == path }
            if (existingFile != null) {
                updateCodeFile(existingFile, body, 1, 1).getOrThrow()
            } else {
                createCodeFile(project, path, name, body, lang).getOrThrow()
            }
        }
    }

    // 5. Real-Time Collaboration Events (Presence, Code Reviews, Team Tasks)
    fun observeCollabEvents(projectId: String, userId: String): Flow<List<CollabEvent>> = flow {
        val path = "projects/$projectId/collab_events"
        emitAll(
            db.collection("projects").document(projectId).collection("collab_events")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { querySnapshot ->
                    querySnapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            CollabEvent::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }.sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun postCollabEvent(
        project: Project,
        eventType: String,
        activeFile: String,
        lineNumber: Int,
        message: String
    ): Result<String> = runCatching {
        val uid = requireUserId()
        val authorName = currentUserName()
        val eventId = "evt_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val docRef = db.collection("projects").document(project.id)
            .collection("collab_events").document(eventId)

        val validType = if (eventType in listOf("comment", "presence", "review", "task")) {
            eventType
        } else {
            "comment"
        }

        val payload = mapOf(
            "projectId" to project.id,
            "authorUid" to uid,
            "authorName" to authorName,
            "eventType" to validType,
            "activeFile" to activeFile.trim().take(160),
            "lineNumber" to lineNumber.coerceIn(1, 100000).toLong(),
            "message" to message.trim().take(1000).ifEmpty { "Updated workspace" },
            "status" to if (validType == "presence") "active" else "open",
            "memberUids" to project.memberUids.ifEmpty { listOf(uid) },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        try {
            docRef.set(payload).await()
            eventId
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    suspend fun updateCollabEventStatus(event: CollabEvent, newStatus: String): Result<Unit> = runCatching {
        require(event.id.isNotBlank()) { "Event ID must not be blank" }
        val docRef = db.collection("projects").document(event.projectId)
            .collection("collab_events").document(event.id)
        val validStatus = if (newStatus in listOf("open", "resolved", "active")) newStatus else "resolved"

        try {
            docRef.update(
                mapOf(
                    "status" to validStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            throw e
        }
    }

    suspend fun renameOrMoveCodeFile(file: CodeFile, newPath: String): Result<Unit> = runCatching {
        val uid = requireUserId()
        val userName = currentUserName()
        require(file.id.isNotBlank()) { "File ID must not be blank" }
        val cleanPath = newPath.trim().trimStart('/').take(160).ifEmpty { file.path }
        val cleanName = cleanPath.substringAfterLast('/').take(80).ifEmpty { file.name }
        val newLang = inferLanguageFromName(cleanName)
        val docRef = db.collection("projects").document(file.projectId)
            .collection("files").document(file.id)

        try {
            docRef.update(
                mapOf(
                    "path" to cleanPath,
                    "name" to cleanName,
                    "language" to newLang,
                    "lastModifiedByUid" to uid,
                    "lastModifiedByName" to userName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            throw e
        }
    }

    // 6. Code Snippets Repository (/users/{userId}/snippets/{snippetId})
    fun observeUserSnippets(userId: String): Flow<List<CodeSnippet>> = flow {
        val path = "users/$userId/snippets"
        emitAll(
            db.collection("users").document(userId).collection("snippets")
                .snapshots()
                .map { querySnapshot ->
                    querySnapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            CodeSnippet::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }.sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createCodeSnippet(
        title: String,
        prefix: String,
        language: String,
        category: String,
        description: String,
        code: String
    ): Result<String> = runCatching {
        val uid = requireUserId()
        val snippetId = "snip_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val docRef = db.collection("users").document(uid)
            .collection("snippets").document(snippetId)

        val cleanTitle = title.trim().take(80).ifEmpty { "Custom Snippet" }
        val cleanPrefix = prefix.trim().take(30).ifEmpty { "!custom" }
        val cleanLang = language.trim().lowercase().take(40).ifEmpty { "kotlin" }
        val cleanCategory = category.trim().take(50).ifEmpty { "Custom" }
        val cleanDesc = description.trim().take(300)
        val cleanCode = code.take(20000).ifEmpty { "// Snippet" }

        val payload = mapOf(
            "userId" to uid,
            "title" to cleanTitle,
            "prefix" to cleanPrefix,
            "language" to cleanLang,
            "category" to cleanCategory,
            "description" to cleanDesc,
            "code" to cleanCode,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        try {
            docRef.set(payload).await()
            snippetId
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    suspend fun deleteCodeSnippet(snippetId: String): Result<Unit> = runCatching {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
            .collection("snippets").document(snippetId)
        try {
            docRef.delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            throw e
        }
    }

    companion object {
        fun inferLanguageFromName(fileName: String): String {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "kt", "kts" -> "kotlin"
                "ts", "tsx", "js", "jsx" -> "typescript"
                "py" -> "python"
                "rs" -> "rust"
                "json" -> "json"
                "md", "txt" -> "markdown"
                "html", "htm" -> "html"
                "xml" -> "xml"
                "css", "scss" -> "css"
                else -> "kotlin"
            }
        }
    }
}
