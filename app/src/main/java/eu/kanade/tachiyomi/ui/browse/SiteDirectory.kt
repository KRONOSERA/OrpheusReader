package eu.kanade.tachiyomi.ui.browse

import eu.kanade.domain.source.interactor.ToggleSource
import eu.kanade.domain.source.interactor.ToggleSourcePin
import eu.kanade.domain.source.interactor.mergeSiteOrder
import eu.kanade.domain.source.interactor.sourceRanks
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import tachiyomi.core.common.preference.getAndSet
import tachiyomi.domain.source.model.Source
import tachiyomi.domain.source.repository.SourceRepository
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal data class SiteEntry(
    val source: Source,
    val host: String?,
    val enabled: Boolean = false,
    val pinned: Boolean = false,
    val languageOff: Boolean = false,
) {
    val id get() = source.id

    fun matches(text: String): Boolean {
        val query = text.trim()
        val domain = siteHost(query)
        if (domain != null) return host == domain
        return source.visualName.contains(query, true) || host?.contains(query, true) == true
    }
}

internal data class DirectoryState(val rows: List<SiteEntry> = emptyList(), val failed: Boolean = false)

internal class SiteDirectory(
    private val prefs: SourcePreferences = Injekt.get(),
    private val manager: SourceManager = Injekt.get(),
    private val repository: SourceRepository = Injekt.get(),
    private val toggle: ToggleSource = Injekt.get(),
    private val pin: ToggleSourcePin = Injekt.get(),
) {
    fun observe(): Flow<DirectoryState> {
        val installed = manager.isInitialized.filter { it }.flatMapLatest { repository.getOnlineSources() }
            .map { sources ->
                sources.distinctBy { it.id }.map { source ->
                    val host = runCatching {
                        (manager.get(source.id) as? HttpSource)?.baseUrl?.let(::siteHost)
                    }.getOrNull()
                    SiteEntry(source, host)
                }
            }
        return combine(
            installed,
            prefs.enabledLanguages.changes(),
            prefs.disabledSources.changes(),
            prefs.pinnedSources.changes(),
            prefs.siteOrder.changes(),
        ) { rows, languages, disabled, pins, order ->
            val ranks = sourceRanks(order)
            DirectoryState(
                rows.map { site ->
                    val hidden = site.source.lang !in languages
                    site.copy(
                        enabled = !hidden && site.id.toString() !in disabled,
                        pinned = site.id.toString() in pins,
                        languageOff = hidden,
                    )
                }.sortedWith(compareBy({ ranks[it.id] ?: Int.MAX_VALUE }, { it.source.visualName.lowercase() }, { it.id })),
            )
        }.flowOn(Dispatchers.IO).catch { emit(DirectoryState(failed = true)) }
    }

    fun setEnabled(site: SiteEntry, enabled: Boolean) {
        if (enabled && site.languageOff) prefs.enabledLanguages.getAndSet { it + site.source.lang }
        toggle.await(site.id, enabled)
    }

    suspend fun applyReviewed(request: SiteRequest, reviewed: List<SiteMatch>, selected: Set<Long>) {
        val latest = observe().first()
        if (latest.failed || SiteTransfer.match(request, latest.rows) != reviewed) throw StaleDirectory()
        val current = SiteChanges(
            prefs.siteOrder.get(),
            prefs.disabledSources.get(),
            prefs.pinnedSources.get(),
            prefs.enabledLanguages.get(),
        )
        val result = SiteTransfer.changes(latest.rows, reviewed, selected, current)
        if (current.disabled != result.disabled) prefs.disabledSources.set(result.disabled)
        if (current.pins != result.pins) prefs.pinnedSources.set(result.pins)
        if (current.order != result.order) prefs.siteOrder.set(result.order)
        if (current.languages != result.languages) prefs.enabledLanguages.set(result.languages)
    }

    fun togglePin(site: SiteEntry) = pin.await(site.source)

    fun saveOrder(order: List<Long>) {
        prefs.siteOrder.getAndSet { mergeSiteOrder(it, order) }
    }
}
