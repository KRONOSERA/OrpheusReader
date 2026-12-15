package eu.kanade.tachiyomi.data.download

import java.time.ZonedDateTime
import kotlin.math.ceil

internal fun nextDownload(now: ZonedDateTime, hour: Int, minute: Int): ZonedDateTime {
    val target = now.toLocalDate().atTime(hour, minute)
    return target.atZone(now.zone).takeIf { it.isAfter(now) } ?: target.plusDays(1).atZone(now.zone)
}

internal data class TransferStats(val bytesPerSecond: Long, val secondsLeft: Int?)

internal fun transferStats(bytes: Long, millis: Long, startPercent: Int, percent: Int): TransferStats {
    if (millis <= 0 || bytes <= 0) return TransferStats(0, null)
    val rate = (bytes.toDouble() * 1000 / millis).toLong()
    val eta = if (percent in 1..99 && startPercent in 0 until percent && millis >= 2000) {
        ceil((100 - percent) * millis / (1000.0 * (percent - startPercent))).toInt()
    } else null
    return TransferStats(rate, eta)
}

internal data class FinishedChapter(
    val manga: tachiyomi.domain.manga.model.Manga,
    val chapter: tachiyomi.domain.chapter.model.Chapter,
    val source: String,
    val bytes: Long,
)
