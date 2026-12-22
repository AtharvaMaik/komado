package tachiyomi.domain.annotation.service

import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.annotation.model.BookNote
import kotlin.math.roundToInt

/** A note with its location read, so lists don't parse it again. */
data class PlacedNote(
    val note: BookNote,
    val place: BookPlace,
) {
    val percent: Int
        get() = (place.progression * 100).roundToInt()
}

/** The notes of one book, in the order they appear in it. */
data class BookNotesGroup(
    val chapterId: Long,
    val title: String,
    val notes: List<PlacedNote>,
)

data class BookNotesFilter(
    val query: String = "",
    val type: BookAnnotation.Type? = null,
    val color: Int? = null,
) {
    val isActive: Boolean
        get() = query.isNotBlank() || type != null || color != null
}

/** Books ordered by title. An entry can hold several, so a book is titled with both unless they're the same. */
fun groupBookNotes(notes: List<BookNote>): List<BookNotesGroup> {
    return notes
        .groupBy { it.annotation.chapterId }
        .map { (chapterId, inBook) ->
            val first = inBook.first()
            val title = if (first.chapterName.equals(first.entryTitle, ignoreCase = true)) {
                first.entryTitle
            } else {
                "${first.entryTitle} · ${first.chapterName}"
            }
            val placed = inBook
                .map { PlacedNote(it, parseBookPlace(it.annotation.locator)) }
                .sortedWith(compareBy<PlacedNote> { it.place.progression }.thenBy { it.note.annotation.createdAt })
            BookNotesGroup(chapterId, title, placed)
        }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
}

/** Keeps the matching notes, dropping books left with none. A colour matches highlights and notes only. */
fun filterBookNotes(groups: List<BookNotesGroup>, filter: BookNotesFilter): List<BookNotesGroup> {
    if (!filter.isActive) return groups
    val query = filter.query.trim()
    return groups.mapNotNull { group ->
        val titleMatches = group.title.contains(query, ignoreCase = true)
        val matching = group.notes.filter { placed ->
            val annotation = placed.note.annotation
            val typeMatches = filter.type == null || annotation.type == filter.type
            val colorMatches = filter.color == null ||
                (annotation.type != BookAnnotation.Type.BOOKMARK && annotation.color == filter.color)
            val textMatches = titleMatches ||
                listOfNotNull(placed.place.quote, placed.place.sectionTitle, annotation.note)
                    .any { it.contains(query, ignoreCase = true) }
            typeMatches && colorMatches && textMatches
        }
        if (matching.isEmpty()) null else group.copy(notes = matching)
    }
}
