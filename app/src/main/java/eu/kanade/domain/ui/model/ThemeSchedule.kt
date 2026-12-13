package eu.kanade.domain.ui.model

import java.time.LocalTime

/** Local wall-clock minutes. Persist both boundaries in one preference, including during a restore. */
data class ThemeSchedule(val lightAt: Int, val darkAt: Int) {
    init {
        require(lightAt in 0 until DAY && darkAt in 0 until DAY && lightAt != darkAt)
    }

    fun encode(): Int = lightAt * DAY + darkAt

    fun resolve(minute: Int): ThemeMode {
        require(minute in 0 until DAY)
        val sinceDark = (minute - darkAt + DAY) % DAY
        val sinceLight = (minute - lightAt + DAY) % DAY
        return if (sinceDark < sinceLight) ThemeMode.DARK else ThemeMode.LIGHT
    }

    fun effectiveMode(mode: ThemeMode, time: LocalTime = LocalTime.now()): ThemeMode =
        if (mode == ThemeMode.SCHEDULED) resolve(time.hour * 60 + time.minute) else mode

    companion object {
        private const val DAY = 1440
        val DEFAULT = ThemeSchedule(7 * 60, 19 * 60)

        fun decode(value: Int): ThemeSchedule {
            if (value !in 0 until DAY * DAY || value / DAY == value % DAY) return DEFAULT
            return ThemeSchedule(value / DAY, value % DAY)
        }
    }
}
