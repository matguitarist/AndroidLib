package io.github.matguitarist.androidlib.log

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val chipOrder = listOf(LogLevel.Error, LogLevel.Warn, LogLevel.Info, LogLevel.Debug)

/** Keeps the filter when the phone turns. */
private val filterSaver = listSaver<LogFilter, Any?>(
    save = { filter -> listOf(filter.levels.joinToString("") { it.code.toString() }, filter.source, filter.query, filter.collapseRepeats) },
    restore = { saved ->
        LogFilter(
            levels = (saved[0] as String).mapNotNull(LogLevel::fromCode).toSet(),
            source = saved[1] as String?,
            query = saved[2] as String,
            collapseRepeats = saved[3] as Boolean,
        )
    },
)

/**
 * Reusable LogKit-style Material 3 diagnostic log viewer for any app using [LogStore] / [AppLog].
 * Supports per-level toggle chips with counts, problem-source chips, source picker, accent-insensitive
 * search, consecutive repeat folding (`×N`), non-destructive clear, entry inspection, copy, and share.
 * New entries scroll into view while the list is at its end; scrolled up to read, it stays put.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogViewerScreen(
    appName: String,
    versionName: String,
    versionCode: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    store: LogStore = AppLog.currentStore(),
    extraReportFields: Map<String, String> = emptyMap(),
) {
    val rawEntries by store.entries.collectAsStateWithLifecycle()
    var filter by rememberSaveable(stateSaver = filterSaver) { mutableStateOf(LogFilter.DEFAULT) }
    var clearedThrough by rememberSaveable { mutableStateOf<Long?>(null) }
    val clearMark = remember(clearedThrough) { clearedThrough?.let { ClearMark(it) } }
    var showSourceSheet by remember { mutableStateOf(false) }
    var selectedEntry by remember { mutableStateOf<LogEntry?>(null) }

    val activeEntries = remember(rawEntries, clearMark) { clearMark?.apply(rawEntries) ?: rawEntries }
    val hiddenCount = remember(rawEntries, clearMark) { clearMark?.hiddenCount(rawEntries) ?: 0 }
    val summary = remember(activeEntries) { LogSummary.from(activeEntries) }
    val shown = remember(activeEntries, filter) { filter.apply(activeEntries) }

    val listState = rememberLazyListState()
    var follows by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        // Judged when a scroll ends, not when an entry arrives: the new one is always past the end.
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) follows = !listState.canScrollForward
        }
    }
    // The last entry, not the count: a full buffer drops one for each it takes, and its count stays the same.
    LaunchedEffect(shown.lastOrNull()?.id, filter) {
        if (follows && shown.isNotEmpty()) listState.scrollToItem(shown.lastIndex)
    }

    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val shareTitle = stringResource(R.string.androidlib_log_share_subject, appName)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.androidlib_log_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.androidlib_log_back))
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            val report = DiagnosticReport.build(appName, versionName, versionCode, shown, extraReportFields)
                            clipboard.setText(AnnotatedString(report))
                        },
                        enabled = shown.isNotEmpty(),
                    ) {
                        Text(stringResource(R.string.androidlib_log_copy))
                    }
                    TextButton(
                        onClick = {
                            val report = DiagnosticReport.build(appName, versionName, versionCode, shown, extraReportFields)
                            context.startActivity(DiagnosticReport.shareIntent(context, shareTitle, report))
                        },
                        enabled = shown.isNotEmpty(),
                    ) {
                        Text(stringResource(R.string.androidlib_log_share))
                    }
                    TextButton(
                        onClick = {
                            val lastId = rawEntries.lastOrNull()?.id
                            if (lastId != null) clearedThrough = lastId
                        },
                        enabled = activeEntries.isNotEmpty(),
                    ) {
                        Text(stringResource(R.string.androidlib_log_clear))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            OutlinedTextField(
                value = filter.query,
                onValueChange = { filter = filter.copy(query = it) },
                placeholder = { Text(stringResource(R.string.androidlib_log_search_hint)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )

            // Level toggle chips with counts
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (level in chipOrder) {
                    val count = summary.counts[level] ?: 0
                    val label = levelLabel(level)
                    FilterChip(
                        selected = level in filter.levels,
                        onClick = { filter = filter.toggleLevel(level) },
                        label = { Text("$label ($count)") },
                    )
                }
            }

            // Problem-source chips (only shown when warnings/errors exist)
            if (summary.problemsHaveSources) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (problem in summary.problems) {
                        val color = levelColor(problem.worst)
                        FilterChip(
                            selected = filter.source == problem.source,
                            onClick = { filter = filter.toggleSource(problem.source) },
                            label = {
                                Text(
                                    text = "${problem.source} (${problem.count})",
                                    color = color,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }

            // Source picker, repeat folding, and reset filter
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = filter.source != null,
                    onClick = { showSourceSheet = true },
                    label = {
                        Text(
                            text = filter.source ?: stringResource(R.string.androidlib_log_source_all),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
                FilterChip(
                    selected = filter.collapseRepeats,
                    onClick = { filter = filter.copy(collapseRepeats = !filter.collapseRepeats) },
                    label = { Text(stringResource(R.string.androidlib_log_fold_repeats)) },
                )
                if (filter.narrows()) {
                    TextButton(onClick = { filter = filter.reset() }) {
                        Text(stringResource(R.string.androidlib_log_reset))
                    }
                }
            }

            // Non-destructive clear banner
            if (hiddenCount > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = pluralStringResource(R.plurals.androidlib_log_hidden_count, hiddenCount, hiddenCount),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { clearedThrough = null }) {
                            Text(stringResource(R.string.androidlib_log_show_all))
                        }
                        TextButton(onClick = {
                            clearedThrough = null
                            store.clear()
                        }) {
                            Text(stringResource(R.string.androidlib_log_delete_all))
                        }
                    }
                }
            }

            HorizontalDivider(Modifier.padding(top = 4.dp))

            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(
                                if (activeEntries.isNotEmpty() && filter.narrows()) {
                                    R.string.androidlib_log_empty_filtered
                                } else {
                                    R.string.androidlib_log_empty
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (activeEntries.isNotEmpty() && filter.narrows()) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = { filter = filter.reset() }) {
                                Text(stringResource(R.string.androidlib_log_reset))
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Ids only: with the position in the key, a full buffer would renumber, and move, every row.
                    items(items = shown, key = { it.id }) { entry ->
                        LogRow(entry = entry, onClick = { selectedEntry = entry })
                    }
                }
            }
        }
    }

    if (showSourceSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSourceSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = stringResource(R.string.androidlib_log_source_picker_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.androidlib_log_source_all)) },
                    trailingContent = {
                        if (filter.source == null) {
                            Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                    },
                    modifier = Modifier.clickable {
                        filter = filter.copy(source = null)
                        showSourceSheet = false
                    },
                )
                for (src in summary.sources) {
                    ListItem(
                        headlineContent = { Text(src.source) },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = src.count.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (filter.source == src.source) {
                                    Spacer(Modifier.width(8.dp))
                                    Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                }
                            }
                        },
                        modifier = Modifier.clickable {
                            filter = filter.copy(source = src.source)
                            showSourceSheet = false
                        },
                    )
                }
            }
        }
    }

    selectedEntry?.let { entry ->
        ModalBottomSheet(
            onDismissRequest = { selectedEntry = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.androidlib_log_detail_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "${entry.shortTime()} · ${levelLabel(entry.level)} · ${entry.tag}",
                    style = MaterialTheme.typography.labelMedium,
                    color = levelColor(entry.level),
                )
                if (entry.repeats > 1) {
                    Text(
                        text = stringResource(R.string.androidlib_log_detail_repeats, entry.repeats),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SelectionContainer {
                    Text(
                        text = entry.message,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(entry.format()))
                        selectedEntry = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.androidlib_log_detail_copy))
                }
            }
        }
    }
}

@Composable
private fun LogRow(entry: LogEntry, onClick: () -> Unit) {
    val badgeColor = levelColor(entry.level)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = entry.shortTime(),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = entry.level.code.toString(),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = badgeColor,
        )
        Text(
            text = "${entry.tag}: ${entry.message}",
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 8, // the whole message is a tap away
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (entry.repeats > 1) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    text = "×${entry.repeats}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun levelLabel(level: LogLevel): String = when (level) {
    LogLevel.Error -> stringResource(R.string.androidlib_log_level_error)
    LogLevel.Warn -> stringResource(R.string.androidlib_log_level_warn)
    LogLevel.Info -> stringResource(R.string.androidlib_log_level_info)
    LogLevel.Debug -> stringResource(R.string.androidlib_log_level_debug)
}

@Composable
private fun levelColor(level: LogLevel): Color = when (level) {
    LogLevel.Error -> MaterialTheme.colorScheme.error
    LogLevel.Warn -> Color(0xFFD97706)
    LogLevel.Info -> MaterialTheme.colorScheme.primary
    LogLevel.Debug -> MaterialTheme.colorScheme.onSurfaceVariant
}
