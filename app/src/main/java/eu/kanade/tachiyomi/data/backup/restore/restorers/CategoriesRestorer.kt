package eu.kanade.tachiyomi.data.backup.restore.restorers

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.MoveCategory
import tachiyomi.domain.category.model.NewCategory
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.library.service.LibraryPreferences

@Inject
class CategoriesRestorer(
    private val categoryRepository: CategoryRepository,
    private val getCategories: GetCategories,
    private val moveCategory: MoveCategory,
    private val libraryPreferences: LibraryPreferences,
) {

    suspend operator fun invoke(backupCategories: List<BackupCategory>) {
        if (backupCategories.isEmpty()) return

        val dbCategories = getCategories.await()
        val dbCategoryNames = dbCategories.mapTo(HashSet()) { it.name }

        val newCategories = backupCategories
            .filter { it.name !in dbCategoryNames }
            .sortedBy { it.order }
        categoryRepository.insertAll(newCategories.map { NewCategory(name = it.name, flags = it.flags) })
        restoreFolders(backupCategories, newCategories)

        val flags = buildSet {
            dbCategories.mapTo(this) { it.flags }
            newCategories.mapTo(this) { it.flags }
        }
        libraryPreferences.categorizedDisplaySettings.set(flags.size > 1)
    }

    /**
     * Nests the restored categories as they were in the backup. Categories are matched by name, since the ids in the
     * backup are the ones of the device it was made on, and existing categories keep the place the user gave them.
     */
    private suspend fun restoreFolders(backupCategories: List<BackupCategory>, newCategories: List<BackupCategory>) {
        if (newCategories.none { it.parentId != null }) return

        val backupNamesById = backupCategories.associate { it.id to it.name }
        val dbIdsByName = getCategories.await().associate { it.name to it.id }
        newCategories.forEach { backupCategory ->
            val parentName = backupCategory.parentId?.let(backupNamesById::get) ?: return@forEach
            val categoryId = dbIdsByName[backupCategory.name] ?: return@forEach
            val parentId = dbIdsByName[parentName] ?: return@forEach
            val _ = moveCategory.await(categoryId = categoryId, parentId = parentId)
        }
    }
}
