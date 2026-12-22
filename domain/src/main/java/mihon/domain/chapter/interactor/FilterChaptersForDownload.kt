package mihon.domain.chapter.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.model.CategoryFilter
import tachiyomi.domain.category.model.CategoryTree
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.manga.model.Manga

/**
 * Interactor responsible for determining which chapters of a manga should be downloaded.
 *
 * @property getChaptersByMangaId Interactor for retrieving chapters by manga ID.
 * @property downloadPreferences User preferences related to chapter downloads.
 * @property getCategories Interactor for retrieving categories associated with a manga.
 */
@Inject
class FilterChaptersForDownload(
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val downloadPreferences: DownloadPreferences,
    private val getCategories: GetCategories,
) {

    /**
     * Determines which chapters of a manga should be downloaded based on user preferences.
     *
     * @param manga The manga for which chapters may be downloaded.
     * @param newChapters The list of new chapters available for the manga.
     * @return A list of chapters that should be downloaded
     */
    suspend fun await(manga: Manga, newChapters: List<Chapter>): List<Chapter> {
        if (
            newChapters.isEmpty() ||
            !downloadPreferences.downloadNewChapters.get() ||
            !manga.shouldDownloadNewChapters()
        ) {
            return emptyList()
        }

        if (!downloadPreferences.downloadNewUnreadChaptersOnly.get()) return newChapters

        val readChapterNumbers = getChaptersByMangaId.await(manga.id)
            .asSequence()
            .filter { it.read && it.isRecognizedNumber }
            .map { it.chapterNumber }
            .toSet()

        return newChapters.filterNot { it.chapterNumber in readChapterNumbers }
    }

    /**
     * Determines whether new chapters should be downloaded for the manga based on user preferences and the
     * categories to which the manga belongs.
     *
     * @return `true` if chapters of the manga should be downloaded
     */
    private suspend fun Manga.shouldDownloadNewChapters(): Boolean {
        if (!favorite) return false

        val categories = getCategories.await(id).map { it.id }.ifEmpty { listOf(DEFAULT_CATEGORY_ID) }
        val filter = CategoryFilter(
            tree = CategoryTree(getCategories.await()),
            included = downloadPreferences.downloadNewChapterCategories.get(),
            excluded = downloadPreferences.downloadNewChapterCategoriesExclude.get(),
        )
        return filter.matches(categories)
    }

    companion object {
        private const val DEFAULT_CATEGORY_ID = 0L
    }
}
