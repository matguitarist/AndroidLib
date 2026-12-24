package io.github.matguitarist.androidlib.log

import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Locale

/**
 * Builds and shares plain-text diagnostic reports with device info and recent [LogEntry] lines.
 * A report stays under `maxChars`, newest entries first to be kept: Android refuses to share or copy
 * a text near 1 MB, and closes the app that tries.
 */
object DiagnosticReport {
    fun build(
        appName: String,
        versionName: String,
        versionCode: Long,
        entries: List<LogEntry>,
        extra: Map<String, String> = emptyMap(),
        maxEntries: Int = 500,
        deviceInfo: String = defaultDeviceInfo(),
        maxChars: Int = 100_000,
    ): String = buildString {
        appendLine("$appName $versionName ($versionCode)")
        appendLine(deviceInfo)
        appendLine("Locale: ${Locale.getDefault().toLanguageTag()}")
        for ((k, v) in extra) {
            appendLine("$k: $v")
        }
        appendLine("---")
        if (entries.isEmpty()) appendLine("(no log entries)")
        val lines = ArrayList<String>()
        var room = maxChars - length
        for (entry in entries.asReversed()) {
            if (lines.size >= maxEntries) break
            var line = entry.format()
            if (line.length + 1 > room) {
                // One entry longer than the whole report is cut; otherwise it's where the report starts.
                if (lines.isNotEmpty() || room <= 1) break
                line = line.take(room - 1)
            }
            lines += line
            room -= line.length + 1
        }
        if (lines.size < entries.size) appendLine("(${entries.size - lines.size} earlier entries left out)")
        lines.asReversed().forEach { appendLine(it) }
    }

    fun defaultDeviceInfo(): String =
        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"

    fun shareIntent(context: Context, subject: String, report: String, chooserTitle: String = subject): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, report)
        }
        return Intent.createChooser(send, chooserTitle).apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
