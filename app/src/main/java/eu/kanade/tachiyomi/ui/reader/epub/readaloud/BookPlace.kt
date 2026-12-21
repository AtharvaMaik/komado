package eu.kanade.tachiyomi.ui.reader.epub.readaloud

/** Where a point of one of the book's resources falls in the whole book. */
data class BookPlace(val position: Int, val totalProgression: Double)

/**
 * Places [progression] of the resource of index [resource], given the total progression of each position of each
 * resource. Returns null for a resource without positions.
 */
fun placeInBook(resources: List<List<BookPlace>>, resource: Int, progression: Double): BookPlace? {
    val positions = resources.getOrNull(resource)?.takeIf { it.isNotEmpty() } ?: return null
    val scaled = progression.coerceIn(0.0, 1.0) * positions.size
    val index = scaled.toInt().coerceAtMost(positions.lastIndex)
    val start = positions[index]
    val end = positions.getOrNull(index + 1)?.totalProgression
        ?: resources.drop(resource + 1).firstOrNull { it.isNotEmpty() }?.first()?.totalProgression
        ?: 1.0
    val into = (scaled - index).coerceIn(0.0, 1.0)
    return BookPlace(start.position, start.totalProgression + (end - start.totalProgression) * into)
}
