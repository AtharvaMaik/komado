package tachiyomi.domain.font.model

import java.io.File

/**
 * A font file the reader added, held in the app's own storage. [id] comes from the file's contents, so it stays the
 * same if the font is removed and added again.
 */
data class CustomFont(
    val id: String,
    val name: String,
    val file: File,
)

sealed interface CustomFontAddResult {
    data class Added(val font: CustomFont) : CustomFontAddResult
    data class AlreadyAdded(val font: CustomFont) : CustomFontAddResult
    data object TooLarge : CustomFontAddResult

    /** Not a TrueType or OpenType font, or one Android can't draw with. */
    data object NotAFont : CustomFontAddResult

    /** The file couldn't be read or copied. */
    data object Failed : CustomFontAddResult
}
