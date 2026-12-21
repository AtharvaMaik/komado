package tachiyomi.domain.category.interactor

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.repository.CategoryRepository

@Execution(ExecutionMode.CONCURRENT)
class MoveCategoryTest {

    private fun category(id: Long, parentId: Long? = null) =
        Category(id = id, name = "c$id", order = id, flags = 0, parentId = parentId)

    // 1 ─ 2 ─ 3, and 4 at the top level
    private val categories = listOf(
        Category(id = 0, name = "", order = -1, flags = 0),
        category(id = 1),
        category(id = 2, parentId = 1),
        category(id = 3, parentId = 2),
        category(id = 4),
    )

    private val repository = mockk<CategoryRepository>(relaxed = true) {
        coEvery { getAll() } returns categories
    }
    private val moveCategory = MoveCategory(repository, GetCategoryTree(GetCategories(repository)))

    @Test
    fun `moves a folder into another folder`() = runTest {
        moveCategory.await(categoryId = 4, parentId = 3) shouldBe MoveCategory.Result.Success
        coVerify { repository.updateParent(categoryId = 4, parentId = 3) }
    }

    @Test
    fun `moves a folder to the top level`() = runTest {
        moveCategory.await(categoryId = 3, parentId = null) shouldBe MoveCategory.Result.Success
        coVerify { repository.updateParent(categoryId = 3, parentId = null) }
    }

    @Test
    fun `refuses to move a folder into itself or its descendants`() = runTest {
        moveCategory.await(categoryId = 1, parentId = 1) shouldBe MoveCategory.Result.InvalidParent
        moveCategory.await(categoryId = 1, parentId = 2) shouldBe MoveCategory.Result.InvalidParent
        moveCategory.await(categoryId = 1, parentId = 3) shouldBe MoveCategory.Result.InvalidParent
        coVerify(exactly = 0) { repository.updateParent(any(), any()) }
    }

    @Test
    fun `refuses the system category and missing folders`() = runTest {
        moveCategory.await(categoryId = 4, parentId = 0) shouldBe MoveCategory.Result.InvalidParent
        moveCategory.await(categoryId = 4, parentId = 99) shouldBe MoveCategory.Result.InvalidParent
        moveCategory.await(categoryId = 0, parentId = 4) shouldBe MoveCategory.Result.InvalidParent
        coVerify(exactly = 0) { repository.updateParent(any(), any()) }
    }

    @Test
    fun `leaves a folder already in place unchanged`() = runTest {
        moveCategory.await(categoryId = 2, parentId = 1) shouldBe MoveCategory.Result.Unchanged
    }
}
