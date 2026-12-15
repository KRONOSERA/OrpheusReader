package eu.kanade.tachiyomi.data.download

import eu.kanade.tachiyomi.network.HttpException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import tachiyomi.domain.download.service.DownloadLimits
import java.net.SocketTimeoutException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal fun Throwable.rateLimit(): HttpException? =
    generateSequence(this) { it.cause }.take(6).filterIsInstance<HttpException>().firstOrNull { it.code == 429 }

internal fun cooldownDeadline(header: String?, now: Long, strikes: Int): Long {
    val token = header?.trim().orEmpty()
    val seconds = token.toLongOrNull()?.takeIf { it >= 0 }
    if (seconds != null) {
        val safe = seconds.coerceAtLeast(1).coerceAtMost((Long.MAX_VALUE - now) / 1000)
        return now + safe * 1000
    }
    val at = runCatching {
        ZonedDateTime.parse(token, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
    }.getOrNull()
    if (at != null) return at.coerceAtLeast(now + 1000)
    return now + (30_000L shl strikes.coerceIn(0, 4))
}

/** A single shared permit pool. A busy site cannot reserve slots needed by another site. */
internal class RequestBudget(
    private val clock: () -> Long = System::currentTimeMillis,
    private val readDeadline: (Long) -> Long = { 0L },
    private val rememberDeadline: (Long, Long) -> Unit = { _, _ -> },
) {
    private class Site(var until: Long) {
        var active = 0
        var strikes = 0
        var successes = 0
        var ceiling = if (until > 0L) 1 else Int.MAX_VALUE
    }

    private class Ticket(val source: Long, val limits: DownloadLimits)
    private val sites = mutableMapOf<Long, Site>()
    private val waiting = mutableListOf<Ticket>()
    private var active = 0
    private val generation = MutableStateFlow(0L)
    private fun changed() { generation.value++ }
    private fun site(id: Long) = sites.getOrPut(id) { Site(readDeadline(id).takeIf { it > clock() } ?: 0) }

    @Synchronized
    fun until(id: Long) = site(id).until

    private fun fits(ticket: Ticket, now: Long): Boolean {
        val state = site(ticket.source)
        return state.until <= now && active < ticket.limits.totalRequests &&
            state.active < minOf(state.ceiling, ticket.limits.sourceRequests)
    }

    private suspend fun acquire(ticket: Ticket) {
        synchronized(this) { waiting.add(ticket) }
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val version = synchronized(this) {
                    val state = site(ticket.source)
                    val now = clock()
                    if (state.until > now) throw HttpException(429)
                    if (waiting.firstOrNull { fits(it, now) } === ticket) {
                        active++
                        state.active++
                        waiting.remove(ticket)
                        changed()
                        return
                    }
                    generation.value
                }
                generation.first { it != version }
            }
        } finally {
            synchronized(this) { if (waiting.remove(ticket)) changed() }
        }
    }

    suspend fun <T> run(source: Long, limits: DownloadLimits, block: suspend () -> T): T {
        acquire(Ticket(source, limits))
        var failure: Throwable? = null
        try {
            currentCoroutineContext().ensureActive()
            return block()
        } catch (e: Throwable) {
            failure = e
            throw e
        } finally {
            synchronized(this) {
                val state = site(source)
                active--
                state.active--
                val rate = failure?.rateLimit()
                val now = clock()
                if (rate != null) {
                    val deadline = cooldownDeadline(rate.retryAfter, now, state.strikes)
                    if (state.until <= now) state.strikes = (state.strikes + 1).coerceAtMost(4)
                    state.until = maxOf(deadline, state.until)
                    state.ceiling = 1
                    state.successes = 0
                    rememberDeadline(source, state.until)
                } else if (failure == null && state.until <= now) {
                    if (++state.successes >= 6) {
                        state.successes = 0
                        state.strikes = 0
                        if (state.ceiling != Int.MAX_VALUE) {
                            state.ceiling = if (state.ceiling + 1 >= limits.sourceRequests) Int.MAX_VALUE else state.ceiling + 1
                        }
                    }
                } else if (failure != null && failure !is CancellationException &&
                    generateSequence(failure) { it.cause }.take(5).any {
                        it is SocketTimeoutException || (it is HttpException && it.code in 500..599)
                    }
                ) {
                    state.successes = 0
                    state.ceiling = maxOf(1, minOf(state.ceiling, limits.sourceRequests) / 2)
                }
                changed()
            }
        }
    }
}

internal data class Slot(val id: Long, val source: Long)

/** Offer the first slot to each eligible source before filling extra chapter slots. */
internal fun nextChapters(
    active: List<Slot>,
    queue: List<Slot>,
    limits: DownloadLimits,
): List<Long> {
    val counts = active.groupingBy { it.source }.eachCount().toMutableMap()
    val seen = active.mapTo(mutableSetOf()) { it.id }
    val available = queue.filter { seen.add(it.id) }.groupBy { it.source }
    val result = mutableListOf<Long>()
    for (round in 0 until limits.perSource) {
        for ((source, items) in available) {
            if (active.size + result.size >= limits.chapters) return result
            if (source !in counts && counts.size >= limits.sources) continue
            if ((counts[source] ?: 0) != round) continue
            val next = items.getOrNull(round - active.count { it.source == source }) ?: continue
            counts[source] = round + 1
            result.add(next.id)
        }
    }
    return result
}
