package eu.kanade.tachiyomi.data.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import eu.kanade.tachiyomi.BuildConfig
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.model.UpdateFailure
import tachiyomi.domain.release.model.UpdateProblem
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

internal data class PackageIdentity(
    val name: String,
    val version: String?,
    val code: Long,
    val minSdk: Int,
    val signer: String?,
)

internal object UpdatePackage {
    const val CERTIFICATE = "937f5e2f7eac4b6ad7e7cc027d55c5647c93e73cb1b68571d659f9d4f8f6afef"

    fun check(
        installed: PackageIdentity,
        archive: PackageIdentity,
        release: Release,
        sdk: Int,
        arm64: Boolean,
    ) {
        if (installed.name != "com.kronosera.orpheusmanga" || archive.name != installed.name ||
            archive.version != release.versionName || archive.code <= installed.code ||
            archive.minSdk > sdk || !arm64 || !release.eligible(installed.version.orEmpty(), true)
        ) throw UpdateFailure(UpdateProblem.PACKAGE)
        if (archive.signer != CERTIFICATE || installed.signer != archive.signer) {
            throw UpdateFailure(UpdateProblem.SIGNER)
        }
    }

    @Suppress("DEPRECATION")
    private fun identity(info: PackageInfo): PackageIdentity {
        val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        val signer = signatures?.singleOrNull()?.let {
            MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).toHexString()
        }
        return PackageIdentity(
            info.packageName, info.versionName, PackageInfoCompat.getLongVersionCode(info),
            info.applicationInfo?.minSdkVersion ?: Int.MAX_VALUE, signer,
        )
    }

    @Suppress("DEPRECATION")
    fun checkAndroid(context: Context, file: File, release: Release) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val installed = pm.getPackageInfo(BuildConfig.APPLICATION_ID, flags)
        val update = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: throw UpdateFailure(UpdateProblem.PACKAGE)
        val arm64 = "arm64-v8a" in Build.SUPPORTED_ABIS && ZipFile(file).use {
            it.entries().asSequence().any { entry ->
                entry.name.startsWith("lib/arm64-v8a/") && entry.name.endsWith(".so")
            }
        }
        check(identity(installed), identity(update), release, Build.VERSION.SDK_INT, arm64)
    }
}

/** Only a complete, verified file can take the final name. Recheck it on every install attempt. */
internal class UpdateFiles(private val folder: File) {
    fun file(release: Release): File {
        if (!release.sha256.matches(Regex("[0-9a-f]{64}"))) throw UpdateFailure(UpdateProblem.HASH)
        return File(folder, "${release.sha256}.apk")
    }

    fun prune(keep: Release?) {
        val name = keep?.let { file(it).name }
        folder.listFiles()?.filter { it.name != name && (it.extension == "part" || it.extension == "apk") }
            ?.forEach { it.delete() }
    }

    suspend fun verify(file: File, release: Release) {
        if (file.length() != release.size || release.size !in 1..Release.MAX_BYTES) throw UpdateFailure(UpdateProblem.HASH)
        val sha = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                sha.update(buffer, 0, count)
            }
        }
        if (sha.digest().toHexString() != release.sha256) throw UpdateFailure(UpdateProblem.HASH)
    }

    suspend fun save(
        release: Release,
        input: InputStream,
        progress: suspend (Int) -> Unit,
        inspect: (File) -> Unit,
    ): File {
        val target = file(release)
        if (release.size !in 1..Release.MAX_BYTES) throw UpdateFailure(UpdateProblem.HASH)
        if (!folder.isDirectory && !folder.mkdirs()) throw UpdateFailure(UpdateProblem.STORAGE)
        val part = File.createTempFile("pending-", ".apk", folder)
        try {
            val buffer = ByteArray(64 * 1024)
            var bytes = 0L
            var last = 0
            part.outputStream().use { output ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = try {
                        input.read(buffer)
                    } catch (_: IOException) {
                        currentCoroutineContext().ensureActive()
                        throw UpdateFailure(UpdateProblem.NETWORK)
                    }
                    if (count < 0) break
                    bytes += count
                    if (bytes > release.size) throw UpdateFailure(UpdateProblem.HASH)
                    output.write(buffer, 0, count)
                    val percent = (bytes * 100 / release.size).toInt()
                    if (percent > last) {
                        last = percent
                        progress(percent)
                    }
                }
                output.fd.sync()
            }
            if (bytes != release.size) throw UpdateFailure(UpdateProblem.HASH)
            verify(part, release)
            inspect(part)
            currentCoroutineContext().ensureActive()
            if (!part.setReadOnly() || !part.renameTo(target)) throw UpdateFailure(UpdateProblem.STORAGE)
            return target
        } finally {
            part.delete()
        }
    }
}
