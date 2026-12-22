package eu.kanade.tachiyomi.ui.reader.epub

import eu.kanade.tachiyomi.ui.reader.epub.readaloud.SleepOption
import org.readium.r2.shared.publication.Locator

/** What the reader's menus can ask for. */
interface BookReaderActions {
    fun navigateUp() {}

    /** Closes whatever is open on top of the page. Returns whether there was anything to close. */
    fun dismiss(): Boolean = false
    fun openPanel(panel: EpubReaderViewModel.Panel) {}
    fun closePanel() {}
    fun openCard() {}
    fun closeCard() {}

    /** Goes to [progression] of the whole book, between 0 and 1. */
    fun seek(progression: Float) {}
    fun returnFromJump() {}
    fun goTo(chapter: BookChapter) {}
    fun openBook(chapterId: Long) {}
    fun toggleBookmark() {}
    fun search(query: String) {}
    fun openSearchResult(index: Int) {}
    fun endSearch() {}
    fun highlight(locator: Locator, color: Int) {}
    fun saveNote(locator: Locator, note: String) {}
    fun openAnnotation(annotationId: Long) {}
    fun updateAnnotation(annotationId: Long, color: Int, note: String) {}
    fun deleteAnnotation(annotationId: Long) {}
    fun goToAnnotation(annotationId: Long) {}
    fun copyText(text: String) {}
    fun shareQuote(annotationId: Long, color: Int) {}
    fun exportAnnotations() {}
    fun cancelSelection() {}
    fun startReadAloud() {}
    fun toggleReadAloud() {}
    fun previousSentence() {}
    fun nextSentence() {}
    fun setReadAloudSpeed(speed: Float) {}
    fun setVoice(name: String) {}
    fun setSleepTimer(option: SleepOption) {}
    fun stopReadAloud() {}
    fun startHandsFree() {}
    fun toggleHandsFree() {}
    fun changeHandsFreeSpeed(faster: Boolean) {}
    fun stopHandsFree() {}
}
