package eu.kanade.tachiyomi.ui.reader

import android.content.Context
import android.os.SystemClock
import eu.kanade.tachiyomi.source.model.Page
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Owned by the reader view model so a rotation preserves the remaining break timer. */
internal class ReaderSession {
    private val clock = ReadingClock()
    private val batches = mutableMapOf<LocalDate, Long>()
    private val reminder = MutableStateFlow(false)
    val due = reminder.asStateFlow()
    val remaining get() = clock.remaining
    val elapsed get() = clock.elapsed

    fun interact() = clock.interact(SystemClock.elapsedRealtime())

    fun schedule(minutes: Int) {
        clock.schedule(minutes)
        reminder.value = false
        interact()
    }

    fun sample(context: Context, state: ReaderViewModel.State, incognito: Boolean, focused: Boolean) {
        val page = state.currentChapter?.pages?.getOrNull(state.currentPage - 1)
        val visible = focused && !state.menuVisible && state.dialog == null &&
            !state.isLoadingAdjacentChapter && page?.status == Page.State.Ready
        val delta = clock.sample(SystemClock.elapsedRealtime(), visible, incognito)
        reminder.value = clock.due
        if (delta > 0 && ReadingJournal.enabled(context)) {
            splitReadingTime(Instant.now(), delta, ZoneId.systemDefault()).forEach { (date, millis) ->
                batches[date] = (batches[date] ?: 0L) + millis
            }
            if (batches.values.sum() >= 15_000L) flush(context)
        }
    }

    fun pause(context: Context) {
        clock.pause()
        flush(context)
    }

    private fun flush(context: Context) {
        ReadingJournal.add(context, batches)
        batches.clear()
    }
}
