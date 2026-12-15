package io.github.adagar.jamcapture.diagnostics

import android.content.Context
import android.util.Log
import java.io.File
import java.io.RandomAccessFile

/**
 * Keeps the app's log in a file. Temporary diagnostics: the phone's own log buffer is overwritten
 * within hours, so a session that failed while you were out has no log left by the time you get
 * home. This runs `logcat` alongside the app, writing everything this app logs (including the
 * phone's audio decoder, which logs from inside the app) to a few rolling files in the app's
 * storage, at most about 4 MB. [DiagnosticsExporter] packs them up.
 *
 * Apps can only read their own log lines, so nothing from other apps ends up in it.
 */
object LogRecorder {
    private const val TAG = "LogRecorder"
    private const val FILE_KB = 1024
    private const val FILES = 4
    private val TIMESTAMP = Regex("""^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}""")

    fun dir(context: Context): File = File(context.filesDir, "logs")

    private fun logFile(context: Context) = File(dir(context), "app.log")
    private fun pidFile(context: Context) = File(dir(context), "logcat.pid")
    fun errorFile(context: Context) = File(dir(context), "logcat-errors.txt")

    /**
     * Starts writing the log to the file, once per process. Picks up from the last line already in
     * the file, so the log from while the app wasn't running (what's still in the phone's buffer)
     * isn't lost, and isn't written twice. Blocks briefly: call it off the main thread.
     */
    @Synchronized
    fun start(context: Context) {
        if (started) return
        started = true
        try {
            val dir = dir(context).apply { mkdirs() }
            stopPrevious(context)
            val since = lastTimestamp(logFile(context))
            val args = buildList {
                addAll(listOf("-v", "threadtime", "-v", "year"))
                addAll(listOf("-f", logFile(context).absolutePath, "-r", FILE_KB.toString(), "-n", FILES.toString()))
                if (since != null) addAll(listOf("-T", since))
                add("*:I")
            }
            // The shell prints its pid, then becomes logcat, so the next start can stop this one
            // if it outlives the app.
            val process = ProcessBuilder(listOf("sh", "-c", "echo \$\$; exec \"\$0\" \"\$@\"", "logcat") + args)
                .directory(dir)
                .redirectError(ProcessBuilder.Redirect.appendTo(errorFile(context)))
                .start()
            val pid = process.inputStream.bufferedReader().readLine()?.trim()
            if (pid != null) pidFile(context).writeText(pid)
            Log.i(TAG, "Writing the log to ${logFile(context)} (logcat pid $pid, since ${since ?: "start of buffer"})")
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't start writing the log to a file", e)
        }
    }

    private var started = false

    /** Stops a logcat left running by an earlier process of the app, so two don't write at once. */
    private fun stopPrevious(context: Context) {
        val pid = runCatching { pidFile(context).readText().trim().toInt() }.getOrNull() ?: return
        val cmdline = runCatching { File("/proc/$pid/cmdline").readText() }.getOrNull() ?: return
        if (cmdline.startsWith("logcat")) android.os.Process.killProcess(pid)
    }

    /** The time on the file's last log line, as logcat's -T takes it, or null. */
    private fun lastTimestamp(file: File): String? {
        if (!file.isFile || file.length() == 0L) return null
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val start = (raf.length() - 8192).coerceAtLeast(0)
                raf.seek(start)
                val bytes = ByteArray((raf.length() - start).toInt())
                raf.readFully(bytes)
                String(bytes).lineSequence().toList().asReversed()
                    .firstNotNullOfOrNull { TIMESTAMP.find(it)?.value }
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Everything of this app's still in the phone's log buffer, at every level, or null. */
    fun dumpNow(): String? =
        try {
            val process = ProcessBuilder("logcat", "-d", "-v", "threadtime", "-v", "year")
                .redirectErrorStream(true)
                .start()
            process.inputStream.bufferedReader().use { it.readText() }.ifBlank { null }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read the log", e)
            null
        }
}
