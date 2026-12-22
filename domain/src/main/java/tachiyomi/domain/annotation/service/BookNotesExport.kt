package tachiyomi.domain.annotation.service

import tachiyomi.domain.annotation.model.BookAnnotation
import kotlin.time.Instant

enum class BookNotesFormat(val extension: String, val mimeType: String) {
    MARKDOWN("md", "text/markdown"),
    CSV("csv", "text/csv"),
    TEXT("txt", "text/plain"),
}

/** [bookmarkLabel] names an entry that marks a page without quoting it. */
fun exportBookNotes(groups: List<BookNotesGroup>, format: BookNotesFormat, bookmarkLabel: String): String {
    return when (format) {
        BookNotesFormat.MARKDOWN -> markdown(groups, bookmarkLabel)
        BookNotesFormat.CSV -> csv(groups)
        BookNotesFormat.TEXT -> plainText(groups, bookmarkLabel)
    }
}

/** A file name for the export, without characters that file systems refuse. */
fun exportFileName(title: String, format: BookNotesFormat): String {
    val name = title.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .trim('.')
        .take(MAX_FILE_NAME_LENGTH)
        .trim()
        .ifEmpty { "notes" }
    return "$name.${format.extension}"
}

private const val MAX_FILE_NAME_LENGTH = 80

private fun PlacedNote.location(): String {
    return listOfNotNull(place.sectionTitle, "$percent%").joinToString(" · ")
}

private fun markdown(groups: List<BookNotesGroup>, bookmarkLabel: String): String {
    return groups.joinToString("\n") { group ->
        buildString {
            append("# ").append(group.title.escapeMarkdown()).append('\n')
            group.notes.forEach { placed ->
                append('\n').append("**").append(placed.location().escapeMarkdown()).append("**\n")
                val quote = placed.place.quote
                if (quote != null) {
                    append('\n')
                    quote.lines().forEach { append("> ").append(it.escapeMarkdown()).append('\n') }
                } else if (placed.note.annotation.type == BookAnnotation.Type.BOOKMARK) {
                    append('\n').append(bookmarkLabel).append('\n')
                }
                val note = placed.note.annotation.note
                if (note.isNotEmpty()) {
                    append('\n')
                    note.lines().forEach { append(it.escapeMarkdown()).append('\n') }
                }
            }
        }
    }
}

/** Keeps text from a book or a note from turning into headings, links, emphasis or HTML. */
private fun String.escapeMarkdown(): String {
    // An indented line would turn into a code block
    val escaped = trimStart().replace(Regex("""[\\`*_\[\]<>|~]"""), """\\$0""")
    return escaped.replace(Regex("""^([#+\-=]|\d+(?=[.)]))""")) { match ->
        if (match.value.first().isDigit()) match.value + "\\" else "\\" + match.value
    }
}

private fun plainText(groups: List<BookNotesGroup>, bookmarkLabel: String): String {
    return groups.joinToString("\n\n\n", postfix = "\n") { group ->
        val entries = group.notes.map { placed ->
            buildString {
                append('[').append(placed.location()).append(']')
                val quote = placed.place.quote
                if (quote != null) {
                    append('\n').append('“').append(quote).append('”')
                } else if (placed.note.annotation.type == BookAnnotation.Type.BOOKMARK) {
                    append('\n').append(bookmarkLabel)
                }
                val note = placed.note.annotation.note
                if (note.isNotEmpty()) append('\n').append(note)
            }
        }
        (listOf(group.title) + entries).joinToString("\n\n")
    }
}

/** RFC 4180 with a byte order mark, so spreadsheets read it as UTF-8. */
private fun csv(groups: List<BookNotesGroup>): String {
    val header = listOf("Book", "Section", "Type", "Progress", "Highlight", "Note", "Color", "Created")
    val rows = groups.flatMap { group ->
        group.notes.map { placed ->
            val annotation = placed.note.annotation
            val hasColor = annotation.type != BookAnnotation.Type.BOOKMARK
            listOf(
                group.title,
                placed.place.sectionTitle.orEmpty(),
                annotation.type.name.lowercase().replaceFirstChar { it.uppercase() },
                "${placed.percent}%",
                placed.place.quote.orEmpty(),
                annotation.note,
                if (hasColor) "#%06X".format(annotation.color and 0xFFFFFF) else "",
                Instant.fromEpochMilliseconds(annotation.createdAt).toString(),
            )
        }
    }
    return "\uFEFF" + (listOf(header) + rows).joinToString("") { row ->
        row.joinToString(",", postfix = "\r\n") { csvField(it) }
    }
}

/**
 * Quotes [value], with a leading apostrophe where a spreadsheet would otherwise run it as a formula.
 */
internal fun csvField(value: String): String {
    val first = value.firstOrNull()
    val safe = if (first != null && first in FORMULA_STARTS) "'$value" else value
    return "\"" + safe.replace("\"", "\"\"") + "\""
}

private const val FORMULA_STARTS = "=+-@\t\r\n＝＋－＠"
