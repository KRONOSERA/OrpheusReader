package eu.kanade.tachiyomi.ui.reader

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal const val MINUTE_MS = 60_000L
internal const val JOURNAL_DAYS = 365

internal fun pageIndex(text: String, count: Int): Int? {
    val input = text.trim()
    if (input.isEmpty() || input.any { !it.isDigit() }) return null
    val page = input.map { it.digitToInt() }.joinToString("").toIntOrNull() ?: return null
    return page.takeIf { it in 1..count }?.minus(1)
}

/** Only count intervals bracketed by two active samples of the same privacy mode. */
internal class ReadingClock {
    private var lastActivity = 0L
    private var lastTick: Long? = null
    private var wasPrivate = false
    private var alertAt: Long? = null
    var elapsed = 0L
        private set

    val remaining get() = alertAt?.let { (it - elapsed).coerceAtLeast(0L) }
    val due get() = remaining == 0L

    fun schedule(minutes: Int) {
        alertAt = if (minutes > 0) elapsed + minutes * MINUTE_MS else null
    }

    fun interact(now: Long) {
        if (now - lastActivity > 2 * MINUTE_MS) pause()
        lastActivity = now
    }

    fun pause() {
        lastTick = null
    }

    fun sample(now: Long, visible: Boolean, incognito: Boolean): Long {
        if (!visible || due || now - lastActivity !in 0L..(2 * MINUTE_MS)) {
            pause()
            return 0
        }
        val before = lastTick
        lastTick = now
        val changed = wasPrivate != incognito
        wasPrivate = incognito
        if (before == null || changed) return 0
        // A delayed callback during sleep must never add time spent away from the screen.
        val delta = (now - before).takeIf { it in 1L..5_000L } ?: return 0
        elapsed += delta
        return if (incognito) 0 else delta
    }
}

internal fun splitReadingTime(end: Instant, duration: Long, zone: ZoneId): Map<LocalDate, Long> {
    if (duration <= 0L) return emptyMap()
    val start = end.minusMillis(duration)
    val date = start.atZone(zone).toLocalDate()
    val next = date.plusDays(1).atStartOfDay(zone).toInstant()
    if (end <= next) return mapOf(date to duration)
    val first = next.toEpochMilli() - start.toEpochMilli()
    return mapOf(date to first, next.atZone(zone).toLocalDate() to duration - first)
}

internal data class DayTotal(val date: LocalDate, val millis: Long)

internal data class ReadingWeek(val days: List<DayTotal>, val streak: Int) {
    val total get() = days.sumOf { it.millis }
    val today get() = days.last().millis

    fun goalProgress(minutes: Int): Float =
        (today.toFloat() / (minutes.coerceAtLeast(1) * MINUTE_MS)).coerceIn(0f, 1f)
}

internal fun readingWeek(today: LocalDate, totals: Map<LocalDate, Long>): ReadingWeek {
    val days = (6 downTo 0).map { offset ->
        val date = today.minusDays(offset.toLong())
        DayTotal(date, (totals[date] ?: 0L).coerceAtLeast(0L))
    }
    var cursor = if (days.last().millis >= MINUTE_MS) today else today.minusDays(1)
    var streak = 0
    while (streak < JOURNAL_DAYS && (totals[cursor] ?: 0L) >= MINUTE_MS) {
        streak++
        cursor = cursor.minusDays(1)
    }
    return ReadingWeek(days, streak)
}
