package io.github.adagar.jamcapture.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AdtsHeaderTest {

    private fun header(length: Int, sampleRate: Int = 48_000, channels: Int = 1): ByteArray =
        ByteArray(AdtsHeader.SIZE).also { AdtsHeader.write(it, length, sampleRate, channels) }

    private fun u(b: Byte) = b.toInt() and 0xFF

    @Test
    fun `known header for 48 kHz mono AAC-LC`() {
        val h = header(200)
        assertEquals(0xFF, u(h[0]))
        assertEquals(0xF1, u(h[1]))
        assertEquals(0x4C, u(h[2])) // profile LC, freq index 3, channel high bit 0
        assertEquals(0x40, u(h[3])) // channel config 1, length high bits 0
        assertEquals(0x19, u(h[4]))
        assertEquals(0x1F, u(h[5]))
        assertEquals(0xFC, u(h[6]))
    }

    @Test
    fun `frame length round-trips for small and large frames`() {
        for (length in listOf(7, 8, 200, 371, 1024, 2047, 2048, 6000, 0x1FFF)) {
            val h = header(length)
            val parsed = ((u(h[3]) and 0x03) shl 11) or (u(h[4]) shl 3) or (u(h[5]) shr 5)
            assertEquals("length $length", length, parsed)
        }
    }

    @Test
    fun `sample rate and channels are encoded`() {
        val h = header(100, sampleRate = 44_100, channels = 2)
        assertEquals(4, (u(h[2]) shr 2) and 0x0F) // 44.1 kHz index
        val channels = ((u(h[2]) and 0x01) shl 2) or (u(h[3]) shr 6)
        assertEquals(2, channels)
    }

    @Test
    fun `rejects unsupported values`() {
        assertThrows(IllegalArgumentException::class.java) { header(100, sampleRate = 47_000) }
        assertThrows(IllegalArgumentException::class.java) { header(0x2000) }
        assertThrows(IllegalArgumentException::class.java) { header(3) }
    }
}
