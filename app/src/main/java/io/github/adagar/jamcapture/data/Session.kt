package io.github.adagar.jamcapture.data

import androidx.room.ColumnInfo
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
    /** Why analysis failed, in a sentence or two; set only while [analysisState] is FAILED. */
    val analysisError: String? = null,
    /** The full failure report (versions, stage, stack trace, log), for sharing; null with [analysisError]. */
    val analysisErrorDetail: String? = null,
    /** Its slices were edited in the slice editor: they're the rows in `slices`, not the suggestions. */
    @ColumnInfo(defaultValue = "0") val editedByHand: Boolean = false,
)

object AnalysisState {
    const val PENDING = "pending"
    const val RUNNING = "running"
    const val DONE = "done"
    const val FAILED = "failed"
}
