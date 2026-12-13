package eu.kanade.tachiyomi.ui.browse

import java.net.URI

/** Only compare hosts locally. Never navigate to a pasted path or forward query parameters. */
internal fun siteHost(input: String): String? {
    val text = input.trim()
    if (text.isEmpty() || text.length > 4096 || '\\' in text) return null
    val hasScheme = text.substringBefore("://").all { it.isLetter() } && "://" in text
    val uri = runCatching { URI(if (hasScheme) text else "https://$text") }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()
    if (scheme != "https" && scheme != "http") return null
    if (uri.rawUserInfo != null || uri.rawAuthority?.endsWith(':') == true) return null
    if (uri.port != -1 && uri.port != (if (scheme == "https") 443 else 80)) return null
    val host = uri.host?.lowercase()?.removeSuffix(".")?.removePrefix("www.") ?: return null
    if (host.length !in 3..253 || '.' !in host || host.substringAfterLast('.').none { it.isLetter() }) return null
    if (host.split('.').any { it.length !in 1..63 || it.startsWith('-') || it.endsWith('-') }) return null
    return host
}
