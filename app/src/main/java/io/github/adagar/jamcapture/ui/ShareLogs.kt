package io.github.adagar.jamcapture.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.adagar.jamcapture.diagnostics.DiagnosticsExporter
import io.github.adagar.jamcapture.ui.components.JamToastState
import kotlin.coroutines.cancellation.CancellationException

/**
 * Saves the app's logs as a zip in Downloads/Jam Capture and opens the share sheet with it, so
 * they can be sent off for review. Temporary diagnostics (see [DiagnosticsExporter]).
 */
suspend fun saveAndShareLogs(context: Context, toast: JamToastState) {
    toast.show("SAVING LOGS")
    val export = try {
        DiagnosticsExporter.export(context)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("ShareLogs", "Couldn't save the logs", e)
        toast.show("CAN'T SAVE THE LOGS")
        return
    }
    toast.show(if (export.savedToDownloads) "SAVED TO DOWNLOADS / JAM CAPTURE" else "LOGS READY TO SHARE")
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/zip")
        .putExtra(Intent.EXTRA_STREAM, export.shareUri)
        .putExtra(Intent.EXTRA_SUBJECT, export.name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(send, "Share logs"))
    } catch (e: ActivityNotFoundException) {
        // It's in Downloads anyway (if that worked); the toast says so.
    }
}
