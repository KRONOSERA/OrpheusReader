package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import java.time.LocalDate

@Serializable
data class SavedPages(
    @ProtoNumber(1) val key: String,
    @ProtoNumber(2) val pages: List<Int> = emptyList(),
)

@Serializable
data class ReadingDay(
    @ProtoNumber(1) val day: String,
    @ProtoNumber(2) val millis: Long,
)

@Serializable
data class ReadingBackup(
    @ProtoNumber(1) val version: Int = 1,
    @ProtoNumber(2) val goal: Int = 20,
    @ProtoNumber(3) val days: List<ReadingDay> = emptyList(),
    @ProtoNumber(4) val marks: List<SavedPages> = emptyList(),
) {
    fun validated(): ReadingBackup {
        require(version == 1 && goal in 1..120 && days.size <= 365 && marks.size <= 100_000)
        require(days.distinctBy { it.day }.size == days.size)
        for (entry in days) {
            require(entry.day.length == 10 && LocalDate.parse(entry.day).toString() == entry.day)
            require(entry.millis in 0..(26 * 60 * 60 * 1000L))
        }
        require(marks.distinctBy { it.key }.size == marks.size)
        require(marks.sumOf { it.pages.size.toLong() } <= 500_000)
        for (entry in marks) {
            require(validChapterKey(entry.key) && entry.pages.all { it in 1..1_000_000 })
        }
        return this
    }

    /** A repeated restore must never double a day or remove a newer local mark. */
    fun mergeInto(local: ReadingBackup, today: LocalDate): ReadingBackup {
        validated()
        val oldest = today.minusDays(364)
        val totals = (local.days + days).groupBy { LocalDate.parse(it.day) }
            .filterKeys { it in oldest..today }
            .map { (date, rows) -> ReadingDay(date.toString(), rows.maxOf { it.millis }) }
            .sortedBy { it.day }
        val combined = (local.marks + marks).groupBy { it.key }.map { (key, rows) ->
            SavedPages(key, rows.flatMap { it.pages }.distinct().sorted())
        }
        return ReadingBackup(goal = goal, days = totals, marks = combined).validated()
    }
}

internal fun validChapterKey(key: String): Boolean =
    key.length == 64 && key.all { it in '0'..'9' || it in 'a'..'f' }
