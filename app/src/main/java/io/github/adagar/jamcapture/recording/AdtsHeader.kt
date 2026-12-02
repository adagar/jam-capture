package io.github.adagar.jamcapture.recording

/**
 * Builds the 7-byte ADTS header that goes in front of each raw AAC frame.
 *
 * Writing ADTS while recording makes the file self-describing frame by frame,
 * so a recording cut short by a crash or a dead battery is still playable up
 * to the last frame written.
 */
object AdtsHeader {
    const val SIZE = 7

    private val SAMPLE_RATES = intArrayOf(
        96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350,
    )

    /** AAC-LC in MPEG-4 Audio Object Type numbering. */
    const val PROFILE_AAC_LC = 2

    /**
     * Writes a header for a frame whose total length, header included, is [packetLength].
     */
    fun write(
        dest: ByteArray,
        packetLength: Int,
        sampleRate: Int,
        channels: Int,
        profile: Int = PROFILE_AAC_LC,
    ) {
        val freqIndex = SAMPLE_RATES.indexOf(sampleRate)
        require(freqIndex >= 0) { "Unsupported sample rate $sampleRate" }
        require(channels in 1..7) { "Unsupported channel count $channels" }
        require(packetLength in SIZE..0x1FFF) { "Packet length $packetLength out of range" }
        require(dest.size >= SIZE) { "Destination too small" }

        dest[0] = 0xFF.toByte()
        dest[1] = 0xF1.toByte() // sync word end, MPEG-4, layer 0, no CRC
        dest[2] = (((profile - 1) shl 6) or (freqIndex shl 2) or (channels shr 2)).toByte()
        dest[3] = (((channels and 3) shl 6) or (packetLength shr 11)).toByte()
        dest[4] = ((packetLength shr 3) and 0xFF).toByte()
        dest[5] = (((packetLength and 7) shl 5) or 0x1F).toByte()
        dest[6] = 0xFC.toByte()
    }
}
