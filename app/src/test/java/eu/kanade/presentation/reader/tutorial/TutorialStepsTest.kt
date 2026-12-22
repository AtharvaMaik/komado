package eu.kanade.presentation.reader.tutorial

import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.TappingInvertMode
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation
import eu.kanade.tachiyomi.ui.reader.viewer.navigation.DisabledNavigation
import eu.kanade.tachiyomi.ui.reader.viewer.navigation.EdgeNavigation
import eu.kanade.tachiyomi.ui.reader.viewer.navigation.KindlishNavigation
import eu.kanade.tachiyomi.ui.reader.viewer.navigation.LNavigation
import eu.kanade.tachiyomi.ui.reader.viewer.navigation.RightAndLeftNavigation
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.i18n.MR

class TutorialStepsTest {

    @Test
    fun `manga reads to the right and taps on the left`() {
        val steps = mangaTutorial(
            ReadingMode.RIGHT_TO_LEFT,
            RightAndLeftNavigation(TappingInvertMode.NONE, isReversed = true),
            longTap = true,
        )
        steps.map { it.gesture }.take(3) shouldBe
            listOf(TutorialGesture.SWIPE_RIGHT, TutorialGesture.TAP_LEFT, TutorialGesture.MENU_MIDDLE)
    }

    @Test
    fun `inverted taps swap sides`() {
        val steps = mangaTutorial(
            ReadingMode.RIGHT_TO_LEFT,
            RightAndLeftNavigation(TappingInvertMode.HORIZONTAL, isReversed = true),
            longTap = true,
        )
        steps.map { it.gesture } shouldContain TutorialGesture.TAP_RIGHT
    }

    @Test
    fun `a long strip scrolls and taps below`() {
        stripGestures(LNavigation(TappingInvertMode.NONE, isReversed = false)).take(3) shouldBe
            listOf(TutorialGesture.SWIPE_UP, TutorialGesture.TAP_LOWER, TutorialGesture.MENU_MIDDLE)
        stripGestures(LNavigation(TappingInvertMode.VERTICAL, isReversed = false)) shouldContain
            TutorialGesture.TAP_UPPER
    }

    @Test
    fun `either side moves on with edge taps`() {
        val steps = mangaTutorial(
            ReadingMode.LEFT_TO_RIGHT,
            EdgeNavigation(TappingInvertMode.NONE, isReversed = false),
            longTap = true,
        )
        steps.map { it.text } shouldContain MR.strings.tutorial_tap_sides
    }

    private fun stripGestures(navigation: ViewerNavigation) =
        mangaTutorial(ReadingMode.WEBTOON, navigation, longTap = true).map { it.gesture }

    @Test
    fun `leaves out taps when they don't turn pages`() {
        val gestures = mangaTutorial(
            ReadingMode.LEFT_TO_RIGHT,
            DisabledNavigation(TappingInvertMode.NONE, isReversed = false),
            longTap = true,
        ).map { it.gesture }
        gestures shouldNotContain TutorialGesture.TAP_LEFT
        gestures shouldNotContain TutorialGesture.TAP_RIGHT
        gestures shouldContain TutorialGesture.MENU_MIDDLE
    }

    @Test
    fun `points at the menu when the middle turns pages`() {
        stripGestures(KindlishNavigation(TappingInvertMode.NONE, isReversed = false)) shouldContain
            TutorialGesture.MENU_TOP
        stripGestures(KindlishNavigation(TappingInvertMode.VERTICAL, isReversed = false)) shouldContain
            TutorialGesture.MENU_BOTTOM
    }

    @Test
    fun `a book shows how it's read`() {
        bookTutorial(scrolls = true, rightToLeft = false, tapsTurn = true).first().gesture shouldBe
            TutorialGesture.SWIPE_UP
        bookTutorial(scrolls = false, rightToLeft = true, tapsTurn = true).first().gesture shouldBe
            TutorialGesture.SWIPE_RIGHT
    }
}
