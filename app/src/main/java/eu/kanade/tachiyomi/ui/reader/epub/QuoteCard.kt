package eu.kanade.tachiyomi.ui.reader.epub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.font.model.CustomFont

/** A quote to share as a picture. */
data class Quote(val text: String, val title: String, val author: String, val color: Int)

/** Sets [quote] on a card in the look of the book, as tall as its text needs. */
fun drawQuoteCard(quote: Quote, colors: BookColors, typeface: Typeface): Bitmap {
    val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colors.text
        this.typeface = typeface
    }
    val textWidth = CARD_WIDTH - MARGIN * 2 - BAR_SPACE
    val text = layOutQuote(quote.text.trim(), textPaint, textWidth)

    val sourcePaint = TextPaint(textPaint).apply {
        textSize = SOURCE_SIZE
        color = readableText(blend(colors.text, colors.page, 0.4f), colors.page)
    }
    val source = listOf(quote.title, quote.author).filter { it.isNotBlank() }.joinToString("\n")
    val sourceLayout = StaticLayout.Builder
        .obtain(source, 0, source.length, sourcePaint, textWidth)
        .setMaxLines(SOURCE_LINES)
        .setEllipsize(TextUtils.TruncateAt.END)
        .build()

    val contentHeight = text.height + SOURCE_SPACE + sourceLayout.height
    val height = (contentHeight + MARGIN * 2).coerceAtLeast(CARD_WIDTH)
    val card = createBitmap(CARD_WIDTH, height)
    val canvas = Canvas(card)
    canvas.drawColor(colors.page)
    val top = (height - contentHeight) / 2f
    val rightToLeft = text.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT
    val barLeft = if (rightToLeft) CARD_WIDTH - MARGIN - BAR_WIDTH else MARGIN.toFloat()
    val textLeft = if (rightToLeft) MARGIN else MARGIN + BAR_SPACE
    val bar = RectF(barLeft, top, barLeft + BAR_WIDTH, top + text.height)
    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = quote.color }
    canvas.drawRoundRect(bar, BAR_WIDTH / 2, BAR_WIDTH / 2, barPaint)
    canvas.withTranslation(textLeft.toFloat(), top) {
        text.draw(this)
        translate(0f, text.height + SOURCE_SPACE.toFloat())
        sourceLayout.draw(this)
    }
    return card
}

/** Uses the largest size the quote fits a tall card in, and cuts off what doesn't fit at the smallest. */
private fun layOutQuote(text: String, paint: TextPaint, width: Int): StaticLayout {
    fun layOut(size: Float, maxLines: Int = Int.MAX_VALUE): StaticLayout {
        paint.textSize = size
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setLineSpacing(0f, LINE_SPACING)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
    }
    for (size in QUOTE_SIZES) {
        val layout = layOut(size)
        if (layout.height <= MAX_QUOTE_HEIGHT) return layout
    }
    val smallest = QUOTE_SIZES.last()
    val lines = layOut(smallest).getLineForVertical(MAX_QUOTE_HEIGHT)
    return layOut(smallest, maxLines = lines)
}

/** The typeface the book is read in, or a serif when that's the book's own. */
fun EpubReaderPreferences.quoteTypeface(context: Context, customFonts: List<CustomFont>): Typeface {
    val custom = customFonts.find { it.id == customFont.get() }
    val asset = font.get().assets?.regular
    return try {
        when {
            custom != null -> Typeface.createFromFile(custom.file)
            asset != null -> Typeface.createFromAsset(context.assets, asset)
            else -> Typeface.SERIF
        }
    } catch (e: RuntimeException) {
        // A font file of the reader's can be damaged
        logcat(LogPriority.WARN, e)
        Typeface.SERIF
    }
}

private const val CARD_WIDTH = 1080
private const val MARGIN = 96
private const val BAR_WIDTH = 10f
private const val BAR_SPACE = 48
private const val MAX_QUOTE_HEIGHT = 1500
private const val SOURCE_SPACE = 56
private const val SOURCE_SIZE = 34f
private const val SOURCE_LINES = 3
private const val LINE_SPACING = 1.35f
private val QUOTE_SIZES = listOf(64f, 54f, 46f, 40f, 34f)
