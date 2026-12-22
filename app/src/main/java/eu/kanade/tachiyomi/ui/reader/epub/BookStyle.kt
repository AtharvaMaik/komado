package eu.kanade.tachiyomi.ui.reader.epub

import androidx.compose.runtime.Immutable
import dev.icerock.moko.resources.StringResource
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.shared.ExperimentalReadiumApi
import tachiyomi.i18n.MR

/**
 * The text and page colours of one reading theme, as ARGB.
 */
@Immutable
data class BookColors(val text: Int, val page: Int) {
    /** Whether the page is dark enough for light content to be drawn over it. */
    val isDark: Boolean
        get() = luminance(page) < DARK_PAGE_LUMINANCE

    private companion object {
        const val DARK_PAGE_LUMINANCE = 0.2
    }
}

/** The relative luminance of an ARGB [color], as WCAG defines it. */
fun luminance(color: Int): Double {
    fun channel(shift: Int): Double {
        val value = (color shr shift and 0xFF) / 255.0
        return if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}

/** The WCAG contrast ratio between two ARGB colours, from 1 to 21. */
fun contrast(first: Int, second: Int): Double {
    val a = luminance(first)
    val b = luminance(second)
    return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
}

/** Mixes two opaque ARGB colours, [amount] of the way from [from] to [to]. */
fun blend(from: Int, to: Int, amount: Float): Int {
    fun channel(shift: Int): Int {
        val start = from shr shift and 0xFF
        val end = to shr shift and 0xFF
        return (start + (end - start) * amount).toInt().coerceIn(0, 255) shl shift
    }
    return (0xFF shl 24) or channel(16) or channel(8) or channel(0)
}

/**
 * Moves [text] towards black or white, whichever stands out more against [page], until it reaches [ratio].
 */
fun readableText(text: Int, page: Int, ratio: Double = 4.5): Int {
    val black = 0xFF000000.toInt()
    val white = 0xFFFFFFFF.toInt()
    val target = if (contrast(black, page) > contrast(white, page)) black else white
    for (step in 1..20) {
        val candidate = blend(text, target, step / 20f)
        if (contrast(candidate, page) >= ratio) return candidate
    }
    return target
}

enum class BookTheme(val titleRes: StringResource, val colors: BookColors?) {
    PAPER(MR.strings.book_theme_paper, BookColors(0xFF22201C.toInt(), 0xFFFAF8F3.toInt())),
    SEPIA(MR.strings.book_theme_sepia, BookColors(0xFF46382A.toInt(), 0xFFF3E9D2.toInt())),
    MINT(MR.strings.book_theme_mint, BookColors(0xFF1F3528.toInt(), 0xFFE2EFE4.toInt())),
    ROSE(MR.strings.book_theme_rose, BookColors(0xFF4A2A31.toInt(), 0xFFF8E7E8.toInt())),
    SLATE(MR.strings.book_theme_slate, BookColors(0xFFD6DCE4.toInt(), 0xFF2A313B.toInt())),
    DARK(MR.strings.theme_dark, BookColors(0xFFD6D3CE.toInt(), 0xFF1B1B1D.toInt())),
    BLACK(MR.strings.book_theme_black, BookColors(0xFFB9B6B1.toInt(), 0xFF000000.toInt())),

    /** The colours picked by the reader. */
    CUSTOM(MR.strings.book_theme_custom, null),
}

@OptIn(ExperimentalReadiumApi::class)
enum class BookFont(val titleRes: StringResource, val family: FontFamily?, val assets: FontAssets? = null) {
    ORIGINAL(MR.strings.book_font_original, null),
    LITERATA(
        MR.strings.book_font_literata,
        FontFamily("Literata"),
        FontAssets("fonts/literata/Literata.ttf", "fonts/literata/Literata-Italic.ttf", variableWeight = 200..900),
    ),
    LORA(
        MR.strings.book_font_lora,
        FontFamily("Lora"),
        FontAssets("fonts/lora/Lora.ttf", "fonts/lora/Lora-Italic.ttf", variableWeight = 400..700),
    ),
    ATKINSON(
        MR.strings.book_font_atkinson,
        FontFamily("Atkinson Hyperlegible"),
        FontAssets(
            "fonts/atkinson/AtkinsonHyperlegible-Regular.ttf",
            "fonts/atkinson/AtkinsonHyperlegible-Italic.ttf",
            bold = "fonts/atkinson/AtkinsonHyperlegible-Bold.ttf",
            boldItalic = "fonts/atkinson/AtkinsonHyperlegible-BoldItalic.ttf",
        ),
    ),
    INTER(
        MR.strings.book_font_inter,
        FontFamily("Inter"),
        FontAssets("fonts/inter/Inter.ttf", "fonts/inter/Inter-Italic.ttf", variableWeight = 100..900),
    ),

    ROBOTO(
        MR.strings.book_font_roboto,
        FontFamily("Roboto"),
        FontAssets("fonts/roboto/Roboto.ttf", "fonts/roboto/Roboto-Italic.ttf", variableWeight = 100..900),
    ),

    /** As wide as Calibri letter for letter, which can't be bundled. */
    CARLITO(
        MR.strings.book_font_carlito,
        FontFamily("Carlito"),
        FontAssets(
            "fonts/carlito/Carlito-Regular.ttf",
            "fonts/carlito/Carlito-Italic.ttf",
            bold = "fonts/carlito/Carlito-Bold.ttf",
            boldItalic = "fonts/carlito/Carlito-BoldItalic.ttf",
        ),
    ),

    /** As wide as Georgia letter for letter. */
    GELASIO(
        MR.strings.book_font_gelasio,
        FontFamily("Gelasio"),
        FontAssets("fonts/gelasio/Gelasio.ttf", "fonts/gelasio/Gelasio-Italic.ttf", variableWeight = 400..700),
    ),
    GARAMOND(
        MR.strings.book_font_garamond,
        FontFamily("EB Garamond"),
        FontAssets(
            "fonts/ebgaramond/EBGaramond.ttf",
            "fonts/ebgaramond/EBGaramond-Italic.ttf",
            variableWeight = 400..800,
        ),
    ),

    /** Declared by Readium itself. */
    OPEN_DYSLEXIC(MR.strings.book_font_open_dyslexic, FontFamily.OPEN_DYSLEXIC),
    MONOSPACE(MR.strings.book_font_monospace, FontFamily.MONOSPACE),
}

/**
 * The asset files of a bundled font. A variable font covers [variableWeight] with one file for each slant.
 */
class FontAssets(
    val regular: String,
    val italic: String,
    val bold: String? = null,
    val boldItalic: String? = null,
    val variableWeight: IntRange? = null,
)

enum class BookWeight(val titleRes: StringResource, val value: Double?) {
    REGULAR(MR.strings.book_weight_regular, null),
    MEDIUM(MR.strings.book_weight_medium, 1.25),
    BOLD(MR.strings.book_weight_bold, 1.75),
}

enum class BookAlign(val titleRes: StringResource) {
    BOOK(MR.strings.book_align_book),
    LEFT(MR.strings.book_align_left),
    JUSTIFY(MR.strings.book_align_justify),
}

enum class BookColumns(val titleRes: StringResource) {
    AUTO(MR.strings.book_columns_auto),
    ONE(MR.strings.book_columns_one),
    TWO(MR.strings.book_columns_two),
}

enum class TapZones(val titleRes: StringResource) {
    EDGES(MR.strings.book_tap_edges),
    FORWARD(MR.strings.book_tap_forward),
    OFF(MR.strings.off),
}

/** What the small number in the corner of the page counts. */
enum class CornerNumber(val titleRes: StringResource) {
    PERCENT(MR.strings.book_corner_percent),
    PAGE(MR.strings.book_corner_page),
    PAGES_LEFT(MR.strings.book_corner_pages_left),
    TIME_LEFT(MR.strings.book_corner_time_left),
    OFF(MR.strings.off),
}
