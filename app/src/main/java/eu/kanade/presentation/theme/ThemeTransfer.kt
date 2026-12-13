package eu.kanade.presentation.theme

import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream
import java.util.concurrent.TimeUnit

@Serializable
internal data class SavedTheme(val id: String, val file: ThemeFile)

internal object ThemeTransfer {
    const val LIMIT = 65536
    private val format = Json { encodeDefaults = true }
    private val serializer = ListSerializer(SavedTheme.serializer())
    private val element = Regex("""(?i)^\s*(base[0-9a-f]{2})\s*:\s*["']?#?([0-9a-f]{6})["']?\s*(?:#.*)?$""")
    private val slug = Regex("[A-Za-z0-9_-]{1,80}")

    fun save(records: List<SavedTheme>): String {
        require(records.size <= 50 && records.map { it.id }.distinct().size == records.size)
        records.forEach {
            require(it.id.startsWith("custom-") && slug.matches(it.id))
            it.file.validate()
        }
        return format.encodeToString(serializer, records)
    }

    fun saved(raw: String): List<SavedTheme> = runCatching {
        require(raw.length <= 512 * 1024)
        format.decodeFromString(serializer, raw).also { save(it) }
    }.getOrDefault(emptyList())

    fun encode(file: ThemeFile): String = format.encodeToString(ThemeFile.serializer(), file.validate())

    fun read(input: InputStream): String {
        val bytes = ByteArray(LIMIT + 1)
        var size = 0
        while (size <= LIMIT) {
            val count = input.read(bytes, size, bytes.size - size)
            if (count == -1) break
            require(count > 0)
            size += count
        }
        require(size in 1..LIMIT)
        return bytes.decodeToString(0, size, throwOnInvalidSequence = true)
    }

    fun parse(source: String): ThemeFile {
        require(source.length <= LIMIT && source.encodeToByteArray().size <= LIMIT)
        val text = source.removePrefix("\uFEFF").trim()
        if (text.startsWith("{")) {
            return format.decodeFromString(ThemeFile.serializer(), text).validate()
        }
        val colors = mutableMapOf<String, String>()
        var title = "Tinted"
        var variant = ""
        var family = ""
        for (line in text.lineSequence()) {
            val key = line.substringBefore(':').trim().lowercase()
            val value = line.substringAfter(':').trim().substringBefore(" #").trim().trim('"', '\'')
            when (key) {
                "name", "scheme" -> title = value
                "variant" -> variant = value.lowercase()
                "system" -> family = value.lowercase()
                else -> {
                    val match = element.matchEntire(line) ?: continue
                    require(colors.put(key, match.groupValues[2].uppercase()) == null)
                }
            }
        }
        require(family in listOf("", "base16", "base24"))
        val count = if (family == "base24") 24 else 16
        require((0 until count).all { "base" + it.toString(16).padStart(2, '0') in colors })
        val swatches = Swatches.of(listOf("00", "01", "05", "0d", "0e", "08").map { colors.getValue("base$it") })
        val dark = when (variant) {
            "light" -> false
            "dark" -> true
            else -> ink(swatches.background.rgb()) == androidx.compose.ui.graphics.Color.White
        }
        val other = Swatches.seed(swatches.primary, !dark)
        return ThemeFile(title, if (dark) other else swatches, if (dark) swatches else other).validate()
    }

    fun repository(family: String, name: String): String {
        require(family == "base16" || family == "base24")
        val id = name.trim().removeSuffix(".yaml")
        require(slug.matches(id))
        return "https://raw.githubusercontent.com/tinted-theming/schemes/spec-0.11/$family/$id.yaml"
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(15, TimeUnit.SECONDS)
            .dns(object : Dns {
                override fun lookup(hostname: String) = Dns.SYSTEM.lookup(hostname).also { addresses ->
                    if (addresses.isEmpty() || addresses.any { !publicAddress(it) }) {
                        throw java.net.UnknownHostException("Theme URL must resolve to a public address")
                    }
                }
            })
            .build()
    }

    internal fun publicAddress(address: java.net.InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress
        ) return false
        val bytes = address.address
        val first = bytes[0].toInt() and 255
        val second = bytes[1].toInt() and 255
        if (bytes.size == 16) return (first and 0xe0) == 0x20
        return first in 1..223 && !(first == 100 && second in 64..127) &&
            !(first == 198 && second in 18..19)
    }

    suspend fun fetch(raw: String): ThemeFile {
        require(raw.length <= 2048)
        val uri = raw.toHttpUrl()
        require(uri.isHttps && uri.port == 443 && uri.username.isEmpty() && uri.password.isEmpty())
        val request = Request.Builder().url(uri).header("User-Agent", "OrpheusManga/2.0 theme import").build()
        return client.newCall(request).awaitSuccess().use { response ->
            require(response.body.contentLength() <= LIMIT)
            parse(read(response.body.byteStream()))
        }
    }
}
