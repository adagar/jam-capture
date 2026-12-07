package io.github.adagar.jamcapture.ui

import android.media.MediaPlayer
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

private const val TAG = "ScrubPlayer"

/** After a seek, MediaPlayer can report the old position until the seek completes; trust it after this. */
private const val SEEK_GRACE_MS = 1_000L

/**
 * Plays a session's recording from any point and runs freely to its end: it doesn't stop at a
 * song's end. Supports scrubbing with short audio snippets. Main thread only.
 *
 * The playhead ([positionMs], valid once [hasPosition]) stays where it was after a pause, so
 * it can be shown and resumed; it's only forgotten with the player.
 *
 * Every failure to open or play the audio, whether at once (in [playFrom], [scrubStart]) or
 * later (preparing in the background, a seek while scrubbing, a playback error), releases the
 * player and calls [onFailure] once, so the screen can say so.
 */
internal class ScrubPlayer(private val audioPath: String) {
    /** Playing on its own (not scrubbing). */
    var isPlaying by mutableStateOf(false)
        private set

    /** A finger is scrubbing; [positionMs] follows it. */
    var isScrubbing by mutableStateOf(false)
        private set

    /** Whether there's a playhead: something was played or scrubbed since the screen opened. */
    var hasPosition by mutableStateOf(false)
        private set

    /** The playhead in the recording: the playback position, or the finger while scrubbing. */
    var positionMs by mutableLongStateOf(0L)
        private set

    /** Called (on the main thread) each time the audio couldn't be opened or played; it's already released. */
    var onFailure: (() -> Unit)? = null

    private var player: MediaPlayer? = null
    private var prepared = false

    /** Where to seek, and whether to start, once the player finishes preparing (off the main thread). */
    private var pendingSeekMs: Long? = null
    private var pendingStart = false

    /** Whether the audio is (or will be, once prepared) running. */
    private var audioRunning = false
    private var seeking = false
    private var seekStartedAt = 0L

    // Scrub state, for scrubAudioAction.
    private var scrubTargetMs = 0L
    private var lastSeekAt = SCRUB_NEVER
    private var lastSeekTargetMs = 0L
    private var lastMoveAt = SCRUB_NEVER

    /** Plays from [ms] on to the end of the recording. Returns false if the audio couldn't be played. */
    fun playFrom(ms: Long): Boolean {
        val target = ms.coerceAtLeast(0L)
        isScrubbing = false
        positionMs = target
        hasPosition = true
        return try {
            seekAndStart(target)
            isPlaying = true
            true
        } catch (e: Exception) {
            fail("Couldn't play $audioPath", e)
            false
        }
    }

    /** Pauses, keeping the playhead where it is. */
    fun pause() {
        if (isPlaying) refreshPosition()
        isPlaying = false
        isScrubbing = false
        stopAudio()
    }

    /** Pauses if playing, else plays on from the playhead (or the start). */
    fun toggle(): Boolean {
        if (isPlaying) {
            pause()
            return true
        }
        return playFrom(if (hasPosition) positionMs else 0L)
    }

    /**
     * A finger started scrubbing. The audio keeps doing what it was doing until the first
     * [scrubTo]. Returns false if the audio couldn't be opened.
     */
    fun scrubStart(): Boolean {
        if (isPlaying) refreshPosition()
        return try {
            if (player == null) createPlayer()
            isPlaying = false
            isScrubbing = true
            hasPosition = true
            scrubTargetMs = positionMs
            lastSeekAt = SCRUB_NEVER
            lastSeekTargetMs = positionMs
            lastMoveAt = SystemClock.uptimeMillis()
            true
        } catch (e: Exception) {
            fail("Couldn't open $audioPath", e)
            false
        }
    }

    /** The finger is at [ms]: the playhead follows at once; the audio follows in throttled snippets. */
    fun scrubTo(ms: Long) {
        if (!isScrubbing) return
        val target = ms.coerceAtLeast(0L)
        positionMs = target
        val now = SystemClock.uptimeMillis()
        if (target != scrubTargetMs) {
            scrubTargetMs = target
            lastMoveAt = now
        }
        applyScrub(now)
    }

    /**
     * The finger lifted at [ms]: play on from there, whether or not it was playing before.
     * Returns false if it didn't play: the audio failed (already reported to [onFailure]), or the
     * scrub had already ended (the screen paused it, say on going to the background).
     */
    fun scrubEnd(ms: Long): Boolean {
        if (!isScrubbing) return false
        return playFrom(ms)
    }

    /**
     * The scrub gesture was cancelled rather than lifted (the strip left the screen, or the
     * gesture was taken away): leave scrub mode paused, with the playhead where the finger was.
     * Playing on from a point the finger never let go of would be a surprise.
     */
    fun scrubCancel() {
        if (isScrubbing) pause()
    }

