package com.aura.aura_ui.filetools

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

// ============================================================================
// SAF gateway for File Tools — the only place that touches the user's files,
// and only inside the ONE folder tree the user picked in the system picker
// (persisted URI permission). No storage permission, no whole-phone scan.
// Framework DocumentsContract only, so no new dependency is needed.
//
// Safety contract, enforced here and not just in the UI:
//  - move/delete run ONLY when [userConfirmed] is true (see
//    [fileActionRefusal]); there is no silent path;
//  - a move never overwrites: name clashes were already filtered out of the
//    plan, and a provider failure is reported per file, not hidden;
//  - every action returns a [FileActionReport] saying exactly what happened.
// ============================================================================

object SafFolderGateway {

    private const val PREFS = "aura_file_tools"
    private const val KEY_TREE_URI = "tree_uri"
    private const val KEY_TREE_NAME = "tree_name"

    /** Scan bounds: a chosen folder can be huge; say so instead of hanging. */
    const val MAX_SCAN_ENTRIES = 4000
    const val MAX_SCAN_DEPTH = 6

    data class ScanResult(
        val entries: List<SafFileEntry>,
        /** True when the bounds above cut the scan short — the UI must say so. */
        val truncated: Boolean,
    )

    // ── Chosen folder ────────────────────────────────────────────────────────

    /** Remember the folder the user just picked, across restarts. */
    fun rememberFolder(context: Context, treeUri: Uri): String? {
        val app = context.applicationContext
        runCatching {
            app.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        val name = folderDisplayName(app, treeUri)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_TREE_URI, treeUri.toString())
            .putString(KEY_TREE_NAME, name)
            .apply()
        return name
    }

