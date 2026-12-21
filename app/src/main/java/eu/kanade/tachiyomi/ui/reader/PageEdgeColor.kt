package eu.kanade.tachiyomi.ui.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.annotation.ColorInt
import java.io.InputStream
import kotlin.math.abs

// A page is decoded at about this size: the edge colour doesn't need more, and decoding scales with pixels
private const val SAMPLE_SIZE = 96

// How far, summed over the channels, an edge pixel may be from the average and still count as the same colour
private const val MAX_CHANNEL_DISTANCE = 72

private const val MIN_UNIFORM_FRACTION = 0.6f

/**
 * The colour around a page's edges, for filling the screen around it. Edges without one clear colour, such as
 * full-bleed art, give black or white by how dark they are. Null when the image can't be decoded here.
 */
@ColorInt
internal fun pageEdgeColor(openStream: () -> InputStream): Int? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openStream().use { BitmapFactory.decodeStream(it, null, bounds) }
    val longSide = maxOf(bounds.outWidth, bounds.outHeight)
    if (longSide <= 0) return null

    val options = BitmapFactory.Options().apply {
        inSampleSize = Integer.highestOneBit((longSide / SAMPLE_SIZE).coerceAtLeast(1))
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val bitmap = openStream().use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val edge = try {
        edgePixels(bitmap)
    } finally {
        bitmap.recycle()
    }
    if (edge.isEmpty()) return null

    val average = averageColor(edge)
    val uniform = edge.filter { colorDistance(it, average) <= MAX_CHANNEL_DISTANCE }
    if (uniform.size >= edge.size * MIN_UNIFORM_FRACTION) return averageColor(uniform)

    val luminance = 0.299 * Color.red(average) + 0.587 * Color.green(average) + 0.114 * Color.blue(average)
    return if (luminance < 128) Color.BLACK else Color.WHITE
}

/** The outermost ring of pixels, one in from the border to skip scan and compression artifacts. */
private fun edgePixels(bitmap: Bitmap): IntArray {
    val width = bitmap.width
    val height = bitmap.height
    if (width < 3 || height < 3) return IntArray(0)
    val top = IntArray(width).also { bitmap.getPixels(it, 0, width, 0, 1, width, 1) }
    val bottom = IntArray(width).also { bitmap.getPixels(it, 0, width, 0, height - 2, width, 1) }
    val left = IntArray(height).also { bitmap.getPixels(it, 0, 1, 1, 0, 1, height) }
    val right = IntArray(height).also { bitmap.getPixels(it, 0, 1, width - 2, 0, 1, height) }
    return top + bottom + left + right
}

private fun averageColor(pixels: Collection<Int>): Int = averageColor(pixels.toIntArray())

private fun averageColor(pixels: IntArray): Int {
    var red = 0L
    var green = 0L
    var blue = 0L
    pixels.forEach {
        red += Color.red(it)
        green += Color.green(it)
        blue += Color.blue(it)
    }
    val count = pixels.size
    return Color.rgb((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
}

private fun colorDistance(first: Int, second: Int): Int {
    return abs(Color.red(first) - Color.red(second)) +
        abs(Color.green(first) - Color.green(second)) +
        abs(Color.blue(first) - Color.blue(second))
}
