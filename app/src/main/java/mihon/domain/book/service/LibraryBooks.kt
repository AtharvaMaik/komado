package mihon.domain.book.service

import mihon.domain.book.model.Book
import tachiyomi.domain.manga.model.Manga

/** Finds the library entry of a catalog's book: the one it was downloaded as, else one with its title and author. */
class LibraryBooks(
    private val downloaded: Map<String, Long>,
    favorites: List<Manga>,
) {
    private val ids = favorites.mapTo(HashSet()) { it.id }
    private val byTitle = favorites.groupBy { it.title.lowercase() }

    fun find(catalogId: String, book: Book): Long? {
        val downloadedId = downloaded[libraryKey(catalogId, book)]
        if (downloadedId != null && downloadedId in ids) return downloadedId
        return byTitle[book.title.lowercase()]?.firstOrNull { sharesAuthor(it, book) }?.id
    }

    private fun sharesAuthor(manga: Manga, book: Book): Boolean {
        val author = manga.author?.lowercase() ?: return false
        return book.authors.any { it.lowercase() in author }
    }

    companion object {
        fun libraryKey(catalogId: String, book: Book) = "$catalogId ${book.key}"

        val Empty = LibraryBooks(emptyMap(), emptyList())
    }
}
