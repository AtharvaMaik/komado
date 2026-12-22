package tachiyomi.domain.category.model

/**
 * The user categories arranged as nested folders. The system category is kept in [categories] but is never part of
 * the tree.
 */
class CategoryTree(val categories: List<Category>) {

    val byId: Map<Long, Category> = categories.associateBy { it.id }

    private val parentIds: Map<Long, Long?> = categories.associate { it.id to effectiveParentId(it) }

    /** Children of each folder in display order, with the top-level folders under the null key. */
    val childrenByParent: Map<Long?, List<Category>> = categories
        .filterNot(Category::isSystemCategory)
        .sortedBy { it.order }
        .groupBy { parentIds[it.id] }

    fun children(parentId: Long?): List<Category> = childrenByParent[parentId].orEmpty()

    /** The folder [categoryId] is nested in, or null at the top level. */
    fun parentId(categoryId: Long): Long? = parentIds[categoryId]

    /** The folders from the top level down to and including [categoryId]. */
    fun path(categoryId: Long): List<Category> {
        val path = ArrayDeque<Category>()
        var current = byId[categoryId]
        while (current != null && !current.isSystemCategory) {
            path.addFirst(current)
            current = parentIds[current.id]?.let(byId::get)
        }
        return path
    }

    fun isDescendant(categoryId: Long, ancestorId: Long): Boolean {
        var parentId = parentIds[categoryId]
        while (parentId != null) {
            if (parentId == ancestorId) return true
            parentId = parentIds[parentId]
        }
        return false
    }

    fun descendantIds(categoryId: Long): Set<Long> {
        val result = mutableSetOf<Long>()
        val pending = ArrayDeque(children(categoryId))
        while (pending.isNotEmpty()) {
            val child = pending.removeFirst()
            if (result.add(child.id)) pending.addAll(children(child.id))
        }
        return result
    }

    /** This tree without [categoryIds] and everything nested in them. */
    fun without(categoryIds: Set<Long>): CategoryTree {
        if (categoryIds.isEmpty()) return this
        val removedIds = categoryIds.flatMapTo(categoryIds.toHashSet()) { descendantIds(it) }
        return CategoryTree(categories.filterNot { it.id in removedIds })
    }

    /** Every user category depth-first, each with its nesting depth starting at 0. */
    fun flatten(): List<Node> {
        val result = mutableListOf<Node>()
        fun visit(parentId: Long?, depth: Int) {
            children(parentId).forEach { category ->
                result.add(Node(category, depth))
                visit(category.id, depth + 1)
            }
        }
        visit(null, 0)
        return result
    }

    /**
     * The parent as the tree uses it. A parent that is missing, the system category or part of a loop, which only a
     * hand-edited backup could cause, puts the category at the top level so it never disappears.
     */
    private fun effectiveParentId(category: Category): Long? {
        val parentId = category.parentId ?: return null
        val visited = mutableSetOf(category.id)
        var ancestorId: Long? = parentId
        while (ancestorId != null) {
            val ancestor = byId[ancestorId]
            if (ancestor == null || ancestor.isSystemCategory || !visited.add(ancestorId)) return null
            ancestorId = ancestor.parentId
        }
        return parentId
    }

    data class Node(val category: Category, val depth: Int)
}
