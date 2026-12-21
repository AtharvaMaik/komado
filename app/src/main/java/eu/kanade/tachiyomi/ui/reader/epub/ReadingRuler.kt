package eu.kanade.tachiyomi.ui.reader.epub

/**
 * Where a band of a few lines sits on a page whose text runs from [top] to [bottom], all in pixels.
 */
data class ReadingRuler(val top: Float, val bottom: Float, val height: Float) {

    /** The centre of the band closest to [y] that keeps it on the page. */
    fun centreAt(y: Float): Float {
        val lowest = top + height / 2
        val highest = bottom - height / 2
        return y.coerceIn(lowest, highest.coerceAtLeast(lowest))
    }

    /** Whether [y] is inside the band centred on [centre]. */
    fun covers(centre: Float, y: Float): Boolean = y in (centre - height / 2)..(centre + height / 2)

    /** The centre of the band on the first lines of a page. */
    fun first(): Float = centreAt(top)

    /** The centre of the band on the last lines of a page. */
    fun last(): Float = centreAt(bottom)
}

/**
 * The height in pixels of a band over [lines] lines of text. [fontSize] and [lineHeight] are the reader's settings, in
 * tenths of the book's 16 units and of the font size.
 */
fun rulerHeight(lines: Int, fontSize: Int, lineHeight: Int, scaledDensity: Float): Float {
    val textSize = BASE_TEXT_SIZE * fontSize / 10f
    return lines * textSize * (lineHeight / 10f) * scaledDensity
}

private const val BASE_TEXT_SIZE = 16f
