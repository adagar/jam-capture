package io.github.adagar.jamcapture.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.export.ClipCutter
import io.github.adagar.jamcapture.export.NotEnoughSpaceException
import io.github.adagar.jamcapture.export.clipSpaceNeeded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

/** Saves slices as takes: each its own audio file, filed under a song. */
object TakeStore {
    private const val DIR = "takes"

    /** What a save names a take when it's given no name. */
    const val UNTITLED = "Untitled"

    /** A saved take: it's take [number] of [song]. */
    class Saved(val take: Take, val song: Song, val number: Int)

    /** Where takes' audio lives: next to the recordings, in the app's own storage. */
    fun dir(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, DIR).apply { mkdirs() }

    /** The song name a save will use for [typed]: trimmed, spaces collapsed, or [UNTITLED]. */
    fun songName(typed: String): String = typed.trim().replace(Regex("\\s+"), " ").ifEmpty { UNTITLED }

    /**
     * Cuts [segment] of [session] into its own file (without re-encoding when the recording is AAC)
     * and saves it as a take of the song called [name] (made if it's new; names match ignoring
     * case). Cancelling stops the cut and leaves nothing behind. Throws [NotEnoughSpaceException]
     * or an IOException if the audio can't be cut.
     */
    suspend fun save(context: Context, session: Session, segment: Segment, name: String): Saved =
        withContext(Dispatchers.IO) {
            val dir = dir(context)
            if (dir.usableSpace < clipSpaceNeeded(segment.durationMs)) throw NotEnoughSpaceException()
            val createdAt = System.currentTimeMillis()
            val file = File(dir, "take-$createdAt.m4a")
            val scope = this
            ClipCutter.cut(File(session.audioPath), segment.startMs, segment.endMs, file) { scope.isActive }
            try {
                ensureActive()
                val db = AppDatabase.get(context)
                db.withTransaction {
                    val songName = songName(name)
                    val song = db.songDao().byName(songName)
                        ?: try {
                            Song(id = db.songDao().insert(Song(name = songName)), name = songName)
                        } catch (e: SQLiteConstraintException) {
                            db.songDao().byName(songName) ?: throw e
                        }
                    val take = Take(
                        songId = song.id,
                        sessionId = session.id,
                        sessionStartedAt = session.startedAt,
                        startMs = segment.startMs,
                        endMs = segment.endMs,
                        clipPath = file.absolutePath,
                        createdAt = createdAt,
                    )
                    val id = db.takeDao().insert(take)
                    Saved(take.copy(id = id), song, db.takeDao().countForSong(song.id))
                }
            } catch (e: Throwable) {
                file.delete()
                throw e
            }
        }
}
