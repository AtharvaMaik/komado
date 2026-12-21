package mihon.domain.manga.interactor

import android.net.Uri
import dev.zacsweers.metro.Inject
import eu.kanade.domain.manga.interactor.UpdateManga
import mihon.domain.manga.model.toDomainManga
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.LocalSource

@Inject
class ImportEpub(
    private val localSource: LocalSource,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val updateManga: UpdateManga,
) {

    /**
     * Copies the epub at [uri] into the local source and adds it to the library. Returns its entry, or null when
     * there's no local source folder to copy it to.
     */
    suspend operator fun invoke(uri: Uri): Manga? {
        val sourceManga = localSource.importEpub(uri) ?: return null
        val manga = networkToLocalManga(sourceManga.toDomainManga(LocalSource.ID))
        val _ = updateMangaFromRemote(localSource, manga, updateChapters = true, manualFetch = true).getOrThrow()
        updateManga.awaitUpdateFavorite(manga.id, true)
        return manga
    }
}
