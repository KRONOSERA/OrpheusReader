package tachiyomi.domain.release.model

import kotlinx.serialization.Serializable
import java.io.IOException

/** GitHub uses vX.Y.Z, vX.Y.Z-beta.N or vX.Y.Z-rc.N. The Android versionName omits v. */
data class ReleaseVersion private constructor(
    private val major: Int,
    private val minor: Int,
    private val patch: Int,
    private val phase: Int,
    private val sequence: Int,
) : Comparable<ReleaseVersion> {
    val preview: Boolean get() = phase < 2

    override fun compareTo(other: ReleaseVersion): Int = compareValuesBy(
        this, other, { it.major }, { it.minor }, { it.patch }, { it.phase }, { it.sequence },
    )

    companion object {
        private const val NUMBER = "(0|[1-9][0-9]{0,7})"
        private val pattern = Regex("""v?$NUMBER\.$NUMBER\.$NUMBER(?:-(beta|rc)\.([1-9][0-9]{0,7}))?""")

        fun parse(value: String): ReleaseVersion? {
            val (x, y, z, label, n) = pattern.matchEntire(value)?.destructured ?: return null
            val phase = when (label) {
                "beta" -> 0
                "rc" -> 1
                else -> 2
            }
            return ReleaseVersion(x.toInt(), y.toInt(), z.toInt(), phase, n.toIntOrNull() ?: 0)
        }
    }
}

@Serializable
data class Release(val version: String, val info: String, val size: Long, val sha256: String) {
    val versionName: String get() = version.removePrefix("v")
    val fileName: String get() = apkName(version)
    val releaseLink: String get() = "$WEB/releases/tag/$version"
    val downloadLink: String get() = assetUrl(version, fileName)

    fun eligible(installed: String, includeBeta: Boolean): Boolean {
        val current = ReleaseVersion.parse(installed) ?: return false
        val next = ReleaseVersion.parse(version) ?: return false
        return version.startsWith("v") && next > current && (includeBeta || !next.preview) &&
            size in 1..MAX_BYTES && sha256.matches(hex)
    }

    companion object {
        const val REPO = "KRONOSERA/OrpheusReader"
        const val WEB = "https://github.com/$REPO"
        const val API = "https://api.github.com/repos/$REPO/releases"
        const val MAX_BYTES = 160L * 1024 * 1024
        private val hex = Regex("[0-9a-f]{64}")
        fun apkName(tag: String) = "OrpheusManga-${tag.removePrefix("v")}-arm64-v8a.apk"
        fun assetUrl(tag: String, name: String) = "$WEB/releases/download/$tag/$name"
    }
}

enum class UpdateProblem { NETWORK, RATE_LIMIT, CATALOG, STORAGE, HASH, PACKAGE, SIGNER, INSTALL }

class UpdateFailure(val problem: UpdateProblem) : IOException(problem.name)
