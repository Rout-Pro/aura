package com.aura.aura_ui.filetools

// ============================================================================
// Pure planning logic for File Tools. Given the entries of the ONE folder the
// user chose, decide what to suggest. No Android, no I/O — fully unit-tested.
// ============================================================================

object FileToolsLogic {

    /**
     * Organise suggestion for the chosen folder: files sitting directly in
     * the root move into a sub-folder named for their type. Deliberately
     * conservative:
     *  - files already inside a sub-folder are left where they are;
     *  - unknown types (OTHER) stay put instead of being swept into a junk
     *    folder the user never asked for;
     *  - a name that already exists in the target folder is skipped, never
     *    overwritten or auto-renamed;
     *  - two root files that would land on the same target name: the first
     *    is planned, the second skipped with the reason.
     */
    fun buildOrganizePlan(entries: List<SafFileEntry>): OrganizePlan {
        val existingByFolder: Map<String, Set<String>> = entries
            .filter { !it.isDirectory && it.relativePath.isNotEmpty() }
            .groupBy({ it.relativePath }, { it.name.lowercase() })
            .mapValues { it.value.toSet() }

        val moves = mutableListOf<PlannedMove>()
        val skipped = mutableListOf<SkippedFile>()
        val plannedTargets = mutableSetOf<String>()

        entries
            .filter { !it.isDirectory && it.relativePath.isEmpty() }
            .sortedBy { it.name.lowercase() }
            .forEach { entry ->
                val category = entry.category
                when {
                    category == FileCategory.OTHER ->
                        skipped += SkippedFile(entry, "unknown type — left in place")
                    entry.name.lowercase() in
                        (existingByFolder[category.folderName] ?: emptySet()) ->
                        skipped += SkippedFile(
                            entry,
                            "a file with this name already exists in ${category.folderName}/",
                        )
                    !plannedTargets.add("${category.folderName}/${entry.name.lowercase()}") ->
                        skipped += SkippedFile(
                            entry,
                            "another file with this name is already moving to " +
                                "${category.folderName}/",
                        )
                    else -> moves += PlannedMove(entry, category)
                }
            }
        return OrganizePlan(moves, skipped)
    }

    /**
     * Same-size groups worth hashing. Size alone never proves a duplicate —
     * these are only candidates; [duplicateGroups] needs matching hashes.
     * Zero-byte and unknown-size files are excluded (every empty file would
     * "match", and deleting them saves nothing).
     */
    fun duplicateCandidates(entries: List<SafFileEntry>): List<List<SafFileEntry>> =
        entries
            .filter { !it.isDirectory && it.sizeBytes > 0 }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size > 1 }
            .sortedByDescending { it.first().sizeBytes }

    /**
     * Proven duplicates: same size AND same content hash. [hashByDocumentId]
     * comes from hashing only the [duplicateCandidates], so a big folder is
     * never read end to end. The keeper is the shallowest path, then the
     * oldest copy, then name order — deterministic and explainable.
     */
    fun duplicateGroups(
        entries: List<SafFileEntry>,
        hashByDocumentId: Map<String, String>,
    ): List<DuplicateGroup> =
        entries
            .filter { !it.isDirectory && it.sizeBytes > 0 && hashByDocumentId[it.documentId] != null }
            .groupBy { it.sizeBytes to hashByDocumentId.getValue(it.documentId) }
            .values
            .filter { it.size > 1 }
            .map { group ->
                val ordered = group.sortedWith(
                    compareBy<SafFileEntry> { it.relativePath.count { c -> c == '/' } }
                        .thenBy { if (it.relativePath.isEmpty()) 0 else 1 }
                        .thenBy { it.lastModifiedMillis }
                        .thenBy { it.name.lowercase() },
                )
                DuplicateGroup(
                    files = ordered,
                    sizeBytes = ordered.first().sizeBytes,
                    hashHex = hashByDocumentId.getValue(ordered.first().documentId),
                )
            }
            .sortedByDescending { it.reclaimableBytes }

    /** Biggest files first, at or above [minBytes], capped at [limit]. */
    fun largeFiles(
        entries: List<SafFileEntry>,
        minBytes: Long = 10L * 1024 * 1024,
        limit: Int = 30,
    ): List<SafFileEntry> =
        entries
            .filter { !it.isDirectory && it.sizeBytes >= minBytes }
            .sortedByDescending { it.sizeBytes }
            .take(limit)

    /** Folder totals for the header line: file count + known bytes. */
    fun totals(entries: List<SafFileEntry>): Pair<Int, Long> {
        val files = entries.filter { !it.isDirectory }
        return files.size to files.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    }
}
