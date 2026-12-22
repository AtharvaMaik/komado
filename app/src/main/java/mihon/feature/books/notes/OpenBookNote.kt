package mihon.feature.books.notes

import android.content.Context
import android.content.Intent
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderActivity
import tachiyomi.domain.annotation.model.BookNote

/**
 * The reader opened from a note carries the location to start at, as its JSON. The reader takes it once and removes it,
 * so returning to a recreated reader goes to the saved place instead.
 */
const val EXTRA_BOOK_LOCATOR = "book_locator"

fun openBookNoteIntent(context: Context, note: BookNote): Intent {
    return EpubReaderActivity.newIntent(context, note.mangaId, note.annotation.chapterId)
        .putExtra(EXTRA_BOOK_LOCATOR, note.annotation.locator)
}
