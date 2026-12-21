package tachiyomi.domain.annotation.model

/**
 * A place marked in a book. [locator] is the JSON of the location, [color] an ARGB value that bookmarks don't use.
 */
data class BookAnnotation(
    val id: Long,
    val chapterId: Long,
    val type: Type,
    val locator: String,
    val color: Int,
    val note: String,
    val createdAt: Long,
) {
    /** The order of the entries is stored in the database. */
    enum class Type { BOOKMARK, HIGHLIGHT, NOTE }
}
