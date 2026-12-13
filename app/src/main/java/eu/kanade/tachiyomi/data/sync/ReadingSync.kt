package eu.kanade.tachiyomi.data.sync

import eu.kanade.tachiyomi.data.backup.models.validChapterKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate

@Serializable
internal data class SyncEntry(
    @ProtoNumber(1) val key: String,
    @ProtoNumber(2) val page: Long = 0,
    @ProtoNumber(3) val read: Boolean = false,
    @ProtoNumber(4) val bookmarked: Boolean = false,
    @ProtoNumber(5) val saved: List<Int> = emptyList(),
) {
    val hasProgress get() = page > 0 || read || bookmarked || saved.isNotEmpty()

    fun merge(other: SyncEntry): SyncEntry {
        require(key == other.key)
        return SyncEntry(
            key = key,
            page = maxOf(page, other.page),
            read = read || other.read,
            bookmarked = bookmarked || other.bookmarked,
            saved = (saved + other.saved).distinct().sorted(),
        )
    }

    fun updateFor(chapter: Chapter): ChapterUpdate? {
        val next = ChapterUpdate(
            id = chapter.id,
            lastPageRead = page.takeIf { it > chapter.lastPageRead },
            read = true.takeIf { read && !chapter.read },
            bookmark = true.takeIf { bookmarked && !chapter.bookmark },
        )
        return next.takeIf { it.lastPageRead != null || it.read != null || it.bookmark != null }
    }
}

@Serializable
internal data class SyncPayload(
    @ProtoNumber(1) val version: Int = 1,
    @ProtoNumber(2) val entries: List<SyncEntry> = emptyList(),
) {
    fun validate(): SyncPayload {
        require(version == 1 && entries.size <= 100_000)
        require(entries.sumOf { it.saved.size.toLong() } <= 500_000)
        val seen = hashSetOf<String>()
        entries.forEach { item ->
            require(validChapterKey(item.key) && seen.add(item.key))
            require(item.page in 0..999_999L && item.saved.all { it in 1..1_000_000 })
        }
        return this
    }
}

internal data class SyncReport(val chapters: Int, val saved: Int, val published: Boolean)

internal fun mergeProgress(local: Map<String, SyncEntry>, remote: Iterable<SyncPayload>): SyncPayload {
    val combined = local.toMutableMap()
    for (payload in remote) {
        for (item in payload.validate().entries) {
            val current = combined[item.key] ?: continue
            combined[item.key] = current.merge(item)
        }
    }
    return SyncPayload(entries = combined.values.filter { it.hasProgress }.sortedBy { it.key }).validate()
}
