package com.example.data.remote

import android.util.Base64
import com.example.data.model.CodeFile
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class GitHubRepoCoordinates(
    val owner: String,
    val repo: String,
    val branchHint: String = ""
) {
    val fullSlug: String get() = "$owner/$repo"
}

data class GitHubUserProfile(
    val login: String,
    val name: String,
    val htmlUrl: String,
    val publicRepos: Int,
    val privateRepos: Int
)

data class GitHubRepoSummary(
    val fullName: String,
    val name: String,
    val owner: String,
    val defaultBranch: String,
    val isPrivate: Boolean,
    val description: String,
    val htmlUrl: String
)

data class PulledGitHubFile(
    val path: String,
    val name: String,
    val content: String,
    val language: String
)

data class GitHubPullResult(
    val owner: String,
    val repo: String,
    val branch: String,
    val commitSha: String,
    val files: List<PulledGitHubFile>,
    val skippedCount: Int,
    val htmlUrl: String
)

data class GitHubPushResult(
    val owner: String,
    val repo: String,
    val branch: String,
    val commitSha: String,
    val commitUrl: String,
    val repoUrl: String,
    val pushedFileCount: Int,
    val createdNewRepo: Boolean
)

object GitHubSyncClient {

    private const val API_BASE = "https://api.github.com"
    private const val USER_AGENT = "CodePulse-Studio-Android-IDE/2.0"

    private val BINARY_OR_IGNORED_EXTENSIONS = setOf(
        "png", "jpg", "jpeg", "gif", "webp", "ico", "bmp", "pdf", "zip", "tar", "gz", "7z",
        "jar", "aab", "apk", "dex", "class", "so", "dll", "exe", "dylib", "o", "a",
        "mp3", "mp4", "wav", "ogg", "webm", "mov", "avi", "ttf", "otf", "woff", "woff2",
        "keystore", "jks", "db", "sqlite", "sqlite3", "lock"
    )

    private val IGNORED_PATH_PREFIXES = listOf(
        ".git/",
        "node_modules/",
        "build/",
        "app/build/",
        ".gradle/",
        ".idea/",
        "dist/",
        "out/",
        "target/",
        "__pycache__/",
        ".next/",
        "vendor/"
    )

    fun parseRepoCoordinates(rawInput: String, defaultOwner: String = ""): GitHubRepoCoordinates? {
        var cleaned = rawInput.trim()
            .removePrefix("git@github.com:")
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("www.github.com/")
            .removePrefix("github.com/")
            .trim()
            .trim('/')

        if (cleaned.endsWith(".git", ignoreCase = true)) {
            cleaned = cleaned.dropLast(4)
        }
        if (cleaned.isBlank()) return null

        val parts = cleaned.split('/').filter { it.isNotBlank() }
        return when {
            parts.size == 1 -> {
                val owner = defaultOwner.trim()
                val repo = parts[0].trim()
                if (owner.isNotEmpty() && repo.isNotEmpty()) {
                    GitHubRepoCoordinates(owner = owner, repo = repo)
                } else {
                    null
                }
            }
            parts.size >= 4 && (parts[2].equals("tree", ignoreCase = true) || parts[2].equals("blob", ignoreCase = true)) -> {
                GitHubRepoCoordinates(
                    owner = parts[0].trim(),
                    repo = parts[1].trim(),
                    branchHint = parts[3].trim()
                )
            }
            parts.size >= 2 -> {
                GitHubRepoCoordinates(
                    owner = parts[0].trim(),
                    repo = parts[1].trim().removeSuffix(".git")
                )
            }
            else -> null
        }
    }

    internal fun shouldIncludeRepoFile(path: String, sizeBytes: Long): Boolean {
        val clean = path.trim().trimStart('/')
        if (clean.isBlank()) return false
        if (sizeBytes > 250_000L) return false
        val lower = clean.lowercase()
        if (IGNORED_PATH_PREFIXES.any { lower.startsWith(it) || lower.contains("/$it") }) {
            return false
        }
        val fileName = lower.substringAfterLast('/')
        if (fileName == "package-lock.json" || fileName == "yarn.lock" || fileName == "pnpm-lock.yaml") {
            return false
        }
        val ext = fileName.substringAfterLast('.', "")
        if (ext.isNotEmpty() && ext in BINARY_OR_IGNORED_EXTENSIONS) {
            return false
        }
        return true
    }

