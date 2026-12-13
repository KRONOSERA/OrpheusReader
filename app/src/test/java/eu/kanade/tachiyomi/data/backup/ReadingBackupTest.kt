package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.create.BackupOptions
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.models.ReadingBackup
import eu.kanade.tachiyomi.data.backup.models.ReadingDay
import eu.kanade.tachiyomi.data.backup.models.SavedPages
import eu.kanade.tachiyomi.data.backup.restore.RestoreOptions
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class ReadingBackupTest {
    private val today = LocalDate.of(2026, 12, 13)
    private val key = "a".repeat(64)
    private val snapshot = ReadingBackup(
        goal = 45,
        days = listOf(ReadingDay(today.toString(), 120_000)),
        marks = listOf(SavedPages(key, listOf(3, 9))),
    )

    @Serializable
    private data class Legacy(@ProtoNumber(1) val backupManga: List<BackupManga>)

    @Test
    fun legacyWireDataAndUnknownFieldsRemainReadable() {
        val old = ProtoBuf.encodeToByteArray(Legacy.serializer(), Legacy(emptyList()))
        assertNull(ProtoBuf.decodeFromByteArray(Backup.serializer(), old).orpheusReading)
        val backup = Backup(emptyList(), orpheusReading = snapshot)
        val bytes = ProtoBuf.encodeToByteArray(Backup.serializer(), backup)
        assertEquals(snapshot, ProtoBuf.decodeFromByteArray(Backup.serializer(), bytes).orpheusReading)
        assertEquals(Legacy(emptyList()), ProtoBuf.decodeFromByteArray(Legacy.serializer(), bytes))
    }

    @Test
    fun repeatedRestoreCombinesPagesWithoutAddingDailyTotalsTwice() {
        val local = ReadingBackup(
            days = listOf(ReadingDay(today.toString(), 180_000)),
            marks = listOf(SavedPages(key, listOf(1, 9))),
        )
        val once = snapshot.mergeInto(local, today)
        assertEquals(once, snapshot.mergeInto(once, today))
        assertEquals(listOf(1, 3, 9), once.marks.single().pages)
        assertEquals(180_000L, once.days.single().millis)
        assertEquals(45, once.goal)
    }

    @Test
    fun rejectsMalformedOrOversizedReadingRecords() {
        val invalid = listOf(
            snapshot.copy(version = 2),
            snapshot.copy(goal = 0),
            snapshot.copy(marks = listOf(SavedPages("https://example.org", listOf(1)))),
            snapshot.copy(marks = listOf(SavedPages(key, listOf(-3)))),
            snapshot.copy(marks = snapshot.marks + snapshot.marks),
            snapshot.copy(days = listOf(ReadingDay(today.toString(), -1))),
            snapshot.copy(days = snapshot.days + snapshot.days),
        )
        for (input in invalid) assertThrows(IllegalArgumentException::class.java) { input.validated() }
    }

    @Test
    fun oldWorkRequestsDoNotOptIn() {
        assertFalse(BackupOptions.fromBooleanArray(BooleanArray(10) { true }).readingData)
        assertFalse(RestoreOptions.fromBooleanArray(BooleanArray(5) { true }).readingData)
        assertFalse(BackupOptions().readingData)
        assertFalse(RestoreOptions().readingData)
        val create = BackupOptions.fromBooleanArray(BooleanArray(11) { it == 10 })
        val restore = RestoreOptions.fromBooleanArray(BooleanArray(6) { it == 5 })
        assertTrue(create.canCreate())
        assertTrue(restore.canRestore())
        assertEquals(create, BackupOptions.fromBooleanArray(create.asBooleanArray()))
        assertEquals(restore, RestoreOptions.fromBooleanArray(restore.asBooleanArray()))
    }

    @Test
    fun onlyRestoresTheRetentionWindow() {
        val dates = listOf(-365L, -364L, 0L, 1L).map { ReadingDay(today.plusDays(it).toString(), 1000) }
        val result = snapshot.copy(days = dates).mergeInto(ReadingBackup(), today)
        assertEquals(dates.slice(1..2), result.days)
    }
}
