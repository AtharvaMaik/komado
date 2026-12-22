package eu.kanade.tachiyomi.ui.reader.epub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation

/**
 * Draws a page on its way over the book, from pictures of the pages. It takes no touches, and is gone between turns.
 */
class PageTurnView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val shadePaint = Paint()
    private val vertices = FloatArray((MESH_COLUMNS + 1) * 4)

    private var turn = PageTurn.NONE
    private var forward = true
    private var rightToLeft = false
    private var pageColor = 0
    private var leaving: Bitmap? = null
    private var arriving: Bitmap? = null

    /** How far the turn is, from 0 to 1. */
    var progress = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    init {
        visibility = GONE
    }

    /** Covers the book with the page being [leaving], which looks no different from the book itself. */
    fun start(turn: PageTurn, forward: Boolean, rightToLeft: Boolean, pageColor: Int, leaving: Bitmap) {
        this.turn = turn
        this.forward = forward
        this.rightToLeft = rightToLeft
        this.pageColor = pageColor
        this.leaving = leaving
        arriving = null
        progress = 0f
        visibility = VISIBLE
    }

    /** Going back, the page before is the one that moves. */
    fun setArriving(picture: Bitmap) {
        arriving = picture
        invalidate()
    }

    fun end() {
        visibility = GONE
        leaving = null
        arriving = null
    }

    override fun onDraw(canvas: Canvas) {
        val leaving = leaving ?: return
        if (turn == PageTurn.FADE) {
            picturePaint.alpha = ((1 - progress) * 255).toInt()
            canvas.drawBitmap(leaving, 0f, 0f, picturePaint)
            picturePaint.alpha = 255
            return
        }
        if (forward) {
            drawSheet(canvas, leaving, progress)
        } else {
            canvas.drawBitmap(leaving, 0f, 0f, picturePaint)
            arriving?.let { drawSheet(canvas, it, 1 - progress) }
        }
    }

    /** Draws the page that moves, [turned] of the way off the book. */
    private fun drawSheet(canvas: Canvas, picture: Bitmap, turned: Float) {
        when {
            turned <= 0f -> canvas.drawBitmap(picture, 0f, 0f, picturePaint)
            turned >= 1f -> Unit
            turn == PageTurn.CURL -> drawCurl(canvas, picture, turned)
            else -> drawCover(canvas, picture, turned)
        }
    }

    private fun drawCover(canvas: Canvas, picture: Bitmap, turned: Float) {
        val edge = width * (1 - turned)
        val offset = if (rightToLeft) width * turned else -width * turned
        canvas.withTranslation(x = offset) { drawBitmap(picture, 0f, 0f, picturePaint) }
        drawShade(canvas, edge, edge + SHADOW_DP * density, SHADOW, 0)
    }

    private fun drawCurl(canvas: Canvas, picture: Bitmap, turned: Float) {
        val curl = PageCurl(width.toFloat(), width * CURL_RADIUS)
        val fold = curl.foldAt(turned)
        val reach = curl.reach(fold)
        val edge = curl.edge(fold)
        val hasBack = curl.showsBack(width.toFloat(), fold)

        // The page under it, darkened next to the paper that stands up from it
        drawShade(canvas, reach, reach + CURL_SHADOW_DP * density, SHADOW, 0)

        canvas.drawBitmapMesh(picture, MESH_COLUMNS, 1, bend(curl, fold, back = false), 0, null, 0, picturePaint)
        drawShade(canvas, fold, reach, 0, FRONT_SHADE)
        if (!hasBack) return

        // The back of the paper, with the print showing through
        drawShade(canvas, edge - SHADOW_DP * density, edge, 0, SHADOW)
        canvas.withClip(minOf(at(edge), at(reach)), 0f, maxOf(at(edge), at(reach)), height.toFloat()) {
            drawBitmapMesh(picture, MESH_COLUMNS, 1, bend(curl, fold, back = true), 0, null, 0, picturePaint)
        }
        val paper = pageColor and 0xFFFFFF or (BACK_OPACITY shl 24)
        drawShade(canvas, edge, reach, paper, paper)
        drawShade(canvas, fold, reach, 0, BACK_SHADE)
    }

    /**
     * The corners of the columns the picture is cut into. The columns of the side not asked for are squeezed to
     * nothing, as the two sides are drawn one over the other.
     */
    private fun bend(curl: PageCurl, fold: Float, back: Boolean): FloatArray {
        val turning = fold + Math.PI.toFloat() / 2 * curl.radius
        for (column in 0..MESH_COLUMNS) {
            val x = at(width * column / MESH_COLUMNS.toFloat())
            val kept = if (back) maxOf(x, turning) else minOf(x, turning)
            val bent = at(curl.bend(kept, fold))
            val bottom = (MESH_COLUMNS + 1 + column) * 2
            vertices[column * 2] = bent
            vertices[column * 2 + 1] = 0f
            vertices[bottom] = bent
            vertices[bottom + 1] = height.toFloat()
        }
        return vertices
    }

    /** Fades between two colours over the full height, between two distances from the spine. */
    private fun drawShade(canvas: Canvas, from: Float, to: Float, fromColor: Int, toColor: Int) {
        if (to - from < 1f) return
        val start = at(from)
        val end = at(to)
        shadePaint.shader = LinearGradient(start, 0f, end, 0f, fromColor, toColor, Shader.TileMode.CLAMP)
        canvas.drawRect(minOf(start, end), 0f, maxOf(start, end), height.toFloat(), shadePaint)
    }

    /** Turns a distance from the spine into a place on the screen, and back. */
    private fun at(distance: Float) = if (rightToLeft) width - distance else distance

    private companion object {
        const val MESH_COLUMNS = 64
        const val CURL_RADIUS = 0.09f
        const val SHADOW_DP = 14f
        const val CURL_SHADOW_DP = 28f
        const val BACK_OPACITY = 0xD8
        const val SHADOW = 0x50000000
        const val FRONT_SHADE = 0x38000000
        const val BACK_SHADE = 0x30000000
    }
}
