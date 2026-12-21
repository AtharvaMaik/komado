package tachiyomi.source.local

import eu.kanade.tachiyomi.source.model.SManga

/** What to do with an imported book whose title is already taken. */
enum class EpubConflict {
    Ask,
    Replace,
    KeepBoth,
}

sealed interface EpubImport {
    /**
     * [chapterUrl] is the book's file within [manga]. With [alreadyThere] the library folder held this book before,
     * and nothing was copied.
     */
    data class Imported(val manga: SManga, val chapterUrl: String, val alreadyThere: Boolean) : EpubImport

    /** Nothing was written, as another book with this title is there and [EpubConflict.Ask] was given. */
    data class Exists(val title: String) : EpubImport

    /** Nothing was written, as the file can't be read as a book. */
    data class Rejected(val problem: EpubProblem) : EpubImport

    /** There's no local source folder to copy the book to. */
    data object NoFolder : EpubImport
}
