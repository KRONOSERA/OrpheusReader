@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package mihon.domain.extensionrepo.service

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import mihon.domain.extensionrepo.model.ExtensionRepo
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** JSON rows retain their original directory key. New protobuf rows use the full index URL.
 * This keeps the database, restore format and remove action compatible with 2.0.0. */
object RepoAddress {
    const val KEIYOUSHI = "https://github.com/keiyoushi/extensions/raw/repo/index.pb"
    private const val KEI_BASE = "https://raw.githubusercontent.com/keiyoushi/extensions/repo"
    private const val KEI_SHA = "9add655a78e96c4ec7a53ef89dccb557cb5d767489fac5e785d671a5a75d4da2"

    fun https(input: String): HttpUrl? = input.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() &&
            input.none { ch -> ch.isISOControl() || ch == '\\' }
    }

    fun parse(input: String): String? {
        val url = https(input.trim()) ?: return null
        if (url.query != null && url.query !in listOf("raw=true", "raw=1")) return null
        val segments = url.encodedPathSegments.dropLastWhile { it.isEmpty() }
        val file = segments.lastOrNull() ?: return null
        if (file != "index.pb" && file != "index.min.json") return null
        val builder = url.newBuilder().query(null).fragment(null)
        var path = segments
        if (url.host == "github.com") {
            if (url.port != 443 || segments.size < 5 || segments[2] !in listOf("raw", "blob")) return null
            builder.host("raw.githubusercontent.com")
            path = segments.take(2) + segments.drop(3)
        }
        if (builder.build().host == "raw.githubusercontent.com" && path.take(4).takeLast(2) == listOf("refs", "heads")) {
            path = path.take(2) + path.drop(4)
        }
        val base = builder.encodedPath("/" + path.dropLast(1).joinToString("/")).build().toString().trimEnd('/')
        if (base.equals(KEI_BASE, ignoreCase = true)) return "$KEI_BASE/index.pb"
        return if (file == "index.pb") "$base/index.pb" else base
    }

    fun indexUrl(key: String): String = if (key.endsWith("/index.pb")) key else "$key/index.min.json"

    fun canonical(key: String): String = requireNotNull(parse(indexUrl(key)))

    fun checkKey(key: String, sha: String) {
        require(sha.matches(Regex("[a-fA-F0-9]{64}"))) { "Invalid signing fingerprint" }
        if (key == "$KEI_BASE/index.pb") require(sha.equals(KEI_SHA, true)) { "Unexpected Keiyoushi certificate" }
    }
}

@Serializable
data class RepoIndex(
    @ProtoNumber(1) val name: String,
    @ProtoNumber(2) val badge: String = "",
    @ProtoNumber(3) val fingerprint: String,
    @ProtoNumber(4) val contact: Contact,
    @ProtoNumber(101) val catalog: Catalog? = null,
    @ProtoNumber(102) val catalogUrl: String? = null,
) {
    @Serializable
    data class Contact(@ProtoNumber(1) val website: String)

    @Serializable
    data class Catalog(@ProtoNumber(1) val entries: List<Entry> = emptyList())

    @Serializable
    data class Entry(
        @ProtoNumber(1) val name: String,
        @ProtoNumber(2) val pkg: String,
        @ProtoNumber(3) val resources: Resources,
        @ProtoNumber(4) val api: String,
        @ProtoNumber(5) val code: Long,
        @ProtoNumber(6) val version: String,
        @ProtoNumber(7) val warning: Int = 0,
        @ProtoNumber(8) val sources: List<Source> = emptyList(),
    )

    @Serializable
    data class Resources(@ProtoNumber(1) val apk: String, @ProtoNumber(2) val icon: String = "")

    @Serializable
    data class Source(
        @ProtoNumber(1) val id: Long,
        @ProtoNumber(2) val name: String,
        @ProtoNumber(3) val lang: String,
        @ProtoNumber(4) val url: String = "",
    )

    fun metadata(key: String): ExtensionRepo {
        RepoAddress.checkKey(RepoAddress.canonical(key), fingerprint)
        require(name.isNotBlank() && RepoAddress.https(contact.website) != null)
        require(catalog != null || catalogUrl?.let(RepoAddress::https) != null)
        return ExtensionRepo(key, name, badge.ifBlank { null }, contact.website, fingerprint.lowercase())
    }

    companion object {
        private const val LIMIT = 12 * 1024 * 1024

        fun read(input: InputStream): RepoIndex = ProtoBuf.decodeFromByteArray(serializer(), unpack(input))

        fun readCatalog(input: InputStream): Catalog =
            ProtoBuf.decodeFromByteArray(Catalog.serializer(), unpack(input))

        // Some servers set Content-Encoding, others serve gzipped bytes directly.
        private fun unpack(input: InputStream): ByteArray {
            val source = BufferedInputStream(input)
            source.mark(2)
            val compressed = source.read() == 0x1f && source.read() == 0x8b
            source.reset()
            val stream = if (compressed) GZIPInputStream(source) else source
            return stream.use {
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(16384)
                while (true) {
                    val n = it.read(buffer)
                    if (n < 0) break
                    require(output.size() + n <= LIMIT) { "Extension catalog too large" }
                    output.write(buffer, 0, n)
                }
                output.toByteArray()
            }
        }
    }
}
