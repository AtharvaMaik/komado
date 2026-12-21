package tachiyomi.domain.category.model

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class CategoryTreeTest {

    private fun category(id: Long, order: Long, parentId: Long? = null) =
        Category(id = id, name = "c$id", order = order, flags = 0, parentId = parentId)

    private val system = Category(id = 0, name = "", order = -1, flags = 0)

    // 1 ─ 3 ─ 4
    //   └ 5
    // 2
    private val tree = CategoryTree(
        listOf(
            system,
            category(id = 1, order = 0),
            category(id = 2, order = 1),
            category(id = 3, order = 2, parentId = 1),
            category(id = 4, order = 3, parentId = 3),
            category(id = 5, order = 4, parentId = 1),
        ),
    )

    @Test
    fun `groups children by parent in order and leaves out the system category`() {
        tree.children(null).map { it.id } shouldContainExactly listOf(1L, 2L)
        tree.children(1).map { it.id } shouldContainExactly listOf(3L, 5L)
        tree.children(4).shouldBeEmpty()
    }

    @Test
    fun `flattens depth first with depths`() {
        tree.flatten().map { it.category.id to it.depth } shouldContainExactly listOf(
            1L to 0,
            3L to 1,
            4L to 2,
            5L to 1,
            2L to 0,
        )
    }

    @Test
    fun `builds the path from the top level`() {
        tree.path(4).map { it.id } shouldContainExactly listOf(1L, 3L, 4L)
        tree.path(0).shouldBeEmpty()
    }

    @Test
    fun `leaves out categories with everything nested in them`() {
        val visible = tree.without(setOf(3L))
        visible.categories.map { it.id } shouldContainExactly listOf(0L, 1L, 2L, 5L)
        visible.children(1).map { it.id } shouldContainExactly listOf(5L)
    }

    @Test
    fun `finds descendants`() {
        tree.descendantIds(1) shouldBe setOf(3L, 4L, 5L)
        tree.isDescendant(categoryId = 4, ancestorId = 1) shouldBe true
        tree.isDescendant(categoryId = 1, ancestorId = 4) shouldBe false
        tree.isDescendant(categoryId = 2, ancestorId = 1) shouldBe false
    }

    @Test
    fun `puts categories with a missing or looping parent at the top level`() {
        val brokenTree = CategoryTree(
            listOf(
                category(id = 1, order = 0, parentId = 2),
                category(id = 2, order = 1, parentId = 1),
                category(id = 3, order = 2, parentId = 99),
            ),
        )
        brokenTree.children(null).map { it.id } shouldContainExactly listOf(1L, 2L, 3L)
        brokenTree.flatten().size shouldBe 3
    }
}
