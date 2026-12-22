package eu.kanade.tachiyomi.ui.reader.epub

import android.graphics.Rect
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.viewpager.widget.ViewPager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.preferences.Axis
import org.readium.r2.navigator.preferences.ReadingProgression
import org.readium.r2.shared.ExperimentalReadiumApi
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

private val LOAD_TIMEOUT = 2.seconds
private val DRAW_TIMEOUT = 0.3.seconds

/** The web view of the chapter on screen, among those kept ready beside it. */
internal fun EpubNavigatorFragment.visiblePage(): WebView? = publicationView.webViews()
    .filter { it.visibleArea() > 0 }
    .maxByOrNull { it.visibleArea() }

/** Holds the chapters side by side. */
internal fun EpubNavigatorFragment.pager(): ViewPager? = publicationView.descendants().firstNotNullOfOrNull {
    it as? ViewPager
}

internal fun ViewPager.hasChapter(forward: Boolean): Boolean {
    val wanted = currentItem + if (forward) 1 else -1
    return wanted in 0 until (adapter?.count ?: 0)
}

@OptIn(ExperimentalReadiumApi::class)
internal val EpubNavigatorFragment.isRightToLeft: Boolean
    get() = overflow.value.readingProgression == ReadingProgression.RTL

@OptIn(ExperimentalReadiumApi::class)
internal val EpubNavigatorFragment.isScrolling: Boolean
    get() = overflow.value.scroll

/** Whether chapters scroll from top to bottom, which those written in columns of vertical text don't. */
@OptIn(ExperimentalReadiumApi::class)
internal val EpubNavigatorFragment.scrollsDown: Boolean
    get() = overflow.value.scroll && overflow.value.axis == Axis.VERTICAL

/** Whether there's a page to turn to before the book ends or begins. */
internal fun EpubNavigatorFragment.canTurn(forward: Boolean): Boolean {
    val direction = if (forward != isRightToLeft) 1 else -1
    return visiblePage()?.canScrollHorizontally(direction) == true || pager()?.hasChapter(forward) == true
}

internal fun EpubNavigatorFragment.turn(forward: Boolean, animated: Boolean) {
    if (forward) goForward(animated) else goBackward(animated)
}

internal fun View.webViews(): Sequence<WebView> = descendants().filterIsInstance<WebView>()

internal fun View.isInside(ancestor: View): Boolean = generateSequence<Any>(this) { (it as? View)?.parent }
    .any { it === ancestor }

private fun View.descendants(): Sequence<View> = sequence {
    yield(this@descendants)
    if (this@descendants is ViewGroup) {
        for (index in 0 until childCount) yieldAll(getChildAt(index).descendants())
    }
}

private fun View.visibleArea(): Int {
    val visible = Rect()
    if (!getGlobalVisibleRect(visible)) return 0
    return visible.width() * visible.height()
}

/** The navigator hides a chapter until it has loaded. Returns whether it did in time. */
@IgnorableReturnValue
internal suspend fun WebView.awaitLoaded(): Boolean {
    if (isShown) return true
    withTimeoutOrNull(LOAD_TIMEOUT) { while (!isShown) awaitFrame() }
    // It only knows how far it scrolls from then on
    awaitDrawn()
    return isShown
}

/** Waits until what the web view shows now has been drawn, though never for long. */
internal suspend fun WebView.awaitDrawn() {
    val _ = withTimeoutOrNull(DRAW_TIMEOUT) {
        suspendCancellableCoroutine { continuation ->
            val callback = object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
            postVisualStateCallback(0, callback)
        }
    }
}

/** Returns the time of the next frame. */
@IgnorableReturnValue
internal suspend fun awaitFrame(): Duration = suspendCancellableCoroutine { continuation ->
    val choreographer = Choreographer.getInstance()
    val callback = Choreographer.FrameCallback { continuation.resume(it.nanoseconds) }
    choreographer.postFrameCallback(callback)
    continuation.invokeOnCancellation { choreographer.removeFrameCallback(callback) }
}
