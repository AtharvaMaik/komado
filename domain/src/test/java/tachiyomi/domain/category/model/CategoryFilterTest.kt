package tachiyomi.domain.category.model

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class CategoryFilterTest {

    private fun category(id: Long, parentId: Long? = null) =
        Category(id = id, name = "c$id", order = -id, flags = 0, parentId = parentId)

    // 1 ─ 2 ─ 3
    // 4
    private val tree = CategoryTree(listOf(category(0), category(1), category(2, 1), category(3, 2), category(4)))

    private fun passing(included: Set<String> = emptySet(), excluded: Set<String> = emptySet()): List<Long> {
        val filter = CategoryFilter(tree, included, excluded)
        return (0L..4L).filter { filter.matches(listOf(it)) }
    }

    @Test
    fun `everything passes without choices`() {
        passing() shouldBe listOf(0, 1, 2, 3, 4)
    }

    @Test
    fun `choices reach folders at any depth`() {
        passing(included = setOf("1")) shouldBe listOf(1, 2, 3)
        passing(excluded = setOf("1")) shouldBe listOf(0, 4)
    }

    @Test
    fun `the closest choice wins`() {
        passing(included = setOf("2"), excluded = setOf("1")) shouldBe listOf(2, 3)
        passing(included = setOf("1"), excluded = setOf("2")) shouldBe listOf(1)
    }

    @Test
    fun `a choice on a sub-folder leaves its parent alone`() {
        passing(excluded = setOf("3")) shouldBe listOf(0, 1, 2, 4)
    }

    @Test
    fun `an excluded category outweighs an included one`() {
        CategoryFilter(tree, setOf("4"), setOf("1")).matches(listOf(4, 3)) shouldBe false
    }

    @Test
    fun `uncategorized entries follow their own choice`() {
        passing(included = setOf("0")) shouldBe listOf(0)
    }
}
