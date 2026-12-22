package eu.kanade.presentation.reader.tutorial

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/**
 * Shows how to read, one thing at a time, over the page it's about. [onDone] is called once it's finished or skipped.
 */
@Composable
fun ReaderTutorial(steps: List<TutorialStep>, onDone: () -> Unit) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    // The steps can become fewer while it's open, as when the reading mode changes
    val current = index.coerceAtMost(steps.lastIndex)
    val step = steps.getOrNull(current) ?: return

    BackHandler { if (current > 0) index = current - 1 else onDone() }

    // Keeps keys away from the page behind it
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .background(Color.Black.copy(alpha = 0.6f))
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } }
            .safeDrawingPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        val drawingHeight = (maxHeight * 0.35f).coerceIn(80.dp, 180.dp)
        Surface(
            modifier = Modifier.widthIn(max = 380.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedContent(
                    targetState = step,
                    modifier = Modifier.weight(1f, fill = false),
                    label = "tutorialStep",
                ) { shown ->
                    StepContent(shown, drawingHeight, Modifier.verticalScroll(rememberScrollState()))
                }
                Spacer(modifier = Modifier.height(16.dp))
                StepDots(count = steps.size, current = current)
                Spacer(modifier = Modifier.height(12.dp))
                val isLast = current == steps.lastIndex
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isLast) {
                        Spacer(modifier = Modifier)
                    } else {
                        TextButton(onClick = onDone) { Text(stringResource(MR.strings.tutorial_skip)) }
                    }
                    Button(onClick = { if (isLast) onDone() else index = current + 1 }) {
                        Text(stringResource(if (isLast) MR.strings.tutorial_start else MR.strings.tutorial_next))
                    }
                }
            }
        }
    }
}

@Composable
private fun StepContent(step: TutorialStep, drawingHeight: Dp, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        TutorialDrawing(step.gesture, Modifier.fillMaxWidth().height(drawingHeight).clearAndSetSemantics { })
        Text(
            text = stringResource(step.title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = 16.dp)
                .semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
        )
        Text(
            text = stringResource(step.text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun StepDots(count: Int, current: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { index ->
            val scheme = MaterialTheme.colorScheme
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(if (index == current) scheme.primary else scheme.outlineVariant, CircleShape),
            )
        }
    }
}
