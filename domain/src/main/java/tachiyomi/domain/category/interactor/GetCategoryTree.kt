package tachiyomi.domain.category.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import tachiyomi.domain.category.model.CategoryTree

@Inject
class GetCategoryTree(
    private val getCategories: GetCategories,
) {

    fun subscribe(): Flow<CategoryTree> {
        return getCategories.subscribe().map(::CategoryTree)
    }

    suspend fun await(): CategoryTree {
        return CategoryTree(getCategories.await())
    }
}
