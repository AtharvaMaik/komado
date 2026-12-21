package tachiyomi.source.local

import eu.kanade.tachiyomi.source.model.SManga

/** What to do with an imported book whose title is already taken. */
enum class EpubConflict {
    Ask,
    Replace,
    KeepBoth,
}

sealed interface EpubImport {
    data class Imported(val manga: SManga) : EpubImport

    /** Nothing was written, as a book with this title is there and [EpubConflict.Ask] was given. */
    data class Exists(val title: String) : EpubImport

    /** There's no local source folder to copy the book to. */
    data object NoFolder : EpubImport
}
