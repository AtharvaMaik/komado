package eu.kanade.presentation.reader.book

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import mihon.app.di.appGraph
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/**
 * How far into a chapter the reader got: a percentage for a book, which saves where it was in the book reader, and
 * otherwise the page.
 */
@Composable
fun readProgressText(chapterId: Long, lastPageRead: Int): String {
    val context = LocalContext.current
    val isBook = remember(chapterId, lastPageRead) {
        context.appGraph.epubReaderPreferences.locator(chapterId).isSet()
    }
    return if (isBook) {
        "$lastPageRead%"
    } else {
        stringResource(MR.strings.chapter_progress, lastPageRead + 1)
    }
}
