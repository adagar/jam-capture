package io.github.adagar.jamcapture.diagnostics

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import io.github.adagar.jamcapture.data.AppDatabase
import io.github.adagar.jamcapture.data.Session
import io.github.adagar.jamcapture.util.formatDuration
import io.github.adagar.jamcapture.util.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Packs the app's logs into a zip for review. Temporary diagnostics, until the app explains its
 * own failures well enough. The zip holds:
 * - `summary.txt`: app version, phone, free space, and every session with its analysis state
 *   and, for failed ones, why;
 * - `failures/session-NN.txt`: the full report saved when a session's analysis failed;
 * - `logs/`: the log [LogRecorder] keeps (several days of it, about 4 MB at most);
 * - `logcat-now.txt`: what's still in the phone's log buffer right now.
 */
object DiagnosticsExporter {
    private const val TAG = "DiagnosticsExporter"
    private const val FOLDER = "Jam Capture"
    private const val KEEP_SHARED_MS = 24 * 60 * 60 * 1000L

    /** A saved zip: [shareUri] to hand to the share sheet; [savedToDownloads] if a copy is in Downloads. */
    class Export(val shareUri: Uri, val name: String, val savedToDownloads: Boolean)

    suspend fun export(context: Context): Export = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val name = "jam-capture-logs-$stamp.zip"
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        // Earlier zips only need to last long enough for the app they were shared to to read them.
        dir.listFiles { f -> f.name.startsWith("jam-capture-logs-") }?.forEach { old ->
            if (System.currentTimeMillis() - old.lastModified() > KEEP_SHARED_MS) old.delete()
        }
        val zip = File(dir, name)
        val sessions = AppDatabase.get(context).sessionDao().all()

        ZipOutputStream(zip.outputStream().buffered()).use { out ->
            fun text(path: String, body: String) {
                out.putNextEntry(ZipEntry(path))
                out.write(body.toByteArray())
                out.closeEntry()
            }
            text("summary.txt", summary(context, sessions))
            sessions.forEachIndexed { index, session ->
                val detail = session.analysisErrorDetail ?: return@forEachIndexed
                text(String.format(Locale.US, "failures/session-%02d.txt", index + 1), detail)
            }
            LogRecorder.dir(context).listFiles()?.sortedBy { it.name }?.forEach { file ->
                if (!file.isFile || file.name.endsWith(".pid")) return@forEach
                out.putNextEntry(ZipEntry("logs/${file.name}"))
                file.inputStream().use { it.copyTo(out) }
                out.closeEntry()
            }
            text("logcat-now.txt", LogRecorder.dumpNow() ?: "(couldn't read the log buffer)\n")
        }

        val saved = runCatching { saveToDownloads(context, zip, name) }
            .onFailure { Log.w(TAG, "Couldn't save $name to Downloads", it) }
            .isSuccess
        Export(
            shareUri = FileProvider.getUriForFile(context, "${context.packageName}.files", zip),
            name = name,
            savedToDownloads = saved,
        )
    }

    private fun summary(context: Context, sessions: List<Session>): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US)
        val version = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName} (build ${info.longVersionCode})"
        }.getOrDefault("unknown")
        return buildString {
            appendLine("Jam Capture logs")
            appendLine("Saved: ${time.format(Date())}")
            appendLine("App: $version")
            appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Free space: ${formatSize(context.getExternalFilesDir(null)?.usableSpace ?: context.filesDir.usableSpace)}")
            appendLine()
            appendLine("Sessions (oldest first): ${sessions.size}")
            sessions.forEachIndexed { index, s ->
                val audio = File(s.audioPath)
                appendLine()
                appendLine(String.format(Locale.US, "SESSION %02d (id %d)", index + 1, s.id))
                appendLine("  Started: ${time.format(Date(s.startedAt))}")
                appendLine("  Length: ${formatDuration(s.durationMs)}, source ${s.audioSource}")
                appendLine(
                    "  Audio: ${audio.name}, " +
                        if (audio.isFile) "${formatSize(audio.length())} (${formatSize(s.sizeBytes)} when saved)" else "MISSING",
                )
                appendLine("  Analysis: ${s.analysisState}")
                s.analysisError?.let { appendLine("  Why: $it") }
            }
        }
    }

    private fun saveToDownloads(context: Context, zip: File, name: String) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore gave no uri for $name")
        try {
            resolver.openOutputStream(uri)?.use { out -> zip.inputStream().use { it.copyTo(out) } }
                ?: error("Couldn't open $uri")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }
}
