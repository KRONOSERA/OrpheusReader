package eu.kanade.tachiyomi.ui.reader

import java.time.LocalDate

internal data class MonthlyReport(val days: List<DayTotal>, val goal: Int) {
    val minutes = days.sumOf { it.millis } / MINUTE_MS
    val active = days.count { it.millis >= MINUTE_MS }
    val average = days.filter { it.millis >= MINUTE_MS }.sumOf { it.millis } / MINUTE_MS / active.coerceAtLeast(1)
    val reached = days.count { it.millis >= goal * MINUTE_MS }
    val difference = (days.takeLast(7).sumOf { it.millis } - days.takeLast(14).take(7).sumOf { it.millis }) / MINUTE_MS
    val best = run {
        var run = 0
        days.maxOfOrNull {
            run = if (it.millis >= MINUTE_MS) run + 1 else 0
            run
        } ?: 0
    }
    fun csv() = buildString {
        appendLine("date,active_seconds,current_goal_minutes")
        days.forEach { appendLine("${it.date},${it.millis / 1000},$goal") }
    }
}

internal fun monthlyReport(today: LocalDate, totals: Map<LocalDate, Long>, goal: Int) = MonthlyReport(
    (29 downTo 0).map {
        val day = today.minusDays(it.toLong())
        DayTotal(day, (totals[day] ?: 0L).coerceIn(0L, 25 * 60 * MINUTE_MS))
    }, goal.coerceIn(1, 120),
)
