package eu.kanade.tachiyomi.data.sync

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import java.security.GeneralSecurityException

class ReadingSyncTest {
    private val first = "a".repeat(64)
    private val second = "b".repeat(64)
    private val password = "reading test عبارة".toCharArray()
    private val name = "orpheus-" + "a".repeat(32) + "-1797200000000.bin"
    private val entry = SyncEntry(first, page = 7, read = true, saved = listOf(1, 4))
    private val snapshot = SyncPayload(entries = listOf(entry))

    @Test
    fun encryptedRoundTripAndRandomizedOutput() {
        val sealed = SyncCipher.seal(snapshot, password, name)
        assertEquals(snapshot, SyncCipher.open(sealed, password, name))
        assertFalse(sealed.contentEquals(SyncCipher.seal(snapshot, password, name)))
        assertFalse(sealed.decodeToString().contains(first))
    }

    @Test
    fun wrongPassphraseTamperAndRenameFail() {
        val sealed = SyncCipher.seal(snapshot, password, name)
        assertThrows(GeneralSecurityException::class.java) {
            SyncCipher.open(sealed, "wrong password".toCharArray(), name)
        }
        assertThrows(GeneralSecurityException::class.java) { SyncCipher.open(sealed, password, name + "x") }
        sealed[sealed.lastIndex] = (sealed.last().toInt() xor 1).toByte()
        assertThrows(GeneralSecurityException::class.java) { SyncCipher.open(sealed, password, name) }
    }

    @Test
    fun onlyMatchingChaptersMergeAndReplaysAreIdempotent() {
        val local = mapOf(first to SyncEntry(first, page = 10, bookmarked = true, saved = listOf(2, 4)))
        val remote = SyncPayload(entries = listOf(entry, SyncEntry(second, page = 24)))
        val merged = mergeProgress(local, listOf(remote))
        assertEquals(listOf(SyncEntry(first, 10, true, true, listOf(1, 2, 4))), merged.entries)
        assertEquals(merged, mergeProgress(local, listOf(remote, remote)))
        assertEquals(merged, mergeProgress(mapOf(first to entry), listOf(SyncPayload(entries = local.values.toList()))))
    }

    @Test
    fun updateNeverRewindsOrRemovesBookmarks() {
        val current = Chapter.create().copy(id = 2, lastPageRead = 11, bookmark = true)
        val update = entry.updateFor(current)!!
        assertEquals(true, update.read)
        assertNull(update.bookmark)
        assertNull(update.lastPageRead)
        assertNull(entry.updateFor(current.copy(read = true)))
    }

    @Test
    fun rejectsInvalidOrOversizedContent() {
        assertThrows(IllegalArgumentException::class.java) { SyncCipher.readLimited(ByteArray(6).inputStream(), 5) }
        assertThrows(IllegalArgumentException::class.java) { SyncCipher.open(ByteArray(5), password, name) }
        assertThrows(IllegalArgumentException::class.java) { SyncPayload(entries = listOf(entry, entry)).validate() }
        assertThrows(IllegalArgumentException::class.java) { SyncPayload(entries = listOf(entry.copy(page = -1))).validate() }
        assertThrows(IllegalArgumentException::class.java) { SyncPayload(version = 99).validate() }
    }

    @Test
    fun choosesNewestPerDeviceAndIgnoresOtherFiles() {
        val later = name.replace("000.bin", "100.bin")
        val peer = name.replace("a".repeat(32), "b".repeat(32))
        assertEquals(setOf(later, peer), SyncFiles.newest(listOf(name, "notes.txt", later, peer)).toSet())
        assertTrue(SyncFiles.newest(listOf("notes.txt", "fake.bin", "../" + name)).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { SyncFiles.newest(listOf(name, name)) }
    }
}
