package tachiyomi.domain.category.interactor

import dev.zacsweers.metro.Inject
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.repository.CategoryRepository

@Inject
class MoveCategory(
    private val categoryRepository: CategoryRepository,
    private val getCategoryTree: GetCategoryTree,
) {

    /** Nests [categoryId] in the folder [parentId], or moves it to the top level when that is null. */
    suspend fun await(categoryId: Long, parentId: Long?): Result {
        val tree = getCategoryTree.await()
        val category = tree.byId[categoryId] ?: return Result.Unchanged
        if (category.parentId == parentId) return Result.Unchanged
        if (category.isSystemCategory) return Result.InvalidParent
        if (parentId != null) {
            val parent = tree.byId[parentId]
            val isInvalid = parent == null ||
                parent.isSystemCategory ||
                parentId == categoryId ||
                tree.isDescendant(categoryId = parentId, ancestorId = categoryId)
            if (isInvalid) return Result.InvalidParent
        }

        return try {
            categoryRepository.updateParent(categoryId = categoryId, parentId = parentId)
            Result.Success
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            Result.InternalError(e)
        }
    }

    suspend fun await(category: Category, parentId: Long?) = await(category.id, parentId)

    sealed interface Result {
        data object Success : Result
        data object Unchanged : Result

        /** The parent is the folder itself, one of its sub-folders, the default category or doesn't exist. */
        data object InvalidParent : Result
        data class InternalError(val error: Throwable) : Result
    }
}
