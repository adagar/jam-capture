package io.github.adagar.jamcapture.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class YamnetClassesTest {

    /** display_name by index, from the class map shipped in the APK. */
    private val names: List<String> by lazy { loadClassMap() }

    private fun loadClassMap(): List<String> {
        // Unit tests run with the module directory as the working directory.
        val lines = File("src/main/assets/yamnet_class_map.csv").readLines().filter { it.isNotBlank() }
        assertEquals(listOf("index", "mid", "display_name"), parseCsvLine(lines.first()))
        return lines.drop(1).mapIndexed { i, line ->
            val fields = parseCsvLine(line)
            assertEquals("fields in row $i: $line", 3, fields.size)
            assertEquals(i, fields[0].toInt())
            fields[2]
        }
    }

    /** Splits one CSV line, honoring double-quoted fields (which may contain commas and "" escapes). */
    private fun parseCsvLine(line: String): List<String> {
        val fields = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                inQuotes && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> {
                    field.append('"')
                    i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    fields += field.toString()
                    field.setLength(0)
                }
                else -> field.append(c)
            }
            i++
        }
        fields += field.toString()
        return fields
    }

    private fun musicNames() = YamnetClasses.MUSIC_INDICES.map { names[it] }.toSet()
    private fun speechNames() = YamnetClasses.SPEECH_INDICES.map { names[it] }.toSet()

    @Test
    fun `class map has 521 classes with the expected anchors`() {
        assertEquals(YamnetClasses.NUM_CLASSES, names.size)
        assertEquals("Speech", names[YamnetClasses.SPEECH])
        assertEquals("Music", names[YamnetClasses.MUSIC])
        assertEquals("Silence", names[YamnetClasses.SILENCE])
        assertEquals("Sine wave", names[495])
        assertEquals("Child speech, kid speaking", names[1])
    }

    @Test
    fun `music indices stay inside the vocal-music and music blocks`() {
        // Boundaries of the blocks, checked by name.
        assertEquals("Sigh", names[23])
        assertEquals("Singing", names[24])
        assertEquals("Rapping", names[31])
        assertEquals("Humming", names[32])
        assertEquals("Whale vocalization", names[131])
        assertEquals("Music", names[132])
        assertEquals("Scary music", names[276])
        assertEquals("Wind", names[277])

        for (i in YamnetClasses.MUSIC_INDICES) {
            assertTrue("index $i (${names[i]}) is outside the music blocks", i in 24..31 || i in 132..276)
        }
        assertEquals(
            "duplicate music indices",
            YamnetClasses.MUSIC_INDICES.size,
            YamnetClasses.MUSIC_INDICES.toSet().size,
        )
    }

    @Test
    fun `band instruments, vocals and genres count as music`() {
        val music = musicNames()
        for (name in listOf(
            "Music", "Musical instrument", "Guitar", "Electric guitar", "Bass guitar", "Acoustic guitar",
            "Drum kit", "Drum", "Snare drum", "Cymbal", "Hi-hat", "Piano", "Keyboard (musical)",
            "Synthesizer", "Hammond organ", "Saxophone", "Trumpet", "Harmonica",
            "Singing", "Choir", "Rapping", "Rock music", "Jazz", "Blues", "Funk", "Song",
        )) {
            assertTrue("$name should count as music", name in music)
        }
        for (name in listOf("Tuning fork", "Bicycle bell", "Wind chime", "Church bell", "Speech", "Humming", "Wind")) {
            assertFalse("$name should not count as music", name in music)
        }
    }

    @Test
    fun `speech indices are talking and never singing or music`() {
        assertEquals(
            setOf(
                "Speech", "Child speech, kid speaking", "Conversation", "Narration, monologue", "Babbling",
                "Whispering", "Laughter", "Chatter", "Hubbub, speech noise, speech babble",
            ),
            speechNames(),
        )
        val overlap = YamnetClasses.SPEECH_INDICES.toSet() intersect YamnetClasses.MUSIC_INDICES.toSet()
        assertTrue("speech and music overlap: $overlap", overlap.isEmpty())
        for (name in speechNames()) {
            assertFalse(name, name.contains("sing", ignoreCase = true) || name.contains("music", ignoreCase = true))
        }
    }

    @Test
    fun `scores reduce to the max over each class set`() {
        val scores = FloatArray(YamnetClasses.NUM_CLASSES) { 0.01f }
        scores[YamnetClasses.MUSIC] = 0.4f
        scores[137] = 0.7f // Bass guitar
        scores[24] = 0.2f // Singing
        scores[2] = 0.3f // Conversation
        scores[YamnetClasses.SPEECH] = 0.6f
        scores[494] = 0.99f // Silence counts as neither
        scores[199] = 0.95f // Tuning fork isn't music

        val (music, speech) = YamnetClasses.scoresToMusicSpeech(scores)
        assertEquals(0.7f, music, 0f)
        assertEquals(0.6f, speech, 0f)
        assertEquals(music, YamnetClasses.music(scores), 0f)
        assertEquals(speech, YamnetClasses.speech(scores), 0f)

        val zeros = YamnetClasses.scoresToMusicSpeech(FloatArray(YamnetClasses.NUM_CLASSES))
        assertEquals(0f, zeros.first, 0f)
        assertEquals(0f, zeros.second, 0f)
    }
}
