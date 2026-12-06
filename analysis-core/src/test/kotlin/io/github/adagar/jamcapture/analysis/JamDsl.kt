package io.github.adagar.jamcapture.analysis

import java.util.Random
import kotlin.math.roundToInt

/**
 * Builds synthetic sessions frame by frame, with plausible, seeded (deterministic)
 * classifier outputs for each kind of sound at a jam.
 *
 * ```
 * val s = jam { talk(20); song(180); talk(45); song(240) }
 * ```
 */
class Jam(seed: Long) {
    private val rnd = Random(seed)
    val frames = ArrayList<FrameFeatures>()

    /** Ground truth for every [song] / [rehearse] / [weakPlaying] call, in ms. */
    val played = ArrayList<LongRange>()

    val nowMs: Long get() = frames.size * AnalysisConstants.FRAME_MS
    val totalMs: Long get() = nowMs

    /** The full band playing: loud, clearly music, little speech (vocals register a bit). */
    fun song(sec: Double) = playing(sec) { add(db = -17f..-11f, music = 0.80f..0.95f, speech = 0.02f..0.10f) }

    /** A short burst of the band practicing a part: sounds just like a song. */
    fun rehearse(sec: Double) = song(sec)

    /** Musical but quieter and less confident: e.g. a soft, sparse passage. */
    fun weakPlaying(sec: Double) =
        playing(sec) { add(db = -26f..-22f, music = 0.50f..0.65f, speech = 0.02f..0.08f) }

    /** People talking between songs: quieter, mostly speech. */
    fun talk(sec: Double) = repeatFrames(sec) { add(db = -40f..-30f, music = 0.03f..0.25f, speech = 0.45f..0.85f) }

    /** Someone tuning: medium-quiet, half-musical plucks, no speech. */
    fun tuning(sec: Double) = repeatFrames(sec) { add(db = -32f..-24f, music = 0.35f..0.60f, speech = 0.02f..0.08f) }

    /** Real silence (everyone outside for a break). */
    fun silence(sec: Double) = repeatFrames(sec) { add(db = -72f..-68f, music = 0.00f..0.05f, speech = 0.00f..0.05f) }

    fun song(sec: Int) = song(sec.toDouble())
    fun rehearse(sec: Int) = rehearse(sec.toDouble())
    fun weakPlaying(sec: Int) = weakPlaying(sec.toDouble())
    fun talk(sec: Int) = talk(sec.toDouble())
    fun tuning(sec: Int) = tuning(sec.toDouble())
    fun silence(sec: Int) = silence(sec.toDouble())

    private fun playing(sec: Double, frame: () -> Unit) {
        val start = nowMs
        repeatFrames(sec, frame)
        played += start until nowMs
    }

    private fun repeatFrames(sec: Double, frame: () -> Unit) {
        repeat((sec * 1000 / AnalysisConstants.FRAME_MS).roundToInt()) { frame() }
    }

    private fun add(db: ClosedFloatingPointRange<Float>, music: ClosedFloatingPointRange<Float>, speech: ClosedFloatingPointRange<Float>) {
        frames += FrameFeatures(nowMs, pick(db), pick(music), pick(speech))
    }

    private fun pick(r: ClosedFloatingPointRange<Float>): Float = r.start + rnd.nextFloat() * (r.endInclusive - r.start)
}

fun jam(seed: Long = 42, build: Jam.() -> Unit): Jam = Jam(seed).apply(build)

/** Start (inclusive) and end (exclusive) of a ground-truth range in ms. */
val LongRange.startMs: Long get() = first
val LongRange.endMs: Long get() = last + 1
