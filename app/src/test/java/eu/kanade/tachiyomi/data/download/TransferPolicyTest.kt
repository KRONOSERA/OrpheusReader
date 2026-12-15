package eu.kanade.tachiyomi.data.download

import eu.kanade.tachiyomi.network.HttpException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.download.service.DownloadLimits
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class TransferPolicyTest {
    private val limits = DownloadLimits(2, 2, 4, 3, 6)

    @Test
    fun bothSitesShareTheQueueWithoutDuplicateChapters() {
        val queue = listOf(
            Slot(1, 10), Slot(1, 10), Slot(2, 10), Slot(3, 10),
            Slot(4, 20), Slot(5, 20), Slot(6, 30),
        )
        assertEquals(listOf(1L, 4L, 2L, 5L), nextChapters(emptyList(), queue, limits))
        assertEquals(listOf(4L, 2L, 5L), nextChapters(listOf(queue.first()), queue, limits))
        assertEquals(listOf(1L), nextChapters(emptyList(), queue, DownloadLimits(1, 1, 1, 2, 2)))
        assertEquals(listOf(1L, 4L), nextChapters(emptyList(), queue, limits.copy(chapters = 2)))
    }

    @Test
    fun inFlightJobsUseSlotsBeforeNewWork() {
        val active = listOf(Slot(1, 10), Slot(2, 10), Slot(3, 20))
        val queue = listOf(Slot(4, 10), Slot(5, 30), Slot(6, 20))
        assertEquals(listOf(6L), nextChapters(active, queue, limits))
        assertTrue(nextChapters(active, queue, limits.copy(chapters = 2)).isEmpty())
    }

    @Test
    fun secondsAndHttpDatesUseTheServerDeadline() {
        val now = 1_800_000_000_000L
        val httpDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.ofEpochMilli(now + 90000).atZone(ZoneOffset.UTC))
        assertEquals(now + 90000, cooldownDeadline(httpDate, now, 0))
        assertEquals(now + 73000, cooldownDeadline(" 73 ", now, 0))
        assertEquals(now + 30000, cooldownDeadline("-4", now, 0))
        assertEquals(now + 120000, cooldownDeadline(null, now, 2))
        assertEquals(now + 480000, cooldownDeadline("bad", now, 50))
        assertTrue(cooldownDeadline(Long.MAX_VALUE.toString(), now, 0) > now)
        assertEquals(429, HttpException::class.java.getConstructor(Int::class.javaPrimitiveType).newInstance(429).code)
    }

    @Test
    fun sourceCooldownSurvivesRestartAndOtherSitesKeepWorking() = runBlocking {
        var now = 10L
        val persisted = mutableMapOf<Long, Long>()
        fun budget() = RequestBudget({ now }, { persisted[it] ?: 0 }, { k, v -> persisted[k] = v })
        val before = budget()
        val cause = runCatching {
            before.run(1, limits) { throw PageRequestFailure(HttpException(429, "45")) }
        }.exceptionOrNull()
        assertEquals("45", cause?.rateLimit()?.retryAfter)
        assertEquals(45010L, before.until(1))
        val after = budget()
        var calls = 0
        val waiting = runCatching { after.run(1, limits) { calls++ } }.exceptionOrNull()
        assertEquals(429, waiting?.rateLimit()?.code)
        after.run(2, limits) { calls++ }
        assertEquals(1, calls)
        now += 45000
        after.run(1, limits) { calls++ }
        assertEquals(2, calls)
    }

    @Test
    fun independentSitesRespectBothConcurrentRequestCaps() = runBlocking {
        val budget = RequestBudget()
        val active = mutableMapOf<Long, Int>()
        var total = 0
        var peak = 0
        var localPeak = 0
        var done = 0
        withTimeout(10000) {
            (1..60).map {
                val site = (it % 3).toLong()
                launch {
                    budget.run(site, limits) {
                        active[site] = (active[site] ?: 0) + 1
                        total++
                        localPeak = maxOf(localPeak, active.getValue(site))
                        peak = maxOf(peak, total)
                        delay(4)
                        active[site] = active.getValue(site) - 1
                        total--
                        done++
                    }
                }
            }.joinAll()
        }
        assertEquals(60, done)
        assertTrue(localPeak <= 3)
        assertEquals(6, peak)
    }

    @Test
    fun cancellingAWaiterAndAnOwnerReturnsEveryPermit() = runBlocking {
        val budget = RequestBudget()
        val one = limits.copy(totalRequests = 1)
        val entered = CompletableDeferred<Unit>()
        withTimeout(5000) {
            val owner = launch { budget.run(7, one) { entered.complete(Unit); awaitCancellation() } }
            entered.await()
            val waiter = launch { budget.run(7, one) { error("cancelled waiter ran") } }
            yield()
            waiter.cancelAndJoin()
            owner.cancelAndJoin()
            assertEquals(123, budget.run(2, one) { 123 })
        }
    }

    @Test
    fun throttlingStopsOtherChaptersWaitingForTheSameSource() = runBlocking {
        val budget = RequestBudget()
        val one = limits.copy(sourceRequests = 1)
        val started = CompletableDeferred<Unit>()
        val signal = CompletableDeferred<Unit>()
        withTimeout(5000) {
            val owner = launch {
                runCatching {
                    budget.run(7, one) {
                        started.complete(Unit)
                        signal.await()
                        throw HttpException(429, "30")
                    }
                }
            }
            started.await()
            var fetched = false
            val otherChapter = async { runCatching { budget.run(7, one) { fetched = true } }.exceptionOrNull() }
            yield()
            assertEquals(1, budget.run(8, one) { 1 })
            signal.complete(Unit)
            owner.join()
            assertEquals(429, otherChapter.await()?.rateLimit()?.code)
            assertFalse(fetched)
        }
    }

    @Test
    fun afterThrottlingRequestsRecoverGradually() = runBlocking {
        var now = 10L
        val budget = RequestBudget({ now })
        runCatching { budget.run(1, limits) { throw HttpException(429, "1") } }
        now += 1000
        var active = 0
        var peak = 0
        suspend fun wave(n: Int) {
            (1..n).map {
                launch {
                    budget.run(1, limits) {
                        active++
                        peak = maxOf(active, peak)
                        yield()
                        active--
                    }
                }
            }.joinAll()
        }
        withTimeout(5000) {
            wave(6)
            assertEquals(1, peak)
            wave(6)
            assertEquals(2, peak)
            wave(3)
            assertEquals(3, peak)
        }
    }
}
