package io.github.adagar.jamcapture.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.Locale

class FeatureFileTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val frames = List(50) { i -> FrameFeatures(i * 500L, -90f + i * 1.7f, (i % 10) / 10f, 1f - (i % 7) / 7f) }

    private fun assertIOException(file: File) {
        try {
            FeatureFile.read(file)
        } catch (e: IOException) {
            return
        }
        throw AssertionError("expected an IOException reading $file")
    }

    @Test
    fun `round trip`() {
        val file = File(tmp.root, "session-1.features")
        FeatureFile.write(file, frames)
        assertEquals(frames, FeatureFile.read(file))
    }

    @Test
    fun `round trip of an empty session`() {
        val file = File(tmp.root, "empty.features")
        FeatureFile.write(file, emptyList())
        assertEquals(emptyList<FrameFeatures>(), FeatureFile.read(file))
    }

    @Test
    fun `round trip keeps special float values`() {
        val odd = listOf(FrameFeatures(0, -90f, 0f, 1f), FrameFeatures(500, Float.NaN, -0f, Float.MIN_VALUE))
        val file = File(tmp.root, "odd.features")
        FeatureFile.write(file, odd)
        assertEquals(odd, FeatureFile.read(file))
    }

    @Test
    fun `write replaces an existing file and leaves no temp files`() {
        val file = File(tmp.root, "session-2.features")
        FeatureFile.write(file, frames)
        FeatureFile.write(file, frames.take(3))
        assertEquals(frames.take(3), FeatureFile.read(file))
        assertEquals(listOf(file.name), tmp.root.list()!!.toList())
    }

    @Test
    fun `missing file is an IOException`() {
        assertIOException(File(tmp.root, "nope.features"))
    }

    @Test
    fun `truncated file is an IOException`() {
        val file = File(tmp.root, "t.features")
        FeatureFile.write(file, frames)
        val bytes = file.readBytes()
        for (len in listOf(0, 3, 8, 15, 16, bytes.size - 1, bytes.size - 12)) {
            file.writeBytes(bytes.copyOf(len))
            assertIOException(file)
        }
    }

    @Test
    fun `file with extra bytes is an IOException`() {
        val file = File(tmp.root, "x.features")
        FeatureFile.write(file, frames)
        file.appendBytes(byteArrayOf(1, 2, 3))
        assertIOException(file)
    }

    @Test
    fun `garbage file is an IOException`() {
        val file = File(tmp.root, "g.features")
        file.writeText("This is not a feature file, it is a shopping list: eggs, milk, guitar strings.")
        assertIOException(file)
    }

    @Test
    fun `unsupported version is an IOException`() {
        val file = File(tmp.root, "v.features")
        FeatureFile.write(file, frames)
        val bytes = file.readBytes()
        bytes[4] = 99 // version, little-endian int after the 4-byte magic
        file.writeBytes(bytes)
        assertIOException(file)
    }

    @Test
    fun `directory is an IOException`() {
        assertIOException(tmp.newFolder("dir.features"))
    }

    @Test
    fun `csv has a header and dot-decimal rows`() {
        val saved = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY) // decimal comma by default
        try {
            val out = StringBuilder()
            FeatureFile.writeCsv(
                listOf(FrameFeatures(0, -90f, 0f, 0f), FrameFeatures(12_500, -23.4123f, 0.8734f, 0.0121f)),
                out,
            )
            assertEquals(
                listOf("time_s,rms_db,music,speech", "0.0,-90.00,0.000,0.000", "12.5,-23.41,0.873,0.012"),
                out.lines().filter { it.isNotEmpty() },
            )
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test
    fun `csv of no frames is just the header`() {
        val out = StringBuilder()
        FeatureFile.writeCsv(emptyList(), out)
        assertEquals("time_s,rms_db,music,speech\n", out.toString())
    }
}
