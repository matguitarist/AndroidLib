package io.github.matguitarist.androidlib.log

import io.github.matguitarist.androidlib.shell.TextSearch

/**
 * LogKit-style filter: individual level toggles, single source (tag) filter,
 * accent- and case-insensitive search, and consecutive repeat folding ("×12").
 */
data class LogFilter(
    val levels: Set<LogLevel> = LogLevel.entries.toSet(),
    val source: String? = null,
    val query: String = "",
    val collapseRepeats: Boolean = false,
) {
    fun apply(entries: List<LogEntry>): List<LogEntry> {
        val q = TextSearch.normalize(query)
        val matched = entries.filter { entry ->
            entry.level in levels &&
                (source == null || entry.tag == source) &&
                (q.isEmpty() ||
                    TextSearch.normalize(entry.message).contains(q) ||
                    TextSearch.normalize(entry.tag).contains(q))
        }
        return if (collapseRepeats) collapseConsecutive(matched) else matched
    }

    /** True when levels, source, or search hide entries compared to [base]. */
    fun narrows(base: LogFilter = DEFAULT): Boolean =
        source != null || query.isNotBlank() || !base.levels.all { it in levels }

    /** Resets levels, source, and search while preserving [collapseRepeats]. */
    fun reset(base: LogFilter = DEFAULT): LogFilter =
        base.copy(collapseRepeats = collapseRepeats)

    fun toggleLevel(level: LogLevel): LogFilter =
        copy(levels = if (level in levels) levels - level else levels + level)

    fun toggleSource(tag: String): LogFilter =
        copy(source = if (source == tag) null else tag)

    companion object {
        val DEFAULT = LogFilter()

        /** Consecutive entries with the same level, tag, and message fold into one. */
        fun collapseConsecutive(entries: List<LogEntry>): List<LogEntry> {
            if (entries.isEmpty()) return emptyList()
            val result = ArrayList<LogEntry>(entries.size)
            for (entry in entries) {
                val last = result.lastOrNull()
                if (last != null &&
                    last.level == entry.level &&
                    last.tag == entry.tag &&
                    last.message == entry.message
                ) {
                    result[result.lastIndex] = last.copy(
                        timestampMillis = entry.timestampMillis,
                        repeats = last.repeats + entry.repeats,
                    )
                } else {
                    result.add(entry)
                }
            }
            return result
        }
    }
}

/** Counts per level, problem sources, and source list for the viewer header. */
data class LogSummary(
    val counts: Map<LogLevel, Int>,
    val problems: List<Problem>,
    val sources: List<SourceCount>,
) {
    data class Problem(
        val source: String,
        val worst: LogLevel,
        val count: Int,
    )

    data class SourceCount(
        val source: String,
        val count: Int,
    )

    val problemsHaveSources: Boolean
        get() = problems.any { it.source.isNotEmpty() }

    companion object {
        fun from(entries: List<LogEntry>): LogSummary {
            val counts = LinkedHashMap<LogLevel, Int>(LogLevel.entries.size)
            for (level in LogLevel.entries) counts[level] = 0
            val problemMap = LinkedHashMap<String, Pair<LogLevel, Int>>()
            val sourceMap = LinkedHashMap<String, Int>()

            for (entry in entries) {
                counts[entry.level] = (counts[entry.level] ?: 0) + entry.repeats
                if (entry.tag.isNotEmpty()) {
                    sourceMap[entry.tag] = (sourceMap[entry.tag] ?: 0) + entry.repeats
                }
                if (entry.isProblem) {
                    val current = problemMap[entry.tag]
                    val worst = if (current == null || entry.level > current.first) entry.level else current.first
                    problemMap[entry.tag] = worst to ((current?.second ?: 0) + entry.repeats)
                }
            }

            val problems = problemMap.entries
                .map { (source, pair) -> Problem(source = source, worst = pair.first, count = pair.second) }
                .sortedWith(
                    compareByDescending<Problem> { it.worst }
                        .thenByDescending { it.count }
                        .thenBy { it.source },
                )

            val sources = sourceMap.entries
                .map { (source, count) -> SourceCount(source = source, count = count) }
                .sortedWith(
                    compareByDescending<SourceCount> { it.count }
                        .thenBy { it.source },
                )

            return LogSummary(counts = counts, problems = problems, sources = sources)
        }
    }
}

/**
 * Non-destructive clear mark: hides entries logged up to [lastId] while keeping them
 * restorable via "Show all".
 */
data class ClearMark(
    val lastId: Long,
    val clearedAtMillis: Long = System.currentTimeMillis(),
) {
    fun apply(entries: List<LogEntry>): List<LogEntry> =
        entries.filter { it.id > lastId }

    fun hiddenCount(entries: List<LogEntry>): Int =
        entries.count { it.id <= lastId }
}
