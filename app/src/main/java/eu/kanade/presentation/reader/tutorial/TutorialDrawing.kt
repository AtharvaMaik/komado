package eu.kanade.presentation.reader.tutorial

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.util.system.animatorDurationScale

/** A small phone with a page on it, and a finger that keeps showing the [gesture]. */
@Composable
internal fun TutorialDrawing(gesture: TutorialGesture, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val isAnimated = remember(context) { context.animatorDurationScale > 0 }
    val time = if (isAnimated) loopTime() else STILL_TIME
    Canvas(modifier = modifier) {
        val phone = phoneIn(size)
        val outline = Path().apply { addRoundRect(RoundRect(phone, CornerRadius(14.dp.toPx()))) }
        drawPath(outline, scheme.surface)
        clipPath(outline) { drawScreen(gesture, time, phone, scheme.outlineVariant, scheme.primary) }
        drawPath(outline, scheme.outline, style = Stroke(1.5.dp.toPx()))
        drawFingers(gesture, time, phone, scheme.primary)
    }
}

@Composable
private fun loopTime(): Float {
    val transition = rememberInfiniteTransition(label = "tutorialGesture")
    val time by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 2200, easing = LinearEasing)),
        label = "tutorialTime",
    )
    return time
}

private fun phoneIn(size: Size): Rect {
    val width = size.height * 0.58f
    return Rect(Offset((size.width - width) / 2, 0f), Size(width, size.height))
}

/** How far along something is that happens between two moments of the loop, easing in and out. */
private fun during(time: Float, from: Float, to: Float): Float {
    val fraction = ((time - from) / (to - from)).coerceIn(0f, 1f)
    return fraction * fraction * (3 - 2 * fraction)
}

private fun DrawScope.drawScreen(
    gesture: TutorialGesture,
    time: Float,
    phone: Rect,
    line: Color,
    accent: Color,
) {
    val turned = during(time, 0.25f, 0.65f)
    val tapped = during(time, 0.42f, 0.75f)
    val menu = during(time, 0.42f, 0.55f)
    when (gesture) {
        TutorialGesture.SWIPE_LEFT, TutorialGesture.TAP_RIGHT -> {
            val moved = if (gesture == TutorialGesture.TAP_RIGHT) tapped else turned
            drawPage(phone.translate(-phone.width * moved, 0f), line)
            drawPage(phone.translate(phone.width * (1 - moved), 0f), line)
        }
        TutorialGesture.SWIPE_RIGHT, TutorialGesture.TAP_LEFT -> {
            val moved = if (gesture == TutorialGesture.TAP_LEFT) tapped else turned
            drawPage(phone.translate(phone.width * moved, 0f), line)
            drawPage(phone.translate(-phone.width * (1 - moved), 0f), line)
        }
        TutorialGesture.SWIPE_UP, TutorialGesture.TAP_UPPER, TutorialGesture.TAP_LOWER -> {
            val moved = if (gesture == TutorialGesture.SWIPE_UP) turned else tapped
            drawPage(phone.translate(0f, -phone.height * moved), line)
            drawPage(phone.translate(0f, phone.height * (1 - moved)), line)
        }
        TutorialGesture.MENU_MIDDLE, TutorialGesture.MENU_TOP, TutorialGesture.MENU_BOTTOM -> {
            drawPage(phone, line)
            drawBars(phone, menu, accent)
        }
        TutorialGesture.SETTINGS -> {
            drawPage(phone, line)
            drawBars(phone, 1f, accent)
            val sheet = phone.height * 0.5f * menu
            val top = Offset(phone.left, phone.bottom - sheet)
            drawRoundRect(accent, top, Size(phone.width, phone.height), CornerRadius(12.dp.toPx()), alpha = 0.9f)
        }
        TutorialGesture.PINCH -> {
            val zoom = 1 + 0.6f * during(time, 0.2f, 0.6f)
            val zoomed = Size(phone.width * zoom, phone.height * zoom)
            val corner = Offset(phone.center.x - zoomed.width / 2, phone.center.y - zoomed.height / 2)
            drawPage(Rect(corner, zoomed), line)
        }
        TutorialGesture.HOLD -> {
            drawPage(phone, line)
            val row = rowAt(phone, HELD_ROW)
            val marked = row.width * (0.25f + 0.75f * during(time, 0.5f, 0.8f)) * during(time, 0.35f, 0.4f)
            val spread = 4.dp.toPx()
            drawRoundRect(
                color = accent,
                topLeft = Offset(row.left, row.top - spread),
                size = Size(marked, row.height + spread * 2),
                cornerRadius = CornerRadius(spread),
                alpha = 0.45f,
            )
        }
    }
}

