package eu.kanade.tachiyomi.network

import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * One download's repair pass can ask the source for a current manifest without
 * invalidating the cache of the reader or any parallel chapter. Apply at request
 * construction, before OkHttp switches threads. No new source method is required.
 */
private val refreshing = ThreadLocal<Boolean>()

suspend fun <T> withPageRevalidation(block: suspend () -> T): T =
    withContext(refreshing.asContextElement(true)) { block() }

fun Request.forPageLoad(): Request {
    if (refreshing.get() != true || method != "GET" || cacheControl.onlyIfCached || cacheControl.noCache) {
        return this
    }
    return newBuilder().addHeader("Cache-Control", "no-cache").build()
}
