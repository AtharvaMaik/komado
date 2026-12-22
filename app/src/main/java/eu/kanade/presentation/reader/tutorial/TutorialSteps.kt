package eu.kanade.presentation.reader.tutorial

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation.Action
import tachiyomi.i18n.MR

/** What the finger in the drawing of a step does. */
enum class TutorialGesture {
    SWIPE_LEFT,
    SWIPE_RIGHT,
    SWIPE_UP,
    TAP_LEFT,
    TAP_RIGHT,
    TAP_UPPER,
    TAP_LOWER,
    MENU_MIDDLE,
    MENU_TOP,
    MENU_BOTTOM,
    PINCH,
    HOLD,
    SETTINGS,
}

@Immutable
data class TutorialStep(val gesture: TutorialGesture, val title: StringResource, val text: StringResource)

/**
 * The steps for a manga or manhwa read in [readingMode], true to the tap zones it has. [longTap] is whether holding a
 * page opens its options.
 */
fun mangaTutorial(
    readingMode: ReadingMode,
    navigation: ViewerNavigation,
    longTap: Boolean,
): List<TutorialStep> = buildList {
    val turnTitle = MR.strings.tutorial_turn_title
    val turn = when (readingMode) {
        ReadingMode.WEBTOON, ReadingMode.CONTINUOUS_VERTICAL ->
            TutorialStep(TutorialGesture.SWIPE_UP, MR.strings.tutorial_scroll_title, MR.strings.tutorial_strip)
        ReadingMode.VERTICAL -> TutorialStep(TutorialGesture.SWIPE_UP, turnTitle, MR.strings.tutorial_vertical)
        ReadingMode.RIGHT_TO_LEFT ->
            TutorialStep(TutorialGesture.SWIPE_RIGHT, turnTitle, MR.strings.tutorial_right_to_left)
        else -> TutorialStep(TutorialGesture.SWIPE_LEFT, turnTitle, MR.strings.tutorial_left_to_right)
    }
    add(turn)

    tapStep(navigation)?.let(::add)
    add(menuStep(navigation))
    val zoom = if (longTap) MR.strings.tutorial_zoom_hold else MR.strings.tutorial_zoom
    add(TutorialStep(TutorialGesture.PINCH, MR.strings.tutorial_zoom_title, zoom))
    add(TutorialStep(TutorialGesture.SETTINGS, MR.strings.tutorial_settings_title, MR.strings.tutorial_settings))
}

private fun tapStep(navigation: ViewerNavigation): TutorialStep? {
    val above = navigation.getAction(Offset(0.5f, 0.1f))
    val below = navigation.getAction(Offset(0.5f, 0.9f))
    val left = navigation.getAction(Offset(0.1f, 0.5f))
    val right = navigation.getAction(Offset(0.9f, 0.5f))
    val (gesture, text) = when {
        above == Action.BACKWARD && below == Action.FORWARD ->
            TutorialGesture.TAP_LOWER to MR.strings.tutorial_tap_lower
        above == Action.FORWARD && below == Action.BACKWARD ->
            TutorialGesture.TAP_UPPER to MR.strings.tutorial_tap_upper
        left == Action.BACKWARD && right == Action.FORWARD ->
            TutorialGesture.TAP_RIGHT to MR.strings.tutorial_tap_right
        left == Action.FORWARD && right == Action.BACKWARD ->
            TutorialGesture.TAP_LEFT to MR.strings.tutorial_tap_left
        left == Action.FORWARD && right == Action.FORWARD ->
            TutorialGesture.TAP_RIGHT to MR.strings.tutorial_tap_sides
        else -> return null
    }
    return TutorialStep(gesture, MR.strings.tutorial_tap_title, text)
}

private fun menuStep(navigation: ViewerNavigation): TutorialStep {
    val (gesture, text) = when (Action.MENU) {
        navigation.getAction(Offset(0.5f, 0.5f)) -> TutorialGesture.MENU_MIDDLE to MR.strings.tutorial_menu_middle
        navigation.getAction(Offset(0.5f, 0.1f)) -> TutorialGesture.MENU_TOP to MR.strings.tutorial_menu_top
        else -> TutorialGesture.MENU_BOTTOM to MR.strings.tutorial_menu_bottom
    }
    return TutorialStep(gesture, MR.strings.tutorial_menu_title, text)
}

/**
 * The steps for a book. [scrolls] is whether it does so from top to bottom, and
 * [tapsTurn] whether tapping its edges turns pages.
 */
fun bookTutorial(scrolls: Boolean, rightToLeft: Boolean, tapsTurn: Boolean): List<TutorialStep> = buildList {
    if (scrolls) {
        add(TutorialStep(TutorialGesture.SWIPE_UP, MR.strings.tutorial_scroll_title, MR.strings.tutorial_book_scroll))
    } else {
        val swipe = if (rightToLeft) TutorialGesture.SWIPE_RIGHT else TutorialGesture.SWIPE_LEFT
        val text = if (tapsTurn) MR.strings.tutorial_book_turn else MR.strings.tutorial_book_swipe
        add(TutorialStep(swipe, MR.strings.tutorial_turn_title, text))
    }
    add(TutorialStep(TutorialGesture.MENU_MIDDLE, MR.strings.tutorial_menu_title, MR.strings.tutorial_book_menu))
    add(TutorialStep(TutorialGesture.HOLD, MR.strings.tutorial_book_mark_title, MR.strings.tutorial_book_mark))
    add(TutorialStep(TutorialGesture.SETTINGS, MR.strings.tutorial_book_look_title, MR.strings.tutorial_book_look))
}
