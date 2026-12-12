package com.aura.aura_ui.ecosystem

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.aura.aura_ui.mcp.bridge.MlKitTextReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.Inflater
import java.util.zip.ZipInputStream

/**
 * Universal Knowledge Hub import: the user picks a file with the system
 * picker; text is extracted ON-DEVICE with no heavy dependency.
 *
 * Supported honestly:
 *  - TXT / MD / CSV / JSON and other text files — read directly.
 *  - DOCX — a zip; word/document.xml text is extracted.
 *  - PDF — text-showing operators (Tj / TJ) from plain and FlateDecode
 *    streams. Works for most text PDFs; scanned/image PDFs yield no text
 *    and the document says so instead of pretending to be indexed.
 *  - Images — copied locally for preview; visible text is read with the
 *    existing on-device ML Kit OCR.
 * Anything else fails with a clear message. Imported content is untrusted
 * data: it is searched and quoted, never obeyed (see EcosystemLogic).
 */
object KnowledgeImport {

    private const val MAX_IMPORT_BYTES = 12L * 1_024 * 1_024

    sealed interface ImportResult {
        data class Ok(val document: EcoDocument) : ImportResult
        data class Failed(val message: String) : ImportResult
    }

    suspend fun import(context: Context, uri: Uri, projectId: String = ""): ImportResult =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            runCatching {
                val resolver = app.contentResolver
                val name = queryName(app, uri) ?: "Imported file"
                val mime = resolver.getType(uri) ?: guessMime(name)
                val bytes = resolver.openInputStream(uri)?.use { input ->
                    val data = input.readBytes()
                    if (data.size > MAX_IMPORT_BYTES) {
                        error("That file is larger than 12 MB. Import a smaller file.")
                    }
                    data
                } ?: error("Could not open that file.")

                val lowerName = name.lowercase()
                val now = System.currentTimeMillis()
                val document = when {
                    mime.startsWith("image/") -> importImage(app, name, mime, bytes, projectId, now)
                    lowerName.endsWith(".docx") ||
                        mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> {
                        val text = extractDocxText(bytes)
                        EcoDocument(
                            id = EcosystemStore.newId(), projectId = projectId, name = name,
                            mimeType = mime, sizeBytes = bytes.size.toLong(),
                            text = text.take(EcosystemStore.MAX_DOC_TEXT_CHARS),
                            extractNote = if (text.isBlank()) {
                                "No readable text found in this DOCX."
                            } else {
                                "Text extracted on-device from DOCX."
                            },
                            importedAtEpochMs = now,
                        )
                    }
                    lowerName.endsWith(".pdf") || mime == "application/pdf" -> {
                        val text = extractPdfText(bytes)
                        EcoDocument(
                            id = EcosystemStore.newId(), projectId = projectId, name = name,
                            mimeType = mime, sizeBytes = bytes.size.toLong(),
                            text = text.take(EcosystemStore.MAX_DOC_TEXT_CHARS),
                            extractNote = if (text.isBlank()) {
                                "No extractable text — this looks like a scanned/image PDF. " +
                                    "It is saved, but search and Q&A cannot read it."
                            } else {
                                "Text extracted on-device from PDF."
                            },
                            importedAtEpochMs = now,
                        )
                    }
                    mime.startsWith("text/") || lowerName.endsWith(".txt") ||
                        lowerName.endsWith(".md") || lowerName.endsWith(".csv") ||
                        lowerName.endsWith(".json") -> {
                        val text = bytes.toString(Charsets.UTF_8)
                        EcoDocument(
                            id = EcosystemStore.newId(), projectId = projectId, name = name,
                            mimeType = mime, sizeBytes = bytes.size.toLong(),
                            text = text.take(EcosystemStore.MAX_DOC_TEXT_CHARS),
                            extractNote = "Plain text, read on-device.",
                            importedAtEpochMs = now,
                        )
                    }
                    else -> error(
                        "Unsupported file type ($mime). Import PDF, DOCX, TXT or an image.",
                    )
                }
                EcosystemStore.addDocument(app, document)
                ImportResult.Ok(document)
            }.getOrElse { ImportResult.Failed(it.message ?: "Import failed.") }
        }

    private suspend fun importImage(
        context: Context,
        name: String,
        mime: String,
        bytes: ByteArray,
        projectId: String,
        now: Long,
    ): EcoDocument {
        val ext = when {
            mime.contains("png") -> "png"
            mime.contains("webp") -> "webp"
            else -> "jpg"
        }
        val file = File(EcosystemStore.filesDir(context), "doc-${EcosystemStore.newId()}.$ext")
        file.writeBytes(bytes)
        // OCR with the existing on-device ML Kit reader; downsample huge images first.
        val ocrText = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 2_048 || bounds.outHeight / sample > 2_048) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                ?: return@runCatching ""
            try {
                MlKitTextReader().readText(bitmap).joinToString("\n") { it.text }
            } finally {
                bitmap.recycle()
            }
        }.getOrDefault("")
        return EcoDocument(
            id = EcosystemStore.newId(), projectId = projectId, name = name,
            mimeType = mime, sizeBytes = bytes.size.toLong(),
            text = ocrText.take(EcosystemStore.MAX_DOC_TEXT_CHARS),
            extractNote = if (ocrText.isBlank()) {
                "Image saved. No readable text found by on-device OCR."
            } else {
                "Image saved. Text read by on-device OCR."
            },
            filePath = file.absolutePath,
            importedAtEpochMs = now,
        )
    }

    private fun queryName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    private fun guessMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "txt", "md", "csv", "json" -> "text/plain"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> "application/octet-stream"
    }

    // ── DOCX ───────────────────────────────────────────────────────────────

    internal fun extractDocxText(bytes: ByteArray): String {
        var xml: String? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    xml = zip.readBytes().toString(Charsets.UTF_8)
                    break
                }
                entry = zip.nextEntry
            }
        }
        val document = xml ?: return ""
        return document
            .replace(Regex("</w:p>"), "\n")
            .replace(Regex("<w:tab[^>]*/>"), "\t")
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&apos;", "'")
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    // ── PDF (minimal, honest) ──────────────────────────────────────────────

    /**
     * Extract text-showing operators from PDF content streams. Handles plain
     * streams and FlateDecode (zlib) streams, literal strings with escapes,
     * and TJ arrays. Encrypted PDFs and scanned pages yield empty text —
     * the caller labels that honestly.
     */
    internal fun extractPdfText(bytes: ByteArray): String {
        val raw = bytes.toString(Charsets.ISO_8859_1)
        if ("/Encrypt" in raw) return ""
        val out = StringBuilder()
        var searchFrom = 0
        while (true) {
            val streamStart = raw.indexOf("stream", searchFrom)
            if (streamStart < 0) break
            var dataStart = streamStart + "stream".length
            if (dataStart < raw.length && raw[dataStart] == '\r') dataStart++
            if (dataStart < raw.length && raw[dataStart] == '\n') dataStart++
            val streamEnd = raw.indexOf("endstream", dataStart)
            if (streamEnd < 0) break
            val dictStart = raw.lastIndexOf("<<", streamStart).coerceAtLeast(0)
            val dict = raw.substring(dictStart, streamStart)
            val streamBytes = bytes.copyOfRange(dataStart, streamEnd)
            val content = if ("FlateDecode" in dict) {
                inflate(streamBytes)?.toString(Charsets.ISO_8859_1)
            } else {
                streamBytes.toString(Charsets.ISO_8859_1)
            }
            if (content != null && ("Tj" in content || "TJ" in content)) {
                out.append(extractPdfOperators(content)).append('\n')
            }
            searchFrom = streamEnd + "endstream".length
            if (out.length > EcosystemStore.MAX_DOC_TEXT_CHARS) break
        }
        return out.toString()
            .replace(Regex("[ \\t]+"), " ")
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun inflate(bytes: ByteArray): ByteArray? = runCatching {
        val inflater = Inflater()
        inflater.setInput(bytes)
        val buffer = ByteArray(64 * 1_024)
        val out = java.io.ByteArrayOutputStream()
        while (!inflater.finished()) {
            val count = inflater.inflate(buffer)
            if (count == 0) break
            out.write(buffer, 0, count)
            if (out.size() > 4 * 1_024 * 1_024) break
        }
        inflater.end()
        out.toByteArray().takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun extractPdfOperators(content: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < content.length) {
            when {
                content[i] == '(' -> {
                    val (text, next) = readPdfLiteral(content, i)
                    // Only keep strings that are actually shown (Tj / TJ / ' / ").
                    val tail = content.substring(next, (next + 24).coerceAtMost(content.length))
                    if (Regex("^\\s*(Tj|'|\")").containsMatchIn(tail) || tail.trimStart().startsWith("]")) {
                        out.append(text)
                    }
                    i = next
                }
                content.startsWith("T*", i) || content.startsWith("Td", i) ||
                    content.startsWith("TD", i) -> {
                    out.append('\n')
                    i += 2
                }
                else -> i++
            }
        }
        return out.toString()
    }

    /** Read a PDF literal string starting at '('; returns decoded text + index past ')'. */
    private fun readPdfLiteral(content: String, start: Int): Pair<String, Int> {
        val out = StringBuilder()
        var depth = 1
        var i = start + 1
        while (i < content.length && depth > 0) {
            val c = content[i]
            when {
                c == '\\' && i + 1 < content.length -> {
                    when (val esc = content[i + 1]) {
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        '(', ')', '\\' -> out.append(esc)
                        in '0'..'7' -> {
                            var octal = esc.toString()
                            var j = i + 2
                            while (j < content.length && octal.length < 3 && content[j] in '0'..'7') {
                                octal += content[j]
                                j++
                            }
                            out.append(octal.toInt(8).toChar())
                            i = j
                            continue
                        }
                        else -> out.append(esc)
                    }
                    i += 2
                }
                c == '(' -> {
                    depth++
                    out.append(c)
                    i++
                }
                c == ')' -> {
                    depth--
                    if (depth > 0) out.append(c)
                    i++
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString() to i
    }
}
