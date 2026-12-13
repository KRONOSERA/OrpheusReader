package eu.kanade.tachiyomi.ui.reader

import android.content.Context
import androidx.core.content.edit
import eu.kanade.tachiyomi.data.backup.models.ReadingBackup
import eu.kanade.tachiyomi.data.backup.models.ReadingDay
import eu.kanade.tachiyomi.data.backup.models.SavedPages
import java.security.MessageDigest
import java.time.LocalDate

internal object ReadingJournal {
    private fun journal(context: Context) = context.getSharedPreferences("orpheus_daily", Context.MODE_PRIVATE)
    private fun marks(context: Context) = context.getSharedPreferences("orpheus_saved_pages", Context.MODE_PRIVATE)

    fun enabled(context: Context) = journal(context).getBoolean("record", true)
    fun goal(context: Context) = journal(context).getInt("goal", 20).coerceIn(1, 120)

    @Synchronized
    fun setEnabled(context: Context, enabled: Boolean) {
        journal(context).edit { putBoolean("record", enabled) }
    }

    @Synchronized
    fun setGoal(context: Context, minutes: Int) {
        journal(context).edit { putInt("goal", minutes.coerceIn(1, 120)) }
    }

    @Synchronized
    fun add(context: Context, additions: Map<LocalDate, Long>) {
        if (additions.isEmpty() || !enabled(context)) return
        val preferences = journal(context)
        val today = LocalDate.now()
        val oldest = today.minusDays(JOURNAL_DAYS - 1L).toString()
        val prune = preferences.getString("lastPrune", null) != today.toString()
        preferences.edit {
            additions.forEach { (day, value) ->
                val key = "date:$day"
                putLong(key, preferences.getLong(key, 0L) + value)
            }
            if (prune) {
                preferences.all.keys.filter { it.startsWith("date:") && it < "date:$oldest" }.forEach { remove(it) }
                putString("lastPrune", today.toString())
            }
        }
    }

    fun week(context: Context): ReadingWeek = readingWeek(LocalDate.now(), totals(context))

    @Synchronized
    fun month(context: Context, goal: Int): MonthlyReport = monthlyReport(LocalDate.now(), totals(context), goal)

    private fun totals(context: Context): Map<LocalDate, Long> {
        val totals = journal(context).all.mapNotNull { (key, value) ->
            if (!key.startsWith("date:") || value !is Long) return@mapNotNull null
            val date = runCatching { LocalDate.parse(key.removePrefix("date:")) }.getOrNull() ?: return@mapNotNull null
            date to value
        }.toMap()
        return totals
    }

    @Synchronized
    fun clear(context: Context) {
        val preferences = journal(context)
        preferences.edit { preferences.all.keys.filter { it.startsWith("date:") }.forEach { remove(it) } }
    }

    @Synchronized
    fun snapshot(context: Context): ReadingBackup {
        val today = LocalDate.now()
        val days = journal(context).all.mapNotNull { (key, duration) ->
            if (!key.startsWith("date:") || duration !is Long) return@mapNotNull null
            val day = LocalDate.parse(key.removePrefix("date:"))
            if (day !in today.minusDays(364)..today) return@mapNotNull null
            ReadingDay(day.toString(), duration)
        }
        return ReadingBackup(goal = goal(context), days = days, marks = allMarks(context)).validated()
    }

    @Synchronized
    fun allMarks(context: Context): List<SavedPages> =
        marks(context).all.mapNotNull { (key, values) ->
            val pages = (values as? Set<*>)?.filterIsInstance<String>()?.mapNotNull { it.toIntOrNull() }
                ?: return@mapNotNull null
            SavedPages(key, pages.sorted())
        }

    @Synchronized
    fun mergePages(context: Context, incoming: List<SavedPages>) {
        if (incoming.isEmpty()) return
        ReadingBackup(marks = incoming).validated()
        val preferences = marks(context)
        check(preferences.edit().apply {
            for ((key, numbers) in incoming) {
                val saved = preferences.getStringSet(key, emptySet()).orEmpty()
                putStringSet(key, saved + numbers.map { it.toString() })
            }
        }.commit())
    }

    @Synchronized
    fun restore(context: Context, incoming: ReadingBackup) {
        val combined = incoming.mergeInto(snapshot(context), LocalDate.now())
        mergePages(context, combined.marks)
        check(journal(context).edit().apply {
            putInt("goal", combined.goal)
            combined.days.forEach { putLong("date:" + it.day, it.millis) }
        }.commit())
    }

    fun chapterKey(source: Long, mangaUrl: String, chapterUrl: String): String {
        val input = listOf(source.toString(), mangaUrl, chapterUrl).joinToString("") { it.length.toString() + "/" + it }
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return buildString(64) {
            for (byte in digest) {
                val value = byte.toInt() and 255
                append("0123456789abcdef"[value shr 4])
                append("0123456789abcdef"[value and 15])
            }
        }
    }

    fun pages(context: Context, key: String): List<Int> =
        marks(context).getStringSet(key, emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.sorted()

    @Synchronized
    fun togglePage(context: Context, key: String, number: Int): List<Int> {
        val current = pages(context, key)
        val next = (if (number in current) current - number else current + number).sorted()
        marks(context).edit {
            if (next.isEmpty()) remove(key) else putStringSet(key, next.map { it.toString() }.toSet())
        }
        return next
    }
}
