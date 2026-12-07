package io.github.adagar.jamcapture.ui

import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SegmentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ScrubbingTest {
    private fun action(
        now: Long,
        target: Long,
        lastSeekAt: Long = SCRUB_NEVER,
        lastSeekTarget: Long = 0L,
        lastMoveAt: Long = now,
        audioRunning: Boolean = true,
    ) = scrubAudioAction(now, target, lastSeekAt, lastSeekTarget, lastMoveAt, audioRunning)

    @Test
    fun `the first move seeks at once`() {
        assertEquals(ScrubAudio.SEEK, action(now = 1_000, target = 60_000, audioRunning = false))
        assertEquals(ScrubAudio.SEEK, action(now = 1_000, target = 60_000, lastSeekTarget = 0, audioRunning = true))
    }

    @Test
    fun `seeks are at most every 120 ms`() {
        assertEquals(ScrubAudio.NONE, action(now = 1_100, target = 90_000, lastSeekAt = 1_000, lastSeekTarget = 60_000))
        assertEquals(ScrubAudio.NONE, action(now = 1_119, target = 90_000, lastSeekAt = 1_000, lastSeekTarget = 60_000))
        assertEquals(ScrubAudio.SEEK, action(now = 1_120, target = 90_000, lastSeekAt = 1_000, lastSeekTarget = 60_000))
    }

    @Test
    fun `small moves don't seek while the snippet plays`() {
        assertEquals(ScrubAudio.NONE, action(now = 2_000, target = 60_150, lastSeekAt = 1_000, lastSeekTarget = 60_000))
        assertEquals(ScrubAudio.SEEK, action(now = 2_000, target = 60_151, lastSeekAt = 1_000, lastSeekTarget = 60_000))
        assertEquals(ScrubAudio.SEEK, action(now = 2_000, target = 59_849, lastSeekAt = 1_000, lastSeekTarget = 60_000))
    }

    @Test
    fun `holding still pauses the audio until the finger moves`() {
        // Still for 250 ms with the snippet running: pause it.
        assertEquals(ScrubAudio.PAUSE, action(now = 2_250, target = 60_000, lastSeekAt = 1_000, lastMoveAt = 2_000))
        // Already paused: nothing more to do.
        assertEquals(
            ScrubAudio.NONE,
            action(now = 2_400, target = 60_000, lastSeekAt = 1_000, lastMoveAt = 2_000, audioRunning = false),
        )
        // Still for less than 250 ms: keep playing.
        assertEquals(ScrubAudio.NONE, action(now = 2_249, target = 60_000, lastSeekAt = 1_000, lastSeekTarget = 60_000, lastMoveAt = 2_000))
        // Moving again after a hold, even a little: seek and play.
        assertEquals(
            ScrubAudio.SEEK,
            action(now = 3_000, target = 60_040, lastSeekAt = 1_000, lastSeekTarget = 60_000, lastMoveAt = 3_000, audioRunning = false),
        )
    }

    private val songA = Segment(10_000, 100_000, SegmentKind.SONG)
    private val songB = Segment(100_000, 200_000, SegmentKind.SONG)
    private val bit = Segment(250_000, 260_000, SegmentKind.FRAGMENT)
    private val segments = listOf(songA, songB, bit)

    @Test
    fun `segment under the playhead`() {
        assertSame(songA, segmentAt(segments, 10_000))
        assertSame(songA, segmentAt(segments, 99_999))
        assertSame(songB, segmentAt(segments, 100_000))
        assertSame(bit, segmentAt(segments, 255_000))
        assertNull(segmentAt(segments, 5_000))
        assertNull(segmentAt(segments, 220_000))
        assertNull(segmentAt(segments, 260_000))
    }

    @Test
    fun `a playhead on a song's end stays with that song`() {
        assertSame(songA, segmentAt(segments, 100_000, prefer = songA))
        assertSame(bit, segmentAt(segments, 260_000, prefer = bit))
        // Past it, the next one takes over.
        assertSame(songB, segmentAt(segments, 100_001, prefer = songA))
        // A preferred segment that's gone (re-segmented) is ignored.
        assertSame(songB, segmentAt(segments, 100_000, prefer = Segment(10_000, 100_500, SegmentKind.SONG)))
    }

    @Test
    fun `the last segment is found again after the faders move its edges`() {
        assertSame(songB, matchSegment(segments, songB))
        assertSame(songA, matchSegment(segments, Segment(12_000, 95_000, SegmentKind.SONG)))
        // A short bit that grew into a song isn't matched as the song.
        assertNull(matchSegment(segments, Segment(12_000, 30_000, SegmentKind.FRAGMENT)))
        assertNull(matchSegment(segments, null))
    }

    @Test
    fun `while playing, a boundary belongs to the song that starts there`() {
        // Played from a tap on the boundary with A selected: B lights up at once.
        assertSame(songB, segmentUnderPlayhead(segments, 100_000, playing = true, last = songA))
        // Paused (or scrubbed) onto A's end, A stays selected.
        assertSame(songA, segmentUnderPlayhead(segments, 100_000, playing = false, last = songA))
        assertSame(bit, segmentUnderPlayhead(segments, 260_000, playing = false, last = bit))
        // Playing out of a segment into a gap: nothing under the playhead.
        assertNull(segmentUnderPlayhead(segments, 260_000, playing = true, last = bit))
        assertNull(segmentUnderPlayhead(segments, null, playing = false, last = songA))
    }

    private fun key(
        segment: Segment,
        position: Long?,
        playing: Boolean,
        under: Segment? = position?.let { segmentAt(segments, it) },
        detailKey: Boolean,
    ) = segmentKeyAction(segment, position, playing = playing, underPlayhead = under, detailKey = detailKey)

    @Test
    fun `pads pause their song or start it from the beginning`() {
        assertEquals(SegmentKeyAction.PAUSE, key(songA, 50_000, playing = true, detailKey = false))
        assertEquals(SegmentKeyAction.RESTART, key(songA, 50_000, playing = false, detailKey = false))
        assertEquals(SegmentKeyAction.RESTART, key(songA, null, playing = false, detailKey = false))
        // Playing another song, or between songs: start this one.
        assertEquals(SegmentKeyAction.RESTART, key(songA, 150_000, playing = true, detailKey = false))
        assertEquals(SegmentKeyAction.RESTART, key(songA, 220_000, playing = true, detailKey = false))
    }

    @Test
    fun `the detail key resumes a paused playhead inside its song`() {
        assertEquals(SegmentKeyAction.PAUSE, key(songA, 50_000, playing = true, detailKey = true))
        assertEquals(SegmentKeyAction.RESUME, key(songA, 50_000, playing = false, detailKey = true))
        assertEquals(SegmentKeyAction.RESUME, key(songA, 10_000, playing = false, detailKey = true))
        // Parked on the song's end, or elsewhere: start the song again.
        assertEquals(SegmentKeyAction.RESTART, key(songA, 100_000, playing = false, under = songA, detailKey = true))
        assertEquals(SegmentKeyAction.RESTART, key(songA, 150_000, playing = false, detailKey = true))
        assertEquals(SegmentKeyAction.RESTART, key(songA, 220_000, playing = false, detailKey = true))
        assertEquals(SegmentKeyAction.RESTART, key(songA, null, playing = false, detailKey = true))
    }

    @Test
    fun `the detail key pauses playback between songs`() {
        // Playing through the talking after song B, which is still the selected song.
        assertEquals(SegmentKeyAction.PAUSE, key(songB, 220_000, playing = true, detailKey = true))
        // Paused there, it plays song B from its start.
        assertEquals(SegmentKeyAction.RESTART, key(songB, 220_000, playing = false, detailKey = true))
    }
}
