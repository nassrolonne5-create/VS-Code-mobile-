package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AiAttachment(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val isImage: Boolean,
    val base64Data: String = "",
    val extractedText: String? = null,
    val previewBitmap: Bitmap? = null,
    val widthPx: Int = 0,
    val heightPx: Int = 0
) {
    val sizeLabel: String
        get() = formatFileSize(sizeBytes)

    fun toPromptTextBlock(maxChars: Int = 32_000): String {
        return when {
            !extractedText.isNullOrBlank() -> buildString {
                appendLine("=== ATTACHED FILE: $name ($mimeType, $sizeLabel) ===")
                appendLine(extractedText.take(maxChars))
                if (extractedText.length > maxChars) {
                    appendLine("\n... [Truncated ${extractedText.length - maxChars} additional characters]")
                }
                append("=== END ATTACHED FILE: $name ===")
            }
            isImage -> {
                val dims = if (widthPx > 0 && heightPx > 0) " (${widthPx}x${heightPx}px)" else ""
                "[Attached Image: $name$dims, $mimeType, $sizeLabel]"
            }
            else -> {
                "[Attached Document: $name ($mimeType, $sizeLabel)]"
            }
        }
    }

    fun toHistoryContextSummary(maxTextSnippetChars: Int = 2_500): String {
        return if (!extractedText.isNullOrBlank()) {
            buildString {
                appendLine("[Attached File: $name ($mimeType, $sizeLabel)]")
                appendLine("```")
                appendLine(extractedText.take(maxTextSnippetChars))
                append("```")
            }
        } else if (isImage) {
            val dims = if (widthPx > 0 && heightPx > 0) " ${widthPx}x${heightPx}px" else ""
            "[Attached Image: $name ($mimeType,$dims, $sizeLabel)]"
        } else {
            "[Attached Document: $name ($mimeType, $sizeLabel)]"
        }
    }

    companion object {
        fun formatFileSize(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            return String.format(Locale.US, "%.1f MB", mb)
        }
    }
}

object AiAttachmentReader {

    private const val MAX_IMAGE_DIMENSION_PX = 1536
    private const val MAX_TEXT_CHARS = 60_000
    private const val MAX_RAW_FILE_BYTES = 8 * 1024 * 1024 // 8 MB safety ceiling

    private val TEXT_EXTENSIONS = setOf(
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "mjs", "cjs",
        "html", "htm", "css", "scss", "sass", "less", "json", "xml", "svg",
        "yaml", "yml", "toml", "ini", "cfg", "conf", "properties", "gradle",
        "md", "markdown", "txt", "csv", "tsv", "sql", "sh", "bash", "zsh",
        "bat", "ps1", "c", "h", "cpp", "hpp", "cc", "cxx", "cs", "go", "rs",
        "rb", "php", "swift", "dart", "lua", "r", "pl", "dockerfile", "makefile",
        "gitignore", "env", "log", "graphql", "proto"
    )

    private val IMAGE_EXTENSIONS = mapOf(
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "bmp" to "image/jpeg",
        "heic" to "image/jpeg",
        "heif" to "image/jpeg"
    )

    fun inferMimeType(fileName: String, reportedMimeType: String?): String {
        val cleanReported = reportedMimeType?.trim()?.lowercase().orEmpty()
        val ext = fileName.substringAfterLast('.', "").lowercase()

        IMAGE_EXTENSIONS[ext]?.let { return it }
        if (cleanReported.startsWith("image/")) {
            return when (cleanReported) {
                "image/jpg" -> "image/jpeg"
                "image/png", "image/jpeg", "image/webp", "image/gif" -> cleanReported
                else -> "image/jpeg"
            }
        }
        if (ext == "pdf" || cleanReported == "application/pdf") return "application/pdf"
        if (ext in TEXT_EXTENSIONS) {
            return when (ext) {
                "json" -> "application/json"
                "html", "htm" -> "text/html"
                "css" -> "text/css"
                "xml", "svg" -> "application/xml"
                "csv" -> "text/csv"
                "md", "markdown" -> "text/markdown"
                else -> "text/plain"
            }
        }
        if (cleanReported.isNotBlank() && cleanReported != "application/octet-stream") {
            return cleanReported
        }
        return "text/plain"
    }

    fun isLikelyTextFile(fileName: String, mimeType: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val baseName = fileName.lowercase()
        if (ext in TEXT_EXTENSIONS || baseName in setOf("dockerfile", "makefile", ".gitignore", ".env")) {
            return true
        }
        val lowerMime = mimeType.lowercase()
        return lowerMime.startsWith("text/") ||
            lowerMime == "application/json" ||
            lowerMime == "application/xml" ||
            lowerMime == "application/javascript" ||
            lowerMime == "application/typescript" ||
            lowerMime == "application/x-yaml" ||
            lowerMime == "application/sql"
    }