private fun rowAt(page: Rect, index: Int): Rect {
    val inset = page.width * 0.14f
    val step = page.height * 0.075f
    val length = (page.width - inset * 2) * if (index % 4 == 3) 0.6f else 1f
    return Rect(Offset(page.left + inset, page.top + step * (index + 1.6f)), Size(length, step * 0.3f))
}

private fun DrawScope.drawPage(page: Rect, line: Color) {
    repeat(ROWS) { index ->
        val row = rowAt(page, index)
        drawRoundRect(line, row.topLeft, row.size, CornerRadius(row.height / 2))
    }
}

private fun DrawScope.drawBars(phone: Rect, shown: Float, accent: Color) {
    val height = phone.height * 0.11f
    drawRect(accent, Offset(phone.left, phone.top - height * (1 - shown)), Size(phone.width, height))
    drawRect(accent, Offset(phone.left, phone.bottom - height * shown), Size(phone.width, height))
}

private fun DrawScope.drawFingers(gesture: TutorialGesture, time: Float, phone: Rect, color: Color) {
    fun at(x: Float, y: Float) = Offset(phone.left + phone.width * x, phone.top + phone.height * y)
    fun between(from: Offset, to: Offset) = from + (to - from) * during(time, 0.25f, 0.65f)

    val swipes = gesture == TutorialGesture.SWIPE_LEFT ||
        gesture == TutorialGesture.SWIPE_RIGHT ||
        gesture == TutorialGesture.SWIPE_UP
    val lifts = if (swipes || gesture == TutorialGesture.PINCH) 0.7f else 0.55f
    val leaves = if (gesture == TutorialGesture.HOLD) 0.85f else lifts
    val alpha = during(time, 0.08f, 0.2f) * (1 - during(time, leaves, leaves + 0.1f))
    fun finger(position: Offset) {
        drawCircle(color, radius = 15.dp.toPx(), center = position, alpha = alpha * 0.3f)
        drawCircle(color, radius = 9.dp.toPx(), center = position, alpha = alpha)
    }
    fun tap(position: Offset) {
        val ripple = during(time, 0.35f, 0.6f)
        if (ripple > 0f && ripple < 1f) {
            drawCircle(color, 10.dp.toPx() + 18.dp.toPx() * ripple, position, 1 - ripple, Stroke(2.dp.toPx()))
        }
        finger(position)
    }
    when (gesture) {
        TutorialGesture.SWIPE_LEFT -> finger(between(at(0.85f, 0.6f), at(0.15f, 0.6f)))
        TutorialGesture.SWIPE_RIGHT -> finger(between(at(0.15f, 0.6f), at(0.85f, 0.6f)))
        TutorialGesture.SWIPE_UP -> finger(between(at(0.5f, 0.85f), at(0.5f, 0.2f)))
        TutorialGesture.TAP_LEFT -> tap(at(0.1f, 0.5f))
        TutorialGesture.TAP_RIGHT -> tap(at(0.9f, 0.5f))
        TutorialGesture.TAP_UPPER, TutorialGesture.MENU_TOP -> tap(at(0.5f, 0.15f))
        TutorialGesture.TAP_LOWER, TutorialGesture.MENU_BOTTOM -> tap(at(0.5f, 0.85f))
        TutorialGesture.MENU_MIDDLE -> tap(at(0.5f, 0.5f))
        TutorialGesture.SETTINGS -> tap(at(0.8f, 0.94f))
        TutorialGesture.PINCH -> {
            finger(between(at(0.42f, 0.55f), at(0.15f, 0.75f)))
            finger(between(at(0.58f, 0.45f), at(0.85f, 0.25f)))
        }
        TutorialGesture.HOLD -> {
            val row = rowAt(phone, HELD_ROW)
            val along = 0.2f + 0.75f * during(time, 0.5f, 0.8f)
            finger(Offset(row.left + row.width * along, row.center.y + 4.dp.toPx()))
        }
    }
}

/** Halfway through the gesture, which says most when nothing can move. */
private const val STILL_TIME = 0.5f

private const val ROWS = 11
private const val HELD_ROW = 5