    /**
     * Call every 50–100 ms while [isPlaying] or [isScrubbing]: refreshes [positionMs] from the
     * player, or, while scrubbing, pauses the snippet when the finger holds still.
     */
    fun poll() {
        if (isScrubbing) {
            applyScrub(SystemClock.uptimeMillis())
        } else if (isPlaying) {
            refreshPosition()
        }
    }

    /** Pauses with the playhead at [ms] (the end of the recording). */
    fun pauseAt(ms: Long) {
        pause()
        positionMs = ms.coerceAtLeast(0L)
    }

    fun release() {
        val mp = player
        player = null
        prepared = false
        pendingSeekMs = null
        pendingStart = false
        audioRunning = false
        seeking = false
        isPlaying = false
        isScrubbing = false
        try {
            mp?.release()
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't release the player", e)
        }
    }

    private fun applyScrub(now: Long) {
        val action = scrubAudioAction(
            nowMs = now,
            targetMs = scrubTargetMs,
            lastSeekAtMs = lastSeekAt,
            lastSeekTargetMs = lastSeekTargetMs,
            lastMoveAtMs = lastMoveAt,
            audioRunning = audioRunning,
        )
        when (action) {
            ScrubAudio.NONE -> Unit
            ScrubAudio.SEEK -> {
                lastSeekAt = now
                lastSeekTargetMs = scrubTargetMs
                try {
                    seekAndStart(scrubTargetMs)
                } catch (e: Exception) {
                    fail("Couldn't scrub $audioPath", e)
                }
            }
            ScrubAudio.PAUSE -> stopAudio()
        }
    }

    /** Seeks to [ms] and runs the audio, now or once prepared. Throws if the player can't be made. */
    private fun seekAndStart(ms: Long) {
        val mp = player ?: createPlayer()
        audioRunning = true
        if (!prepared) {
            pendingSeekMs = ms
            pendingStart = true
            return
        }
        seekTo(mp, ms)
        if (!mp.isPlaying) mp.start()
    }

    private fun seekTo(mp: MediaPlayer, ms: Long) {
        seeking = true
        seekStartedAt = SystemClock.uptimeMillis()
        // Closest, not previous sync: AAC frames are all sync points, so it costs no more.
        mp.seekTo(ms, MediaPlayer.SEEK_CLOSEST)
    }

    private fun stopAudio() {
        pendingStart = false
        audioRunning = false
        try {
            val mp = player
            if (mp != null && prepared && mp.isPlaying) mp.pause()
        } catch (e: IllegalStateException) {
            // Releasing stops it too; the next play makes a new player.
            Log.w(TAG, "Couldn't pause $audioPath", e)
            release()
        }
    }

    /** Logs [e], releases the player and reports it to [onFailure]. */
    private fun fail(message: String, e: Throwable?) {
        Log.w(TAG, message, e)
        release()
        onFailure?.invoke()
    }

    /** Reads the player's position into [positionMs], unless it's loading or just seeked. */
    private fun refreshPosition() {
        val mp = player ?: return
        if (!prepared) return
        if (seeking && SystemClock.uptimeMillis() - seekStartedAt < SEEK_GRACE_MS) return
        try {
            positionMs = mp.currentPosition.toLong()
        } catch (e: IllegalStateException) {
            // Keep the last known position.
        }
    }

    /** Creates the player and starts preparing it in the background; a pending seek and start run once it's ready. */
    private fun createPlayer(): MediaPlayer {
        val mp = MediaPlayer()
        try {
            mp.setDataSource(audioPath)
            mp.setOnPreparedListener { readyPlayer ->
                if (player !== readyPlayer) return@setOnPreparedListener // released meanwhile
                prepared = true
                val seekMs = pendingSeekMs
                val start = pendingStart
                pendingSeekMs = null
                pendingStart = false
                try {
                    if (seekMs != null) seekTo(readyPlayer, seekMs)
                    if (start) readyPlayer.start()
                } catch (e: IllegalStateException) {
                    fail("Couldn't start $audioPath", e)
                }
            }
            mp.setOnSeekCompleteListener { seeking = false }
            mp.setOnCompletionListener { donePlayer ->
                if (player !== donePlayer) return@setOnCompletionListener
                // The end of the recording: paused there. A scrub carries on; its next move seeks back.
                audioRunning = false
                if (!isScrubbing && isPlaying) {
                    isPlaying = false
                    try {
                        positionMs = donePlayer.duration.toLong().coerceAtLeast(positionMs)
                    } catch (e: IllegalStateException) {
                        // Keep the last known position.
                    }
                }
            }
            mp.setOnErrorListener { failedPlayer, what, extra ->
                // A failed async prepare, or an error while playing or seeking.
                if (player === failedPlayer) fail("Playback error $what/$extra for $audioPath", null)
                true
            }
            prepared = false
            mp.prepareAsync()
        } catch (e: Exception) {
            mp.release()
            throw e
        }
        player = mp
        return mp
    }
}
