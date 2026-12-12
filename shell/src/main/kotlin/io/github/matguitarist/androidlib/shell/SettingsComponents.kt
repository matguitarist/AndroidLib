package io.github.matguitarist.androidlib.shell

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** String resource for this language choice ("System" / « Système », "English", "Français"). */
@get:StringRes
val AppLanguage.labelRes: Int
    get() = when (this) {
        AppLanguage.System -> R.string.androidlib_language_system
        AppLanguage.English -> R.string.androidlib_language_english
        AppLanguage.French -> R.string.androidlib_language_french
    }

/** Localized display label for this [AppLanguage]. */
@Composable
fun AppLanguage.label(): String = stringResource(labelRes)

/**
 * Standard summary text for a weekly backup setting driven by [AutoBackup] and [BackupFolder].
 */
@Composable
fun weeklyBackupSummary(
    folderName: String?,
    lastBackup: LocalDate?,
    failed: Boolean = false,
    keep: Int = AutoBackup.KEEP,
): String {
    if (folderName == null) return stringResource(R.string.androidlib_weekly_backup_off)
    if (failed) return stringResource(R.string.androidlib_weekly_backup_failed, folderName)
    val locale = LocalConfiguration.current.locales[0]
    val last = lastBackup?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        ?: stringResource(R.string.androidlib_weekly_backup_none)
    return stringResource(R.string.androidlib_weekly_backup_on, folderName, keep, last)
}

/**
 * Material 3 radio-button list for picking [AppLanguage] (System, English, Français).
 */
@Composable
fun LanguagePickerRows(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        AppLanguage.entries.forEach { language ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = language == selected,
                        role = Role.RadioButton,
                        onClick = { onSelect(language) },
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = language == selected, onClick = null)
                Spacer(Modifier.width(12.dp))
                Text(language.label(), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/**
 * Material 3 switch row for a weekly backup folder driven by [AutoBackup] / [BackupFolder].
 */
@Composable
fun WeeklyBackupRow(
    folderName: String?,
    lastBackup: LocalDate?,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    failed: Boolean = false,
    keep: Int = AutoBackup.KEEP,
    title: String = stringResource(R.string.androidlib_weekly_backup_title),
) {
    val enabled = folderName != null
    val summary = weeklyBackupSummary(folderName, lastBackup, failed, keep)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = enabled, role = Role.Switch, onValueChange = onToggle)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = enabled, onCheckedChange = null)
    }
}
