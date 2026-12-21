package tachiyomi.domain.category.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.repository.CategoryRepository

@Inject
class ReorderCategory(
    private val categoryRepository: CategoryRepository,
) {
    private val mutex = Mutex()

    /**
     * Moves [category] to the position [target] has now, the way dragging one onto the other does. The position is
     * read under the lock, so quick successive drags each see the order the previous one left.
     */
    suspend fun await(category: Category, target: Category) = mutex.withLock {
        val categories = categoryRepository.getAll()
            .filterNot(Category::isSystemCategory)
            .toMutableList()

        val currentIndex = categories.indexOfFirst { it.id == category.id }
        val newIndex = categories.indexOfFirst { it.id == target.id }
        if (currentIndex == -1 || newIndex == -1) {
            return@withLock Result.Unchanged
        }

        try {
            categories.add(newIndex, categories.removeAt(currentIndex))

            categoryRepository.updateAllOrders(orderedIds = categories.map { it.id })
            Result.Success
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            Result.InternalError(e)
        }
    }

    sealed interface Result {
        data object Success : Result
        data object Unchanged : Result
        data class InternalError(val error: Throwable) : Result
    }
}