    suspend fun readFromUri(context: Context, uri: Uri): Result<AiAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = "attachment"
            var reportedSize = 0L

            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx).orEmpty().ifBlank { "attachment" }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        reportedSize = cursor.getLong(sizeIdx)
                    }
                }
            }

            if (displayName == "attachment") {
                uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let {
                    displayName = it
                }
            }

            val rawMime = resolver.getType(uri)
            val resolvedMime = inferMimeType(displayName, rawMime)

            val rawBytes = resolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_RAW_FILE_BYTES) {
                        throw IllegalArgumentException("File '$displayName' exceeds the 8 MB attachment limit.")
                    }
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            } ?: throw IllegalArgumentException("Unable to read file '$displayName'.")

            val actualSize = if (reportedSize > 0L) reportedSize else rawBytes.size.toLong()

            if (resolvedMime.startsWith("image/")) {
                return@runCatching decodeImageAttachment(
                    name = displayName,
                    rawBytes = rawBytes,
                    originalSize = actualSize,
                    preferredMime = resolvedMime
                )
            }

            if (isLikelyTextFile(displayName, resolvedMime) || looksLikeUtf8Text(rawBytes)) {
                val decodedText = rawBytes.toString(Charsets.UTF_8)
                    .replace("\r\n", "\n")
                    .take(MAX_TEXT_CHARS)
                return@runCatching AiAttachment(
                    name = displayName,
                    mimeType = resolvedMime,
                    sizeBytes = actualSize,
                    isImage = false,
                    extractedText = decodedText
                )
            }

            // Binary or PDF document (e.g., application/pdf)
            val base64 = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
            val extractedAsciiFallback = extractPrintableStringsFromBinary(rawBytes)
            AiAttachment(
                name = displayName,
                mimeType = resolvedMime,
                sizeBytes = actualSize,
                isImage = false,
                base64Data = base64,
                extractedText = extractedAsciiFallback.takeIf { it.isNotBlank() }
            )
        }
    }

    fun decodeImageAttachment(
        name: String,
        rawBytes: ByteArray,
        originalSize: Long = rawBytes.size.toLong(),
        preferredMime: String = "image/jpeg"
    ): AiAttachment {
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
        if (decoded == null) {
            val fallbackBase64 = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
            return AiAttachment(
                name = name,
                mimeType = if (preferredMime.startsWith("image/")) preferredMime else "image/jpeg",
                sizeBytes = originalSize,
                isImage = true,
                base64Data = fallbackBase64
            )
        }

        val origW = decoded.width.coerceAtLeast(1)
        val origH = decoded.height.coerceAtLeast(1)
        val maxEdge = max(origW, origH)
        val scaledBitmap = if (maxEdge > MAX_IMAGE_DIMENSION_PX) {
            val ratio = MAX_IMAGE_DIMENSION_PX.toFloat() / maxEdge.toFloat()
            val targetW = (origW * ratio).roundToInt().coerceAtLeast(1)
            val targetH = (origH * ratio).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
        } else {
            decoded
        }

        val out = ByteArrayOutputStream()
        val usePng = preferredMime == "image/png" && maxEdge <= 1024 && rawBytes.size <= 1_500_000
        val finalMime = if (usePng) {
            scaledBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            "image/png"
        } else {
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            "image/jpeg"
        }
        val compressedBytes = out.toByteArray()
        val base64 = Base64.encodeToString(compressedBytes, Base64.NO_WRAP)

        return AiAttachment(
            name = name,
            mimeType = finalMime,
            sizeBytes = originalSize,
            isImage = true,
            base64Data = base64,
            previewBitmap = scaledBitmap,
            widthPx = scaledBitmap.width,
            heightPx = scaledBitmap.height
        )
    }

    fun createFromText(
        name: String,
        content: String,
        mimeType: String = inferMimeType(name, "text/plain")
    ): AiAttachment {
        val bytes = content.toByteArray(Charsets.UTF_8)
        return AiAttachment(
            name = name,
            mimeType = mimeType,
            sizeBytes = bytes.size.toLong(),
            isImage = false,
            extractedText = content.take(MAX_TEXT_CHARS)
        )
    }

    private fun looksLikeUtf8Text(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return true
        val sampleSize = bytes.size.coerceAtMost(2048)
        var zeroBytes = 0
        for (i in 0 until sampleSize) {
            if (bytes[i] == 0.toByte()) zeroBytes++
        }
        return zeroBytes == 0
    }

    private fun extractPrintableStringsFromBinary(bytes: ByteArray, maxChars: Int = 8_000): String {
        val sb = StringBuilder()
        val currentRun = StringBuilder()
        for (b in bytes) {
            val ch = b.toInt() and 0xFF
            if (ch in 32..126 || ch == 10 || ch == 13 || ch == 9) {
                currentRun.append(ch.toChar())
            } else {
                if (currentRun.length >= 6) {
                    sb.append(currentRun).append('\n')
                    if (sb.length >= maxChars) break
                }
                currentRun.setLength(0)
            }
        }
        if (currentRun.length >= 6 && sb.length < maxChars) {
            sb.append(currentRun)
        }
        return sb.toString().trim()
    }
}
