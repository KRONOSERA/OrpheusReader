package eu.kanade.tachiyomi.extension.util

import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga

/** API 1.6 permits implementing Source directly. Keep such catalogs visible in Explore. */
internal class CatalogAdapter(private val source: Source) : CatalogueSource {
    override val id get() = source.id
    override val name get() = source.name
    override val lang get() = source.lang
    override val supportsLatest get() = source.supportsLatest
    override fun getFilterList() = source.getFilterList()
    override suspend fun getPopularManga(page: Int) = source.getPopularManga(page)
    override suspend fun getLatestUpdates(page: Int) = source.getLatestUpdates(page)
    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList) =
        source.getSearchManga(page, query, filters)

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ) = source.getMangaUpdate(manga, chapters, fetchDetails, fetchChapters)

    override suspend fun getPageList(chapter: SChapter) = source.getPageList(chapter)
}
