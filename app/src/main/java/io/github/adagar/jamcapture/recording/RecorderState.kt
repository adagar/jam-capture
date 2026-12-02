package io.github.adagar.jamcapture.recording

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface RecorderStatus {
    /** Not recording. [message] reports how the last recording ended, if there's news. */
    data class Idle(val message: String? = null, val isError: Boolean = false) : RecorderStatus

    data class Recording(
        val startedAt: Long,
        val elapsedMs: Long,
        val level: LevelReading,
        val sourceLabel: String,
    ) : RecorderStatus

    data object Saving : RecorderStatus
}

/** Recording status shared between [RecordingService] and the UI. */
object RecorderState {
    private val _status = MutableStateFlow<RecorderStatus>(RecorderStatus.Idle())
    val status: StateFlow<RecorderStatus> = _status.asStateFlow()

    /** The file being written right now, so recovery never touches it. */
    @Volatile
    var activeFile: java.io.File? = null

    fun set(status: RecorderStatus) {
        _status.value = status
    }

    fun clearMessage() {
        val current = _status.value
        if (current is RecorderStatus.Idle && current.message != null) _status.value = RecorderStatus.Idle()
    }
}
