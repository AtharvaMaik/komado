package eu.kanade.tachiyomi.ui.library

import androidx.compose.runtime.Immutable
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.model.CategoryTree
import tachiyomi.domain.manga.model.MangaCover

/** A folder tile: [itemCount] and [covers] include the folder's sub-folders. */
@Immutable
data class LibraryFolder(
    val category: Category,
    val itemCount: Int,
    val covers: List<MangaCover>,
)

/** What the folder view shows for the open folder, which is the system category at the top level. */
@Immutable
data class LibraryFolderView(
    val folder: Category,
    val path: List<Category>,
    val subFolders: List<LibraryFolder>,
    val items: List<LibraryItem>,
) {
    val isRoot: Boolean = folder.isSystemCategory
}

/**
 * The library arranged by the category tree, built once per library emission so that opening a folder is only map
 * lookups.
 */
class LibraryFolders private constructor(
    private val tree: CategoryTree,
    private val entriesByCategory: Map</* Category */ Long, List</* LibraryItem */ Long>>,
    private val folders: Map</* Category */ Long, LibraryFolder>,
    private val favoritesById: Map<Long, LibraryItem>,
) {

    /**
     * The view of [folderId], or of the top level when it's null or no longer exists. With [isSearching] it lists
     * every matching entry under the folder, sub-folders included, instead of the folder's own tiles and entries.
     */
    fun view(folderId: Long?, isSearching: Boolean): LibraryFolderView {
        val folder = folderId?.let(tree.byId::get)?.takeUnless(Category::isSystemCategory)
        val rootCategory = tree.byId[Category.UNCATEGORIZED_ID] ?: SystemCategory
        val itemIds = when {
            !isSearching -> entriesByCategory[(folder ?: rootCategory).id].orEmpty()
            folder == null -> subtreeEntryIds(listOf(rootCategory) + tree.children(null))
            else -> subtreeEntryIds(listOf(folder))
        }
        return LibraryFolderView(
            folder = folder ?: rootCategory,
            path = folder?.let { tree.path(it.id) }.orEmpty(),
            subFolders = if (isSearching) emptyList() else tree.children(folder?.id).mapNotNull { folders[it.id] },
            items = itemIds.mapNotNull(favoritesById::get),
        )
    }

    private fun subtreeEntryIds(categories: List<Category>): List<Long> {
        val result = LinkedHashSet<Long>()
        val pending = ArrayDeque(categories)
        while (pending.isNotEmpty()) {
            val category = pending.removeFirst()
            result.addAll(entriesByCategory[category.id].orEmpty())
            pending.addAll(0, tree.children(category.id))
        }
        return result.toList()
    }

    companion object {
        private const val COVER_COUNT = 4

        private val SystemCategory = Category(id = Category.UNCATEGORIZED_ID, name = "", order = -1, flags = 0)

        fun build(
            tree: CategoryTree,
            entriesByCategory: Map<Long, List<Long>>,
            favoritesById: Map<Long, LibraryItem>,
        ): LibraryFolders {
            val folders = HashMap<Long, LibraryFolder>(tree.categories.size)

            // Children are summarised before their parent, so every count and mosaic is computed once
            fun summarise(category: Category): LibraryFolder {
                val subFolders = tree.children(category.id).map(::summarise)
                val ownIds = entriesByCategory[category.id].orEmpty()
                val coverIds = ownIds.take(COVER_COUNT).toMutableList()
                subFolders.forEach { subFolder ->
                    subFolder.covers.forEach { if (coverIds.size < COVER_COUNT) coverIds.add(it.mangaId) }
                }
                val folder = LibraryFolder(
                    category = category,
                    itemCount = ownIds.size + subFolders.sumOf { it.itemCount },
                    covers = coverIds.distinct().mapNotNull { favoritesById[it]?.toCover() },
                )
                folders[category.id] = folder
                return folder
            }
            tree.children(null).forEach { val _ = summarise(it) }

            return LibraryFolders(tree, entriesByCategory, folders, favoritesById)
        }

        private fun LibraryItem.toCover(): MangaCover {
            val manga = libraryManga.manga
            return MangaCover(
                mangaId = manga.id,
                sourceId = manga.source,
                isMangaFavorite = manga.favorite,
                url = manga.thumbnailUrl,
                lastModified = manga.coverLastModified,
            )
        }
    }
}