    /**
     * The previously chosen folder, or null when none was chosen or the
     * permission was revoked (folder deleted, permission cleared) — checked
     * against Android's real persisted grants, never assumed.
     */
    fun savedFolder(context: Context): Pair<Uri, String?>? {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_TREE_URI, null) ?: return null
        val uri = Uri.parse(raw)
        val stillGranted = app.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission && it.isWritePermission
        }
        if (!stillGranted) return null
        return uri to prefs.getString(KEY_TREE_NAME, null)
    }

    fun forgetFolder(context: Context) {
        val app = context.applicationContext
        savedFolder(app)?.let { (uri, _) ->
            runCatching {
                app.contentResolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    private fun folderDisplayName(context: Context, treeUri: Uri): String? {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
        return runCatching {
            context.contentResolver.query(
                rootUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: rootId.substringAfterLast(':').substringAfterLast('/')
            .takeIf { it.isNotBlank() }
    }

    // ── Scan (read-only) ─────────────────────────────────────────────────────

    suspend fun scan(context: Context, treeUri: Uri): ScanResult =
        withContext(Dispatchers.IO) {
            val resolver = context.applicationContext.contentResolver
            val rootId = DocumentsContract.getTreeDocumentId(treeUri)
            val entries = mutableListOf<SafFileEntry>()
            var truncated = false
            // Breadth-first: (documentId, relativePath of that folder, depth).
            val queue = ArrayDeque<Triple<String, String, Int>>()
            queue.add(Triple(rootId, "", 0))
            while (queue.isNotEmpty()) {
                val (parentId, parentPath, depth) = queue.removeFirst()
                val childrenUri =
                    DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
                val cursor = runCatching {
                    resolver.query(childrenUri, PROJECTION, null, null, null)
                }.getOrNull() ?: continue
                cursor.use {
                    while (it.moveToNext()) {
                        if (entries.size >= MAX_SCAN_ENTRIES) {
                            truncated = true
                            break
                        }
                        val docId = it.getString(0) ?: continue
                        val name = it.getString(1) ?: continue
                        val mime = it.getString(2)
                        val size = if (it.isNull(3)) -1L else it.getLong(3)
                        val modified = if (it.isNull(4)) 0L else it.getLong(4)
                        val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                        entries += SafFileEntry(
                            documentId = docId,
                            name = name,
                            mimeType = mime,
                            sizeBytes = size,
                            lastModifiedMillis = modified,
                            isDirectory = isDir,
                            parentDocumentId = parentId,
                            relativePath = parentPath,
                        )
                        if (isDir) {
                            if (depth < MAX_SCAN_DEPTH) {
                                val childPath =
                                    if (parentPath.isEmpty()) name else "$parentPath/$name"
                                queue.add(Triple(docId, childPath, depth + 1))
                            } else {
                                truncated = true
                            }
                        }
                    }
                }
                if (truncated && entries.size >= MAX_SCAN_ENTRIES) break
            }
            ScanResult(entries, truncated)
        }

    private val PROJECTION = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    // ── Hashing (read-only, candidates only) ─────────────────────────────────

    /**
     * SHA-256 for the given files, streamed so big files never load into
     * memory. Files that cannot be read are simply absent from the result —
     * they can then never be called duplicates.
     */
    suspend fun hashFiles(
        context: Context,
        treeUri: Uri,
        files: List<SafFileEntry>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Map<String, String> = withContext(Dispatchers.IO) {
        val resolver = context.applicationContext.contentResolver
        val result = mutableMapOf<String, String>()
        files.forEachIndexed { index, entry ->
            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
            runCatching {
                resolver.openInputStream(uri)?.use { input ->
                    val digest = MessageDigest.getInstance("SHA-256")
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                    }
                    result[entry.documentId] =
                        digest.digest().joinToString("") { "%02x".format(it) }
                }
            }
            onProgress(index + 1, files.size)
        }
        result
    }

    // ── Confirmed actions ────────────────────────────────────────────────────

    /**
     * Execute a confirmed [FileAction]. Without [userConfirmed] this refuses
     * and changes nothing — the confirmation dialog in the UI is the only
     * caller that passes true, after showing exactly what will happen.
     */
    suspend fun execute(
        context: Context,
        treeUri: Uri,
        action: FileAction,
        userConfirmed: Boolean,
    ): FileActionReport {
        fileActionRefusal(action, userConfirmed)?.let {
            return FileActionReport(emptyList(), emptyList(), refusedReason = it)
        }
        return withContext(Dispatchers.IO) {
            when (action) {
                is FileAction.Move -> executeMove(context, treeUri, action.plan)
                is FileAction.Delete -> executeDelete(context, treeUri, action.files)
            }
        }
    }

    private fun executeMove(
        context: Context,
        treeUri: Uri,
        plan: OrganizePlan,
    ): FileActionReport {
        val resolver = context.applicationContext.contentResolver
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
        val successes = mutableListOf<String>()
        val failures = mutableListOf<String>()
        // Category folder document ids, resolved once each.
        val folderIds = mutableMapOf<FileCategory, String?>()

        fun categoryFolderId(category: FileCategory): String? =
            folderIds.getOrPut(category) {
                // Existing sub-folder with that name?
                val childrenUri =
                    DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootId)
                val existing = runCatching {
                    resolver.query(childrenUri, PROJECTION, null, null, null)?.use { c ->
                        var found: String? = null
                        while (c.moveToNext()) {
                            if (c.getString(1) == category.folderName &&
                                c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
                            ) {
                                found = c.getString(0)
                                break
                            }
                        }
                        found
                    }
                }.getOrNull()
                existing ?: runCatching {
                    DocumentsContract.createDocument(
                        resolver,
                        rootUri,
                        DocumentsContract.Document.MIME_TYPE_DIR,
                        category.folderName,
                    )?.let { DocumentsContract.getDocumentId(it) }
                }.getOrNull()
            }

        plan.moves.forEach { move ->
            val entry = move.entry
            val targetId = categoryFolderId(move.category)
            if (targetId == null) {
                failures += "${entry.name}: could not create ${move.category.folderName}/ folder"
                return@forEach
            }
            val sourceUri =
                DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri, entry.parentDocumentId ?: rootId,
            )
            val targetUri =
                DocumentsContract.buildDocumentUriUsingTree(treeUri, targetId)
            val moved = runCatching {
                DocumentsContract.moveDocument(resolver, sourceUri, parentUri, targetUri)
            }.getOrNull()
            if (moved != null) {
                successes += "${entry.name} → ${move.category.folderName}/"
            } else {
                // Honest failure, no copy+delete fallback: silently deleting
                // the original after a copy is exactly the kind of surprise
                // this feature must never produce.
                failures += "${entry.name}: this folder's provider would not move it"
            }
        }
        return FileActionReport(successes, failures)
    }

    private fun executeDelete(
        context: Context,
        treeUri: Uri,
        files: List<SafFileEntry>,
    ): FileActionReport {
        val resolver = context.applicationContext.contentResolver
        val successes = mutableListOf<String>()
        val failures = mutableListOf<String>()
        files.forEach { entry ->
            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
            val deleted = runCatching {
                DocumentsContract.deleteDocument(resolver, uri)
            }.getOrDefault(false)
            if (deleted) {
                successes += "${entry.displayPath} (${formatBytes(entry.sizeBytes)})"
            } else {
                failures += "${entry.displayPath}: the provider would not delete it"
            }
        }
        return FileActionReport(successes, failures)
    }
}
