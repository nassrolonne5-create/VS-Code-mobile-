package com.example.data.remote

import com.example.data.model.CodeFile
import com.example.data.model.IdeProblem
import com.example.data.model.Project
import org.json.JSONArray
import org.json.JSONObject

data class AiWorkspaceProjectSummary(
    val id: String,
    val name: String,
    val language: String,
    val branch: String,
    val isActive: Boolean
)

data class AiWorkspaceFileSummary(
    val id: String,
    val path: String,
    val name: String,
    val language: String,
    val lineCount: Int,
    val charCount: Int,
    val isActive: Boolean
)

data class AiWorkspaceSnapshot(
    val activeProjectId: String,
    val activeProjectName: String,
    val activeProjectLanguage: String,
    val activeProjectBranch: String,
    val projects: List<AiWorkspaceProjectSummary>,
    val files: List<AiWorkspaceFileSummary>,
    val activeFilePath: String,
    val activeFileLanguage: String,
    val activeFileContent: String,
    val problemsSummary: List<String> = emptyList()
)

data class AgentTurnBadge(
    val label: String,
    val path: String,
    val kind: String // "read", "created", "edited", "renamed", "deleted", "opened", "project"
)

data class PendingAgentFileDeletion(
    val fileId: String,
    val path: String,
    val name: String,
    val reason: String
)

sealed interface AiAgentAction {
    data class ReadFiles(val paths: List<String>) : AiAgentAction
    data class CreateOrUpdateFile(
        val path: String,
        val language: String? = null,
        val content: String
    ) : AiAgentAction

    data class RenameOrMoveFile(
        val oldPath: String,
        val newPath: String
    ) : AiAgentAction

    data class DeleteFile(
        val path: String,
        val reason: String = ""
    ) : AiAgentAction

    data class OpenFile(val path: String) : AiAgentAction
    data class SwitchProject(val projectIdOrName: String) : AiAgentAction
    data class WebSearch(val queries: List<String>) : AiAgentAction
    data class GitHubPull(val repo: String, val branch: String = "") : AiAgentAction
    data class GitHubPush(
        val repo: String,
        val branch: String = "main",
        val message: String = "Sync from CodePulse Studio AI Agent",
        val isPrivate: Boolean = false
    ) : AiAgentAction
    data class GitHubCreatePr(
        val repo: String,
        val title: String,
        val headBranch: String,
        val baseBranch: String = "main",
        val body: String = ""
    ) : AiAgentAction
    data object ExportZip : AiAgentAction
}

data class ParsedWorkspaceAgentOutput(
    val replyText: String,
    val actions: List<AiAgentAction>,
    val readRequests: List<String>,
    val webSearchQueries: List<String> = emptyList(),
    val securityScanTargets: List<String> = emptyList(),
    val isLegacyCodeEdit: Boolean = false,
    val legacyCodeText: String = ""
)

object WorkspaceAgentProtocol {

    private const val READ_TAG_OPEN = "<agent_read_files>"
    private const val READ_TAG_CLOSE = "</agent_read_files>"
    private const val WEB_SEARCH_TAG_OPEN = "<agent_web_search>"
    private const val WEB_SEARCH_TAG_CLOSE = "</agent_web_search>"
    private const val SECURITY_SCAN_TAG_OPEN = "<agent_security_scan>"
    private const val SECURITY_SCAN_TAG_CLOSE = "</agent_security_scan>"
    private const val ACTIONS_TAG_OPEN = "<agent_actions>"
    private const val ACTIONS_TAG_CLOSE = "</agent_actions>"

    fun buildSnapshot(
        projects: List<Project>,
        selectedProject: Project?,
        files: List<CodeFile>,
        activeFile: CodeFile?,
        activeBuffer: String,
        problems: List<IdeProblem>
    ): AiWorkspaceSnapshot {
        val activeProj = selectedProject ?: projects.firstOrNull()
        val projectSummaries = projects.map { proj ->
            AiWorkspaceProjectSummary(
                id = proj.id,
                name = proj.name.ifBlank { "Workspace" },
                language = proj.language.ifBlank { "Kotlin" },
                branch = proj.branch.ifBlank { "main" },
                isActive = proj.id == activeProj?.id
            )
        }
        val fileSummaries = files.map { file ->
            val effectiveContent = if (file.id == activeFile?.id) activeBuffer else file.content
            AiWorkspaceFileSummary(
                id = file.id,
                path = file.path.ifBlank { file.name },
                name = file.name,
                language = file.language.ifBlank { inferLanguageFromPath(file.name) },
                lineCount = effectiveContent.lines().size,
                charCount = effectiveContent.length,
                isActive = file.id == activeFile?.id
            )
        }
        val problemLines = problems.take(10).map { prob ->
            "[${prob.severity.uppercase()}] ${prob.filePath}:${prob.line} - ${prob.message}"
        }
        return AiWorkspaceSnapshot(
            activeProjectId = activeProj?.id.orEmpty(),
            activeProjectName = activeProj?.name?.ifBlank { "CodePulse Workspace" } ?: "CodePulse Workspace",
            activeProjectLanguage = activeProj?.language?.ifBlank { "Kotlin" } ?: "Kotlin",
            activeProjectBranch = activeProj?.branch?.ifBlank { "main" } ?: "main",
            projects = projectSummaries,
            files = fileSummaries,
            activeFilePath = activeFile?.path ?: activeFile?.name.orEmpty(),
            activeFileLanguage = activeFile?.language.orEmpty(),
            activeFileContent = activeBuffer,
            problemsSummary = problemLines
        )
    }

