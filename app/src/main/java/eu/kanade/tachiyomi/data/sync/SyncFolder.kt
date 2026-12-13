package eu.kanade.tachiyomi.data.sync

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.IOException

internal data class SyncFile(val name: String, val device: String, val stamp: Long, val uri: Uri)

internal object SyncFiles {
    private val pattern = Regex("""orpheus-([0-9a-f]{32})-([0-9]{13})[.]bin""")

    fun parse(name: String): Pair<String, Long>? {
        val match = pattern.matchEntire(name) ?: return null
        return match.groupValues[1] to match.groupValues[2].toLong()
    }

    fun newest(names: List<String>): List<String> {
        val snapshots = names.mapNotNull { name -> parse(name)?.let { Triple(it.first, it.second, name) } }
        return snapshots.groupBy { it.first }.values.map { group ->
            val newest = group.maxBy { it.second }
            require(group.count { it.second == newest.second } == 1)
            newest.third
        }
    }
}

internal class SyncFolder(private val resolver: ContentResolver, private val tree: Uri) {
    private val root = DocumentsContract.getTreeDocumentId(tree)
    private val directory = DocumentsContract.buildDocumentUriUsingTree(tree, root)

    fun latest(): List<SyncFile> {
        val listing = DocumentsContract.buildChildDocumentsUriUsingTree(tree, root)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME)
        val files = mutableListOf<SyncFile>()
        val cursor = resolver.query(listing, columns, null, null, null) ?: throw IOException()
        cursor.use {
            if (it.extras.getBoolean(DocumentsContract.EXTRA_LOADING)) throw IOException()
            while (it.moveToNext()) {
                val name = it.getString(1) ?: continue
                val (device, stamp) = SyncFiles.parse(name) ?: continue
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0))
                files.add(SyncFile(name, device, stamp, uri))
                require(files.size <= 10_000)
            }
        }
        val newest = SyncFiles.newest(files.map { it.name }).toSet()
        check(newest.size <= 16)
        return files.filter { it.name in newest }
    }

    fun read(uri: Uri): ByteArray =
        resolver.openInputStream(uri)?.use { SyncCipher.readLimited(it) } ?: throw IOException()

    /** Write a new snapshot and verify it before applying any changes locally. */
    fun publish(name: String, data: ByteArray) {
        val uri = DocumentsContract.createDocument(resolver, directory, "application/octet-stream", name)
            ?: throw IOException()
        try {
            resolver.openOutputStream(uri, "w")?.use { it.write(data) } ?: throw IOException()
            if (!read(uri).contentEquals(data)) throw IOException()
            val cursor = resolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null) ?: throw IOException()
            cursor.use {
                if (!it.moveToFirst() || it.getString(0) != name) throw IOException()
            }
        } catch (failure: Exception) {
            // Only clean up the new, unverified output. Never remove a previous snapshot.
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            throw failure
        }
    }
}
