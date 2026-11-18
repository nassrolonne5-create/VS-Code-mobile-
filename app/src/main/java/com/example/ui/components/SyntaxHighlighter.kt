package com.example.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.example.data.model.IdeThemePalette

class CodeSyntaxVisualTransformation(
    private val palette: IdeThemePalette
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        return TransformedText(
            text = highlightCode(text.text, palette),
            offsetMapping = OffsetMapping.Identity
        )
    }
}

private val KEYWORD_REGEX = Regex(
    "\\b(package|import|class|interface|object|fun|val|var|return|if|else|when|for|while|do|try|catch|finally|" +
        "suspend|override|private|public|protected|internal|data|sealed|enum|companion|init|by|lazy|" +
        "def|async|await|from|as|pass|raise|yield|lambda|export|const|let|function|type|readonly|" +
        "true|false|null|None|True|False|this|super|new|throw|in|is)\\b"
)

private val TYPE_REGEX = Regex(
    "\\b(String|Int|Long|Double|Float|Boolean|Unit|Any|List|Map|Set|Flow|StateFlow|MutableStateFlow|" +
        "Result|Timestamp|Project|CodeFile|CommitRecord|CollabEvent|UserSettings|Promise|Array|Record)\\b"
)

private val FUNCTION_CALL_REGEX = Regex("\\b([a-zA-Z_][a-zA-Z0-9_]*)\\s*(?=\\()")
private val NUMBER_REGEX = Regex("\\b\\d+(\\.\\d+)?[Lfd]?\\b")
private val STRING_REGEX = Regex("\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*'")
private val COMMENT_REGEX = Regex("(//.*$|#.*$)", RegexOption.MULTILINE)

fun highlightCode(code: String, palette: IdeThemePalette): AnnotatedString {
    return buildAnnotatedString {
        append(code)
        if (code.isEmpty()) return@buildAnnotatedString

        // 1. Numbers
        for (match in NUMBER_REGEX.findAll(code)) {
            addStyle(
                style = SpanStyle(color = palette.syntaxNumber),
                start = match.range.first,
                end = match.range.last + 1
            )
        }

        // 2. Types
        for (match in TYPE_REGEX.findAll(code)) {
            addStyle(
                style = SpanStyle(color = palette.syntaxType, fontWeight = FontWeight.Medium),
                start = match.range.first,
                end = match.range.last + 1
            )
        }

        // 3. Function invocations
        for (match in FUNCTION_CALL_REGEX.findAll(code)) {
            val group = match.groups[1] ?: continue
            addStyle(
                style = SpanStyle(color = palette.syntaxFunction),
                start = group.range.first,
                end = group.range.last + 1
            )
        }

        // 4. Language Keywords
        for (match in KEYWORD_REGEX.findAll(code)) {
            addStyle(
                style = SpanStyle(color = palette.syntaxKeyword, fontWeight = FontWeight.Bold),
                start = match.range.first,
                end = match.range.last + 1
            )
        }

        // 5. Strings
        for (match in STRING_REGEX.findAll(code)) {
            addStyle(
                style = SpanStyle(color = palette.syntaxString),
                start = match.range.first,
                end = match.range.last + 1
            )
        }

        // 6. Line Comments (override interior tokens)
        for (match in COMMENT_REGEX.findAll(code)) {
            addStyle(
                style = SpanStyle(color = palette.syntaxComment),
                start = match.range.first,
                end = match.range.last + 1
            )
        }
    }
}
