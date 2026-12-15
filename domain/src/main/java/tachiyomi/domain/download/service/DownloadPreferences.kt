package tachiyomi.domain.download.service

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

class DownloadPreferences(
    preferenceStore: PreferenceStore,
) {

    val downloadOnlyOverWifi: Preference<Boolean> = preferenceStore.getBoolean(
        "pref_download_only_over_wifi_key",
        true,
    )

    val saveChaptersAsCBZ: Preference<Boolean> = preferenceStore.getBoolean("save_chapter_as_cbz", true)

    val splitTallImages: Preference<Boolean> = preferenceStore.getBoolean("split_tall_images", true)

    val autoDownloadWhileReading: Preference<Int> = preferenceStore.getInt("auto_download_while_reading", 0)

    val removeAfterReadSlots: Preference<Int> = preferenceStore.getInt("remove_after_read_slots", -1)

    val removeAfterMarkedAsRead: Preference<Boolean> = preferenceStore.getBoolean(
        "pref_remove_after_marked_as_read_key",
        false,
    )

    val removeBookmarkedChapters: Preference<Boolean> = preferenceStore.getBoolean("pref_remove_bookmarked", false)

    val removeExcludeCategories: Preference<Set<String>> = preferenceStore.getStringSet(
        REMOVE_EXCLUDE_CATEGORIES_PREF_KEY,
        emptySet(),
    )

    val downloadNewChapters: Preference<Boolean> = preferenceStore.getBoolean("download_new", false)

    val downloadNewChapterCategories: Preference<Set<String>> = preferenceStore.getStringSet(
        DOWNLOAD_NEW_CATEGORIES_PREF_KEY,
        emptySet(),
    )

    val downloadNewChapterCategoriesExclude: Preference<Set<String>> = preferenceStore.getStringSet(
        DOWNLOAD_NEW_CATEGORIES_EXCLUDE_PREF_KEY,
        emptySet(),
    )

    val downloadNewUnreadChaptersOnly: Preference<Boolean> = preferenceStore.getBoolean(
        "download_new_unread_chapters_only",
        false,
    )

    val parallelSourceLimit: Preference<Int> = preferenceStore.getInt("download_parallel_source_limit", 2)

    val parallelPageLimit: Preference<Int> = preferenceStore.getInt("download_parallel_page_limit", 3)

    // Preserve the explicit limits selected in earlier versions.
    val profile = preferenceStore.getString(
        "orpheus_download_mode",
        if (parallelSourceLimit.isSet() || parallelPageLimit.isSet()) "manual" else "balanced",
    )
    val chaptersPerSource = preferenceStore.getInt("orpheus_source_chapters", 2)
    val activeChapters = preferenceStore.getInt("orpheus_active_chapters", 4)
    val imageBudget = preferenceStore.getInt("orpheus_image_budget", 6)

    fun limits(): DownloadLimits = when (profile.get()) {
        "saver" -> DownloadLimits(1, 1, 1, 2, 2)
        "fast" -> DownloadLimits(3, 3, 6, 4, 10)
        "manual" -> DownloadLimits(
            parallelSourceLimit.get().coerceIn(1, 10),
            chaptersPerSource.get().coerceIn(1, 4),
            activeChapters.get().coerceIn(1, 10),
            parallelPageLimit.get().coerceIn(1, 15),
            imageBudget.get().coerceIn(1, 15),
        )
        else -> DownloadLimits(2, 2, 4, 3, 6)
    }

    companion object {
        private const val REMOVE_EXCLUDE_CATEGORIES_PREF_KEY = "remove_exclude_categories"
        private const val DOWNLOAD_NEW_CATEGORIES_PREF_KEY = "download_new_categories"
        private const val DOWNLOAD_NEW_CATEGORIES_EXCLUDE_PREF_KEY = "download_new_categories_exclude"
        val categoryPreferenceKeys = setOf(
            REMOVE_EXCLUDE_CATEGORIES_PREF_KEY,
            DOWNLOAD_NEW_CATEGORIES_PREF_KEY,
            DOWNLOAD_NEW_CATEGORIES_EXCLUDE_PREF_KEY,
        )
    }
}

data class DownloadLimits(
    val sources: Int,
    val perSource: Int,
    val chapters: Int,
    val sourceRequests: Int,
    val totalRequests: Int,
)
