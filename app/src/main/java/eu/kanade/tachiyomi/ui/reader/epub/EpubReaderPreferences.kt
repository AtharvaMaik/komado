package eu.kanade.tachiyomi.ui.reader.epub

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Color
import org.readium.r2.navigator.preferences.ColumnCount
import org.readium.r2.navigator.preferences.ImageFilter
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.shared.ExperimentalReadiumApi
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum
import tachiyomi.domain.font.model.CustomFont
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
    val fontSize: Preference<Int> = preferenceStore.getInt("pref_book_font_size", 8)

    val font: Preference<BookFont> = preferenceStore.getEnum("pref_book_font", BookFont.ORIGINAL)

    /** The id of the reader's own font to use instead of [font], as long as it's still there. */
    val customFont: Preference<String> = preferenceStore.getString("pref_book_custom_font", "")

    val fontWeight: Preference<BookWeight> = preferenceStore.getEnum("pref_book_font_weight", BookWeight.REGULAR)

    /** Line height as a multiple of the font size, in tenths. */
    val lineHeight: Preference<Int> = preferenceStore.getInt("pref_book_line_height", 15)

    /** Space added between letters, in hundredths of an em. */
    val letterSpacing: Preference<Int> = preferenceStore.getInt("pref_book_letter_spacing", 0)

    /** Space added between words, in tenths of an em. */
    val wordSpacing: Preference<Int> = preferenceStore.getInt("pref_book_word_spacing", 0)

    /** Space between paragraphs in tenths of an em, or [AUTO] for the book's own. */
    val paragraphSpacing: Preference<Int> = preferenceStore.getInt("pref_book_paragraph_spacing", AUTO)

    /** First line indent in tenths of an em, or [AUTO] for the book's own. */
    val paragraphIndent: Preference<Int> = preferenceStore.getInt("pref_book_paragraph_indent", AUTO)

    val textAlign: Preference<BookAlign> = preferenceStore.getEnum("pref_book_text_align", BookAlign.BOOK)

    val hyphens: Preference<Boolean> = preferenceStore.getBoolean("pref_book_hyphens", false)

    val publisherStyles: Preference<Boolean> = preferenceStore.getBoolean("pref_book_publisher_styles", true)

    val scroll: Preference<Boolean> = preferenceStore.getBoolean("pref_book_scroll", false)

    /** Until one is picked, turning animations off for the image reader does for books too. */
    val pageTurn: Preference<PageTurn>
        get() = preferenceStore.getEnum(
            "pref_book_page_turn",
            if (readerPreferences.pageTransitions.get()) PageTurn.SLIDE else PageTurn.NONE,
        )

    // Shared with the image reader, so each is one switch wherever it's shown
    val tutorialSeen: Preference<Boolean> = readerPreferences.bookTutorialSeen
    val volumeKeys: Preference<Boolean> = readerPreferences.readWithVolumeKeys
    val volumeKeysInverted: Preference<Boolean> = readerPreferences.readWithVolumeKeysInverted
    val keepScreenOn: Preference<Boolean> = readerPreferences.keepScreenOn

    val columns: Preference<BookColumns> = preferenceStore.getEnum("pref_book_columns", BookColumns.AUTO)

    /** Side margins as a multiple of the default ones, in tenths. */
    val margins: Preference<Int> = preferenceStore.getInt("pref_book_margins", 10)

    val tapZones: Preference<TapZones> = preferenceStore.getEnum("pref_book_tap_zones", TapZones.EDGES)

    val cornerNumber: Preference<CornerNumber> = preferenceStore.getEnum("pref_book_corner", CornerNumber.PERCENT)

    /** The name of the theme picked in the book reader, or empty to follow the reader background. */
    val theme: Preference<String> = preferenceStore.getString("pref_book_theme", "")

    val customText: Preference<Int> = preferenceStore.getInt("pref_book_custom_text", DEFAULT_CUSTOM.text)

    val customPage: Preference<Int> = preferenceStore.getInt("pref_book_custom_page", DEFAULT_CUSTOM.page)

    val matchSystem: Preference<Boolean> = preferenceStore.getBoolean("pref_book_match_system", false)

    val lightTheme: Preference<BookTheme> = preferenceStore.getEnum("pref_book_light_theme", BookTheme.PAPER)

    val darkTheme: Preference<BookTheme> = preferenceStore.getEnum("pref_book_dark_theme", BookTheme.DARK)

    val dimImages: Preference<Boolean> = preferenceStore.getBoolean("pref_book_dim_images", true)

    /** The last colours picked, newest first, as comma separated ARGB values. */
    val recentColors: Preference<String> = preferenceStore.getString("pref_book_recent_colors", "")

    val highlightColor: Preference<Int> = preferenceStore.getInt("pref_book_highlight_color", HIGHLIGHT_COLORS[0])

    /** The screen's brightness in the book reader as a percentage, or [AUTO] for the phone's own. */
    val brightness: Preference<Int> = preferenceStore.getInt("pref_book_brightness", AUTO)

    /** How strongly the page is warmed, as a percentage. */
    val warmth: Preference<Int> = preferenceStore.getInt("pref_book_warmth", 0)

    /** Whether the page warms up by itself in the evening, unless [warmth] already makes it warmer. */
    val eveningWarmth: Preference<Boolean> = preferenceStore.getBoolean("pref_book_evening_warmth", false)

    /** Whether dragging along the left edge of the page changes the brightness. */
    val edgeBrightness: Preference<Boolean> = preferenceStore.getBoolean("pref_book_edge_brightness", false)

    /** The lines the reading ruler covers, or 0 without it. */
    val rulerLines: Preference<Int> = preferenceStore.getInt("pref_book_ruler", 0)

    val handsFreeSpeed: Preference<Int> = preferenceStore.getInt("pref_book_hands_free_speed", 4)

    /** The speed of reading aloud as a percentage of the voice's own. */
    val readAloudSpeed: Preference<Int> = preferenceStore.getInt("pref_book_read_aloud_speed", 100)

    /** The name of the picked voice, used for books it can read. */
    val readAloudVoice: Preference<String> = preferenceStore.getString("pref_book_read_aloud_voice", "")

    /** The reader's own pace, as measured by [ReadingPace]. */
    val pace: Preference<String> = preferenceStore.getString(Preference.appStateKey("epub_pace"), "")

    /**
     * The JSON of the last location read in the chapter of id [chapterId], kept out of backups as chapter ids don't
     * carry over to another install. Only books have one, and their progress is a percentage.
     */
    fun locator(chapterId: Long): Preference<String> =
        preferenceStore.getString(Preference.appStateKey("epub_locator_$chapterId"), "")

    /** Changes each time a setting that affects how the book is drawn does. */
    fun changes(): Flow<Unit> = combine(
        listOf(
            fontSize, font, customFont, fontWeight, lineHeight, letterSpacing, wordSpacing, paragraphSpacing,
            paragraphIndent, textAlign, hyphens, publisherStyles, scroll, columns, margins, theme,
            customText, customPage, matchSystem, lightTheme, darkTheme, dimImages,
        ).map { preference -> preference.changes().map { } } + readerPreferences.readerTheme.changes().map { },
    ) { }

    /**
     * The theme to show: the one for the system's mode when matching it, otherwise the picked one, or the one matching
     * the reader background until one is picked.
     */
    fun currentTheme(systemDark: Boolean): BookTheme {
        if (matchSystem.get()) return if (systemDark) darkTheme.get() else lightTheme.get()
        val picked = theme.get()
        BookTheme.entries.find { it.name == picked }?.let { return it }
        // The names used by the first version of the book reader
        if (picked == "LIGHT") return BookTheme.PAPER
        return when (ReaderPreferences.ReaderTheme.fromValue(readerPreferences.readerTheme.get())) {
            ReaderPreferences.ReaderTheme.WHITE -> BookTheme.PAPER
            ReaderPreferences.ReaderTheme.BLACK -> BookTheme.BLACK
            ReaderPreferences.ReaderTheme.GRAY -> BookTheme.DARK
            ReaderPreferences.ReaderTheme.AUTOMATIC,
            ReaderPreferences.ReaderTheme.MATCH_PAGE,
            -> if (systemDark) BookTheme.DARK else BookTheme.PAPER
        }
    }

    fun colorsOf(theme: BookTheme): BookColors = theme.colors ?: BookColors(customText.get(), customPage.get())

    fun colors(systemDark: Boolean): BookColors = colorsOf(currentTheme(systemDark))

    fun selectTheme(theme: BookTheme) {
        this.theme.set(theme.name)
    }

    /** Uses [colors] as the custom theme, which then stays regardless of the system's mode. */
    fun setCustomColors(colors: BookColors) {
        customText.set(colors.text)
        customPage.set(colors.page)
        matchSystem.set(false)
        selectTheme(BookTheme.CUSTOM)
    }

    fun rememberColor(color: Int) {
        val recent = listOf(color) + recentColorList().filter { it != color }
        recentColors.set(recent.take(RECENT_COLOR_COUNT).joinToString(","))
    }

    fun recentColorList(): List<Int> = recentColors.get().split(',').mapNotNull { it.toIntOrNull() }

    /** Readium ignores spacing, alignment and line height while the book's own styles are on. */
    fun <T> setLayoutStyle(preference: Preference<T>, value: T) {
        publisherStyles.set(false)
        preference.set(value)
    }

    fun resetText() {
        listOf(
            fontSize, font, customFont, fontWeight, lineHeight, letterSpacing, wordSpacing, paragraphSpacing,
            paragraphIndent, textAlign, hyphens, publisherStyles,
        ).forEach { it.delete() }
    }

    /** Leaves out what the image reader shares. */
    fun resetLayout() {
        listOf(scroll, pageTurn, columns, margins, tapZones, cornerNumber).forEach { it.delete() }
    }

    fun resetColors() {
        listOf(
            theme, customText, customPage, matchSystem, lightTheme, darkTheme, dimImages, brightness, warmth,
            eveningWarmth, edgeBrightness, rulerLines,
        ).forEach { it.delete() }
    }

    fun toEpubPreferences(
        systemDark: Boolean,
        landscape: Boolean,
        customFonts: List<CustomFont>,
    ): EpubPreferences {
        val publisherStylesOn = publisherStyles.get()
        val colors = colors(systemDark)
        val advanced = !publisherStylesOn
        return EpubPreferences(
            backgroundColor = Color(colors.page),
            textColor = Color(colors.text),
            theme = if (colors.isDark) ReadiumTheme.DARK else ReadiumTheme.LIGHT,
            imageFilter = ImageFilter.DARKEN.takeIf { colors.isDark && dimImages.get() },
            fontFamily = customFonts.find { it.id == customFont.get() }?.family ?: font.get().family,
            fontSize = fontSize.get() / 10.0,
            fontWeight = fontWeight.get().value,
            lineHeight = (lineHeight.get() / 10.0).takeIf { advanced },
            letterSpacing = (letterSpacing.get() / 100.0).takeIf { advanced && it > 0 },
            wordSpacing = (wordSpacing.get() / 10.0).takeIf { advanced && it > 0 },
            paragraphSpacing = (paragraphSpacing.get() / 10.0).takeIf { advanced && it >= 0 },
            paragraphIndent = (paragraphIndent.get() / 10.0).takeIf { advanced && it >= 0 },
            textAlign = when (textAlign.get()) {
                BookAlign.BOOK -> null
                BookAlign.LEFT -> TextAlign.START
                BookAlign.JUSTIFY -> TextAlign.JUSTIFY
            }.takeIf { advanced },
            hyphens = hyphens.get().takeIf { advanced },
            publisherStyles = publisherStylesOn,
            scroll = scroll.get(),
            columnCount = when (columns.get()) {
                BookColumns.ONE -> ColumnCount.ONE
                BookColumns.TWO -> ColumnCount.TWO
                BookColumns.AUTO -> ColumnCount.AUTO
            }.takeIf { landscape } ?: ColumnCount.AUTO,
            pageMargins = margins.get() / 10.0,
        )
    }

    fun isNightMode(): Boolean {
        val uiMode = context.resources.configuration.uiMode
        return uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    companion object {
        const val AUTO = -1

        val FONT_SIZES = 5..30

        /** Yellow, green, blue and pink. */
        val HIGHLIGHT_COLORS =
            listOf(0xFFF2C94C.toInt(), 0xFF7BC67E.toInt(), 0xFF6FB1E8.toInt(), 0xFFEE8FB0.toInt())

        private val DEFAULT_CUSTOM = BookColors(0xFF2E2B27.toInt(), 0xFFEDE6DA.toInt())
        private const val RECENT_COLOR_COUNT = 8
    }
}
