package eu.kanade.tachiyomi.ui.reader.epub

import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.MR
import kotlin.math.PI
import kotlin.math.sin

/** How a page makes way for the next one. */
enum class PageTurn(val titleRes: StringResource) {
    /** The pages lie side by side, moved by the web view itself. */
    SLIDE(MR.strings.book_animation_slide),

    /** The page is pulled off the one under it. */
    COVER(MR.strings.book_animation_cover),

    /** The page bends over like paper. */
    CURL(MR.strings.book_animation_curl),
    FADE(MR.strings.book_animation_fade),
    NONE(MR.strings.book_animation_none),
    ;

    /** Whether it's drawn by [PageTurnView] over the page, instead of by the web view. */
    val isDrawn: Boolean get() = this == COVER || this == CURL || this == FADE
}

/**
 * Whether a drag that ends [fraction] of the way there turns the page. [velocity] is the finger's in the direction of
 * the turn, and a flick faster than [flick] decides by itself.
 */
fun turnsPage(fraction: Float, velocity: Float, flick: Float): Boolean = when {
    velocity >= flick -> true
    velocity <= -flick -> false
    else -> fraction >= TURN_FRACTION
}

private const val TURN_FRACTION = 0.3f

/**
 * A page [width] wide that bends around a cylinder of [radius] standing at the fold. Everything is measured from the
 * spine, so it holds for books read in either direction.
 */
class PageCurl(private val width: Float, val radius: Float) {

    /** Where the fold is when the page is [progress] of the way over, from the outer edge to off the screen. */
    fun foldAt(progress: Float): Float = width + (-radius - width) * progress

    /** Where the point of the page at [x] ends up. */
    fun bend(x: Float, fold: Float): Float {
        val beyond = x - fold
        val halfTurn = PI.toFloat() * radius
        return when {
            beyond <= 0f -> x
            beyond < halfTurn -> fold + radius * sin(beyond / radius)
            else -> fold - (beyond - halfTurn)
        }
    }

    /** Whether the point of the page at [x] has turned far enough to show the back of the paper. */
    fun showsBack(x: Float, fold: Float): Boolean = x - fold > PI.toFloat() / 2 * radius

    /** Where the outer edge of the page ends up. */
    fun edge(fold: Float): Float = bend(width, fold)

    /** How far out the bent page reaches, past which the page under it shows. */
    fun reach(fold: Float): Float = if (showsBack(width, fold)) fold + radius else edge(fold)
}
