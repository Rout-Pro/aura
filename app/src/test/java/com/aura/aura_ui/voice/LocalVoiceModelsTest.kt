package com.aura.aura_ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

class LocalVoiceModelsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val model = LocalVoiceModels.Model(
        dirName = "vits-piper-hi_IN-test-medium",
        repo = "csukuangfj/vits-piper-hi_IN-test-medium",
        files = listOf("hi_IN-test-medium.onnx", "tokens.txt", "espeak-ng-data/lang/inc/hi"),
        approxMb = 65,
    )

    /** Sparse file of [size] bytes (the >10 MB onnx floor should not cost real disk in tests). */
    private fun sized(root: File, name: String, size: Long): File {
        val file = File(root, name)
        file.parentFile?.mkdirs()
        RandomAccessFile(file, "rw").use { it.setLength(size) }
        return file
    }

    private fun completeModel(root: File, marker: String?) {
        sized(root, "hi_IN-test-medium.onnx", 60_000_000)
        sized(root, "tokens.txt", 1_000)
        sized(root, "espeak-ng-data/lang/inc/hi", 200)
        if (marker != null) File(root, ".complete").writeText(marker)
    }

    private fun sizesMarker() = LocalVoiceModels.markerText(
        mapOf(
            "hi_IN-test-medium.onnx" to 60_000_000L,
            "tokens.txt" to 1_000L,
            "espeak-ng-data/lang/inc/hi" to 200L,
        ),
    )

    @Test
    fun `marker round-trips file sizes`() {
        val sizes = mapOf("a.onnx" to 60_000_000L, "espeak-ng-data/lang/inc/hi" to 200L)
        assertEquals(sizes, LocalVoiceModels.parseMarker(LocalVoiceModels.markerText(sizes)))
        assertTrue(LocalVoiceModels.parseMarker("").isEmpty())
        assertTrue(LocalVoiceModels.parseMarker("garbage without tabs").isEmpty())
    }

    @Test
    fun `ready only when marker, files and recorded sizes all check out`() {
        val root = tmp.newFolder()
        assertFalse(LocalVoiceModels.isReadyDir(root, model)) // nothing downloaded
        completeModel(root, marker = null)
        assertFalse(LocalVoiceModels.isReadyDir(root, model)) // files but no marker
        File(root, ".complete").writeText(sizesMarker())
        assertTrue(LocalVoiceModels.isReadyDir(root, model))
    }

    @Test
    fun `old empty marker still counts when every file exists and is sane`() {
        val root = tmp.newFolder()
        completeModel(root, marker = "")
        assertTrue(LocalVoiceModels.isReadyDir(root, model))
    }

    @Test
    fun `corrupt or truncated files are not ready`() {
        val root = tmp.newFolder()
        completeModel(root, marker = sizesMarker())
        // Truncated onnx: below the 10 MB floor and no longer the recorded size.
        sized(root, "hi_IN-test-medium.onnx", 5_000_000)
        assertFalse(LocalVoiceModels.isReadyDir(root, model))

        val root2 = tmp.newFolder()
        completeModel(root2, marker = sizesMarker())
        // Plausible size but not the recorded one (partial overwrite / wrong file).
        sized(root2, "tokens.txt", 999)
        assertFalse(LocalVoiceModels.isReadyDir(root2, model))

        val root3 = tmp.newFolder()
        completeModel(root3, marker = "")
        sized(root3, "tokens.txt", 0) // empty tokens, old marker: sanity alone must catch it
        assertFalse(LocalVoiceModels.isReadyDir(root3, model))

        val root4 = tmp.newFolder()
        completeModel(root4, marker = sizesMarker())
        File(root4, "espeak-ng-data/lang/inc/hi").delete() // missing file behind a good marker
        assertFalse(LocalVoiceModels.isReadyDir(root4, model))
    }

    @Test
    fun `size sanity floors Piper onnx but not Moonshine graphs`() {
        assertFalse(LocalVoiceModels.isSaneSize(model, "hi_IN-test-medium.onnx", 10_000_000))
        assertTrue(LocalVoiceModels.isSaneSize(model, "hi_IN-test-medium.onnx", 10_000_001))
        assertFalse(LocalVoiceModels.isSaneSize(model, "tokens.txt", 0))
        assertTrue(LocalVoiceModels.isSaneSize(model, "tokens.txt", 1))
        assertTrue(
            LocalVoiceModels.isSaneSize(LocalVoiceModels.MOONSHINE, "preprocess.onnx", 1_000_000),
        )
        assertFalse(LocalVoiceModels.isSaneSize(LocalVoiceModels.MOONSHINE, "tokens.txt", 0))
    }
}
