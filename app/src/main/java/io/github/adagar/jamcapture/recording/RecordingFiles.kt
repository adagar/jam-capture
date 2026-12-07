package io.github.adagar.jamcapture.recording

import android.content.Context
import android.os.StatFs
import java.io.File

/**
 * Where recordings live. Files are named `session-<startedAtMillis>.<ext>`:
 * `.aac` while recording (crash-safe ADTS) and `.m4a` once saved.
 *
 * Imported recordings are copies in the [importedDir] subfolder, named
 * `import-<startedAtMillis>-<importedAtMillis>.<ext>` (`.part` while copying), so a file deleted
 * and imported again never reuses an old name. Being in a subfolder keeps them out
 * of [interrupted], so crash recovery never mistakes an imported `.aac` for a cut-off recording.
 */
object RecordingFiles {
    private const val PREFIX = "session-"
    const val IN_PROGRESS_EXT = "aac"
    const val FINAL_EXT = "m4a"

    private const val IMPORTED_DIR = "imported"
    private const val IMPORT_PREFIX = "import-"
    const val PARTIAL_EXT = "part"

    fun dir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "recordings").apply { mkdirs() }
    }

    fun inProgressFile(context: Context, startedAt: Long) =
        File(dir(context), "$PREFIX$startedAt.$IN_PROGRESS_EXT")

    fun finalFileFor(inProgress: File) =
        File(inProgress.parentFile, "${inProgress.nameWithoutExtension}.$FINAL_EXT")

    /**
     * Leftover in-progress files, e.g. from a recording the system killed. Only the top level of
     * [dir]: imported copies in [importedDir] are never listed here.
     */
    fun interrupted(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile && f.extension == IN_PROGRESS_EXT }?.toList().orEmpty()

    /** Where imported recordings are copied: a subfolder of [dir]. */
    fun importedDir(context: Context): File = File(dir(context), IMPORTED_DIR).apply { mkdirs() }

    /** The final name of an imported copy, e.g. `import-1786400887000-1796601600000.m4a`. */
    fun importedFile(context: Context, startedAt: Long, extension: String) =
        File(importedDir(context), "$IMPORT_PREFIX$startedAt-${System.currentTimeMillis()}.$extension")

    /** A new, empty temporary file in [importedDir] to copy an import into before it's named. */
    fun newImportPartFile(context: Context): File =
        File.createTempFile(IMPORT_PREFIX, ".$PARTIAL_EXT", importedDir(context))

    /** Copies left half-done by an import that was cut off. */
    fun leftoverImportParts(context: Context): List<File> =
        importedDir(context).listFiles { f -> f.isFile && f.extension == PARTIAL_EXT }?.toList().orEmpty()

    /** Imported copies, for finding ones no session refers to: audio only, no `.part` or features files. */
    fun importedCopies(context: Context, audioExtensions: Set<String>): List<File> =
        importedDir(context).listFiles { f ->
            f.isFile && f.name.startsWith(IMPORT_PREFIX) && f.extension in audioExtensions
        }?.toList().orEmpty()

    fun freeBytes(context: Context): Long =
        runCatching { StatFs(dir(context).path).availableBytes }.getOrDefault(0L)

    fun startedAtFromName(name: String): Long? =
        name.takeIf { it.startsWith(PREFIX) }
            ?.removePrefix(PREFIX)
            ?.substringBefore('.')
            ?.toLongOrNull()
}
