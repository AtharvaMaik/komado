package eu.kanade.presentation.reader.book

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import tachiyomi.presentation.core.components.material.PillSwitch

internal val TextStyle.tabular: TextStyle
    get() = copy(fontFeatureSettings = "tnum")

/** The space between a panel's content and its edges. */
internal val PanelInset = 20.dp

/** A filled bookmark, as the icon set only has the outlined one. */
internal val FilledBookmark: ImageVector by lazy {
    ImageVector.Builder(
        name = "FilledBookmark",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 960f,
        viewportHeight = 960f,
    )
        .addGroup(translationY = 960f)
        .addPath(
            pathData = PathParser().parsePathString(
                "m480-240-168 72q-40 17-76-6.5T200-241v-519q0-33 23.5-56.5T280-840h400q33 0 56.5 23.5" +
                    "T760-760v519q0 43-36 66.5t-76 6.5l-168-72Z",
            ).toNodes(),
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
        )
        .clearGroup()
        .build()
}

internal val Headphones: ImageVector by lazy {
    ImageVector.Builder(
        name = "Headphones",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString(
                "M12,3a9,9 0,0 0,-9 9v7a2,2 0,0 0,2 2h4v-8H5v-1a7,7 0,0 1,14 0v1h-4v8h4a2,2 0,0 0,2 -2v-7" +
                    "a9,9 0,0 0,-9 -9z",
            ).toNodes(),
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
        )
        .build()
}

/** A pill to pick one of a few values. */
@Composable
internal fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .padding(vertical = 4.dp)
            .height(36.dp)
            .clip(CircleShape)
            .background(if (selected) scheme.primaryContainer else scheme.surfaceContainerHighest)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) scheme.primary else scheme.onSurface,
        )
    }
}

/**
 * A surface floating over the page, set apart by a hairline and a soft shadow. Touches on it don't reach the page.
 */
@Composable
internal fun FloatingSurface(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.blockTouches(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 3.dp,
        content = content,
    )
}

/** Keeps touches that hit nothing else from falling through to the page underneath. */
internal fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false).consume()
    }
}

/**
 * A thin line with a small thumb. [onChange] follows the finger and [onFinish] takes the value it's lifted at.
 * [ticks] are fractions of the line to mark.
 */
@Composable
internal fun ThinSlider(
    fraction: Float,
    onChange: (Float) -> Unit,
    onFinish: (Float) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    ticks: List<Float> = emptyList(),
) {
    val currentOnChange by rememberUpdatedState(onChange)
    val currentOnFinish by rememberUpdatedState(onFinish)
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
    val activeColor = MaterialTheme.colorScheme.primary
    val tickColor = MaterialTheme.colorScheme.outline
    Canvas(
        modifier = modifier
            .height(40.dp)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                setProgress { target ->
                    currentOnFinish(target.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(Unit) {
                val inset = 7.dp.toPx()
                fun fractionAt(x: Float) = ((x - inset) / (size.width - inset * 2)).coerceIn(0f, 1f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var value = fractionAt(down.position.x)
                    // Only a sideways drag takes over, so the panel behind can still be scrolled
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (drag != null) {
                        value = fractionAt(drag.position.x)
                        currentOnChange(value)
                        horizontalDrag(drag.id) { change ->
                            if (change.positionChange().x != 0f) change.consume()
                            value = fractionAt(change.position.x)
                            currentOnChange(value)
                        }
                        currentOnFinish(value)
                    } else if (currentEvent.changes.all { !it.pressed && !it.isConsumed }) {
                        currentOnFinish(value)
                    }
                }
            },
    ) {
        val inset = 7.dp.toPx()
        val trackHeight = 3.dp.toPx()
        val length = size.width - inset * 2
        val middle = size.height / 2
        val radius = CornerRadius(trackHeight / 2)
        val thumbX = inset + length * fraction.coerceIn(0f, 1f)
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(inset, middle - trackHeight / 2),
            size = Size(length, trackHeight),
            cornerRadius = radius,
        )
        drawRoundRect(
            color = activeColor,
            topLeft = Offset(inset, middle - trackHeight / 2),
            size = Size(thumbX - inset, trackHeight),
            cornerRadius = radius,
        )
        val tickWidth = 1.5.dp.toPx()
        val tickHeight = 8.dp.toPx()
        ticks.forEach { tick ->
            drawRect(
                color = tickColor,
                topLeft = Offset(inset + length * tick - tickWidth / 2, middle - tickHeight / 2),
                size = Size(tickWidth, tickHeight),
                alpha = 0.6f,
            )
        }
        drawCircle(color = activeColor, radius = 7.dp.toPx(), center = Offset(thumbX, middle))
    }
}

@Composable
internal fun PanelLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = PanelInset, end = PanelInset, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
internal fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 52.dp)
            .padding(horizontal = PanelInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        PillSwitch(checked = checked, onCheckedChange = null)
    }
}

/** A dot of a highlight colour, ringed when it's the one in use. */
@Composable
internal fun ColorDot(color: Int, selected: Boolean, modifier: Modifier = Modifier) {
    val ring = MaterialTheme.colorScheme.onSurface
    Box(modifier = modifier.size(48.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(34.dp)) {
            drawCircle(color = Color(color), radius = 13.dp.toPx())
            if (selected) {
                drawCircle(
                    color = ring,
                    radius = 16.dp.toPx(),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()),
                )
            }
        }
    }
}
