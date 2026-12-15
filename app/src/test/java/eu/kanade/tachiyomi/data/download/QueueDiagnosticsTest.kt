package eu.kanade.tachiyomi.data.download

import eu.kanade.tachiyomi.data.download.model.Download
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class QueueDiagnosticsTest {
    @Test
    fun acceptsExistingQueueRecords() {
        val old = """{"mangaId":11,"chapterId":15,"order":42}"""
        val item = Json.decodeFromString<DownloadObject>(old)
        assertEquals(DownloadObject(11, 15, 42), item)
        assertNull(FailureCode.restore(item.failure))
    }

    @Test
    fun failurePersistsWithItsOriginalOrder() {
        for (reason in FailureCode.entries) {
            val record = DownloadObject(12, 14, 7, reason.name)
            val restored = Json.decodeFromString<DownloadObject>(Json.encodeToString(record))
            assertEquals(reason, FailureCode.restore(restored.failure))
            assertEquals(record, restored)
        }
        assertEquals(FailureCode.OTHER, FailureCode.restore("future_code"))
    }

    @Test
    fun queueGroupsAreDisjoint() {
        val filters = QueueGroup.entries - QueueGroup.ALL
        for (state in Download.State.entries) {
            val count = filters.count { it.includes(state) }
            val expected = if (state == Download.State.NOT_DOWNLOADED || state == Download.State.DOWNLOADED) 0 else 1
            assertEquals(expected, count)
            assertEquals(count > 0, QueueGroup.ALL.includes(state))
        }
    }

    @Test
    fun mapsNetworkAndStorageErrors() {
        assertEquals(FailureCode.CONNECTION, FailureCode.classify(UnknownHostException()))
        assertEquals(FailureCode.CONNECTION, FailureCode.classify(ConnectException()))
        assertEquals(FailureCode.TIMEOUT, FailureCode.classify(SocketTimeoutException()))
        assertEquals(FailureCode.INPUT_OUTPUT, FailureCode.classify(IOException()))
        assertEquals(FailureCode.STORAGE, FailureCode.classify(SecurityException()))
        assertEquals(FailureCode.OTHER, FailureCode.classify(IllegalStateException()))
    }

    @Test
    fun exportExcludesRawExceptions() {
        val secret = "https://private.example/page?a=secret"
        val issue = Issue(7, FailureCode.classify(SocketTimeoutException(secret)), 3, 20, 9)
        val report = diagnosticText(listOf(issue, Issue(8, FailureCode.STORAGE, 0, null)))
        assertFalse("secret" in report)
        assertEquals(listOf("7,TIMEOUT,3,20,9,", "8,STORAGE,0,,,"), report.trim().lines().drop(2))
    }
}