    suspend fun verifyTokenAndFetchProfile(token: String): Result<GitHubUserProfile> = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("GitHub Personal Access Token cannot be empty."))
        }
        runCatching {
            val (code, body) = executeGitHubRequest(
                method = "GET",
                url = "$API_BASE/user",
                token = cleanToken
            )
            if (code !in 200..299) {
                throw IllegalStateException("GitHub Auth failed (HTTP $code): ${extractGitHubErrorMessage(body)}")
            }
            val json = JSONObject(body)
            GitHubUserProfile(
                login = json.optString("login").trim(),
                name = json.optString("name").trim().ifBlank { json.optString("login").trim() },
                htmlUrl = json.optString("html_url", "https://github.com"),
                publicRepos = json.optInt("public_repos", 0),
                privateRepos = json.optInt("total_private_repos", 0)
            )
        }
    }

    suspend fun fetchUserRepositories(token: String): Result<List<GitHubRepoSummary>> = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) {
            return@withContext Result.success(emptyList())
        }
        runCatching {
            val (code, body) = executeGitHubRequest(
                method = "GET",
                url = "$API_BASE/user/repos?sort=updated&per_page=35&affiliation=owner,collaborator,organization_member",
                token = cleanToken
            )
            if (code !in 200..299) {
                throw IllegalStateException("Failed to list GitHub repos (HTTP $code): ${extractGitHubErrorMessage(body)}")
            }
            val arr = JSONArray(body)
            val list = mutableListOf<GitHubRepoSummary>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val fullName = obj.optString("full_name").trim()
                val name = obj.optString("name").trim()
                val owner = obj.optJSONObject("owner")?.optString("login").orEmpty().trim()
                val defaultBranch = obj.optString("default_branch", "main").trim().ifBlank { "main" }
                if (fullName.isNotBlank()) {
                    list += GitHubRepoSummary(
                        fullName = fullName,
                        name = name,
                        owner = owner,
                        defaultBranch = defaultBranch,
                        isPrivate = obj.optBoolean("private", false),
                        description = obj.optString("description").takeIf { it != "null" }.orEmpty(),
                        htmlUrl = obj.optString("html_url", "https://github.com/$fullName")
                    )
                }
            }
            list
        }
    }

    suspend fun pullRepositoryFiles(
        repoInput: String,
        branchOverride: String = "",
        token: String = "",
        defaultOwner: String = "",
        maxFiles: Int = 55
    ): Result<GitHubPullResult> = withContext(Dispatchers.IO) {
        runCatching {
            val coords = parseRepoCoordinates(repoInput, defaultOwner)
                ?: throw IllegalArgumentException("Enter a valid GitHub repository like 'owner/repo' or 'https://github.com/owner/repo'.")

            val cleanToken = token.trim()

            // 1. Fetch repository metadata to resolve default branch
            val (repoCode, repoBody) = executeGitHubRequest(
                method = "GET",
                url = "$API_BASE/repos/${coords.owner}/${coords.repo}",
                token = cleanToken
            )
            if (repoCode !in 200..299) {
                val hint = if (repoCode == 404 && cleanToken.isBlank()) {
                    " (If this is a private repository, connect your GitHub Personal Access Token first.)"
                } else ""
                throw IllegalStateException("Repository '${coords.fullSlug}' not accessible (HTTP $repoCode): ${extractGitHubErrorMessage(repoBody)}$hint")
            }
            val repoJson = JSONObject(repoBody)
            val defaultBranch = repoJson.optString("default_branch", "main").ifBlank { "main" }
            val htmlUrl = repoJson.optString("html_url", "https://github.com/${coords.fullSlug}")
            val targetBranch = branchOverride.trim()
                .ifBlank { coords.branchHint }
                .ifBlank { defaultBranch }

            // 2. Fetch recursive tree for targetBranch
            val encodedBranch = URLEncoder.encode(targetBranch, "UTF-8")
            val (treeCode, treeBody) = executeGitHubRequest(
                method = "GET",
                url = "$API_BASE/repos/${coords.owner}/${coords.repo}/git/trees/$encodedBranch?recursive=1",
                token = cleanToken
            )
            if (treeCode !in 200..299) {
                throw IllegalStateException("Could not read branch '$targetBranch' on '${coords.fullSlug}' (HTTP $treeCode): ${extractGitHubErrorMessage(treeBody)}")
            }

            val treeJson = JSONObject(treeBody)
            val commitSha = treeJson.optString("sha").take(7)
            val treeArray = treeJson.optJSONArray("tree") ?: JSONArray()

            data class TreeBlobCandidate(val path: String, val sha: String, val size: Long)

            val allBlobs = mutableListOf<TreeBlobCandidate>()
            var skippedCount = 0
            for (i in 0 until treeArray.length()) {
                val item = treeArray.optJSONObject(i) ?: continue
                if (item.optString("type") != "blob") continue
                val path = item.optString("path").trim()
                val sha = item.optString("sha").trim()
                val size = item.optLong("size", 0L)
                if (shouldIncludeRepoFile(path, size)) {
                    allBlobs += TreeBlobCandidate(path = path, sha = sha, size = size)
                } else {
                    skippedCount++
                }
            }

            val selectedBlobs = allBlobs.take(maxFiles)
            if (allBlobs.size > maxFiles) {
                skippedCount += (allBlobs.size - maxFiles)
            }

            val semaphore = Semaphore(6)
            val pulledFiles = coroutineScope {
                selectedBlobs.map { blob ->
                    async {
                        semaphore.withPermit {
                            fetchSingleBlobText(
                                owner = coords.owner,
                                repo = coords.repo,
                                branch = targetBranch,
                                path = blob.path,
                                sha = blob.sha,
                                token = cleanToken
                            )?.let { content ->
                                val cleanPath = WorkspaceAgentProtocol.cleanWorkspacePath(blob.path)
                                val name = cleanPath.substringAfterLast('/').ifBlank { cleanPath }
                                PulledGitHubFile(
                                    path = cleanPath,
                                    name = name,
                                    content = content,
                                    language = WorkspaceAgentProtocol.inferLanguageFromPath(cleanPath)
                                )
                            }
                        }
                    }
                }.awaitAll().filterNotNull()
            }

            if (pulledFiles.isEmpty()) {
                throw IllegalStateException("No readable source files found in ${coords.fullSlug} ($targetBranch).")
            }

            GitHubPullResult(
                owner = coords.owner,
                repo = coords.repo,
                branch = targetBranch,
                commitSha = commitSha,
                files = pulledFiles,
                skippedCount = skippedCount,
                htmlUrl = htmlUrl
            )
        }
    }

    private fun fetchSingleBlobText(
        owner: String,
        repo: String,
        branch: String,
        path: String,
        sha: String,
        token: String
    ): String? {
        // 1. Try raw.githubusercontent.com first for fast unthrottled text download
        val encodedPath = path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val encodedBranch = URLEncoder.encode(branch, "UTF-8")
        val rawUrl = "https://raw.githubusercontent.com/$owner/$repo/$encodedBranch/$encodedPath"
        runCatching {
            val (code, text) = executeGitHubRequest(
                method = "GET",
                url = rawUrl,
                token = token,
                isRawUrl = true
            )
            if (code in 200..299 && !looksLikeBinaryContent(text)) {
                return text
            }
        }

        // 2. Fallback to GitHub Git Blob API (Base64 encoded)
        if (sha.isNotBlank()) {
            runCatching {
                val (code, body) = executeGitHubRequest(
                    method = "GET",
                    url = "$API_BASE/repos/$owner/$repo/git/blobs/$sha",
                    token = token
                )
                if (code in 200..299) {
                    val json = JSONObject(body)
                    val encoding = json.optString("encoding")
                    val rawContent = json.optString("content")
                    if (encoding.equals("base64", ignoreCase = true) && rawContent.isNotBlank()) {
                        val decodedBytes = Base64.decode(rawContent.replace("\n", "").replace("\r", ""), Base64.DEFAULT)
                        val text = String(decodedBytes, Charsets.UTF_8)
                        if (!looksLikeBinaryContent(text)) {
                            return text
                        }
                    }
                }
            }
        }
        return null
    }

    private fun looksLikeBinaryContent(text: String): Boolean {
        val sample = text.take(512)
        return sample.any { it == '\u0000' }
    }

    suspend fun pushWorkspaceToGitHub(
        repoInput: String,
        branch: String,
        commitMessage: String,
        files: List<CodeFile>,
        token: String,
        defaultOwner: String = "",
        createIfMissing: Boolean = true,
        isPrivate: Boolean = false
    ): Result<GitHubPushResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanToken = token.trim()
            if (cleanToken.isBlank()) {
                throw IllegalArgumentException("GitHub Personal Access Token is required to push files to GitHub.")
            }
            if (files.isEmpty()) {
                throw IllegalArgumentException("There are no files in the current workspace to push.")
            }

            val resolvedOwner = defaultOwner.trim().ifBlank {
                verifyTokenAndFetchProfile(cleanToken).getOrThrow().login
            }
            val coords = parseRepoCoordinates(repoInput, resolvedOwner)
                ?: throw IllegalArgumentException("Enter a repository name like 'owner/repo' or 'my-new-repo'.")

            val targetBranch = branch.trim().ifBlank { coords.branchHint }.ifBlank { "main" }
            val cleanCommitMsg = commitMessage.trim().ifBlank { "Sync ${files.size} files from CodePulse Studio" }

            // 1. Check if repository exists; create it if missing and allowed
            var createdNewRepo = false
            var (repoCode, repoBody) = executeGitHubRequest(
                method = "GET",
                url = "$API_BASE/repos/${coords.owner}/${coords.repo}",
                token = cleanToken
            )
            if (repoCode == 404 && createIfMissing) {
                val createPayload = JSONObject().apply {
                    put("name", coords.repo)
                    put("description", "Synced from CodePulse Studio Android IDE")
                    put("private", isPrivate)
                    put("auto_init", true)
                }
                val (createCode, createBody) = executeGitHubRequest(
                    method = "POST",
                    url = "$API_BASE/user/repos",
                    token = cleanToken,
                    jsonBody = createPayload.toString()
                )
                if (createCode !in 200..299) {
                    throw IllegalStateException("Could not create GitHub repo '${coords.fullSlug}' (HTTP $createCode): ${extractGitHubErrorMessage(createBody)}")
                }
                createdNewRepo = true
                repoCode = createCode
                repoBody = createBody
            } else if (repoCode !in 200..299) {
                throw IllegalStateException("Cannot access repo '${coords.fullSlug}' (HTTP $repoCode): ${extractGitHubErrorMessage(repoBody)}")
            }

            val repoJson = JSONObject(repoBody)
            val defaultBranch = repoJson.optString("default_branch", "main").ifBlank { "main" }
            val repoHtmlUrl = repoJson.optString("html_url", "https://github.com/${coords.fullSlug}")

            // 2. Resolve base commit SHA & tree SHA from targetBranch (or defaultBranch)
            var branchExists = true
            var (refCode, refBody) = executeGitHubRequest(
                method = "GET",
                url = "$API_BASE/repos/${coords.owner}/${coords.repo}/git/ref/heads/$targetBranch",
                token = cleanToken
            )
            if (refCode !in 200..299) {
                branchExists = false
                if (targetBranch != defaultBranch) {
                    val fallbackRef = executeGitHubRequest(
                        method = "GET",
                        url = "$API_BASE/repos/${coords.owner}/${coords.repo}/git/ref/heads/$defaultBranch",
                        token = cleanToken
                    )
                    refCode = fallbackRef.first
                    refBody = fallbackRef.second
                }
            }

            // If repository was created completely empty with 0 commits, bootstrap initial README via Contents API
            if (refCode !in 200..299) {
                val initPayload = JSONObject().apply {
                    put("message", "Initial commit from CodePulse Studio")
                    put("branch", targetBranch)
                    put(
                        "content",
                        Base64.encodeToString(
                            "# ${coords.repo}\n\nSynced with CodePulse Studio.\n".toByteArray(Charsets.UTF_8),
                            Base64.NO_WRAP
                        )
                    )
                }
                val (initCode, initBody) = executeGitHubRequest(
                    method = "PUT",
                    url = "$API_BASE/repos/${coords.owner}/${coords.repo}/contents/README.md",
                    token = cleanToken,
                    jsonBody = initPayload.toString()
                )
                if (initCode !in 200..299) {
                    throw IllegalStateException("Failed to initialize empty repository '${coords.fullSlug}' (HTTP $initCode): ${extractGitHubErrorMessage(initBody)}")
                }
                branchExists = true
                val retryRef = executeGitHubRequest(
                    method = "GET",
                    url = "$API_BASE/repos/${coords.owner}/${coords.repo}/git/ref/heads/$targetBranch",
                    token = cleanToken
                )
                refCode = retryRef.first
                refBody = retryRef.second
            }

            if (refCode !in 200..299) {
                throw IllegalStateException("Failed to resolve branch head on '${coords.fullSlug}' (HTTP $refCode): ${extractGitHubErrorMessage(refBody)}")
            }

            val refJson = JSONObject(refBody)
            val headCommitSha = refJson.optJSONObject("object")?.optString("sha").orEmpty()
            if (headCommitSha.isBlank()) {
                throw IllegalStateException("Branch reference did not contain a valid head commit SHA.")
            }

            val (commitGetCode, commitGetBody) = executeGitHubRequest(
                method = "GET",
                url = "$API_BASE/repos/${coords.owner}/${coords.repo}/git/commits/$headCommitSha",
                token = cleanToken
            )
            if (commitGetCode !in 200..299) {
                throw IllegalStateException("Failed to inspect head commit $headCommitSha (HTTP $commitGetCode).")
            }
            val baseTreeSha = JSONObject(commitGetBody).optJSONObject("tree")?.optString("sha").orEmpty()

            // 3. Build new Git tree with all workspace files
            val treeItems = JSONArray()
            val seenPaths = mutableSetOf<String>()
            files.forEach { file ->
                val cleanPath = WorkspaceAgentProtocol.cleanWorkspacePath(file.path)
                    .ifBlank { file.name.trim() }
                if (cleanPath.isNotBlank() && seenPaths.add(cleanPath)) {
                    treeItems.put(
                        JSONObject().apply {
                            put("path", cleanPath)
                            put("mode", "100644")
                            put("type", "blob")
                            put("content", file.content)
                        }
                    )
                }
            }

            val createTreePayload = JSONObject().apply {
                if (baseTreeSha.isNotBlank()) {
                    put("base_tree", baseTreeSha)
                }
                put("tree", treeItems)
            }
            val (newTreeCode, newTreeBody) = executeGitHubRequest(
                method = "POST",
                url = "$API_BASE/repos/${coords.owner}/${coords.repo}/git/trees",
                token = cleanToken,
                jsonBody = createTreePayload.toString()
            )
            if (newTreeCode !in 200..299) {
                throw IllegalStateException("Failed to create Git tree on GitHub (HTTP $newTreeCode): ${extractGitHubErrorMessage(newTreeBody)}")
            }
            val newTreeSha = JSONObject(newTreeBody).optString("sha")

            // 4. Create commit object
            val createCommitPayload = JSONObject().apply {
                put("message", cleanCommitMsg)
                put("tree", newTreeSha)
                put("parents", JSONArray().put(headCommitSha))
            }
            val (newCommitCode, newCommitBody) = executeGitHubRequest(
                method = "POST",
                url = "$API_BASE/repos/${coords.owner}/${coords.repo}/git/commits",
                token = cleanToken,
                jsonBody = createCommitPayload.toString()
            )
            if (newCommitCode !in 200..299) {
                throw IllegalStateException("Failed to create Git commit on GitHub (HTTP $newCommitCode): ${extractGitHubErrorMessage(newCommitBody)}")
            }
            val newCommitJson = JSONObject(newCommitBody)
            val newCommitSha = newCommitJson.optString("sha")
            val commitHtmlUrl = newCommitJson.optString(
                "html_url",
                "https://github.com/${coords.fullSlug}/commit/$newCommitSha"
            )

            // 5. Update or create branch reference
            if (branchExists) {
                val updateRefPayload = JSONObject().apply {
                    put("sha", newCommitSha)
                    put("force", true)
                }
                val (updCode, updBody) = executeGitHubRequest(
                    method = "PATCH",
                    url = "$API_BASE/repos/${coords.owner}/${coords.repo}/git/refs/heads/$targetBranch",
                    token = cleanToken,
                    jsonBody = updateRefPayload.toString()
                )
                if (updCode !in 200..299) {
                    throw IllegalStateException("Failed to update branch '$targetBranch' on GitHub (HTTP $updCode): ${extractGitHubErrorMessage(updBody)}")
                }
            } else {
                val createRefPayload = JSONObject().apply {
                    put("ref", "refs/heads/$targetBranch")
                    put("sha", newCommitSha)
                }
                val (crtCode, crtBody) = executeGitHubRequest(
                    method = "POST",
                    url = "$API_BASE/repos/${coords.owner}/${coords.repo}/git/refs",
                    token = cleanToken,
                    jsonBody = createRefPayload.toString()
                )
                if (crtCode !in 200..299) {
                    throw IllegalStateException("Failed to create branch '$targetBranch' on GitHub (HTTP $crtCode): ${extractGitHubErrorMessage(crtBody)}")
                }
            }

            GitHubPushResult(
                owner = coords.owner,
                repo = coords.repo,
                branch = targetBranch,
                commitSha = newCommitSha.take(7),
                commitUrl = commitHtmlUrl,
                repoUrl = repoHtmlUrl,
                pushedFileCount = seenPaths.size,
                createdNewRepo = createdNewRepo
            )
        }
    }

    fun buildWorkspaceZipBytes(projectName: String, files: List<CodeFile>): ByteArray {
        val rootFolder = projectName.trim()
            .replace(Regex("""[^a-zA-Z0-9_\-.]"""), "-")
            .trim('-')
            .ifBlank { "codepulse-project" }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val addedEntries = mutableSetOf<String>()
            files.forEach { file ->
                val cleanRel = WorkspaceAgentProtocol.cleanWorkspacePath(file.path)
                    .ifBlank { file.name.trim().ifBlank { "Main.kt" } }
                val entryName = "$rootFolder/$cleanRel"
                if (addedEntries.add(entryName)) {
                    val entry = ZipEntry(entryName)
                    zos.putNextEntry(entry)
                    val bytes = file.content.toByteArray(Charsets.UTF_8)
                    zos.write(bytes)
                    zos.closeEntry()
                }
            }
        }
        return baos.toByteArray()
    }

    fun extractWorkspaceZipBytes(
        zipBytes: ByteArray,
        maxFiles: Int = 65
    ): List<PulledGitHubFile> {
        val rawEntries = mutableListOf<Pair<String, String>>()
        java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null && rawEntries.size < maxFiles) {
                if (!entry.isDirectory) {
                    val rawPath = entry.name.replace('\\', '/').trim('/')
                    val baos = ByteArrayOutputStream()
                    val buf = ByteArray(4096)
                    var read: Int
                    var total = 0L
                    while (zis.read(buf).also { read = it } != -1 && total <= 250_000L) {
                        baos.write(buf, 0, read)
                        total += read
                    }
                    if (shouldIncludeRepoFile(rawPath, total)) {
                        val content = String(baos.toByteArray(), Charsets.UTF_8)
                        if (!looksLikeBinaryContent(content)) {
                            rawEntries += rawPath to content
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        if (rawEntries.isEmpty()) return emptyList()

        // Strip common single top-level wrapper folder (e.g. "repo-main/src/..." -> "src/...")
        val firstSegments = rawEntries.mapNotNull { (p, _) ->
            p.substringBefore('/', "").takeIf { it.isNotBlank() && p.contains('/') }
        }.distinct()
        val commonPrefix = if (firstSegments.size == 1 && rawEntries.all { it.first.startsWith("${firstSegments[0]}/") }) {
            "${firstSegments[0]}/"
        } else {
            ""
        }

        return rawEntries.mapNotNull { (rawPath, content) ->
            val stripped = rawPath.removePrefix(commonPrefix)
            val cleanPath = WorkspaceAgentProtocol.cleanWorkspacePath(stripped)
            if (cleanPath.isBlank()) null
            else {
                PulledGitHubFile(
                    path = cleanPath,
                    name = cleanPath.substringAfterLast('/').ifBlank { cleanPath },
                    content = content,
                    language = WorkspaceAgentProtocol.inferLanguageFromPath(cleanPath)
                )
            }
        }
    }

    suspend fun compareWorkspaceWithGitHub(
        repoInput: String,
        branchOverride: String = "",
        localFiles: List<CodeFile>,
        token: String = "",
        defaultOwner: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val remotePull = pullRepositoryFiles(
                repoInput = repoInput,
                branchOverride = branchOverride,
                token = token,
                defaultOwner = defaultOwner,
                maxFiles = 65
            ).getOrThrow()

            val remoteByPath = remotePull.files.associateBy { WorkspaceAgentProtocol.cleanWorkspacePath(it.path) }
            val localByPath = localFiles.associateBy { WorkspaceAgentProtocol.cleanWorkspacePath(it.path).ifBlank { it.name } }

            val modified = mutableListOf<String>()
            val addedLocally = mutableListOf<String>()
            val onlyRemote = mutableListOf<String>()
            var identical = 0

            for ((path, localFile) in localByPath) {
                val remoteFile = remoteByPath[path]
                if (remoteFile == null) {
                    addedLocally += path
                } else if (remoteFile.content.trim() != localFile.content.trim()) {
                    val localLines = localFile.content.lines().size
                    val remoteLines = remoteFile.content.lines().size
                    val delta = localLines - remoteLines
                    val deltaStr = if (delta >= 0) "+$delta" else "$delta"
                    modified += "$path (${deltaStr} lines vs remote)"
                } else {
                    identical++
                }
            }
            for (path in remoteByPath.keys) {
                if (path !in localByPath) {
                    onlyRemote += path
                }
            }

            buildString {
                appendLine("🔍 Diff vs ${remotePull.owner}/${remotePull.repo} (${remotePull.branch} @ #${remotePull.commitSha}):")
                appendLine("• Modified (${modified.size}): ${if (modified.isEmpty()) "None" else modified.take(6).joinToString(", ")}")
                appendLine("• New Local Files (${addedLocally.size}): ${if (addedLocally.isEmpty()) "None" else addedLocally.take(6).joinToString(", ")}")
                appendLine("• Only on GitHub (${onlyRemote.size}): ${if (onlyRemote.isEmpty()) "None" else onlyRemote.take(6).joinToString(", ")}")
                append("• Identical Files: $identical")
            }
        }
    }

    suspend fun createPullRequest(
        repoInput: String,
        title: String,
        headBranch: String,
        baseBranch: String = "main",
        body: String = "",
        token: String,
        defaultOwner: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanToken = token.trim()
            if (cleanToken.isBlank()) {
                throw IllegalArgumentException("Connect your GitHub Token first to create a Pull Request.")
            }
            val resolvedOwner = defaultOwner.trim().ifBlank {
                verifyTokenAndFetchProfile(cleanToken).getOrThrow().login
            }
            val coords = parseRepoCoordinates(repoInput, resolvedOwner)
                ?: throw IllegalArgumentException("Enter a valid repository like owner/repo.")

            val head = headBranch.trim()
            val base = baseBranch.trim().ifBlank { "main" }
            if (head.isBlank() || head.equals(base, ignoreCase = true)) {
                throw IllegalArgumentException("To create a Pull Request, switch or push to a feature branch (e.g. 'feat/ai-update') different from '$base'.")
            }

            val payload = JSONObject().apply {
                put("title", title.trim().ifBlank { "Merge $head into $base (CodePulse Studio)" })
                put("head", head)
                put("base", base)
                put("body", body.trim().ifBlank { "Automated Pull Request created from CodePulse Studio Android IDE." })
            }
            val (code, respBody) = executeGitHubRequest(
                method = "POST",
                url = "$API_BASE/repos/${coords.owner}/${coords.repo}/pulls",
                token = cleanToken,
                jsonBody = payload.toString()
            )
            if (code !in 200..299) {
                throw IllegalStateException("GitHub PR creation failed (HTTP $code): ${extractGitHubErrorMessage(respBody)}")
            }
            val json = JSONObject(respBody)
            val prNumber = json.optInt("number")
            val htmlUrl = json.optString("html_url", "https://github.com/${coords.fullSlug}/pulls")
            "✓ Created PR #$prNumber ($head → $base): $htmlUrl"
        }
    }

    private fun extractGitHubErrorMessage(rawBody: String): String {
        if (rawBody.isBlank()) return "Empty response from GitHub"
        return runCatching {
            val json = JSONObject(rawBody)
            json.optString("message").ifBlank { rawBody.take(180) }
        }.getOrDefault(rawBody.take(180))
    }

    private fun executeGitHubRequest(
        method: String,
        url: String,
        token: String = "",
        jsonBody: String? = null,
        isRawUrl: Boolean = false
    ): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", USER_AGENT)
            if (!isRawUrl) {
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            }
            if (token.isNotBlank()) {
                val clean = token.trim()
                val authHeader = if (clean.startsWith("Bearer ", ignoreCase = true) ||
                    clean.startsWith("token ", ignoreCase = true)
                ) {
                    clean
                } else {
                    "Bearer $clean"
                }
                setRequestProperty("Authorization", authHeader)
            }
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }

        return try {
            if (jsonBody != null) {
                conn.outputStream.use { os ->
                    os.write(jsonBody.toByteArray(Charsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            code to body
        } finally {
            conn.disconnect()
        }
    }
}
