package eu.kanade.tachiyomi.ui.browse

import eu.kanade.domain.source.interactor.mergeSiteOrder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.InputStream

@Serializable
private data class SiteDocument(val version: Int, val sites: List<SiteRecord>)

@Serializable
private data class SiteRecord(
    val url: String,
    val sourceId: String,
    val language: String,
    val enabled: Boolean,
    val pinned: Boolean,
)

internal data class RequestedSite(
    val host: String,
    val id: Long? = null,
    val language: String? = null,
    val enabled: Boolean = true,
    val pinned: Boolean? = null,
)

internal data class SiteRequest(val sites: List<RequestedSite>, val invalid: Int, val duplicates: Int)

internal data class SiteMatch(val request: RequestedSite, val candidates: List<SiteEntry>)

internal data class SiteChanges(
    val order: List<Long>,
    val disabled: Set<String>,
    val pins: Set<String>,
    val languages: Set<String>,
)

internal class SiteLimitExceeded : Exception()
internal class StaleDirectory : Exception()

internal object SiteTransfer {
    private const val MAX_BYTES = 1024 * 1024
    private const val MAX_SITES = 2000
    private val language = Regex("[a-zA-Z0-9_-]{0,32}")

    private fun checkLimit(size: Int, max: Int) {
        if (size > max) throw SiteLimitExceeded()
    }

    fun export(rows: List<SiteEntry>): ByteArray {
        val sites = rows.mapNotNull { row ->
            val host = row.host ?: return@mapNotNull null
            require(siteHost(host) == host && row.source.lang.matches(language))
            SiteRecord("https://$host", row.id.toString(), row.source.lang, row.enabled, row.pinned)
        }
        require(sites.isNotEmpty() && sites.distinctBy { it.sourceId }.size == sites.size)
        checkLimit(sites.size, MAX_SITES)
        val bytes = Json.encodeToString(SiteDocument.serializer(), SiteDocument(1, sites)).encodeToByteArray()
        checkLimit(bytes.size, MAX_BYTES)
        return bytes
    }

    fun read(input: InputStream): SiteRequest {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(count > 0)
            checkLimit(output.size() + count, MAX_BYTES)
            output.write(buffer, 0, count)
        }
        val text = output.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF").trim()
        require(text.isNotEmpty())
        if (text.startsWith('{') || text.startsWith('[')) {
            val doc = Json.decodeFromString(SiteDocument.serializer(), text)
            require(doc.version == 1 && doc.sites.isNotEmpty())
            checkLimit(doc.sites.size, MAX_SITES)
            val ids = hashSetOf<Long>()
            val rows = doc.sites.map {
                val id = it.sourceId.toLong()
                require(ids.add(id) && it.sourceId == id.toString())
                val host = requireNotNull(siteHost(it.url))
                require(it.url == "https://$host" && it.language.matches(language))
                RequestedSite(host, id, it.language, it.enabled, it.pinned)
            }
            return SiteRequest(rows, 0, 0)
        }

        var count = 0
        var invalid = 0
        var duplicates = 0
        val domains = linkedSetOf<String>()
        for (line in text.lineSequence()) {
            val value = line.trim()
            if (value.isEmpty() || value.startsWith('#')) continue
            checkLimit(++count, MAX_SITES)
            val host = siteHost(value)
            if (host == null) invalid++ else if (!domains.add(host)) duplicates++
        }
        require(count > 0)
        return SiteRequest(domains.map { RequestedSite(it) }, invalid, duplicates)
    }

    fun match(request: SiteRequest, rows: List<SiteEntry>): List<SiteMatch> {
        val byHost = rows.groupBy { it.host }
        return request.sites.map { site ->
            val candidates = byHost[site.host].orEmpty().filter { row ->
                site.id == null || (site.id == row.id && site.language == row.source.lang)
            }
            SiteMatch(site, candidates)
        }
    }

    fun changes(
        rows: List<SiteEntry>,
        matches: List<SiteMatch>,
        selected: Set<Long>,
        current: SiteChanges,
    ): SiteChanges {
        val choices = matches.flatMap { match ->
            match.candidates.filter { it.id in selected }.map { it to match.request }
        }
        val order = choices.map { it.first.id }
        require(selected.isNotEmpty() && order.size == selected.size && order.toSet() == selected)
        val addLanguages = choices.filter { it.second.enabled }.map { it.first.source.lang }.toSet() - current.languages
        val hidden = current.disabled.toMutableSet()
        // Turning on a language must not expose additional installed sites.
        rows.filter { it.source.lang in addLanguages }.forEach { hidden.add(it.id.toString()) }
        val pins = current.pins.toMutableSet()
        for ((entry, request) in choices) {
            val id = entry.id.toString()
            if (request.enabled) hidden.remove(id) else hidden.add(id)
            when (request.pinned) {
                true -> pins.add(id)
                false -> pins.remove(id)
                null -> Unit
            }
        }
        val remaining = rows.map { it.id }.filterNot { it in selected }
        return SiteChanges(
            mergeSiteOrder(current.order, order + remaining),
            hidden,
            pins,
            current.languages + addLanguages,
        )
    }
}
