package eu.kanade.tachiyomi.data.offline

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject

internal data class ExternalFolder(val uri: Uri, val sources: Map<Long, String> = emptyMap())

/** A read grant is the only capability the importer needs. Never revoke another feature's grant. */
internal class OfflineLink(context: Context) {
    private val prefs = context.getSharedPreferences("orpheus_offline_link", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver

    fun read(): ExternalFolder? {
        val uri = prefs.getString("tree", null)?.let(Uri::parse) ?: return null
        val json = JSONObject(prefs.getString("names", "{}") ?: "{}")
        return ExternalFolder(uri, json.keys().asSequence().associate { it.toLong() to json.getString(it) })
    }

    fun attach(folder: ExternalFolder) {
        require(folder.uri.scheme == "content")
        val old = read()
        val owned = prefs.getBoolean("owned", false)
        val hadRead = resolver.persistedUriPermissions.any { it.uri == folder.uri && it.isReadPermission }
        if (!hadRead) resolver.takePersistableUriPermission(folder.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val names = JSONObject()
        if (old?.uri == folder.uri) old.sources.forEach { (key, value) -> names.put(key.toString(), value) }
        folder.sources.forEach { (key, value) -> names.put(key.toString(), value) }
        if (!prefs.edit().putString("tree", folder.uri.toString()).putString("names", names.toString())
                .putBoolean("owned", !hadRead || (old?.uri == folder.uri && owned)).commit()
        ) {
            if (!hadRead) release(folder.uri)
            error("Link could not be saved")
        }
        if (old != null && old.uri != folder.uri && owned) release(old.uri)
    }

    fun detach() {
        val old = read() ?: return
        val owned = prefs.getBoolean("owned", false)
        check(prefs.edit().clear().commit())
        if (owned) release(old.uri)
    }

    private fun release(uri: Uri) {
        if (resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && !it.isWritePermission }) {
            runCatching { resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }
}
