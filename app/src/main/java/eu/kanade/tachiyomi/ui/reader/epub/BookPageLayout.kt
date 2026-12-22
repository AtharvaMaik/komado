package eu.kanade.tachiyomi.ui.reader.epub

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BlendMode
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.abs

/**
 * Holds the page. It only watches touches, except for drags along the left edge that change the brightness and those
 * that pull a page. Touches that land on the menus never get here.
 */
@SuppressLint("ViewConstructor")
class BookPageLayout(
    context: Context,
    private val onTouchPage: () -> Unit,
    private val edgeDrag: EdgeDrag,
    private val pageDrag: () -> PageDrag,
) : FrameLayout(context) {

    interface EdgeDrag {
        fun isEnabled(): Boolean
        fun onStart()

        /** [fraction] is how far up the finger is from where it began, as a part of the page's height. */
        fun onDrag(fraction: Float)
        fun onEnd()
    }

    interface PageDrag {
        /** Returns whether it takes the rest of this touch, so the page doesn't get it. */
        fun onTouch(event: MotionEvent): Boolean
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val zoneWidth = EDGE_ZONE_DP * resources.displayMetrics.density
    private var startX = 0f
    private var startY = 0f
    private var watching = false
    private var dragging = false

    /** Whether a drag took this touch over, so the page doesn't get the rest of it. */
    private var taken = false

    /** Sees every touch, also those the web view asks not to have intercepted. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val isMove = event.actionMasked == MotionEvent.ACTION_MOVE
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            onTouchPage()
            taken = false
        }
        // A drag along the edge changes the brightness first, until it turns out to be something else
        val dragged = dragEdge(event) || (!(watching && isMove) && pageDrag().onTouch(event))
        if (taken) return true
        if (!dragged) return super.dispatchTouchEvent(event)
        taken = true
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        return true
    }

    /** Returns whether the touch is changing the brightness. */
    private fun dragEdge(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
                dragging = false
                // The very edge is left to the system's back gesture
                val edge = ViewCompat.getRootWindowInsets(this)
                    ?.getInsets(WindowInsetsCompat.Type.systemGestures())
                    ?.left
                    ?: 0
                watching = edgeDrag.isEnabled() && event.x >= edge && event.x <= edge + zoneWidth
            }
            MotionEvent.ACTION_POINTER_DOWN -> watching = false
            MotionEvent.ACTION_MOVE -> when {
                dragging -> edgeDrag.onDrag((startY - event.y) / height.coerceAtLeast(1))
                watching -> watchEdge(event)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                edgeDrag.onEnd()
            }
        }
        return dragging
    }

    private fun watchEdge(event: MotionEvent) {
        val across = abs(event.x - startX)
        val along = abs(event.y - startY)
        // A finger held still is selecting text
        val held = event.eventTime - event.downTime >= ViewConfiguration.getLongPressTimeout()
        if (held || across > touchSlop) {
            watching = false
        } else if (along > touchSlop) {
            watching = false
            dragging = true
            startY = event.y
            edgeDrag.onStart()
        }
    }

    private companion object {
        const val EDGE_ZONE_DP = 40f
    }
}

/**
 * Warms everything under this view by [percent], by taking blue and some green out of it, which leaves black black.
 * It takes no touches.
 */
fun View.setWarmth(percent: Int) {
    if (percent <= 0) {
        visibility = View.GONE
        return
    }
    visibility = View.VISIBLE
    val strength = percent.coerceAtMost(100) / 100f * MAX_WARMTH
    fun channel(warmest: Int) = (255 - (255 - warmest) * strength).toInt()
    setBackgroundColor(Color.rgb(255, channel(WARM_GREEN), channel(WARM_BLUE)))
    val paint = Paint().apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.MODULATE
        } else {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
        }
    }
    setLayerType(View.LAYER_TYPE_HARDWARE, paint)
}

private const val MAX_WARMTH = 0.8f
private const val WARM_GREEN = 160
private const val WARM_BLUE = 70
