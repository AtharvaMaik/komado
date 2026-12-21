package mihon.domain.manga.interactor

import android.net.Uri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.manga.interactor.UpdateManga
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mihon.domain.manga.model.toDomainManga
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.SetMangaCategories
import tachiyomi.domain.chapter.interactor.GetChapterByUrlAndMangaId
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.EpubConflict
import tachiyomi.source.local.EpubImport
import tachiyomi.source.local.EpubProblem
import tachiyomi.source.local.LocalSource

@Inject
@SingleIn(AppScope::class)
class ImportEpub(
    private val localSource: LocalSource,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val updateManga: UpdateManga,
    private val libraryPreferences: LibraryPreferences,
    private val getCategories: GetCategories,
    private val setMangaCategories: SetMangaCategories,
    private val getChapterByUrlAndMangaId: GetChapterByUrlAndMangaId,
) {

    // Imports pick a free folder name, so two at once could pick the same one
    private val importing = Mutex()

    /**
     * Copies the epub at [uri] into the local source and adds it to the library. Once started it isn't cancelled, as
     * half an import would leave a broken entry behind.
     */
    suspend operator fun invoke(uri: Uri, onConflict: EpubConflict = EpubConflict.Ask): Result {
        return importing.withLock {
            withContext(NonCancellable) { import(uri, onConflict) }
        }
    }

    private suspend fun import(uri: Uri, onConflict: EpubConflict): Result {
        val import = when (val import = localSource.importEpub(uri, onConflict)) {
            is EpubImport.Imported -> import
            is EpubImport.Exists -> return Result.Exists(import.title)
            is EpubImport.Rejected -> return Result.Rejected(import.problem)
            EpubImport.NoFolder -> return Result.NoFolder
        }
        val manga = networkToLocalManga(import.manga.toDomainManga(LocalSource.ID))
        val _ = updateMangaFromRemote(localSource, manga, updateChapters = true, manualFetch = true).getOrThrow()
        updateManga.awaitUpdateFavorite(manga.id, true)
        if (!manga.favorite) addToDefaultCategory(manga.id)
        val chapter = getChapterByUrlAndMangaId.await(import.chapterUrl, manga.id)
        return Result.Imported(manga, chapter?.id, import.alreadyThere)
    }

    // With "Always ask" there's no one to ask, so the book stays in the default category
    private suspend fun addToDefaultCategory(mangaId: Long) {
        val categoryId = libraryPreferences.defaultCategory.get().toLong()
        if (categoryId <= 0 || getCategories.await().none { it.id == categoryId }) return
        setMangaCategories.await(mangaId, listOf(categoryId))
    }

    sealed interface Result {
        data class Imported(val manga: Manga, val chapterId: Long?, val alreadyThere: Boolean) : Result
        data class Exists(val title: String) : Result
        data class Rejected(val problem: EpubProblem) : Result
        data object NoFolder : Result
    }
}
