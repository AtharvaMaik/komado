package eu.kanade.presentation.reader.book

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.reader.tutorial.ReaderTutorial
import eu.kanade.presentation.reader.tutorial.bookTutorial
import eu.kanade.tachiyomi.ui.reader.epub.BookReaderActions
import eu.kanade.tachiyomi.ui.reader.epub.CornerNumber
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderPreferences
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderViewModel
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderViewModel.Panel
import eu.kanade.tachiyomi.ui.reader.epub.TapZones
import tachiyomi.presentation.core.util.collectAsState
import kotlin.math.roundToInt

private val cardOrigin = TransformOrigin(1f, 1f)

/** The height the floating bar at the bottom takes with its margin. */
private val BottomBarSpace = 68.dp

/**
 * Everything drawn over the book: the corner number and its card, the menus and the panels. Only those take touches,
 * the rest of the screen is the page's.
 */
@Composable
fun BookReaderOverlay(
    state: EpubReaderViewModel.State,
    preferences: EpubReaderPreferences,
    zenless: Boolean,
    actions: BookReaderActions,
) {
    val colors = rememberBookColors(preferences)
    val cornerNumber by preferences.cornerNumber.collectAsState()
    val panel = state.panel
    val search = state.search
    val matchIndex = search?.openedIndex?.takeIf { panel == null && state.selection == null }
    val pageInFront = panel == null && state.selection == null && state.editingId == null
    val menuShown = state.menuVisible && pageInFront
    val readAloud = state.readAloud
    val handsFree = state.handsFree
    // Paused scrolling or page turning keeps its controls up, to carry on from
    val pausedHandsFree = handsFree?.takeIf { !it.running && pageInFront && matchIndex == null }
    val scrolls by preferences.scroll.collectAsState()
    val bottomBarShown = menuShown && handsFree == null

    BackHandler(
        enabled = !pageInFront || state.cardOpen || state.recap != null || search?.openedIndex != null,
    ) { val _ = actions.dismiss() }

    BookTheme(colors) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (panel == null) {
                RulerBand(state, preferences, Color(colors.text))
            }

            val bottomInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
            Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(bottomInsets)) {
                val barShown = menuShown || matchIndex != null || pausedHandsFree != null
                val bottomSpace = if (barShown) BottomBarSpace else 0.dp

                val numberWanted = cornerNumber != CornerNumber.OFF && !zenless
                AnimatedVisibility(
                    visible = pageInFront && !state.cardOpen && (menuShown || numberWanted) && state.positionCount > 0,
                    enter = fadeIn(barFadeSpec),
                    exit = fadeOut(barFadeSpec),
                    modifier = Modifier.align(Alignment.BottomEnd),
                ) {
                    CornerProgress(
                        state = state,
                        content = cornerNumber,
                        color = Color(colors.text),
                        onClick = actions::openCard,
                        modifier = Modifier.padding(bottom = bottomSpace),
                        backing = if (bottomSpace > 0.dp) Color(colors.page) else Color.Transparent,
                    )
                }

                AnimatedVisibility(
                    visible = state.cardOpen && pageInFront,
                    enter = scaleIn(cardSpring, initialScale = 0.4f, transformOrigin = cardOrigin) +
                        fadeIn(barFadeSpec),
                    exit = scaleOut(cardSpring, targetScale = 0.4f, transformOrigin = cardOrigin) +
                        fadeOut(barFadeSpec),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                ) {
                    ProgressCard(state, actions, Modifier.padding(bottom = bottomSpace))
                }

                AnimatedVisibility(
                    visible = bottomBarShown && !state.cardOpen && matchIndex == null,
                    enter = slideInVertically(barSlideSpec) { it } + fadeIn(barFadeSpec),
                    exit = slideOutVertically(barSlideSpec) { it } + fadeOut(barFadeSpec),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    if (readAloud != null) {
                        ReadAloudPill(readAloud, actions, Modifier.padding(bottom = 12.dp))
                    } else {
                        BookBottomBar(actions, Modifier.padding(bottom = 12.dp))
                    }
                }

                if (pausedHandsFree != null && !state.cardOpen) {
                    HandsFreePill(
                        handsFree = pausedHandsFree,
                        actions = actions,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                    )
                }

                if (search != null && matchIndex != null && !state.cardOpen) {
                    SearchStepper(
                        search = search,
                        index = matchIndex,
                        actions = actions,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                    )
                }

                val nextBook = state.nextBook
                if (nextBook != null && state.atEnd && pageInFront && !state.cardOpen && matchIndex == null) {
                    NextBookPill(
                        title = nextBook.name,
                        onClick = { actions.openBook(nextBook.id) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .offset { IntOffset(0, -(bottomSpace.toPx() + 48.dp.toPx()).roundToInt()) },
                    )
                }
            }

            state.recap?.takeIf { pageInFront }?.let { recap ->
                RecapCard(
                    recap = recap,
                    onContinue = { val _ = actions.dismiss() },
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }

            AnimatedVisibility(
                visible = menuShown,
                enter = slideInVertically(barSlideSpec) { -it } + fadeIn(barFadeSpec),
                exit = slideOutVertically(barSlideSpec) { -it } + fadeOut(barFadeSpec),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                BookTopBar(state, actions, scrolls)
            }

            ReaderPanel(
                visible = panel == Panel.APPEARANCE,
                onDismiss = actions::closePanel,
                heightFraction = 0.54f,
                scrim = false,
            ) {
                AppearancePanel(preferences, state.customFonts)
            }
            ReaderPanel(
                visible = panel == Panel.CONTENTS,
                onDismiss = actions::closePanel,
                heightFraction = 0.85f,
                scrim = true,
            ) {
                ContentsPanel(state, actions)
            }
            ReaderPanel(
                visible = panel == Panel.HIGHLIGHTS,
                onDismiss = actions::closePanel,
                heightFraction = 0.85f,
                scrim = true,
            ) {
                HighlightsPanel(state, actions)
            }
            ReaderPanel(
                visible = panel == Panel.SEARCH,
                onDismiss = actions::closePanel,
                heightFraction = 1f,
                scrim = true,
            ) {
                SearchPanel(state.search, actions)
            }

            AnnotationOverlays(state, preferences, actions)

            state.brightnessShown?.let {
                BrightnessLevel(it, Modifier.align(Alignment.Center))
            }

            val tutorialSeen by preferences.tutorialSeen.collectAsState()
            if (!tutorialSeen && state.publication != null) {
                BookTutorial(state, preferences, tapsTurn = !scrolls)
            }
        }
    }
}

@Composable
private fun BookTutorial(state: EpubReaderViewModel.State, preferences: EpubReaderPreferences, tapsTurn: Boolean) {
    val tapZones by preferences.tapZones.collectAsState()
    ReaderTutorial(
        steps = bookTutorial(state.scrollsDown, state.rightToLeft, tapsTurn && tapZones == TapZones.EDGES),
        onDone = { preferences.tutorialSeen.set(true) },
    )
}

private val cardSpring = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.85f, stiffness = 400f)
