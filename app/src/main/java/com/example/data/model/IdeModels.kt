package com.example.data.model

import androidx.compose.ui.graphics.Color
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@IgnoreExtraProperties
data class UserSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Developer",
    val themeId: String = "obsidian_dark",
    val fontSizeSp: Long = 13L,
    val tabSize: Long = 2L,
    val autoCompleteEnabled: Boolean = true,
    val wordWrap: Boolean = false,
    val showMinimap: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class Project(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    val name: String = "",
    val description: String = "",
    val branch: String = "main",
    val language: String = "Kotlin",
    val shareCode: String = "",
    val memberUids: List<String> = emptyList(),
    val collaboratorSummary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val hasPendingWrites: Boolean = false
)

@IgnoreExtraProperties
data class CodeFile(
    @DocumentId val id: String = "",
    val projectId: String = "",
    val path: String = "",
    val name: String = "",
    val content: String = "",
    val language: String = "kotlin",
    val cursorLine: Long = 1L,
    val cursorColumn: Long = 1L,
    val lastModifiedByUid: String = "",
    val lastModifiedByName: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val hasPendingWrites: Boolean = false
)

@IgnoreExtraProperties
data class CommitRecord(
    @DocumentId val id: String = "",
    val projectId: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val branch: String = "main",
    val commitHash: String = "",
    val message: String = "",
    val summary: String = "",
    val snapshotContent: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CollabEvent(
    @DocumentId val id: String = "",
    val projectId: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val eventType: String = "comment",
    val activeFile: String = "",
    val lineNumber: Long = 1L,
    val message: String = "",
    val status: String = "open",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CodeSnippet(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val prefix: String = "",
    val language: String = "kotlin",
    val category: String = "General",
    val description: String = "",
    val code: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val isBuiltIn: Boolean = false
)

enum class BottomPanelTab(val label: String) {
    PROBLEMS("PROBLEMS"),
    OUTPUT("OUTPUT"),
    DEBUG_CONSOLE("DEBUG CONSOLE"),
    TERMINAL("TERMINAL")
}

data class IdeProblem(
    val id: String,
    val fileId: String,
    val fileName: String,
    val filePath: String,
    val line: Int,
    val column: Int,
    val severity: String, // "error", "warning", "info"
    val message: String,
    val code: String,
    val cweId: String = "",
    val owaspCategory: String = "",
    val fixSuggestion: String = "",
    val quickFixCode: String = "",
    val source: String = "Diagnostics"
)

data class TerminalEntry(
    val id: String,
    val prompt: String,
    val command: String,
    val output: String,
    val isError: Boolean = false
)

data class CodeSymbol(
    val name: String,
    val kind: String, // "class", "function", "property", "interface"
    val line: Int,
    val signature: String
)

data class SearchMatchResult(
    val file: CodeFile,
    val line: Int,
    val column: Int,
    val linePreview: String
)

data class VsCodeExtension(
    val id: String,
    val name: String,
    val publisher: String,
    val version: String,
    val downloads: String,
    val rating: String,
    val description: String,
    val category: String,
    val badge: String
)

data class CommandPaletteItem(
    val id: String,
    val category: String,
    val title: String,
    val shortcut: String
)

object BuiltInExtensions {
    val catalog: List<VsCodeExtension> = listOf(
        VsCodeExtension(
            id = "google.gemini-code-assist",
            name = "Gemini Code Assist + Copilot",
            publisher = "Google Cloud",
            version = "v2.18.0",
            downloads = "8.4M",
            rating = "4.9",
            description = "AI-powered inline ghost completions, streaming code generation, and refactoring powered by Gemini.",
            category = "AI & Intelligence",
            badge = "AI"
        ),
        VsCodeExtension(
            id = "fwcd.kotlin",
            name = "Kotlin Language Server",
            publisher = "fwcd",
            version = "v0.2.36",
            downloads = "3.1M",
            rating = "4.8",
            description = "Smart code completion, diagnostics, symbol outline, and syntax highlighting for Kotlin.",
            category = "Programming Languages",
            badge = "KT"
        ),
        VsCodeExtension(
            id = "ms-vscode.vscode-typescript-next",
            name = "TypeScript and JavaScript Nightly",
            publisher = "Microsoft",
            version = "v5.8.2",
            downloads = "19.2M",
            rating = "4.9",
            description = "Rich TypeScript/JavaScript IntelliSense, semantic diagnostics, and quick fixes.",
            category = "Programming Languages",
            badge = "TS"
        ),
        VsCodeExtension(
            id = "ms-python.python",
            name = "Python IntelliSense (Pylance)",
            publisher = "Microsoft",
            version = "v2026.4.0",
            downloads = "112M",
            rating = "4.9",
            description = " Python language support with linting, debugging, test runner, and type checking.",
            category = "Programming Languages",
            badge = "PY"
        ),
        VsCodeExtension(
            id = "rust-lang.rust-analyzer",
            name = "rust-analyzer",
            publisher = "rust-lang",
            version = "v0.4.2180",
            downloads = "6.7M",
            rating = "4.9",
            description = "Fast modular compiler frontend and IDE support for the Rust programming language.",
            category = "Programming Languages",
            badge = "RS"
        ),
        VsCodeExtension(
            id = "eamodio.gitlens",
            name = "GitLens — Git Supercharged",
            publisher = "GitKraken",
            version = "v15.6.1",
            downloads = "34.5M",
            rating = "4.8",
            description = "Visualize code authorship, side-by-side commit diffs, branch history, and snapshot restores.",
            category = "SCM Providers",
            badge = "GIT"
        ),
        VsCodeExtension(
            id = "ms-vsliveshare.vsliveshare",
            name = "Live Share Real-Time Collab",
            publisher = "Microsoft",
            version = "v1.0.5918",
            downloads = "16.1M",
            rating = "4.7",
            description = "Real-time collaborative development, shared team review stream, and presence sync.",
            category = "Collaboration",
            badge = "LIVE"
        ),
        VsCodeExtension(
            id = "esbenp.prettier-vscode",
            name = "Prettier - Code Formatter",
            publisher = "Prettier",
            version = "v11.0.0",
            downloads = "48.9M",
            rating = "4.8",
            description = "Enforces consistent indentation, bracket spacing, and line wrapping across workspace files.",
            category = "Formatters",
            badge = "FMT"
        )
    )
}

private val SYMBOL_CLASS_REGEX = Regex("^\\s*(?:data\\s+|sealed\\s+|abstract\\s+|export\\s+)?(class|interface|object|enum|struct|impl)\\s+([A-Za-z0-9_]+)")
private val SYMBOL_FUN_REGEX = Regex("^\\s*(?:suspend\\s+|private\\s+|public\\s+|override\\s+|async\\s+|export\\s+)?(fun|def|function|fn)\\s+([A-Za-z0-9_]+)\\s*\\(([^)\\n]{0,120})\\)")
private val SYMBOL_PROP_REGEX = Regex("^\\s*(?:private\\s+|public\\s+|const\\s+)?(val|var|const|let)\\s+([A-Za-z0-9_]+)")

fun extractFileSymbols(content: String): List<CodeSymbol> {
    if (content.isBlank()) return emptyList()
    val symbols = mutableListOf<CodeSymbol>()
    var idx = 0
    for (line in content.lineSequence()) {
        if (idx >= 1_000 || symbols.size >= 200) break
        val lineNum = idx + 1
        idx++
        if (line.isBlank() || line.length > 300) continue

        val classMatch = SYMBOL_CLASS_REGEX.find(line)
        if (classMatch != null) {
            val kindKeyword = classMatch.groupValues[1]
            val name = classMatch.groupValues[2]
            symbols.add(
                CodeSymbol(
                    name = name,
                    kind = if (kindKeyword == "interface") "interface" else "class",
                    line = lineNum,
                    signature = "$kindKeyword $name"
                )
            )
            continue
        }
        val funMatch = SYMBOL_FUN_REGEX.find(line)
        if (funMatch != null) {
            val name = funMatch.groupValues[2]
            val params = funMatch.groupValues[3].take(28)
            symbols.add(
                CodeSymbol(
                    name = "$name($params)",
                    kind = "function",
                    line = lineNum,
                    signature = "Ln $lineNum"
                )
            )
            continue
        }
        val propMatch = SYMBOL_PROP_REGEX.find(line)
        if (propMatch != null && !line.trimStart().startsWith("//")) {
            val name = propMatch.groupValues[2]
            symbols.add(
                CodeSymbol(
                    name = name,
                    kind = "property",
                    line = lineNum,
                    signature = "Ln $lineNum"
                )
            )
        }
    }
    return symbols
}

fun analyzeWorkspaceProblems(
    files: List<CodeFile>,
    activeFileId: String?,
    activeBuffer: String
): List<IdeProblem> {
    if (files.isEmpty()) return emptyList()
    val problems = mutableListOf<IdeProblem>()
    for (file in files.take(40)) {
        if (problems.size >= 200) break
        val content = if (file.id == activeFileId) activeBuffer else file.content
        if (content.isEmpty()) continue
        var openBraces = 0
        var openParens = 0
        var lineCount = 0

        for (line in content.lineSequence()) {
            if (lineCount >= 1_500 || problems.size >= 200) break
            lineCount++
            val lineNum = lineCount

            for (ch in line) {
                when (ch) {
                    '{' -> openBraces++
                    '}' -> openBraces--
                    '(' -> openParens++
                    ')' -> openParens--
                }
            }

            if (line.contains("TODO", ignoreCase = false) || line.contains("FIXME", ignoreCase = false)) {
                problems.add(
                    IdeProblem(
                        id = "${file.id}_todo_$lineNum",
                        fileId = file.id,
                        fileName = file.name,
                        filePath = file.path,
                        line = lineNum,
                        column = (line.indexOf("TODO").takeIf { it >= 0 } ?: line.indexOf("FIXME").coerceAtLeast(0)) + 1,
                        severity = "info",
                        message = "Pending developer task marker: ${line.trim().take(60)}",
                        code = " IDE0042"
                    )
                )
            }
            if (line.length > 120 && problems.size < 200) {
                problems.add(
                    IdeProblem(
                        id = "${file.id}_len_$lineNum",
                        fileId = file.id,
                        fileName = file.name,
                        filePath = file.path,
                        line = lineNum,
                        column = 121,
                        severity = "warning",
                        message = "Line exceeds 120 characters (${line.length} chars)",
                        code = "max-line-length"
                    )
                )
            }
            if (problems.size < 200 && (line.contains("catch (e: Exception) {}") || line.contains("except Exception: pass"))) {
                problems.add(
                    IdeProblem(
                        id = "${file.id}_empty_catch_$lineNum",
                        fileId = file.id,
                        fileName = file.name,
                        filePath = file.path,
                        line = lineNum,
                        column = 1,
                        severity = "warning",
                        message = "Empty exception catch block swallows runtime failures",
                        code = "no-empty-catch",
                        cweId = "CWE-390",
                        fixSuggestion = "Log the exception with context or rethrow CancellationException / fatal errors instead of leaving the catch block empty."
                    )
                )
            }
        }

        if (openBraces != 0 && problems.size < 200) {
            problems.add(
                IdeProblem(
                    id = "${file.id}_brace_mismatch",
                    fileId = file.id,
                    fileName = file.name,
                    filePath = file.path,
                    line = lineCount.coerceAtLeast(1),
                    column = 1,
                    severity = "error",
                    message = if (openBraces > 0) {
                        "Unclosed curly brace '{' detected ($openBraces unclosed)"
                    } else {
                        "Unexpected closing curly brace '}' detected"
                    },
                    code = "SYNTAX-101"
                )
            )
        }
        if (openParens != 0 && problems.size < 200) {
            problems.add(
                IdeProblem(
                    id = "${file.id}_paren_mismatch",
                    fileId = file.id,
                    fileName = file.name,
                    filePath = file.path,
                    line = lineCount.coerceAtLeast(1),
                    column = 1,
                    severity = "error",
                    message = "Unbalanced parentheses '(' and ')' in ${file.name}",
                    code = "SYNTAX-102"
                )
            )
        }
    }
    return problems.sortedWith(
        compareBy<IdeProblem> {
            when (it.severity) {
                "error" -> 0
                "warning" -> 1
                else -> 2
            }
        }.thenBy { it.fileName }.thenBy { it.line }
    )
}

object BuiltInSnippets {
    val defaultCatalog: List<CodeSnippet> = listOf(
        CodeSnippet(
            id = "builtin_kt_stateflow",
            title = "StateFlow ViewModel Pattern",
            prefix = "!stateflow",
            language = "kotlin",
            category = "Coroutines & Flow",
            description = "MutableStateFlow backing property exposed as read-only StateFlow",
            code = """
                private val _uiState = MutableStateFlow<UiState>(UiState.Loading)
                val uiState: StateFlow<UiState> = _uiState.asStateFlow()
            """.trimIndent(),
            isBuiltIn = true
        ),
        CodeSnippet(
            id = "builtin_kt_composable",
            title = "Material 3 Composable Card",
            prefix = "!compcard",
            language = "kotlin",
            category = "Compose UI",
            description = "Reusable Material 3 Surface card with rounded border and padding",
            code = """
                @Composable
                fun FeatureCard(
                    title: String,
                    subtitle: String,
                    onClick: () -> Unit,
                    modifier: Modifier = Modifier
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        tonalElevation = 2.dp,
                        modifier = modifier
                            .fillMaxWidth()
                            .clickable(onClick = onClick)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(text = title, style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            """.trimIndent(),
            isBuiltIn = true
        ),
        CodeSnippet(
            id = "builtin_kt_sealed_state",
            title = "Sealed UI State Hierarchy",
            prefix = "!sealedstate",
            language = "kotlin",
            category = "Architecture",
            description = "Type-safe Loading, Success, and Error UI state sealed interface",
            code = """
                sealed interface ScreenUiState<out T> {
                    data object Loading : ScreenUiState<Nothing>
                    data class Success<T>(val data: T) : ScreenUiState<T>
                    data class Error(val message: String) : ScreenUiState<Nothing>
                }
            """.trimIndent(),
            isBuiltIn = true
        ),
        CodeSnippet(
            id = "builtin_kt_coroutine_try",
            title = "Cancellation-Safe Coroutine Launch",
            prefix = "!launchsafe",
            language = "kotlin",
            category = "Error Handling",
            description = "viewModelScope launch with timeout and cooperative CancellationException rethrow",
            code = """
                viewModelScope.launch {
                    try {
                        val result = withTimeout(30_000L) {
                            repository.fetchData()
                        }
                        _uiState.value = ScreenUiState.Success(result)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _uiState.value = ScreenUiState.Error(e.localizedMessage ?: "Operation failed")
                    }
                }
            """.trimIndent(),
            isBuiltIn = true
        ),
        CodeSnippet(
            id = "builtin_ts_async_fetch",
            title = "Typed Async Fetch Wrapper",
            prefix = "!tsfetch",
            language = "typescript",
            category = "Networking",
            description = "Generic TypeScript async HTTP JSON fetcher with error boundary",
            code = """
                export async function fetchJson<T>(url: string, init?: RequestInit): Promise<T> {
                  const response = await fetch(url, {
                    ...init,
                    headers: { "Content-Type": "application/json", ...(init?.headers ?? {}) },
                  });
                  if (!response.ok) {
                    throw new Error(`HTTP ${'$'}{response.status}: ${'$'}{response.statusText}`);
                  }
                  return (await response.json()) as T;
                }
            """.trimIndent(),
            isBuiltIn = true
        ),
        CodeSnippet(
            id = "builtin_ts_debounce",
            title = "Generic Debounce Utility",
            prefix = "!debounce",
            language = "typescript",
            category = "Utilities",
            description = "Type-preserving debounce function for input handlers",
            code = """
                export function debounce<Args extends unknown[]>(
                  fn: (...args: Args) -> void,
                  delayMs: number
                ): (...args: Args) -> void {
                  let timer: ReturnType<typeof setTimeout> | undefined;
                  return (...args: Args) => {
                    if (timer) clearTimeout(timer);
                    timer = setTimeout(() => fn(...args), delayMs);
                  };
                }
            """.trimIndent(),
            isBuiltIn = true
        ),
        CodeSnippet(
            id = "builtin_py_dataclass",
            title = "Python Dataclass + Validation",
            prefix = "!pydataclass",
            language = "python",
            category = "Data Models",
            description = "Frozen dataclass with post-init invariant check and dict serialization",
            code = """
                from dataclasses import dataclass, asdict
                from typing import Dict, Any

                @dataclass(frozen=True)
                class TelemetryEvent:
                    device_id: str
                    metric_name: str
                    value: float

                    def __post_init__(self) -> None:
                        if not self.device_id.strip():
                            raise ValueError("device_id cannot be empty")

                    def to_payload(self) -> Dict[str, Any]:
                        return asdict(self)
            """.trimIndent(),
            isBuiltIn = true
        ),
        CodeSnippet(
            id = "builtin_py_asyncio_gather",
            title = "Asyncio Concurrent Worker Pool",
            prefix = "!pyasync",
            language = "python",
            category = "Concurrency",
            description = "Semaphore-bounded asyncio task execution",
            code = """
                import asyncio
                from typing import Iterable, Callable, Awaitable, TypeVar

                T = TypeVar("T")

                async def run_bounded(
                    items: Iterable[T],
                    worker: Callable[[T], Awaitable[None]],
                    concurrency: int = 5
                ) -> None:
                    sem = asyncio.Semaphore(concurrency)
                    async def _task(item: T) -> None:
                        async with sem:
                            await worker(item)
                    await asyncio.gather(*(_task(i) for i in items))
            """.trimIndent(),
            isBuiltIn = true
        ),
        CodeSnippet(
            id = "builtin_rs_result",
            title = "Rust Custom Error & Result",
            prefix = "!rserr",
            language = "rust",
            category = "Error Handling",
            description = "Idiomatic Rust error enum implementing Display and Error",
            code = """
                use std::fmt;

                #[derive(Debug)]
                pub enum EngineError {
                    InvalidInput(String),
                    Timeout(u64),
                }

                impl fmt::Display for EngineError {
                    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
                        match self {
                            Self::InvalidInput(msg) => write!(f, "invalid input: {}", msg),
                            Self::Timeout(ms) => write!(f, "operation timed out after {} ms", ms),
                        }
                    }
                }

                impl std::error::Error for EngineError {}
            """.trimIndent(),
            isBuiltIn = true
        )
    )
}

data class IdeThemePalette(
    val id: String,
    val name: String,
    val subtitle: String,
    val editorBg: Color,
    val sidebarBg: Color,
    val activityBarBg: Color,
    val tabBarBg: Color,
    val statusBarBg: Color,
    val activeLineBg: Color,
    val selectionBg: Color,
    val borderColor: Color,
    val primaryAccent: Color,
    val secondaryAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val syntaxKeyword: Color,
    val syntaxString: Color,
    val syntaxComment: Color,
    val syntaxFunction: Color,
    val syntaxNumber: Color,
    val syntaxType: Color
)

object IdeThemes {
    // Official VS Code Dark+ Default Palette (#1E1E1E, #252526, #333333, #007ACC)
    val ObsidianDark = IdeThemePalette(
        id = "obsidian_dark",
        name = "Dark+ (Default Dark)",
        subtitle = "Official Visual Studio Code Dark+ workbench & syntax colors",
        editorBg = Color(0xFF1E1E1E),
        sidebarBg = Color(0xFF252526),
        activityBarBg = Color(0xFF333333),
        tabBarBg = Color(0xFF2D2D2D),
        statusBarBg = Color(0xFF007ACC),
        activeLineBg = Color(0xFF2A2D2E),
        selectionBg = Color(0xFF094771),
        borderColor = Color(0xFF3C3C3C),
        primaryAccent = Color(0xFF007ACC),
        secondaryAccent = Color(0xFF3794FF),
        textPrimary = Color(0xFFD4D4D4),
        textSecondary = Color(0xFF858585),
        syntaxKeyword = Color(0xFF569CD6),
        syntaxString = Color(0xFFCE9178),
        syntaxComment = Color(0xFF6A9955),
        syntaxFunction = Color(0xFFDCDCAA),
        syntaxNumber = Color(0xFFB5CEA8),
        syntaxType = Color(0xFF4EC9B0)
    )

    val MonokaiPro = IdeThemePalette(
        id = "monokai_pro",
        name = "Monokai Pro (VS Code)",
        subtitle = "Warm charcoal VS Code workbench with coral, gold, and mint syntax",
        editorBg = Color(0xFF272822),
        sidebarBg = Color(0xFF1E1F1C),
        activityBarBg = Color(0xFF272822),
        tabBarBg = Color(0xFF1E1F1C),
        statusBarBg = Color(0xFF414339),
        activeLineBg = Color(0xFF3E3D32),
        selectionBg = Color(0xFF49483E),
        borderColor = Color(0xFF34352F),
        primaryAccent = Color(0xFFFFD866),
        secondaryAccent = Color(0xFFFF6188),
        textPrimary = Color(0xFFF8F8F2),
        textSecondary = Color(0xFF90908A),
        syntaxKeyword = Color(0xFFF92672),
        syntaxString = Color(0xFFE6DB74),
        syntaxComment = Color(0xFF75715E),
        syntaxFunction = Color(0xFFA6E22E),
        syntaxNumber = Color(0xFFAE81FF),
        syntaxType = Color(0xFF66D9EF)
    )

    val DraculaNight = IdeThemePalette(
        id = "dracula_night",
        name = "Dracula Official",
        subtitle = "Official Dracula VS Code theme with purple status bar and neon syntax",
        editorBg = Color(0xFF282A36),
        sidebarBg = Color(0xFF21222C),
        activityBarBg = Color(0xFF343746),
        tabBarBg = Color(0xFF191A21),
        statusBarBg = Color(0xFF191A21),
        activeLineBg = Color(0xFF343746),
        selectionBg = Color(0xFF44475A),
        borderColor = Color(0xFF44475A),
        primaryAccent = Color(0xFFBD93F9),
        secondaryAccent = Color(0xFFFF79C6),
        textPrimary = Color(0xFFF8F8F2),
        textSecondary = Color(0xFF6272A4),
        syntaxKeyword = Color(0xFFFF79C6),
        syntaxString = Color(0xFFF1FA8C),
        syntaxComment = Color(0xFF6272A4),
        syntaxFunction = Color(0xFF50FA7B),
        syntaxNumber = Color(0xFFBD93F9),
        syntaxType = Color(0xFF8BE9FD)
    )

    val GithubDimmed = IdeThemePalette(
        id = "github_dimmed",
        name = "GitHub Dark Default",
        subtitle = "GitHub's official VS Code dark workbench theme",
        editorBg = Color(0xFF0D1117),
        sidebarBg = Color(0xFF010409),
        activityBarBg = Color(0xFF0D1117),
        tabBarBg = Color(0xFF010409),
        statusBarBg = Color(0xFF1F6FEB),
        activeLineBg = Color(0xFF161B22),
        selectionBg = Color(0xFF1F6FEB).copy(alpha = 0.35f),
        borderColor = Color(0xFF30363D),
        primaryAccent = Color(0xFF58A6FF),
        secondaryAccent = Color(0xFF3FB950),
        textPrimary = Color(0xFFC9D1D9),
        textSecondary = Color(0xFF8B949E),
        syntaxKeyword = Color(0xFFFF7B72),
        syntaxString = Color(0xFFA5D6FF),
        syntaxComment = Color(0xFF8B949E),
        syntaxFunction = Color(0xFFD2A8FF),
        syntaxNumber = Color(0xFF79C0FF),
        syntaxType = Color(0xFFFFA657)
    )

    val CyberpunkNeon = IdeThemePalette(
        id = "cyberpunk_neon",
        name = "One Dark Pro (Atom)",
        subtitle = "Iconic One Dark Pro VS Code workbench with balanced slate & blue",
        editorBg = Color(0xFF282C34),
        sidebarBg = Color(0xFF21252B),
        activityBarBg = Color(0xFF282C34),
        tabBarBg = Color(0xFF21252B),
        statusBarBg = Color(0xFF21252B),
        activeLineBg = Color(0xFF2C313C),
        selectionBg = Color(0xFF3E4451),
        borderColor = Color(0xFF181A1F),
        primaryAccent = Color(0xFF61AFEF),
        secondaryAccent = Color(0xFFC678DD),
        textPrimary = Color(0xFFABB2BF),
        textSecondary = Color(0xFF5C6370),
        syntaxKeyword = Color(0xFFC678DD),
        syntaxString = Color(0xFF98C379),
        syntaxComment = Color(0xFF5C6370),
        syntaxFunction = Color(0xFF61AFEF),
        syntaxNumber = Color(0xFFD19A66),
        syntaxType = Color(0xFFE5C07B)
    )

    val allThemes = listOf(ObsidianDark, MonokaiPro, DraculaNight, GithubDimmed, CyberpunkNeon)

    fun fromId(id: String): IdeThemePalette {
        return allThemes.find { it.id == id } ?: ObsidianDark
    }
}
