package io.github.adagar.jamcapture.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** One recorded jam session: a single long audio file. */
@Entity(tableName = "sessions")
data class Session(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Wall-clock time the recording started, in epoch milliseconds. Unique per session. */
    val startedAt: Long,
    val durationMs: Long,
    /** Absolute path of the session's audio (.m4a, or .aac if repackaging failed). */
    val audioPath: String,
    val sizeBytes: Long,
    /** Which microphone mode was used, e.g. "Unprocessed" or "Standard"; "Recovered" or "Imported" otherwise. */
    val audioSource: String,
    val analysisState: String = AnalysisState.PENDING,
)

object AnalysisState {
    const val PENDING = "pending"
    const val RUNNING = "running"
    const val DONE = "done"
    const val FAILED = "failed"
}
