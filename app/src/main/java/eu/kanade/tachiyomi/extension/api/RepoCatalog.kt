package eu.kanade.tachiyomi.extension.api

import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.util.ExtensionLoader
import mihon.domain.extensionrepo.model.ExtensionRepo
import mihon.domain.extensionrepo.service.RepoAddress
import mihon.domain.extensionrepo.service.RepoIndex

private val packageName = Regex("[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+")
internal fun validPackage(name: String) = name.length <= 200 && packageName.matches(name)

internal fun RepoIndex.Catalog.toAvailable(repo: ExtensionRepo): List<Extension.Available> =
    entries.mapNotNull { item ->
        val version = item.api.toDoubleOrNull() ?: return@mapNotNull null
        val apk = RepoAddress.https(item.resources.apk) ?: return@mapNotNull null
        if (!ExtensionLoader.supports(version) || !validPackage(item.pkg) || item.code <= 0 ||
            item.name.isBlank() || item.version.isBlank()
        ) return@mapNotNull null

        val sources = item.sources.map {
            val lang = when (it.lang) {
                "mul" -> "all"
                "und" -> "other"
                else -> it.lang
            }
            Extension.Available.Source(it.id, lang, it.name, it.url)
        }
        Extension.Available(
            name = item.name,
            pkgName = item.pkg,
            versionName = item.version,
            versionCode = item.code,
            libVersion = version,
            lang = sources.map { it.lang }.distinct().singleOrNull() ?: "all",
            isNsfw = item.warning >= 2,
            sources = sources,
            apkName = apk.pathSegments.last(),
            iconUrl = RepoAddress.https(item.resources.icon)?.toString().orEmpty(),
            repoUrl = repo.baseUrl,
            downloadUrl = apk.toString(),
            signingKey = repo.signingKeyFingerprint,
        )
    }.distinctBy { it.pkgName }
