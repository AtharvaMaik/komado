package eu.kanade.tachiyomi.ui.reader.epub

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.webkit.WebView
import androidx.core.graphics.createBitmap
import androidx.viewpager.widget.ViewPager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Turns the pages of the book, by itself or along with a finger.
 *
 * In pages it draws the animations the navigator doesn't have, over the navigator turning without one. While scrolling
 * it moves on a screen at a time, and carries on into the next chapter, which the navigator keeps apart.
 */
class PageTurner(
    /** Holds the navigator, and is what the pictures of the pages are taken of. */
    private val page: View,
    private val turnView: PageTurnView,
    private val scope: CoroutineScope,
    private val preferences: EpubReaderPreferences,
    private val navigator: () -> EpubNavigatorFragment?,
    private val isSelecting: () -> Boolean,
    /** Told once a dragged page is let go of to be turned. */
    private val onDecided: () -> Unit,
) : BookPageLayout.PageDrag {

    private val undecided = MutableStateFlow(false)

    /** Whether a finger holds a page that may still fall back, so the one under it isn't read yet. */
    val isUndecided: StateFlow<Boolean> = undecided.asStateFlow()

    private val turning = Mutex()

    val isTurning: Boolean
        get() = turning.isLocked

    /** The turns that wait for the one going on, which then hurries up. */
    private var waiting = 0
    private var animator: ValueAnimator? = null

    private val pictures = arrayOfNulls<Bitmap>(2)

    /** Turns to the next or previous page, or a screen further along when scrolling. */
    fun turn(forward: Boolean) {
        scope.launch { turnAndWait(forward) }
    }

    suspend fun turnAndWait(forward: Boolean) = inTurn {
        val navigator = navigator() ?: return@inTurn
        val turn = preferences.pageTurn.get()
        when {
            navigator.scrollsDown -> scrollScreen(navigator, forward, animated = turn != PageTurn.NONE)
            navigator.isScrolling || !turn.isDrawn -> navigator.turn(forward, animated = turn != PageTurn.NONE)
            navigator.canTurn(forward) -> drawTurn(navigator, turn, forward, drag = null)
        }
    }

    /** Lets go of the pictures, which take up as much memory as the screen each. */
    fun releasePictures() = pictures.fill(null)

    private suspend fun inTurn(block: suspend () -> Unit) {
        waiting++
        animator?.end()
        try {
            turning.lock()
        } finally {
            waiting--
        }
        try {
            block()
        } finally {
            turning.unlock()
        }
    }

    private suspend fun drawTurn(navigator: EpubNavigatorFragment, turn: PageTurn, forward: Boolean, drag: Drag?) {
        val leaving = takePicture(0)
        if (leaving == null) {
            navigator.turn(forward, animated = false)
            return
        }
        try {
            turnView.start(turn, forward, navigator.isRightToLeft, pageColor(), leaving)
            undecided.value = drag != null
            if (!turnUnderneath(navigator, forward)) return
            if (!forward && turn != PageTurn.FADE) takePicture(1)?.let(turnView::setArriving)

            val through = drag == null || follow(drag) { turnView.progress = it / page.width }
            if (drag != null && through) {
                undecided.value = false
                onDecided()
            }
            animate(turnView.progress, if (through) 1f else 0f, turn.duration) { turnView.progress = it }
            if (!through) turnUnderneath(navigator, !forward)
        } finally {
            undecided.value = false
            turnView.end()
        }
    }

    /** Turns the page without an animation, waiting until it shows. Returns whether it did. */
    @IgnorableReturnValue
    private suspend fun turnUnderneath(navigator: EpubNavigatorFragment, forward: Boolean): Boolean {
        val before = navigator.visiblePage()
        val beforeX = before?.scrollX
        navigator.turn(forward, animated = false)
        val after = withTimeoutOrNull(TURN_TIMEOUT) {
            var now = navigator.visiblePage()
            while (now == null || (now === before && now.scrollX == beforeX)) {
                awaitFrame()
                now = navigator.visiblePage()
            }
            now
        } ?: return false
        after.awaitLoaded()
        after.awaitDrawn()
        awaitFrame()
        return true
    }

    private fun takePicture(index: Int): Bitmap? {
        if (page.width <= 0 || page.height <= 0) return null
        val picture = pictures[index]?.takeIf { it.width == page.width && it.height == page.height }
            ?: createBitmap(page.width, page.height).also { pictures[index] = it }
        picture.eraseColor(pageColor())
        page.draw(Canvas(picture))
        return picture
    }

    private fun pageColor() = preferences.colors(preferences.isNightMode()).page

    private suspend fun scrollScreen(navigator: EpubNavigatorFragment, forward: Boolean, animated: Boolean) {
        val view = navigator.visiblePage() ?: return
        // It can't scroll until then, which would look like its end
        if (!view.awaitLoaded()) return
        val direction = if (forward) 1 else -1
        if (!view.canScrollVertically(direction)) {
            val seam = Seam.between(navigator, forward) ?: return
            crossSeam(seam, drag = null, animated)
            return
        }
        val distance = (view.height * SCREEN_STEP).roundToInt() * direction
        var scrolled = 0
        animate(0f, 1f, if (animated) SCROLL_TIME else Duration.ZERO) {
            val target = (distance * it).roundToInt()
            view.scrollBy(0, target - scrolled)
            scrolled = target
        }
    }

    private suspend fun crossSeam(seam: Seam, drag: Drag?, animated: Boolean = true) {
        val height = seam.height
        try {
            seam.prepare()
            var moved = 0f
            fun move(to: Float) {
                moved = to
                seam.move(to)
            }
            val through = drag == null || follow(drag) { move(it) }
            val duration = if (animated) SCROLL_TIME else Duration.ZERO
            animate(moved, if (through) height else 0f, duration) { move(it) }
            if (through) seam.cross()
        } finally {
            seam.release()
        }
    }

    /**
     * Where one chapter ends and another begins. The navigator puts chapters side by side, so the other one is held
     * above or below the one on screen while the two are pushed past each other.
     */
    private class Seam(
        private val pager: ViewPager,
        private val current: View,
        private val other: View?,
        private val otherPage: WebView?,
        private val forward: Boolean,
    ) {
        val height = pager.height.toFloat()

        fun prepare() {
            // It can have been left anywhere
            val place = if (forward) "0" else "document.scrollingElement.scrollHeight"
            otherPage?.evaluateJavascript("window.scrollTo(0, $place);", null)
            move(0f)
        }

        fun move(distance: Float) {
            val direction = if (forward) 1 else -1
            current.translationY = -distance * direction
            if (other == null) return
            other.translationX = (current.left - other.left).toFloat()
            other.translationY = (height - distance) * direction
        }

        fun cross() {
            pager.setCurrentItem(pager.currentItem + if (forward) 1 else -1, false)
        }

        fun release() {
            listOfNotNull(current, other).forEach {
                it.translationX = 0f
                it.translationY = 0f
            }
        }

        companion object {
            /** Returns null at either end of the book. */
            fun between(navigator: EpubNavigatorFragment, forward: Boolean): Seam? {
                val pager = navigator.pager() ?: return null
                if (!pager.hasChapter(forward)) return null
                val page = navigator.visiblePage() ?: return null
                val children = (0 until pager.childCount).map(pager::getChildAt)
                val current = children.find { page.isInside(it) } ?: return null
                val step = if (forward != navigator.isRightToLeft) pager.width else -pager.width
                val other = children.find { it.left == current.left + step }
                return Seam(pager, current, other, other?.webViews()?.firstOrNull(), forward)
            }
        }
    }

    /** A finger pulling a page. [distance] is how far it is in the direction of the turn. */
    private class Drag(val forward: Boolean, val vertical: Boolean) {
        var distance = 0f
        var onMove: ((Float) -> Unit)? = null

        /** Whether the finger was lifted in a way that turns the page. */
        val lifted = CompletableDeferred<Boolean>()
    }

    private val touchSlop = ViewConfiguration.get(page.context).scaledTouchSlop
    private val flick = FLICK_DP * page.resources.displayMetrics.density
    private var startX = 0f
    private var startY = 0f

    /** Where the finger was when it began to pull, so the page doesn't jump to it. */
    private var pullStart = 0f

    /** Whether this touch can still become a drag. */
    private var watching = false

    /** Whether the finger left where it came down, so it isn't selecting text. */
    private var moved = false
    private var drag: Drag? = null
    private var velocity: VelocityTracker? = null

    override fun onTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animator?.end()
                startX = event.x
                startY = event.y
                watching = true
                moved = false
                velocity?.recycle()
                velocity = VelocityTracker.obtain()
            }
            // Two fingers zoom
            MotionEvent.ACTION_POINTER_DOWN -> watching = false
        }
        velocity?.addMovement(event)

        val drag = drag
        if (drag == null) {
            if (event.actionMasked == MotionEvent.ACTION_MOVE && watching) this.drag = startDrag(event)
            return this.drag != null
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                drag.distance = drag.pull(event)
                drag.onMove?.invoke(drag.distance)
            }
            MotionEvent.ACTION_UP -> lift(drag, event)
            // The rest of the drag would follow the other finger
            MotionEvent.ACTION_POINTER_UP -> if (event.actionIndex == 0) lift(drag, event)
            MotionEvent.ACTION_CANCEL -> lift(drag, event = null)
        }
        return true
    }

    private fun Drag.pull(event: MotionEvent): Float {
        val pulled = pullStart - if (vertical) event.y else event.x
        val rightToLeft = !vertical && navigator()?.isRightToLeft == true
        return if (forward != rightToLeft) pulled else -pulled
    }

    private fun lift(drag: Drag, event: MotionEvent?) {
        this.drag = null
        watching = false
        if (event == null) {
            drag.lifted.complete(false)
            return
        }
        drag.distance = drag.pull(event)
        val tracker = velocity
        tracker?.computeCurrentVelocity(1000)
        val finger = event.getPointerId(0)
        val speed = (if (drag.vertical) tracker?.getYVelocity(finger) else tracker?.getXVelocity(finger)) ?: 0f
        val rightToLeft = !drag.vertical && navigator()?.isRightToLeft == true
        val onward = if (drag.forward != rightToLeft) -speed else speed
        val length = if (drag.vertical) page.height else page.width
        drag.lifted.complete(turnsPage(drag.distance / length.coerceAtLeast(1), onward, flick))
    }

    /** Takes the touch over from the web view when it pulls a page this draws, or one chapter towards the next. */
    private fun startDrag(event: MotionEvent): Drag? {
        val navigator = navigator() ?: return null
        val across = event.x - startX
        val along = event.y - startY
        val held = !moved && event.eventTime - event.downTime >= ViewConfiguration.getLongPressTimeout()
        if (held || isSelecting()) {
            watching = false
            return null
        }
        moved = moved || maxOf(abs(across), abs(along)) > touchSlop
        if (!moved) return null
        return if (navigator.isScrolling) {
            startSeamDrag(navigator, event, across, along)
        } else {
            startPageDrag(navigator, event, across, along)
        }
    }

    private fun startPageDrag(
        navigator: EpubNavigatorFragment,
        event: MotionEvent,
        across: Float,
        along: Float,
    ): Drag? {
        watching = false
        val turn = preferences.pageTurn.get()
        if (!turn.isDrawn || abs(across) <= abs(along)) return null
        val forward = (across < 0) != navigator.isRightToLeft
        if (!navigator.canTurn(forward)) return null
        pullStart = event.x
        return Drag(forward, vertical = false).also { drag ->
            scope.launch {
                // A turn before this one can have reached the end of the book
                inTurn { if (navigator.canTurn(forward)) drawTurn(navigator, turn, forward, drag) }
            }
        }
    }

    private fun startSeamDrag(
        navigator: EpubNavigatorFragment,
        event: MotionEvent,
        across: Float,
        along: Float,
    ): Drag? {
        if (!navigator.scrollsDown || abs(across) > abs(along)) {
            watching = false
            return null
        }
        // Keeps watching, as the chapter can end further along the same drag
        val forward = along < 0
        val view = navigator.visiblePage()?.takeIf { it.isShown } ?: return null
        if (view.canScrollVertically(if (forward) 1 else -1)) return null
        if (navigator.pager()?.hasChapter(forward) != true) return null
        pullStart = event.y
        return Drag(forward, vertical = true).also { drag ->
            scope.launch {
                inTurn { Seam.between(navigator, forward)?.let { crossSeam(it, drag) } }
            }
        }
    }

    /** Hands [onMove] how far the finger pulled until it's lifted, and returns whether that turns the page. */
    private suspend fun follow(drag: Drag, onMove: (Float) -> Unit): Boolean {
        val follow = { distance: Float -> onMove(distance.coerceAtLeast(0f)) }
        follow(drag.distance)
        drag.onMove = follow
        return drag.lifted.await()
    }

    private suspend fun animate(from: Float, to: Float, duration: Duration, onChange: (Float) -> Unit) {
        if (waiting > 0 || duration == Duration.ZERO || from == to) {
            onChange(to)
            return
        }
        suspendCancellableCoroutine { continuation ->
            val animator = ValueAnimator.ofFloat(from, to)
            animator.duration = duration.inWholeMilliseconds
            animator.interpolator = DecelerateInterpolator()
            animator.addUpdateListener { onChange(it.animatedValue as Float) }
            animator.addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        this@PageTurner.animator = null
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                },
            )
            this.animator = animator
            continuation.invokeOnCancellation { animator.cancel() }
            animator.start()
        }
    }

    private val PageTurn.duration: Duration
        get() = when (this) {
            PageTurn.CURL -> 450.milliseconds
            PageTurn.COVER -> 300.milliseconds
            else -> 220.milliseconds
        }

    private companion object {
        /** How much of a screen goes by at once, leaving the last lines to pick up from. */
        const val SCREEN_STEP = 0.88f
        const val FLICK_DP = 400
        val SCROLL_TIME = 280.milliseconds
        val TURN_TIMEOUT = 0.7.seconds
    }
}
