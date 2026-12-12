package io.github.matguitarist.androidlib.log

import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Locale

/** Builds and shares plain-text diagnostic reports with device info and recent [LogEntry] lines. */
object DiagnosticReport {
    fun build(
        appName: String,
        versionName: String,
        versionCode: Long,
        entries: List<LogEntry>,
        extra: Map<String, String> = emptyMap(),
        maxEntries: Int = 500,
        deviceInfo: String = defaultDeviceInfo(),
    ): String = buildString {
        appendLine("$appName $versionName ($versionCode)")
        appendLine(deviceInfo)
        appendLine("Locale: ${Locale.getDefault().toLanguageTag()}")
        for ((k, v) in extra) {
            appendLine("$k: $v")
        }
        appendLine("---")
        val tail = if (entries.size > maxEntries) entries.takeLast(maxEntries) else entries
        if (tail.isEmpty()) {
            appendLine("(no log entries)")
        } else {
            for (entry in tail) {
                appendLine(entry.format())
            }
        }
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
