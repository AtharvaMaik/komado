package tachiyomi.domain.reading.model

/**
 * One stretch of reading a book: [durationMillis] from [startedAt], in which [positionsRead] positions, the reader's
 * pages, went by.
 */
data class BookReadingSession(
    val chapterId: Long,
    val startedAt: Long,
    val durationMillis: Long,
    val positionsRead: Int,
)
