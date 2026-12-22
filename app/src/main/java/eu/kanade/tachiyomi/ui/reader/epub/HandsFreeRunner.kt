package eu.kanade.tachiyomi.ui.reader.epub

import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.preferences.ReadingProgression
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Publication
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Scrolls the page or turns pages until cancelled, or until the end of the book.
 */
@OptIn(ExperimentalReadiumApi::class)
class HandsFreeRunner(
    private val navigator: EpubNavigatorFragment,
    private val publication: Publication,
    /** How far through its resource the scrolled page is, told now and then. */
    private val onScrolled: (Double) -> Unit,
) {
    suspend fun scroll(speed: () -> Int) {
        val accumulator = ScrollAccumulator()
        val density = navigator.resources.displayMetrics.density
        var last = frameTime()
        var sinceReport = Duration.ZERO
        var page: WebView? = null
        try {
            while (true) {
                val now = frameTime()
                val elapsed = now - last
                last = now
                val view = page?.takeIf { it.isShown && it.visibleArea() > 0 } ?: visiblePage()
                page = view ?: continue

                if (!view.canScrollVertically(1)) {
                    // Gives the last lines their time before moving on to the next part of the book
                    delay(END_OF_PART_PAUSE)
                    if (atLastResource()) return
                    // Pausing from here on is no longer in this part
                    report(view)
                    page = null
                    navigator.goForward(false)
                    delay(NEW_PART_PAUSE)
                    last = frameTime()
                    continue
                }
                val pixels = accumulator.step(elapsed, HandsFree.scrollDpPerSecond(speed()) * density)
                if (pixels > 0) view.scrollBy(0, pixels)

                sinceReport += elapsed
                if (sinceReport >= REPORT_INTERVAL) {
                    sinceReport = Duration.ZERO
                    report(view)
                }
            }
        } finally {
            page?.let(::report)
        }
    }

    suspend fun turnPages(speed: () -> Int, animated: () -> Boolean) {
        val timer = PageTimer()
        while (true) {
            delay(TICK)
            if (!timer.advance(TICK, HandsFree.pageTime(speed()))) continue
            val rightToLeft = navigator.overflow.value.readingProgression == ReadingProgression.RTL
            val onward = if (rightToLeft) -1 else 1
            if (atLastResource() && visiblePage()?.canScrollHorizontally(onward) != true) return
            navigator.goForward(animated())
        }
    }

    private fun report(page: WebView) {
        // The navigator's web views give it in pixels, unlike others
        val height = page.contentHeight
        if (height > 0) onScrolled((page.scrollY / height.toDouble()).coerceIn(0.0, 1.0))
    }

    private fun atLastResource(): Boolean {
        val last = publication.readingOrder.lastOrNull() ?: return true
        return navigator.currentLocator.value.href.toString() == last.href.toString()
    }

    /** The web view of the resource on screen, among those kept ready beside it. */
    private fun visiblePage(): WebView? {
        fun find(view: View): List<WebView> = when (view) {
            is WebView -> listOf(view)
            is ViewGroup -> (0 until view.childCount).flatMap { find(view.getChildAt(it)) }
            else -> emptyList()
        }
        return find(navigator.publicationView)
            .filter { it.visibleArea() > 0 }
            .maxByOrNull { it.visibleArea() }
    }

    private fun View.visibleArea(): Int {
        val visible = android.graphics.Rect()
        if (!getGlobalVisibleRect(visible)) return 0
        return visible.width() * visible.height()
    }

    private suspend fun frameTime(): Duration = suspendCancellableCoroutine { continuation ->
        val choreographer = Choreographer.getInstance()
        val callback = Choreographer.FrameCallback { continuation.resume(it.nanoseconds) }
        choreographer.postFrameCallback(callback)
        continuation.invokeOnCancellation { choreographer.removeFrameCallback(callback) }
    }

    private companion object {
        val TICK = 200.milliseconds
        val REPORT_INTERVAL = 3.seconds
        val END_OF_PART_PAUSE = 2.seconds
        val NEW_PART_PAUSE = 1.seconds
    }
}
