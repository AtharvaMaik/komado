package eu.kanade.tachiyomi.ui.reader.epub

import android.graphics.Rect
import android.webkit.WebView
import kotlinx.coroutines.delay
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.publication.Publication
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Scrolls the page or turns pages until cancelled, or until the end of the book.
 */
class HandsFreeRunner(
    private val navigator: EpubNavigatorFragment,
    private val publication: Publication,
    /** Turns to the next page, or into the next chapter from the end of one. */
    private val turnPage: suspend () -> Unit,
    /** How far through its resource the scrolled page is, told now and then. */
    private val onScrolled: (Double) -> Unit,
) {
    suspend fun scroll(speed: () -> Int) {
        val accumulator = ScrollAccumulator()
        val density = navigator.resources.displayMetrics.density
        var last = awaitFrame()
        var sinceReport = Duration.ZERO
        var page: WebView? = null
        val visible = Rect()
        try {
            while (true) {
                val now = awaitFrame()
                val elapsed = now - last
                last = now
                val view = page?.takeIf { it.isShown && it.getGlobalVisibleRect(visible) } ?: navigator.visiblePage()
                // One still loading can't scroll, which would look like its end
                page = view?.takeIf { it.isShown } ?: continue

                if (!view.canScrollVertically(1)) {
                    // Gives the last lines their time before moving on to the next part of the book
                    delay(END_OF_PART_PAUSE)
                    if (atLastResource()) return
                    // Pausing from here on is no longer in this part
                    report(view)
                    page = null
                    turnPage()
                    // The navigator only says it's in the new part once that stays still for a moment
                    navigator.visiblePage()?.awaitLoaded()
                    delay(NEW_PART_PAUSE)
                    last = awaitFrame()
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

    suspend fun turnPages(speed: () -> Int) {
        val timer = PageTimer()
        while (true) {
            delay(TICK)
            if (!timer.advance(TICK, HandsFree.pageTime(speed()))) continue
            if (!navigator.canTurn(forward = true)) return
            turnPage()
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

    private companion object {
        val TICK = 200.milliseconds
        val REPORT_INTERVAL = 3.seconds
        val END_OF_PART_PAUSE = 2.seconds
        val NEW_PART_PAUSE = 1.seconds
    }
}
