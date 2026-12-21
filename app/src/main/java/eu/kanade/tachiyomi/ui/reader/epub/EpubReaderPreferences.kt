package eu.kanade.tachiyomi.ui.reader.epub

import android.content.Context
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.util.system.isNightMode
import eu.kanade.tachiyomi.util.system.readerBackgroundColor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Color
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.shared.ExperimentalReadiumApi
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum
import tachiyomi.i18n.MR
import org.readium.r2.navigator.preferences.Theme as ReadiumTheme

@OptIn(ExperimentalReadiumApi::class)
@Inject
@SingleIn(AppScope::class)
class EpubReaderPreferences(
    private val context: Context,
    private val preferenceStore: PreferenceStore,
    private val readerPreferences: ReaderPreferences,
) {

    /** Font size as a fraction of the book's own, in tenths. */
    val fontSize: Preference<Int> = preferenceStore.getInt("pref_book_font_size", 10)

    val font: Preference<Font> = preferenceStore.getEnum("pref_book_font", Font.ORIGINAL)

    /** Line height as a multiple of the font size, in tenths. */
    val lineHeight: Preference<Int> = preferenceStore.getInt("pref_book_line_height", 15)

    /** Side margins as a multiple of the default ones, in tenths. */
    val margins: Preference<Int> = preferenceStore.getInt("pref_book_margins", 10)

    val publisherStyles: Preference<Boolean> = preferenceStore.getBoolean("pref_book_publisher_styles", true)

    /** The theme picked in the book reader, or empty to follow the reader background. */
    val theme: Preference<String> = preferenceStore.getString("pref_book_theme", "")

    val scroll: Preference<Boolean> = preferenceStore.getBoolean("pref_book_scroll", false)

    /**
     * The JSON of the last location read in the chapter of id [chapterId], kept out of backups as chapter ids don't
     * carry over to another install.
     */
    fun locator(chapterId: Long): Preference<String> =
        preferenceStore.getString(Preference.appStateKey("epub_locator_$chapterId"), "")

    /**
     * The Readium preferences these settings make, each time one of them changes.
     */
    fun epubPreferences(): Flow<EpubPreferences> = combine<Any, EpubPreferences>(
        fontSize.changes(),
        font.changes(),
        lineHeight.changes(),
        margins.changes(),
        publisherStyles.changes(),
        theme.changes(),
        scroll.changes(),
        readerPreferences.readerTheme.changes(),
    ) { toEpubPreferences() }

    fun toEpubPreferences(): EpubPreferences {
        val publisherStylesOn = publisherStyles.get()
        val bookTheme = getTheme()
        return EpubPreferences(
            backgroundColor = when (bookTheme) {
                Theme.DARK -> Color(context.readerBackgroundColor(ReaderPreferences.ReaderTheme.GRAY))
                else -> null
            },
            fontFamily = font.get().family,
            fontSize = fontSize.get() / 10.0,
            // Readium ignores the line height while the book's own styles are on
            lineHeight = (lineHeight.get() / 10.0).takeUnless { publisherStylesOn },
            pageMargins = margins.get() / 10.0,
            publisherStyles = publisherStylesOn,
            scroll = scroll.get(),
            theme = when (bookTheme) {
                Theme.LIGHT -> ReadiumTheme.LIGHT
                Theme.SEPIA -> ReadiumTheme.SEPIA
                Theme.DARK, Theme.BLACK -> ReadiumTheme.DARK
            },
        )
    }

    /**
     * The theme picked in the book reader, or the one matching the reader background until one is picked.
     */
    fun getTheme(): Theme {
        val pickedTheme = theme.get()
        Theme.entries.find { it.name == pickedTheme }?.let { return it }
        return when (ReaderPreferences.ReaderTheme.fromValue(readerPreferences.readerTheme.get())) {
            ReaderPreferences.ReaderTheme.WHITE -> Theme.LIGHT
            ReaderPreferences.ReaderTheme.BLACK -> Theme.BLACK
            ReaderPreferences.ReaderTheme.GRAY -> Theme.DARK
            ReaderPreferences.ReaderTheme.AUTOMATIC,
            ReaderPreferences.ReaderTheme.MATCH_PAGE,
            -> if (context.isNightMode()) Theme.DARK else Theme.LIGHT
        }
    }

    enum class Font(val titleRes: StringResource, val family: FontFamily?) {
        ORIGINAL(MR.strings.book_font_original, null),
        SERIF(MR.strings.book_font_serif, FontFamily.SERIF),
        SANS_SERIF(MR.strings.book_font_sans_serif, FontFamily.SANS_SERIF),
        MONOSPACE(MR.strings.book_font_monospace, FontFamily.MONOSPACE),
    }

    enum class Theme(val titleRes: StringResource) {
        LIGHT(MR.strings.theme_light),
        SEPIA(MR.strings.book_theme_sepia),
        DARK(MR.strings.theme_dark),
        BLACK(MR.strings.black_background),
    }
}
