package tachiyomi.domain.annotation.model

/** An annotation together with the book it's in: the chapter of the entry [mangaId]. */
data class BookNote(
    val annotation: BookAnnotation,
    val mangaId: Long,
    val entryTitle: String,
    val chapterName: String,
)
