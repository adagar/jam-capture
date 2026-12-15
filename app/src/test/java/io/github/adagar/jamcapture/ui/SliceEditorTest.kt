package io.github.adagar.jamcapture.ui

import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SegmentKind
import io.github.adagar.jamcapture.data.TakeStore
import org.junit.Assert.assertEquals
import org.junit.Test

class SliceEditorTest {
    private val names = listOf("Velvet Morning", "Vapour Trail", "Slow Velvet", "Moonlight", "Harvest", "Velvet Two")

    @Test
    fun suggestionsMatchAnywhereWithStartsFirst() {
        assertEquals(listOf("Velvet Morning", "Velvet Two", "Slow Velvet"), nameSuggestions(names, "velv"))
    }

    @Test
    fun noSuggestionsForBlankOrAnExactName() {
        assertEquals(emptyList<String>(), nameSuggestions(names, "  "))
        assertEquals(emptyList<String>(), nameSuggestions(listOf("Velvet Morning", "Velvet Two"), " velvet morning"))
        assertEquals(emptyList<String>(), nameSuggestions(listOf("Harvest"), "HARVEST"))
    }

    @Test
    fun atMostFourSuggestions() {
        assertEquals(4, nameSuggestions(names, "e").size)
    }

    @Test
    fun songNamesAreTidiedOrUntitled() {
        assertEquals("Velvet Morning", TakeStore.songName("  Velvet   Morning "))
        assertEquals("Untitled", TakeStore.songName("   "))
    }

    @Test
    fun labelsNumberEachKindSeparately() {
        val slices = listOf(
            Segment(0, 10_000, SegmentKind.SONG),
            Segment(20_000, 25_000, SegmentKind.FRAGMENT),
            Segment(30_000, 90_000, SegmentKind.SONG),
        )
        assertEquals("SONG 01", sliceLabel(slices, 0))
        assertEquals("BIT 01", sliceLabel(slices, 1))
        assertEquals("SONG 02", sliceLabel(slices, 2))
    }
}
