package mihon.domain.extensionrepo.service

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import logcat.LogPriority
import mihon.domain.extensionrepo.model.ExtensionRepo
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.logcat
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

class ExtensionRepoService(
    networkHelper: NetworkHelper,
    private val json: Json,
) {
    val client = networkHelper.client
    private val pending = ConcurrentHashMap<String, Pair<Long, RepoIndex>>()

    private suspend fun <T> read(url: String, decode: (InputStream) -> T): T {
        requireNotNull(RepoAddress.https(url))
        return client.newCall(GET(url)).awaitSuccess().use {
            require(it.request.url.isHttps)
            decode(it.body.byteStream())
        }
    }

    suspend fun fetchRepoDetails(repo: String): ExtensionRepo? = withIOContext {
        try {
            val key = RepoAddress.canonical(repo)
            if (key.endsWith("/index.pb")) {
                val index = read(key, RepoIndex::read)
                val metadata = index.metadata(repo)
                // Reuse the just-validated response for the following extension refresh.
                if (pending.size >= 3) pending.clear()
                pending[key] = System.nanoTime() to index
                metadata
            } else {
                with(json) {
                    client.newCall(GET("$key/repo.json")).awaitSuccess().use { response ->
                        require(response.request.url.isHttps)
                        response.parseAs<ExtensionRepoMetaDto>().toExtensionRepo(repo)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to fetch repo details" }
            null
        }
    }

    suspend fun catalog(repo: ExtensionRepo): RepoIndex.Catalog {
        val key = RepoAddress.canonical(repo.baseUrl)
        val index = pending.remove(key)?.takeIf { System.nanoTime() - it.first < 30_000_000_000L }?.second
            ?: read(key, RepoIndex::read)
        val metadata = index.metadata(repo.baseUrl)
        require(metadata.signingKeyFingerprint.equals(repo.signingKeyFingerprint, true)) {
            "Repository signing key changed"
        }
        return index.catalog ?: read(requireNotNull(index.catalogUrl), RepoIndex::readCatalog)
    }
}
