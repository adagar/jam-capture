package io.github.adagar.jamcapture.analysis

/**
 * Which of YAMNet's 521 AudioSet classes count as "music" and as "speech", and how
 * a frame's class scores are reduced to the two numbers the segmenter uses.
 *
 * Indices refer to `assets/yamnet_class_map.csv`; `YamnetClassesTest` checks them
 * against the names in that file.
 */
object YamnetClasses {
    const val NUM_CLASSES = 521

    const val SPEECH = 0
    const val MUSIC = 132
    const val SILENCE = 494

    /**
     * Music: the whole AudioSet music block, 132 (Music) through 276 (Scary music) —
     * instruments, genres, song and mood classes — except bells and chimes
     * (195..202: bells, tuning fork, wind chime, change ringing), which are mostly
     * not band instruments. Plus singing and other vocal music, 24 (Singing) through
     * 31 (Rapping), since a jam usually has vocals.
     */
    val MUSIC_INDICES: IntArray =
        ((24..31) + (132..194) + (203..276)).toIntArray()

    /**
     * Speech: people talking between songs. Speech, child speech, conversation,
     * narration, babbling (0..4), whispering (12), laughter (13), chatter (63) and
     * speech babble (65). Shouting and singing are left out, as they're common inside songs.
     */
    val SPEECH_INDICES: IntArray = intArrayOf(0, 1, 2, 3, 4, 12, 13, 63, 65)

    /** Highest score among [MUSIC_INDICES]. */
    fun music(scores: FloatArray): Float = maxOf(scores, MUSIC_INDICES)

    /** Highest score among [SPEECH_INDICES]. */
    fun speech(scores: FloatArray): Float = maxOf(scores, SPEECH_INDICES)

    /** Reduces one frame's [NUM_CLASSES] scores to (music, speech), each 0..1. */
    fun scoresToMusicSpeech(scores: FloatArray): Pair<Float, Float> = music(scores) to speech(scores)

    private fun maxOf(scores: FloatArray, indices: IntArray): Float {
        require(scores.size >= NUM_CLASSES) { "Expected $NUM_CLASSES scores, got ${scores.size}" }
        var best = 0f
        for (i in indices) {
            val s = scores[i]
            if (s > best) best = s
        }
        return best.coerceIn(0f, 1f)
    }
}
