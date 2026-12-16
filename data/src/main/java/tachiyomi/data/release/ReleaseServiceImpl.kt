package tachiyomi.data.release

import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.model.UpdateFailure
import tachiyomi.domain.release.model.UpdateProblem
import tachiyomi.domain.release.service.ReleaseService
import java.util.concurrent.TimeUnit

/** All update requests start on this repository. Only assets may follow GitHub CDN redirects. */
class UpdateHttp(base: OkHttpClient) {
    private val client = base.newBuilder()
        .apply { networkInterceptors().clear() }
        .followRedirects(false)
        .followSslRedirects(false)
        .cookieJar(CookieJar.NO_COOKIES)
        .cache(null)
        .callTimeout(8, TimeUnit.MINUTES)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val hosts = setOf(
        "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    suspend fun open(url: String): Response {
        val api = url == "${Release.API}/latest" || url == "${Release.API}?per_page=50"
        var target = url.toHttpUrl()
        if (!api && (!url.startsWith("${Release.WEB}/releases/download/") ||
                !target.encodedPath.startsWith("/${Release.REPO}/releases/download/"))
        ) invalid()
        repeat(5) {
            if (!target.isHttps || target.port != 443 || target.username.isNotEmpty() || target.password.isNotEmpty() ||
                target.fragment != null || (if (api) target.host != "api.github.com" else target.host !in hosts)
            ) invalid()
            val request = Request.Builder().url(target)
                .header("User-Agent", "OrpheusManga-Updater (+${Release.WEB})")
                .header("Accept", if (api) "application/vnd.github+json" else "application/octet-stream")
                .header("Cache-Control", "no-cache")
                .build()
            val response = client.newCall(request).await()
            if (response.code == 200) return response
            response.use {
                if (it.code == 429 || (it.code == 403 && it.header("X-RateLimit-Remaining") == "0")) {
                    throw UpdateFailure(UpdateProblem.RATE_LIMIT)
                }
                if (api || !it.isRedirect) {
                    throw UpdateFailure(if (it.code == 404) UpdateProblem.CATALOG else UpdateProblem.NETWORK)
                }
                target = target.resolve(it.header("Location") ?: invalid()) ?: invalid()
            }
        }
        invalid()
    }

    suspend fun text(url: String, limit: Long): String = open(url).use {
        val source = it.body.source()
        if (it.body.contentLength() > limit || source.request(limit + 1)) invalid()
        source.readUtf8()
    }
}

class ReleaseServiceImpl(
    network: NetworkHelper,
    json: Json,
) : ReleaseService {
    private val http = UpdateHttp(network.nonCloudflareClient)
    private val parser = Json(json) { ignoreUnknownKeys = true }

    override suspend fun latest(arguments: GetApplicationRelease.Arguments): Release? = withContext(Dispatchers.IO) {
        try {
            val stable = parser.decodeFromString<GithubRelease>(http.text("${Release.API}/latest", 1_000_000))
            if (stable.draft || stable.prerelease) invalid()
            val releases = if (arguments.includeBeta) {
                val entries = http.text("${Release.API}?per_page=50", 6_000_000)
                listOf(stable) + parser.decodeFromString<List<GithubRelease>>(entries)
            } else {
                listOf(stable)
            }
            ReleaseCatalog.select(releases, arguments) { http.text(it, 65536) }
        } catch (_: SerializationException) {
            invalid()
        }
    }
}
