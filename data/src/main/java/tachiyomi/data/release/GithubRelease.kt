package tachiyomi.data.release

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import tachiyomi.domain.release.interactor.GetApplicationRelease.Arguments
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.model.ReleaseVersion
import tachiyomi.domain.release.model.UpdateFailure
import tachiyomi.domain.release.model.UpdateProblem

@Serializable
data class GithubRelease(
    @SerialName("tag_name") val version: String,
    val draft: Boolean,
    val prerelease: Boolean,
    @SerialName("body") val info: String? = null,
    val assets: List<GitHubAsset>,
)

@Serializable
data class GitHubAsset(
    val name: String,
    val state: String,
    val size: Long,
    val digest: String? = null,
    @SerialName("browser_download_url") val downloadLink: String,
)

internal fun invalid(): Nothing = throw UpdateFailure(UpdateProblem.CATALOG)

object ReleaseCatalog {
    private val digestFormat = Regex("sha256:([0-9a-fA-F]{64})")
    private val sumFormat = Regex("""([0-9a-fA-F]{64})[ \t]+\*?([^ \t]+)""")

    fun checksum(text: String, fileName: String): String = text.lineSequence()
        .mapNotNull { sumFormat.matchEntire(it.trim())?.destructured }
        .filter { (_, name) -> name == fileName }
        .map { (sum, _) -> sum.lowercase() }
        .singleOrNull() ?: invalid()

    suspend fun select(
        feed: List<GithubRelease>,
        args: Arguments,
        fetchSums: suspend (String) -> String,
    ): Release? {
        val installed = ReleaseVersion.parse(args.versionName) ?: invalid()
        val candidate = feed.mapNotNull { item ->
            if (!item.version.startsWith('v') || item.draft) return@mapNotNull null
            val version = ReleaseVersion.parse(item.version) ?: return@mapNotNull null
            if (item.prerelease != version.preview || (version.preview && !args.includeBeta)) return@mapNotNull null
            version to item
        }.maxByOrNull { it.first } ?: invalid()
        if (candidate.first <= installed) return null

        val entry = candidate.second
        fun asset(name: String): GitHubAsset {
            val file = entry.assets.singleOrNull { it.name == name } ?: invalid()
            if (file.state != "uploaded" || file.downloadLink != Release.assetUrl(entry.version, name)) invalid()
            return file
        }
        val apk = asset(Release.apkName(entry.version))
        if (apk.size !in 1..Release.MAX_BYTES) invalid()
        val sha = if (apk.digest != null) {
            digestFormat.matchEntire(apk.digest)?.groupValues?.get(1)?.lowercase() ?: invalid()
        } else {
            val sums = asset("SHA256SUMS.txt")
            if (sums.size !in 1..65536) invalid()
            checksum(fetchSums(sums.downloadLink), apk.name)
        }
        return Release(entry.version, entry.info.orEmpty().take(32000).trim(), apk.size, sha)
    }
}
