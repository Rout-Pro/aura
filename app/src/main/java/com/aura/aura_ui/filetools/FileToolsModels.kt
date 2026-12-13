package com.aura.aura_ui.filetools

// ============================================================================
// FILE TOOLS (Iris v19, Team K) — organise / duplicates / large files inside
// ONE folder the user picked with the system folder picker (SAF). Nothing
// here ever scans the whole phone, and nothing moves or deletes without an
// explicit confirmation from the user (see [FileAction] + the gateway's
// confirmed flag). This file is pure Kotlin so every rule is unit-tested.
// ============================================================================

/** The buckets Downloads-style organising sorts into. [folderName] is the
 *  sub-folder created inside the user's chosen folder. */
enum class FileCategory(val folderName: String, val label: String) {
    IMAGES("Images", "Images"),
    VIDEOS("Videos", "Videos"),
    AUDIO("Audio", "Audio"),
    DOCUMENTS("Documents", "Documents"),
    ARCHIVES("Archives", "Archives"),
    APPS("Apps", "Apps (APK)"),
    OTHER("Other", "Other"),
}

/**
 * One entry inside the chosen folder tree.
 *
 * @param documentId SAF document id (stable handle for move/delete/hash).
 * @param relativePath containing folder relative to the chosen root,
 *   "" for files sitting directly in the root, "Images" for root/Images/x.
 * @param sizeBytes -1 when the provider does not report a size.
 */
data class SafFileEntry(
    val documentId: String,
    val name: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val isDirectory: Boolean,
    val parentDocumentId: String?,
    val relativePath: String,
) {
    val category: FileCategory get() = categorizeFile(name, mimeType)
    val displayPath: String get() = if (relativePath.isEmpty()) name else "$relativePath/$name"
}

/** MIME type first (the provider knows best), extension as the fallback. */
fun categorizeFile(name: String, mimeType: String?): FileCategory {
    val mime = mimeType?.lowercase()?.substringBefore(';')?.trim().orEmpty()
    when {
        mime.startsWith("image/") -> return FileCategory.IMAGES
        mime.startsWith("video/") -> return FileCategory.VIDEOS
        mime.startsWith("audio/") -> return FileCategory.AUDIO
        mime == "application/vnd.android.package-archive" -> return FileCategory.APPS
        mime in ARCHIVE_MIMES -> return FileCategory.ARCHIVES
        mime in DOCUMENT_MIMES || mime.startsWith("text/") -> return FileCategory.DOCUMENTS
    }
    return when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg" ->
            FileCategory.IMAGES
        "mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts" -> FileCategory.VIDEOS
        "mp3", "wav", "ogg", "m4a", "aac", "flac", "opus", "amr" -> FileCategory.AUDIO
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv",
        "rtf", "odt", "ods", "odp", "epub", "log", "json", "xml" -> FileCategory.DOCUMENTS
        "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz" -> FileCategory.ARCHIVES
        "apk", "xapk", "apks" -> FileCategory.APPS
        else -> FileCategory.OTHER
    }
}

private val ARCHIVE_MIMES = setOf(
    "application/zip", "application/x-zip-compressed", "application/x-rar-compressed",
    "application/x-7z-compressed", "application/x-tar", "application/gzip",
    "application/x-gzip", "application/x-bzip2", "application/x-xz",
)

private val DOCUMENT_MIMES = setOf(
    "application/pdf", "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/rtf", "application/epub+zip",
    "application/vnd.oasis.opendocument.text",
    "application/vnd.oasis.opendocument.spreadsheet",
    "application/vnd.oasis.opendocument.presentation",
)

/** One suggested move: [entry] into the [category] sub-folder. */
data class PlannedMove(val entry: SafFileEntry, val category: FileCategory)

/** A file the plan deliberately leaves alone, with the honest reason. */
data class SkippedFile(val entry: SafFileEntry, val reason: String)

/**
 * The organise suggestion. It is only a suggestion: executing it needs the
 * user's confirmation, and files whose name already exists in the target
 * folder are skipped, never overwritten.
 */
data class OrganizePlan(
    val moves: List<PlannedMove>,
    val skipped: List<SkippedFile>,
) {
    val isEmpty: Boolean get() = moves.isEmpty()
    fun countByCategory(): Map<FileCategory, Int> =
        moves.groupingBy { it.category }.eachCount()
    val totalBytes: Long get() = moves.sumOf { it.entry.sizeBytes.coerceAtLeast(0L) }
}

/** Files proven identical: same size AND same content hash. */
data class DuplicateGroup(
    /** Keeper first, then the copies. */
    val files: List<SafFileEntry>,
    val sizeBytes: Long,
    val hashHex: String,
) {
    val keeper: SafFileEntry get() = files.first()
    /** Copies proposed for deletion by default — the keeper is never in here. */
    val copies: List<SafFileEntry> get() = files.drop(1)
    val reclaimableBytes: Long get() = sizeBytes * copies.size
}

/**
 * Anything that changes the user's files. The gateway refuses to run one of
 * these unless the caller passes the user's explicit confirmation — there is
 * no code path that moves or deletes silently.
 */
sealed interface FileAction {
    data class Move(val plan: OrganizePlan) : FileAction
    data class Delete(val files: List<SafFileEntry>) : FileAction
}

/** Null when the action may run; otherwise why it must not. Pure + tested. */
fun fileActionRefusal(action: FileAction, userConfirmed: Boolean): String? {
    if (!userConfirmed) return "Not confirmed by the user — nothing was changed."
    return when (action) {
        is FileAction.Move ->
            if (action.plan.isEmpty) "Nothing to move — the folder is already organised."
            else null
        is FileAction.Delete ->
            if (action.files.isEmpty()) "No files selected — nothing was deleted."
            else null
    }
}

/** What actually happened, file by file. Failures keep their real reason. */
data class FileActionReport(
    val successes: List<String>,
    val failures: List<String>,
    val refusedReason: String? = null,
) {
    fun summaryLine(verb: String): String = when {
        refusedReason != null -> refusedReason
        failures.isEmpty() -> "$verb ${successes.size} file(s). All done."
        successes.isEmpty() -> "Could not $verb any file. ${failures.size} failed."
        else -> "$verb ${successes.size} file(s); ${failures.size} failed."
    }
}

/** Human size, e.g. "1.4 GB". Negative/unknown sizes read as "size unknown". */
fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "size unknown"
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = "B"
    for (u in units) {
        value /= 1024.0
        unit = u
        if (value < 1024.0) break
    }
    val text = if (value >= 100) "%.0f".format(value) else "%.1f".format(value)
    return "$text $unit"
}
