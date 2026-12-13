package com.aura.aura_ui.filetools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileToolsLogicTest {

    private fun entry(
        id: String,
        name: String,
        size: Long = 1000,
        mime: String? = null,
        path: String = "",
        modified: Long = 0,
        dir: Boolean = false,
    ) = SafFileEntry(id, name, mime, size, modified, dir, "root", path)

    @Test fun `categorize by mime first then extension`() {
        assertEquals(FileCategory.IMAGES, categorizeFile("x.bin", "image/png"))
        assertEquals(FileCategory.VIDEOS, categorizeFile("clip.mp4", null))
        assertEquals(FileCategory.DOCUMENTS, categorizeFile("notes", "application/pdf"))
        assertEquals(FileCategory.ARCHIVES, categorizeFile("backup.zip", "application/octet-stream"))
        assertEquals(FileCategory.APPS, categorizeFile("app.apk", null))
        assertEquals(FileCategory.AUDIO, categorizeFile("song", "audio/mpeg"))
        assertEquals(FileCategory.OTHER, categorizeFile("mystery.xyz", null))
    }

    @Test fun `organize plan moves loose root files into type folders`() {
        val plan = FileToolsLogic.buildOrganizePlan(
            listOf(
                entry("1", "photo.jpg"),
                entry("2", "movie.mp4"),
                entry("3", "doc.pdf"),
            ),
        )
        assertEquals(3, plan.moves.size)
        assertEquals(
            setOf(FileCategory.IMAGES, FileCategory.VIDEOS, FileCategory.DOCUMENTS),
            plan.moves.map { it.category }.toSet(),
        )
        assertTrue(plan.skipped.isEmpty())
    }

    @Test fun `organize plan leaves subfolder files and unknown types alone`() {
        val plan = FileToolsLogic.buildOrganizePlan(
            listOf(
                entry("1", "already.jpg", path = "Images"),
                entry("2", "mystery.xyz"),
                entry("3", "Images", dir = true),
            ),
        )
        assertTrue(plan.isEmpty)
        assertEquals(1, plan.skipped.size)
        assertEquals("mystery.xyz", plan.skipped.first().entry.name)
    }

    @Test fun `organize plan never overwrites an existing name`() {
        val plan = FileToolsLogic.buildOrganizePlan(
            listOf(
                entry("1", "photo.jpg"),
                entry("2", "photo.jpg", path = "Images"),
            ),
        )
        assertTrue(plan.isEmpty)
        assertEquals(1, plan.skipped.size)
        assertTrue(plan.skipped.first().reason.contains("already exists"))
    }

    @Test fun `duplicate candidates need same positive size`() {
        val candidates = FileToolsLogic.duplicateCandidates(
            listOf(
                entry("1", "a.jpg", size = 500),
                entry("2", "b.jpg", size = 500),
                entry("3", "c.jpg", size = 700),
                entry("4", "empty1", size = 0),
                entry("5", "empty2", size = 0),
            ),
        )
        assertEquals(1, candidates.size)
        assertEquals(setOf("1", "2"), candidates.first().map { it.documentId }.toSet())
    }

    @Test fun `duplicates are proven by hash not size alone`() {
        val entries = listOf(
            entry("1", "a.jpg", size = 500),
            entry("2", "b.jpg", size = 500),
            entry("3", "c.jpg", size = 500),
        )
        // Same size, different content: no duplicates.
        assertTrue(
            FileToolsLogic.duplicateGroups(
                entries, mapOf("1" to "aaa", "2" to "bbb", "3" to "ccc"),
            ).isEmpty(),
        )
        // Two identical, one different: exactly one group of two.
        val groups = FileToolsLogic.duplicateGroups(
            entries, mapOf("1" to "aaa", "2" to "aaa", "3" to "ccc"),
        )
        assertEquals(1, groups.size)
        assertEquals(2, groups.first().files.size)
        assertEquals(500L, groups.first().reclaimableBytes)
    }

    @Test fun `keeper is shallowest then oldest and never a delete copy`() {
        val entries = listOf(
            entry("deep", "photo.jpg", size = 500, path = "Images/2024", modified = 100),
            entry("root-new", "photo (1).jpg", size = 500, modified = 900),
            entry("root-old", "photo.jpg", size = 500, modified = 200),
        )
        val group = FileToolsLogic.duplicateGroups(
            entries, entries.associate { it.documentId to "same" },
        ).single()
        assertEquals("root-old", group.keeper.documentId)
        assertEquals(
            setOf("deep", "root-new"),
            group.copies.map { it.documentId }.toSet(),
        )
        assertEquals(1000L, group.reclaimableBytes)
    }

    @Test fun `unhashed files can never be duplicates`() {
        val entries = listOf(entry("1", "a", 500), entry("2", "b", 500))
        assertTrue(FileToolsLogic.duplicateGroups(entries, emptyMap()).isEmpty())
        assertTrue(
            FileToolsLogic.duplicateGroups(entries, mapOf("1" to "x")).isEmpty(),
        )
    }

    @Test fun `large files sorted biggest first with floor and limit`() {
        val mb = 1024L * 1024
        val large = FileToolsLogic.largeFiles(
            listOf(
                entry("1", "small", 5 * mb),
                entry("2", "big", 900 * mb),
                entry("3", "medium", 50 * mb),
                entry("4", "folder", 2000 * mb, dir = true),
            ),
            minBytes = 10 * mb,
            limit = 2,
        )
        assertEquals(listOf("2", "3"), large.map { it.documentId })
    }

    @Test fun `no move or delete without explicit confirmation`() {
        val plan = FileToolsLogic.buildOrganizePlan(listOf(entry("1", "a.jpg")))
        assertNotNull(fileActionRefusal(FileAction.Move(plan), userConfirmed = false))
        assertNull(fileActionRefusal(FileAction.Move(plan), userConfirmed = true))
        val delete = FileAction.Delete(listOf(entry("1", "a.jpg")))
        assertNotNull(fileActionRefusal(delete, userConfirmed = false))
        assertNull(fileActionRefusal(delete, userConfirmed = true))
        // Empty actions are refused even when "confirmed".
        assertNotNull(
            fileActionRefusal(FileAction.Delete(emptyList()), userConfirmed = true),
        )
        assertNotNull(
            fileActionRefusal(
                FileAction.Move(OrganizePlan(emptyList(), emptyList())),
                userConfirmed = true,
            ),
        )
    }

    @Test fun `format bytes is human and honest about unknown`() {
        assertEquals("512 B", formatBytes(512))
        assertEquals("1.5 KB", formatBytes(1536))
        assertEquals("2.0 MB", formatBytes(2L * 1024 * 1024))
        assertEquals("size unknown", formatBytes(-1))
    }
}
