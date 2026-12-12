package io.github.matguitarist.androidlib.shell

import java.time.LocalDate

/**
 * Weekly backup schedule and retention rules. Matches dated JSON copies whose filename contains [marker]
 * and ends with " YYYY-MM-DD.json"; every other file in the folder is left untouched.
 */
class AutoBackup(
    val marker: String,
    val everyDays: Long = EVERY_DAYS,
    val keep: Int = KEEP,
) {
    private val copy = Regex(""".*${Regex.escape(marker)}.* (\d{4}-\d{2}-\d{2})\.json""")

    fun due(last: LocalDate?, today: LocalDate): Boolean = last == null || !today.isBefore(last.plusDays(everyDays))

    /** The date of a backup copy made for [marker], or null for any other file. */
    fun dateOf(name: String): LocalDate? = copy.matchEntire(name)?.groupValues?.get(1)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** The copies past the newest [keep], oldest last. */
    fun toDelete(names: Collection<String>, keep: Int = this.keep): List<String> =
        names.mapNotNull { n -> dateOf(n)?.let { n to it } }.sortedByDescending { it.second }.drop(keep).map { it.first }

    companion object {
        const val EVERY_DAYS = 7L
        const val KEEP = 4
    }
}
