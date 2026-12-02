package io.github.adagar.jamcapture.recording

import android.content.Context
import android.os.StatFs
import java.io.File

/**
 * Where recordings live. Files are named `session-<startedAtMillis>.<ext>`:
 * `.aac` while recording (crash-safe ADTS) and `.m4a` once saved.
 */
object RecordingFiles {
    private const val PREFIX = "session-"
    const val IN_PROGRESS_EXT = "aac"
    const val FINAL_EXT = "m4a"

    fun dir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "recordings").apply { mkdirs() }
    }

    fun inProgressFile(context: Context, startedAt: Long) =
        File(dir(context), "$PREFIX$startedAt.$IN_PROGRESS_EXT")

    fun finalFileFor(inProgress: File) =
        File(inProgress.parentFile, "${inProgress.nameWithoutExtension}.$FINAL_EXT")

    /** Leftover in-progress files, e.g. from a recording the system killed. */
    fun interrupted(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile && f.extension == IN_PROGRESS_EXT }?.toList().orEmpty()

    fun freeBytes(context: Context): Long =
        runCatching { StatFs(dir(context).path).availableBytes }.getOrDefault(0L)

    fun startedAtFromName(name: String): Long? =
        name.takeIf { it.startsWith(PREFIX) }
            ?.removePrefix(PREFIX)
            ?.substringBefore('.')
            ?.toLongOrNull()
}
