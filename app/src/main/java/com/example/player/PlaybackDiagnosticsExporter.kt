package com.example.player

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast

/**
 * Utility helpers for copying and exporting redacted UTV playback diagnostic reports.
 */
object PlaybackDiagnosticsExporter {

    fun buildDeviceSummary(isTelevision: Boolean): String {
        val formFactor = if (isTelevision) "Android TV" else "Android Phone/Tablet"
        return "$formFactor | ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    }

    fun copyToClipboard(context: Context, snapshot: PlaybackDiagnosticsSnapshot, isTelevision: Boolean): Boolean {
        return runCatching {
            val report = snapshot.formatExportableReport(buildDeviceSummary(isTelevision))
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            clipboard.setPrimaryClip(ClipData.newPlainText("UTV Playback Diagnostics", report))
            Toast.makeText(context, "Redacted diagnostic log copied", Toast.LENGTH_SHORT).show()
            true
        }.getOrDefault(false)
    }

    fun shareReport(context: Context, snapshot: PlaybackDiagnosticsSnapshot, isTelevision: Boolean): Boolean {
        return runCatching {
            val report = snapshot.formatExportableReport(buildDeviceSummary(isTelevision))
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "UTV Playback Diagnostics — ${snapshot.contentTitle}")
                putExtra(Intent.EXTRA_TEXT, report)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(sendIntent, "Export UTV Playback Diagnostics").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrElse {
            // Android TV devices without a share target fall back to copying to clipboard
            copyToClipboard(context, snapshot, isTelevision)
        }
    }
}
