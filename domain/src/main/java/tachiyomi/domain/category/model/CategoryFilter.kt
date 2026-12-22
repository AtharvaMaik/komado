package tachiyomi.domain.category.model

/**
 * A setting that includes some categories and excludes others, given by their ids. A choice also applies to the
 * folders nested in a category, except those with a choice of their own.
 */
class CategoryFilter(tree: CategoryTree, included: Set<String>, excluded: Set<String>) {

    private val includesAll = included.isEmpty()
    private val includedIds = included.mapTo(mutableSetOf()) { it.toLong() }
    private val excludedIds = excluded.mapTo(mutableSetOf()) { it.toLong() }

    init {
        // Parents come first, so a choice reaches folders at any depth
        tree.flatten().forEach { (category) ->
            if (category.id in includedIds || category.id in excludedIds) return@forEach
            val parentId = tree.parentId(category.id)
            if (parentId in includedIds) includedIds += category.id
            if (parentId in excludedIds) excludedIds += category.id
        }
    }

    /** Whether an entry in all of [categoryIds] passes. Being in an excluded one outweighs the others. */
    fun matches(categoryIds: Collection<Long>): Boolean {
        return (includesAll || categoryIds.any { it in includedIds }) && categoryIds.none { it in excludedIds }
    }
}