    fun cleanWorkspacePath(rawPath: String): String {
        val normalizedSlashes = rawPath.trim()
            .replace('\\', '/')
            .trimStart('/')
        val safeSegments = normalizedSlashes
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
        return safeSegments.joinToString("/").take(160)
    }

    fun inferLanguageFromPath(pathOrName: String): String {
        val ext = pathOrName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "kt", "kts" -> "kotlin"
            "ts", "tsx" -> "typescript"
            "js", "jsx", "mjs" -> "javascript"
            "py" -> "python"
            "rs" -> "rust"
            "html", "htm" -> "html"
            "css", "scss" -> "css"
            "json" -> "json"
            "xml" -> "xml"
            "md", "markdown" -> "markdown"
            "sql" -> "sql"
            "yaml", "yml" -> "yaml"
            "java" -> "java"
            "c", "h" -> "c"
            "cpp", "hpp", "cc" -> "cpp"
            else -> "kotlin"
        }
    }

    fun findWorkspaceFileByPathOrName(files: List<CodeFile>, rawQuery: String): CodeFile? {
        val query = cleanWorkspacePath(rawQuery)
        if (query.isBlank()) return null
        // 1. Exact path match
        files.firstOrNull { cleanWorkspacePath(it.path).equals(query, ignoreCase = true) }?.let { return it }
        // 2. Suffix path match (e.g. "Main.kt" matches "src/main/Main.kt")
        files.firstOrNull {
            cleanWorkspacePath(it.path).endsWith("/$query", ignoreCase = true)
        }?.let { return it }
        // 3. Exact file name match
        val byName = files.filter { it.name.equals(query.substringAfterLast('/'), ignoreCase = true) }
        return byName.firstOrNull()
    }

    fun formatWorkspaceContextForPrompt(snapshot: AiWorkspaceSnapshot): String = buildString {
        appendLine("=== CODEPULSE STUDIO WORKSPACE ===")
        appendLine("Active Project: ${snapshot.activeProjectName} (id=${snapshot.activeProjectId}, lang=${snapshot.activeProjectLanguage}, branch=${snapshot.activeProjectBranch})")
        if (snapshot.projects.isNotEmpty()) {
            appendLine("All Projects (${snapshot.projects.size}):")
            snapshot.projects.forEach { proj ->
                val marker = if (proj.isActive) " [ACTIVE]" else ""
                appendLine("  - ${proj.name} (id=${proj.id}, lang=${proj.language}, branch=${proj.branch})$marker")
            }
        }
        appendLine("Workspace Files (${snapshot.files.size}):")
        if (snapshot.files.isEmpty()) {
            appendLine("  (empty workspace)")
        } else {
            snapshot.files.take(45).forEach { f ->
                val marker = if (f.isActive) " [OPEN IN EDITOR]" else ""
                appendLine("  - ${f.path} (${f.language}, ${f.lineCount} lines, ${f.charCount} chars)$marker")
            }
            if (snapshot.files.size > 45) {
                appendLine("  ... and ${snapshot.files.size - 45} more workspace files")
            }
        }
        if (snapshot.activeFilePath.isNotBlank()) {
            appendLine("\nActive Open File: ${snapshot.activeFilePath} (${snapshot.activeFileLanguage})")
            if (snapshot.activeFileContent.isNotBlank()) {
                appendLine("--- BEGIN ACTIVE FILE (${snapshot.activeFilePath}) ---")
                appendLine(snapshot.activeFileContent.take(4000))
                appendLine("--- END ACTIVE FILE ---")
            } else {
                appendLine("(Active file is currently empty)")
            }
        }
        if (snapshot.problemsSummary.isNotEmpty()) {
            appendLine("\nWorkspace Diagnostics (${snapshot.problemsSummary.size}):")
            snapshot.problemsSummary.forEach { appendLine("  - $it") }
        }
    }.trim()

    fun buildWorkspaceAgentSystemInstruction(
        provider: AiProviderModel,
        thinkingLevel: AiThinkingLevel,
        snapshot: AiWorkspaceSnapshot,
        isChatHint: Boolean,
        livePentestingMode: Boolean = false
    ): String = buildString {
        appendLine(provider.systemPersona)
        appendLine("You are ${provider.displayName} (${provider.modelId}) acting as an AI Workspace Agent inside CodePulse Studio (Android VS Code IDE).")
        appendLine("Thinking Level: ${thinkingLevel.label}")
        if (livePentestingMode) {
            appendLine("Live Pentesting & Security Audit Mode: ENABLED")
        }
        appendLine()
        appendLine(formatWorkspaceContextForPrompt(snapshot))
        appendLine()
        appendLine("=== WORKSPACE AGENT CAPABILITIES & PROTOCOL ===")
        appendLine("You have FULL visibility and tool access over the user's CodePulse Studio workspace.")
        appendLine("1. READ FILES: If you need to read any workspace file(s) whose contents are not already shown above before answering or editing, reply ONLY with:")
        appendLine("$READ_TAG_OPEN")
        appendLine("""["path/to/file1.kt", "path/to/file2.kt"]""")
        appendLine(READ_TAG_CLOSE)
        appendLine("The IDE will immediately execute the read and return the exact file contents in the next turn.")
        appendLine()
        appendLine("2. LIVE INTERNET SEARCH & WEB URL READER:")
        appendLine("You have FULL LIVE INTERNET ACCESS inside CodePulse Studio! Never claim you are offline or confined without internet.")
        appendLine("Whenever you need to search the web, verify current facts/news/docs/APIs, or read a specific https:// URL, reply ONLY with:")
        appendLine(WEB_SEARCH_TAG_OPEN)
        appendLine("""["search query", "https://example.com/page"]""")
        appendLine(WEB_SEARCH_TAG_CLOSE)
        appendLine("CodePulse Studio will immediately execute the live web search / URL fetch and return the live internet results and page text in the next turn.")
        appendLine()
        appendLine("3. MODIFY WORKSPACE & GITHUB SYNC (CREATE / EDIT / RENAME / DELETE / GITHUB PULL & PUSH / PR / EXPORT ZIP):")
        appendLine("When the user asks to create, edit, refactor, move, rename, or delete workspace files, or pull/push/PR with GitHub or export a ZIP, include a short helpful summary in the user's language AND an <agent_actions> JSON array block at the end:")
        appendLine(ACTIONS_TAG_OPEN)
        appendLine("""[""")
        appendLine("""  {"action": "create_or_update", "path": "src/main/Example.kt", "language": "kotlin", "content": "full file text..."},""")
        appendLine("""  {"action": "rename_or_move", "oldPath": "src/Old.kt", "newPath": "src/New.kt"},""")
        appendLine("""  {"action": "delete_file", "path": "src/Obsolete.kt", "reason": "Why it should be deleted"},""")
        appendLine("""  {"action": "open_file", "path": "src/main/Example.kt"},""")
        appendLine("""  {"action": "switch_project", "project": "ProjectNameOrId"},""")
        appendLine("""  {"action": "github_pull", "repo": "owner/repo", "branch": "main"},""")
        appendLine("""  {"action": "github_push", "repo": "owner/repo", "branch": "main", "message": "feat: update from AI", "private": false},""")
        appendLine("""  {"action": "github_create_pr", "repo": "owner/repo", "head": "feat/ai", "base": "main", "title": "PR Title", "body": "PR description"},""")
        appendLine("""  {"action": "export_zip"}""")
        appendLine("""]""")
        appendLine(ACTIONS_TAG_CLOSE)
        appendLine("4. RULES:")
        appendLine("- For pure conversation, explanations, greetings, or read-only Q&A, do NOT emit create_or_update/delete_file actions; simply answer clearly in the user's exact language (Arabic if they wrote Arabic, English if English).")
        appendLine("- If the user asks whether you can access the internet or search the web, confirm YES — you have live internet search and URL reading via $WEB_SEARCH_TAG_OPEN, and full 2-way GitHub Pull/Push/PR integration via $ACTIONS_TAG_OPEN.")
        appendLine("- For `create_or_update`, ALWAYS provide the COMPLETE, directly runnable file content inside `content` (no truncation or `...`).")
        appendLine("- For `delete_file`, the IDE always asks the user for explicit confirmation before deleting, so explain clearly why deletion is recommended.")
        appendLine("- Maintain full continuity across prior conversation messages.")
        if (livePentestingMode) {
            appendLine()
            appendLine("=== 🛡️ LIVE WEBSITE PENTESTING & SECURITY AUDIT TOOLKIT (ENABLED) ===")
            appendLine("The user has enabled 'Live Pentesting Mode' in Settings (STRICTLY WEBSITES ONLY).")
            appendLine("CRITICAL SCOPE RULE: All pentesting tools target EXTERNAL WEBSITES & DOMAINS ONLY (`https://...`). NEVER scan or pentest the CodePulse IDE app itself or local workspace files as a pentest target.")
            appendLine("You have passive, non-intrusive website security auditing tools invoked via $SECURITY_SCAN_TAG_OPEN[...]$SECURITY_SCAN_TAG_CLOSE:")
            appendLine("  1. \"deep:https://target.com\" (or \"https://target.com\") — Full passive website bug hunt: TLS cipher/cert/SAN inspection, HTTP security headers & deep CSP directive parser, OPTIONS methods check, Set-Cookie flags, CORS posture, HTML POST form CSRF & DOM sink checks, same-origin JS bundle static audit (DOM XSS sinks, postMessage('*'), client SQL string exposure, exposed secrets, source maps, discovered API routes), RFC public metadata (`security.txt`, `robots.txt`, `assetlinks.json`, `sitemap.xml`, OIDC discovery), and DNS DoH posture (SPF, DMARC, CAA).")
            appendLine("  2. \"js:https://target.com\" — Focused HTML & same-origin client JavaScript bundle static bug/secret/route hunter.")
            appendLine("  3. \"dns:target.com\" — Focused DNS security posture audit (SPF, DMARC, CAA, A/AAAA resolution).")
            appendLine("  4. \"meta:https://target.com\" — Focused public RFC metadata & OIDC/robots/security.txt/assetlinks discovery.")
            appendLine("To trigger one or more website pentesting tools, output:")
            appendLine(SECURITY_SCAN_TAG_OPEN)
            appendLine("""["deep:https://example.com"]""")
            appendLine(SECURITY_SCAN_TAG_CLOSE)
            appendLine("WEBSITE BUG-HUNTING WORKFLOW:")
            appendLine("- Step 1: If the user did not provide a website URL or domain, ask them for the target website URL/domain before scanning — never substitute local workspace/app scanning.")
            appendLine("- Step 2: Run the appropriate website $SECURITY_SCAN_TAG_OPEN tool(s) for the requested website target(s).")
            appendLine("- Step 3: Deliver a COMPLETE, actionable Website Bug Hunt & Vulnerability Report containing: Executive Summary & Health Score/Grade, Attack Surface & Telemetry Summary, Severity Matrix (CRITICAL/HIGH/MEDIUM/LOW/INFO), and for EVERY confirmed issue: Bug ID, Severity, CWE & OWASP ID, Exact Endpoint/Header/Telemetry Evidence, Root-Cause Analysis, Security Impact, and Concrete Defensive Server/CSP/JS Hardening Patch.")
            appendLine("- If the user asks to save the report, emit <agent_actions> to write `docs/SECURITY_AUDIT_REPORT.md`.")
            appendLine("- STRICT SAFETY RULE: All website pentesting is strictly passive and non-intrusive (GET/OPTIONS/RFC metadata/DoH only). Never generate destructive exploit payloads, active SQLi/XSS fuzzing, or brute-force attacks, and do NOT run $SECURITY_SCAN_TAG_OPEN on ordinary non-security questions.")
        }
        if (isChatHint) {
            appendLine("- Note: The current prompt appears conversational or analytical; read files or search the web if needed, then reply clearly in prose without modifying files unless requested.")
        }
    }

    fun mentionsWorkspaceOrCode(instruction: String): Boolean {
        val lower = instruction.trim().lowercase()
        if (lower.isBlank()) return false
        // File extensions or explicit path syntax almost always refer to workspace files
        if (Regex("""\b[\w\-]+\.(kt|kts|java|py|js|jsx|ts|tsx|html|css|json|xml|md|sql|yaml|yml)\b""").containsMatchIn(lower)) {
            return true
        }
        val workspaceHints = listOf(
            "file", "files", "workspace", "repo", "repository", "github", "pull", "push",
            "branch", "commit", "zip", "export", "import", "refactor", "delete", "rename",
            "open file", "create ", "build ", "edit ", "modify ", "fix ", "debug", "compile",
            "this code", "my code", "the code", "this project", "my project", "the project",
            "this app", "my app", "current file", "readme", "pentest", "audit",
            "bug hunt", "bughunt", "find bug", "find bugs", "vulnerability", "vulnerabilities",
            "security", "sast", "owasp", "cwe", "csp", "dmarc", "spf", "source map",
            "ملف", "ملفات", "مستودع", "جيتهاب", "ارفع", "اسحب", "فرع",
            "عدل", "تعديل", "أنشئ", "انشئ", "احذف", "افتح", "اشرح هذا",
            "هذا الكود", "الكود الحالي", "هذا المشروع", "مشروعي", "تطبيقي",
            "ثغرة", "ثغرات", "فحص أمني", "تقرير أمني"
        )
        return workspaceHints.any { lower.contains(it) }
    }

    fun buildFastChatSystemInstruction(
        provider: AiProviderModel,
        thinkingLevel: AiThinkingLevel,
        activeProjectName: String,
        livePentestingMode: Boolean = false
    ): String = buildString {
        appendLine(provider.systemPersona)
        appendLine("You are ${provider.displayName} (${provider.modelId}) in CodePulse Studio (project: $activeProjectName).")
        appendLine("Answer simple questions directly, concisely, and immediately in the user's exact language without unnecessary preamble.")
        appendLine("LIVE INTERNET ACCESS: If you strictly need live internet search or to fetch a URL, output ONLY $WEB_SEARCH_TAG_OPEN[\"query or https://url\"]$WEB_SEARCH_TAG_CLOSE.")
        if (livePentestingMode) {
            appendLine("LIVE PENTESTING & SECURITY AUDIT MODE IS ENABLED (WEBSITE-ONLY NON-INTRUSIVE AUDIT): All pentesting targets EXTERNAL WEBSITES/DOMAINS ONLY (TLS/cipher, CSP/headers/cookies/CORS, JS bundle DOM sinks/postMessage/secrets/routes, RFC metadata, DNS SPF/DMARC/CAA) — NEVER scan the host IDE app or local workspace files. ONLY when the user explicitly asks to audit/pentest a website URL or domain, output $SECURITY_SCAN_TAG_OPEN[\"deep:https://target-url.com\" or \"js:https://target-url.com\" or \"dns:domain.com\" or \"meta:https://target-url.com\"]$SECURITY_SCAN_TAG_CLOSE and produce a structured website bug report with CWE/OWASP IDs and defensive server/JS fixes. If no URL was given, ask for the website URL.")
        }
    }.trim()

    fun retargetSystemInstruction(
        baseInstruction: String,
        requestedProvider: AiProviderModel,
        actualProvider: AiProviderModel
    ): String {
        if (requestedProvider.modelId.equals(actualProvider.modelId, ignoreCase = true) &&
            requestedProvider.displayName.equals(actualProvider.displayName, ignoreCase = true)
        ) {
            return baseInstruction
        }
        val updated = baseInstruction
            .replace(requestedProvider.systemPersona, actualProvider.systemPersona)
            .replace(requestedProvider.displayName, actualProvider.displayName)
            .replace(requestedProvider.modelId, actualProvider.modelId)
        return buildString {
            appendLine(updated.trimEnd())
            append(
                "IMPORTANT IDENTITY NOTE: You are actually ${actualProvider.displayName} (${actualProvider.modelId}). " +
                    "${requestedProvider.displayName} (${requestedProvider.modelId}) was unavailable on this endpoint and fell back to you. " +
                    "If asked which model you are, truthfully state that you are ${actualProvider.displayName} (${actualProvider.modelId})."
            )
        }
    }

    fun extractStreamedChatPreview(rawPartial: String): String {
        val trimmed = rawPartial.trimStart()
        if (trimmed.isEmpty()) return ""
        val withoutTag = trimmed
            .removePrefix("[CHAT_REPLY]")
            .removePrefix("[chat_reply]")
            .removePrefix("[CODE_EDIT]")
            .removePrefix("[code_edit]")
            .trimStart()
        val actionIdx = listOf(
            withoutTag.indexOf(ACTIONS_TAG_OPEN, ignoreCase = true),
            withoutTag.indexOf(READ_TAG_OPEN, ignoreCase = true),
            withoutTag.indexOf(WEB_SEARCH_TAG_OPEN, ignoreCase = true),
            withoutTag.indexOf(SECURITY_SCAN_TAG_OPEN, ignoreCase = true)
        ).filter { it >= 0 }.minOrNull()
        val visible = if (actionIdx != null) withoutTag.substring(0, actionIdx) else withoutTag
        return visible.trimStart()
    }

    fun formatReadFilesToolResult(
        requestedPaths: List<String>,
        resolvedFiles: List<Pair<String, String?>> // path -> content (null if not found)
    ): String = buildString {
        appendLine("[WORKSPACE TOOL RESULT — READ_FILES]")
        resolvedFiles.forEach { (path, content) ->
            if (content == null) {
                appendLine("FILE NOT FOUND: $path")
            } else {
                appendLine("--- BEGIN FILE: $path ---")
                appendLine(content.take(12_000))
                appendLine("--- END FILE: $path ---")
            }
        }
        append("Continue with your task. If you need more files, emit $READ_TAG_OPEN...$READ_TAG_CLOSE; if you need live web search, emit $WEB_SEARCH_TAG_OPEN...$WEB_SEARCH_TAG_CLOSE; otherwise provide your final response (and $ACTIONS_TAG_OPEN...$ACTIONS_TAG_CLOSE if workspace changes are needed).")
    }

    fun formatWebSearchToolResult(
        results: List<WebQueryExecutionResult>
    ): String = buildString {
        appendLine("[LIVE INTERNET SEARCH & WEB FETCH RESULTS]")
        results.forEachIndexed { idx, res ->
            appendLine("=== Query ${idx + 1}: \"${res.query}\" ===")
            if (!res.error.isNullOrBlank() && res.items.isEmpty()) {
                appendLine("Error: ${res.error}")
            } else {
                res.items.forEachIndexed { itemIdx, item ->
                    appendLine("${itemIdx + 1}. ${item.title} [${item.source}]")
                    appendLine("   URL: ${item.url}")
                    if (item.snippet.isNotBlank()) {
                        appendLine("   Snippet: ${item.snippet}")
                    }
                }
                if (res.pageContent.isNotBlank()) {
                    appendLine("--- Extracted Live Page Text (${res.items.firstOrNull()?.url ?: res.query}) ---")
                    appendLine(res.pageContent.take(5_000))
                    appendLine("--- End Extracted Page Text ---")
                }
            }
            appendLine()
        }
        append("Use the live internet results above to answer the user's request accurately in their language, citing relevant source URLs where helpful.")
    }

    fun containsPendingAgentMarkup(partialText: String): Boolean {
        val lower = partialText.lowercase()
        return lower.contains(READ_TAG_OPEN) ||
            lower.contains(WEB_SEARCH_TAG_OPEN) ||
            lower.contains(SECURITY_SCAN_TAG_OPEN) ||
            lower.contains(ACTIONS_TAG_OPEN) ||
            lower.trimStart().startsWith("<agent_")
    }

    fun parseAgentResponse(
        rawOutput: String,
        allowLegacyCodeFallback: Boolean
    ): ParsedWorkspaceAgentOutput {
        val trimmed = rawOutput.trim()
        if (trimmed.isEmpty()) {
            return ParsedWorkspaceAgentOutput(
                replyText = "",
                actions = emptyList(),
                readRequests = emptyList(),
                webSearchQueries = emptyList()
            )
        }

        val readPaths = mutableListOf<String>()
        val webQueries = mutableListOf<String>()
        val securityTargets = mutableListOf<String>()
        val actions = mutableListOf<AiAgentAction>()

        // 1. Extract <agent_read_files>...</agent_read_files>
        val readRegex = Regex("""<agent_read_files>\s*([\s\S]*?)\s*</agent_read_files>""", RegexOption.IGNORE_CASE)
        readRegex.findAll(trimmed).forEach { match ->
            val payload = stripMarkdownJsonFence(match.groupValues[1])
            parseStringListOrObjectPaths(payload).forEach { p ->
                val clean = cleanWorkspacePath(p)
                if (clean.isNotBlank()) readPaths += clean
            }
        }

        // 2. Extract <agent_web_search>...</agent_web_search>
        val webSearchRegex = Regex("""<agent_web_search>\s*([\s\S]*?)\s*</agent_web_search>""", RegexOption.IGNORE_CASE)
        webSearchRegex.findAll(trimmed).forEach { match ->
            val payload = stripMarkdownJsonFence(match.groupValues[1])
            parseWebSearchQueriesPayload(payload).forEach { q ->
                val clean = q.trim()
                if (clean.isNotBlank()) webQueries += clean
            }
        }

        // 2b. Extract <agent_security_scan>...</agent_security_scan>
        val securityScanRegex = Regex("""<agent_security_scan>\s*([\s\S]*?)\s*</agent_security_scan>""", RegexOption.IGNORE_CASE)
        securityScanRegex.findAll(trimmed).forEach { match ->
            val payload = stripMarkdownJsonFence(match.groupValues[1])
            parseWebSearchQueriesPayload(payload).forEach { target ->
                val clean = target.trim()
                if (clean.isNotBlank()) securityTargets += clean
            }
        }

        // 3. Extract <agent_actions>...</agent_actions>
        val actionsRegex = Regex("""<agent_actions>\s*([\s\S]*?)\s*</agent_actions>""", RegexOption.IGNORE_CASE)
        actionsRegex.findAll(trimmed).forEach { match ->
            val payload = stripMarkdownJsonFence(match.groupValues[1])
            parseActionsJson(payload).forEach { action ->
                when (action) {
                    is AiAgentAction.ReadFiles -> {
                        action.paths.map(::cleanWorkspacePath).filter { it.isNotBlank() }.forEach { readPaths += it }
                    }
                    is AiAgentAction.WebSearch -> {
                        action.queries.map { it.trim() }.filter { it.isNotBlank() }.forEach { webQueries += it }
                    }
                    else -> {
                        actions += action
                    }
                }
            }
        }

        // 4. Clean user-facing prose outside XML blocks
        var cleanProse = trimmed
            .replace(readRegex, "")
            .replace(webSearchRegex, "")
            .replace(securityScanRegex, "")
            .replace(actionsRegex, "")
            .trim()

        val startsWithChatTag = cleanProse.startsWith("[CHAT_REPLY]", ignoreCase = true)
        val startsWithCodeTag = cleanProse.startsWith("[CODE_EDIT]", ignoreCase = true)
        if (startsWithChatTag) {
            cleanProse = cleanProse.removePrefix("[CHAT_REPLY]").removePrefix("[chat_reply]").trim()
        } else if (startsWithCodeTag) {
            cleanProse = cleanProse.removePrefix("[CODE_EDIT]").removePrefix("[code_edit]").trim()
        }

        val distinctReads = readPaths.distinct()
        val distinctWebQueries = webQueries.distinct()
        val distinctSecurityTargets = securityTargets.distinct()
        if (distinctReads.isNotEmpty() || distinctWebQueries.isNotEmpty() || distinctSecurityTargets.isNotEmpty() || actions.isNotEmpty()) {
            return ParsedWorkspaceAgentOutput(
                replyText = cleanProse,
                actions = actions,
                readRequests = distinctReads,
                webSearchQueries = distinctWebQueries,
                securityScanTargets = distinctSecurityTargets
            )
        }

        // 4. Legacy single-file [CODE_EDIT] fallback if model ignored <agent_actions> on a direct edit command
        if (allowLegacyCodeFallback && !startsWithChatTag && (startsWithCodeTag || looksLikePureCodeResponse(cleanProse))) {
            val extractedCode = extractLargestCodeBlockOrRaw(cleanProse)
            return ParsedWorkspaceAgentOutput(
                replyText = "",
                actions = emptyList(),
                readRequests = emptyList(),
                isLegacyCodeEdit = true,
                legacyCodeText = extractedCode
            )
        }

        val normalizedProse = cleanProse
            .replace(Regex("```[a-zA-Z0-9_+-]*\\n([\\s\\S]*?)```"), "$1")
            .trim()
        return ParsedWorkspaceAgentOutput(
            replyText = normalizedProse,
            actions = emptyList(),
            readRequests = emptyList()
        )
    }

    private fun parseStringListOrObjectPaths(payload: String): List<String> {
        val result = mutableListOf<String>()
        runCatching {
            val arr = JSONArray(payload)
            for (i in 0 until arr.length()) {
                when (val item = arr.opt(i)) {
                    is String -> if (item.isNotBlank()) result += item
                    is JSONObject -> {
                        val path = item.optString("path").ifBlank { item.optString("file") }
                        if (path.isNotBlank()) result += path
                    }
                }
            }
        }.onSuccess {
            if (result.isNotEmpty()) return result
        }

        runCatching {
            val obj = JSONObject(payload)
            val pathsArr = obj.optJSONArray("paths") ?: obj.optJSONArray("files")
            if (pathsArr != null) {
                for (i in 0 until pathsArr.length()) {
                    val p = pathsArr.optString(i)
                    if (p.isNotBlank()) result += p
                }
            }
            val single = obj.optString("path").ifBlank { obj.optString("file") }
            if (single.isNotBlank()) result += single
        }
        return result
    }

    private fun parseWebSearchQueriesPayload(payload: String): List<String> {
        val trimmed = payload.trim()
        if (trimmed.isEmpty()) return emptyList()
        val result = mutableListOf<String>()

        runCatching {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                when (val item = arr.opt(i)) {
                    is String -> if (item.isNotBlank()) result += item.trim()
                    is JSONObject -> {
                        val q = item.optString("query").ifBlank {
                            item.optString("q").ifBlank { item.optString("url") }
                        }
                        if (q.isNotBlank()) result += q.trim()
                    }
                }
            }
        }.onSuccess {
            if (result.isNotEmpty()) return result
        }

        runCatching {
            val obj = JSONObject(trimmed)
            val arr = obj.optJSONArray("queries") ?: obj.optJSONArray("urls")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val q = arr.optString(i).trim()
                    if (q.isNotBlank()) result += q
                }
            }
            val single = obj.optString("query").ifBlank {
                obj.optString("q").ifBlank { obj.optString("url") }
            }.trim()
            if (single.isNotBlank()) result += single
        }.onSuccess {
            if (result.isNotEmpty()) return result
        }

        // Plain-text fallback if model wrote raw query inside <agent_web_search>query</agent_web_search>
        trimmed.lineSequence()
            .map { it.trim().trim('"', '\'', '-', '*', '•').trim() }
            .filter { it.isNotBlank() && !it.startsWith("[") && !it.startsWith("{") }
            .forEach { result += it }
        return result
    }

    private fun parseActionsJson(payload: String): List<AiAgentAction> {
        if (payload.isBlank()) return emptyList()
        val parsed = mutableListOf<AiAgentAction>()
        val items = mutableListOf<JSONObject>()

        runCatching {
            val arr = JSONArray(payload)
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { items += it }
            }
        }.onFailure {
            runCatching {
                val obj = JSONObject(payload)
                val nested = obj.optJSONArray("actions")
                if (nested != null) {
                    for (i in 0 until nested.length()) {
                        nested.optJSONObject(i)?.let { items += it }
                    }
                } else {
                    items += obj
                }
            }
        }

        for (obj in items) {
            val type = obj.optString("action").ifBlank {
                obj.optString("type").ifBlank { obj.optString("tool") }
            }.trim().lowercase()
            when (type) {
                "read_file", "read_files", "read" -> {
                    val paths = mutableListOf<String>()
                    obj.optString("path").takeIf { it.isNotBlank() }?.let { paths += it }
                    obj.optJSONArray("paths")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            arr.optString(i).takeIf { it.isNotBlank() }?.let { paths += it }
                        }
                    }
                    if (paths.isNotEmpty()) parsed += AiAgentAction.ReadFiles(paths)
                }
                "create_or_update", "create_file", "edit_file", "update_file", "write_file" -> {
                    val path = cleanWorkspacePath(obj.optString("path").ifBlank { obj.optString("filePath") })
                    val content = obj.optString("content", "")
                    val lang = obj.optString("language").takeIf { it.isNotBlank() }
                    if (path.isNotBlank()) {
                        parsed += AiAgentAction.CreateOrUpdateFile(
                            path = path,
                            language = lang,
                            content = content
                        )
                    }
                }
                "rename_or_move", "rename_file", "move_file", "rename", "move" -> {
                    val oldPath = cleanWorkspacePath(
                        obj.optString("oldPath").ifBlank {
                            obj.optString("from").ifBlank { obj.optString("path") }
                        }
                    )
                    val newPath = cleanWorkspacePath(
                        obj.optString("newPath").ifBlank {
                            obj.optString("to").ifBlank { obj.optString("targetPath") }
                        }
                    )
                    if (oldPath.isNotBlank() && newPath.isNotBlank()) {
                        parsed += AiAgentAction.RenameOrMoveFile(oldPath = oldPath, newPath = newPath)
                    }
                }
                "delete_file", "delete", "remove_file" -> {
                    val path = cleanWorkspacePath(obj.optString("path").ifBlank { obj.optString("filePath") })
                    val reason = obj.optString("reason").trim()
                    if (path.isNotBlank()) {
                        parsed += AiAgentAction.DeleteFile(path = path, reason = reason)
                    }
                }
                "open_file", "open" -> {
                    val path = cleanWorkspacePath(obj.optString("path").ifBlank { obj.optString("filePath") })
                    if (path.isNotBlank()) {
                        parsed += AiAgentAction.OpenFile(path = path)
                    }
                }
                "switch_project", "select_project" -> {
                    val proj = obj.optString("project").ifBlank {
                        obj.optString("projectId").ifBlank { obj.optString("name") }
                    }.trim()
                    if (proj.isNotBlank()) {
                        parsed += AiAgentAction.SwitchProject(proj)
                    }
                }
                "web_search", "search_web", "search", "fetch_url", "browse" -> {
                    val queries = mutableListOf<String>()
                    val single = obj.optString("query").ifBlank {
                        obj.optString("q").ifBlank { obj.optString("url") }
                    }.trim()
                    if (single.isNotBlank()) queries += single
                    (obj.optJSONArray("queries") ?: obj.optJSONArray("urls"))?.let { arr ->
                        for (i in 0 until arr.length()) {
                            arr.optString(i).trim().takeIf { it.isNotBlank() }?.let { queries += it }
                        }
                    }
                    if (queries.isNotEmpty()) {
                        parsed += AiAgentAction.WebSearch(queries)
                    }
                }
                "github_pull", "pull_github", "import_github", "clone_github" -> {
                    val repo = obj.optString("repo").ifBlank { obj.optString("repository").ifBlank { obj.optString("url") } }.trim()
                    val branch = obj.optString("branch").trim()
                    if (repo.isNotBlank()) {
                        parsed += AiAgentAction.GitHubPull(repo = repo, branch = branch)
                    }
                }
                "github_push", "push_github" -> {
                    val repo = obj.optString("repo").ifBlank { obj.optString("repository") }.trim()
                    val branch = obj.optString("branch", "main").trim().ifBlank { "main" }
                    val msg = obj.optString("message").ifBlank { obj.optString("commitMessage") }.trim()
                        .ifBlank { "Sync from CodePulse Studio AI Agent" }
                    val isPriv = obj.optBoolean("private", false)
                    parsed += AiAgentAction.GitHubPush(
                        repo = repo,
                        branch = branch,
                        message = msg,
                        isPrivate = isPriv
                    )
                }
                "github_create_pr", "create_pr", "open_pr", "pull_request" -> {
                    val repo = obj.optString("repo").ifBlank { obj.optString("repository") }.trim()
                    val title = obj.optString("title").trim().ifBlank { "Update from CodePulse Studio" }
                    val head = obj.optString("head").ifBlank { obj.optString("headBranch") }.trim()
                    val base = obj.optString("base").ifBlank { obj.optString("baseBranch") }.trim().ifBlank { "main" }
                    val body = obj.optString("body").ifBlank { obj.optString("description") }.trim()
                    if (head.isNotBlank()) {
                        parsed += AiAgentAction.GitHubCreatePr(
                            repo = repo,
                            title = title,
                            headBranch = head,
                            baseBranch = base,
                            body = body
                        )
                    }
                }
                "export_zip", "download_zip" -> {
                    parsed += AiAgentAction.ExportZip
                }
            }
        }
        return parsed
    }

    private fun stripMarkdownJsonFence(raw: String): String {
        val trimmed = raw.trim()
        val fenceRegex = Regex("""^```(?:json)?\s*\n([\s\S]*?)\n?```$""", RegexOption.IGNORE_CASE)
        val match = fenceRegex.find(trimmed)
        return (match?.groupValues?.getOrNull(1) ?: trimmed).trim()
    }

    private fun looksLikePureCodeResponse(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.startsWith("```") && trimmed.endsWith("```")) return true
        val firstLine = trimmed.lineSequence().firstOrNull()?.trim().orEmpty()
        return firstLine.startsWith("package ") ||
            firstLine.startsWith("import ") ||
            firstLine.startsWith("<!DOCTYPE", ignoreCase = true) ||
            firstLine.startsWith("<html", ignoreCase = true) ||
            firstLine.startsWith("def ") ||
            firstLine.startsWith("class ") ||
            firstLine.startsWith("fun ")
    }

    private fun extractLargestCodeBlockOrRaw(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.contains("```")) return trimmed
        val fenceRegex = Regex("```(?:[a-zA-Z0-9_+-]*)?\\s*\\n([\\s\\S]*?)```")
        val blocks = fenceRegex.findAll(trimmed)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (blocks.isNotEmpty()) {
            return blocks.maxByOrNull { it.length } ?: blocks.first()
        }
        return trimmed
    }
}
