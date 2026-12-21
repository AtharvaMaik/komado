package mihon.domain.manga.interactor

import android.net.Uri
import dev.zacsweers.metro.Inject
import eu.kanade.domain.manga.interactor.UpdateManga
import mihon.domain.manga.model.toDomainManga
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.SetMangaCategories
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.EpubConflict
import tachiyomi.source.local.EpubImport
import tachiyomi.source.local.LocalSource

@Inject
class ImportEpub(
    private val localSource: LocalSource,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val updateManga: UpdateManga,
    private val libraryPreferences: LibraryPreferences,
    private val getCategories: GetCategories,
    private val setMangaCategories: SetMangaCategories,
) {

    /** Copies the epub at [uri] into the local source and adds it to the library. */
    suspend operator fun invoke(uri: Uri, onConflict: EpubConflict = EpubConflict.Ask): Result {
        val sourceManga = when (val import = localSource.importEpub(uri, onConflict)) {
            is EpubImport.Imported -> import.manga
            is EpubImport.Exists -> return Result.Exists(import.title)
            EpubImport.NoFolder -> return Result.NoFolder
        }
        val manga = networkToLocalManga(sourceManga.toDomainManga(LocalSource.ID))
        val _ = updateMangaFromRemote(localSource, manga, updateChapters = true, manualFetch = true).getOrThrow()
        updateManga.awaitUpdateFavorite(manga.id, true)
        if (!manga.favorite) addToDefaultCategory(manga.id)
        return Result.Imported(manga)
    }

    // With "Always ask" there's no one to ask, so the book stays in the default category
    private suspend fun addToDefaultCategory(mangaId: Long) {
        val categoryId = libraryPreferences.defaultCategory.get().toLong()
        if (categoryId <= 0 || getCategories.await().none { it.id == categoryId }) return
        setMangaCategories.await(mangaId, listOf(categoryId))
    }

    sealed interface Result {
        data class Imported(val manga: Manga) : Result
        data class Exists(val title: String) : Result
        data object NoFolder : Result
    }
}
