package eu.kanade.presentation.reader.book

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.ui.reader.epub.BookColors
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderPreferences
import eu.kanade.tachiyomi.ui.reader.epub.contrast
import eu.kanade.tachiyomi.ui.reader.epub.readableText
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

private const val HARD_TO_READ = 3.0

/**
 * Picks the text or the page colour, applying it to the page as it changes.
 */
@Composable
internal fun ColorPicker(preferences: EpubReaderPreferences, picking: PickedColor, onBack: () -> Unit) {
    val colors = rememberBookColors(preferences)
    val recent by preferences.recentColors.collectAsState()
    val color = if (picking == PickedColor.TEXT) colors.text else colors.page
    // Kept apart from the colour, which loses the hue at black and white
    var hsv by remember(picking) { mutableStateOf(toHsv(color)) }

    fun apply(argb: Int) {
        val updated = if (picking == PickedColor.TEXT) colors.copy(text = argb) else colors.copy(page = argb)
        preferences.setCustomColors(updated)
    }
    fun pick(argb: Int) {
        hsv = toHsv(argb)
        apply(argb)
        preferences.rememberColor(argb)
    }
    fun drag(value: FloatArray) {
        hsv = value
        apply(android.graphics.Color.HSVToColor(value))
    }
    fun dragEnd() = preferences.rememberColor(android.graphics.Color.HSVToColor(hsv))

    Row(
        modifier = Modifier.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarButton(MaterialSymbols.AutoMirroredRounded.ArrowBack, MR.strings.action_bar_up_description, onClick = onBack)
        val title = if (picking == PickedColor.TEXT) MR.strings.book_text_color else MR.strings.book_page_color
        Text(text = stringResource(title), style = MaterialTheme.typography.titleMedium)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PanelInset)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Preview(colors)
        if (contrast(colors.text, colors.page) < HARD_TO_READ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(MR.strings.book_hard_to_read),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        val fixed = readableText(colors.text, colors.page)
                        if (picking == PickedColor.TEXT) hsv = toHsv(fixed)
                        preferences.setCustomColors(colors.copy(text = fixed))
                    },
                ) {
                    Text(stringResource(MR.strings.book_fix))
                }
            }
        }
        SaturationValue(hsv, ::drag, ::dragEnd)
        HueStrip(hsv, ::drag, ::dragEnd)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HexField(color, ::pick)
            val recentColors = remember(recent) { preferences.recentColorList() }
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                recentColors.forEach { recentColor ->
                    val description = hex(recentColor)
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(recentColor))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .clickable { pick(recentColor) }
                            .semantics { contentDescription = description },
                    )
                }
            }
        }
    }
}

@Composable
private fun Preview(colors: BookColors) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(colors.page))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = "Aa", color = Color(colors.text), fontSize = 26.sp, fontFamily = FontFamily.Serif)
        Text(
            text = stringResource(MR.strings.book_preview),
            color = Color(colors.text),
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Serif,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SaturationValue(hsv: FloatArray, onDrag: (FloatArray) -> Unit, onDragEnd: () -> Unit) {
    val hueColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)))
    val currentHsv by rememberUpdatedState(hsv)
    val description = stringResource(MR.strings.book_shade)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp)
            .semantics { contentDescription = description }
            .touchPosition(onDragEnd) { x, y -> onDrag(floatArrayOf(currentHsv[0], x, 1f - y)) },
    ) {
        val radius = CornerRadius(16.dp.toPx())
        drawRoundRect(Brush.horizontalGradient(listOf(Color.White, hueColor)), cornerRadius = radius)
        drawRoundRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)), cornerRadius = radius)
        val inset = 11.dp.toPx()
        drawThumb(
            Offset(
                (size.width * hsv[1]).coerceIn(inset, size.width - inset),
                (size.height * (1f - hsv[2])).coerceIn(inset, size.height - inset),
            ),
            Color(android.graphics.Color.HSVToColor(hsv)),
        )
    }
}

@Composable
private fun HueStrip(hsv: FloatArray, onDrag: (FloatArray) -> Unit, onDragEnd: () -> Unit) {
    val hues = remember { List(7) { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) } }
    val currentHsv by rememberUpdatedState(hsv)
    val description = stringResource(MR.strings.book_hue)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .semantics { contentDescription = description }
            .touchPosition(onDragEnd) { x, _ ->
                onDrag(floatArrayOf((x * 360f).coerceAtMost(359f), currentHsv[1], currentHsv[2]))
            },
    ) {
        val height = 14.dp.toPx()
        drawRoundRect(
            brush = Brush.horizontalGradient(hues),
            topLeft = Offset(0f, (size.height - height) / 2),
            size = size.copy(height = height),
            cornerRadius = CornerRadius(height / 2),
        )
        val inset = 11.dp.toPx()
        drawThumb(
            Offset((size.width * hsv[0] / 360f).coerceIn(inset, size.width - inset), size.height / 2),
            Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))),
        )
    }
}

private fun DrawScope.drawThumb(center: Offset, color: Color) {
    drawCircle(color, radius = 9.dp.toPx(), center = center)
    drawCircle(Color.Black.copy(alpha = 0.3f), radius = 11.dp.toPx(), center = center, style = Stroke(1.dp.toPx()))
    drawCircle(Color.White, radius = 9.5.dp.toPx(), center = center, style = Stroke(2.5.dp.toPx()))
}

/** Follows a finger, giving its position as fractions of the element. */
@Composable
private fun Modifier.touchPosition(onEnd: () -> Unit, onMove: (x: Float, y: Float) -> Unit): Modifier {
    val currentMove by rememberUpdatedState(onMove)
    val currentEnd by rememberUpdatedState(onEnd)
    return pointerInput(Unit) {
        fun move(position: Offset) = currentMove(
            (position.x / size.width).coerceIn(0f, 1f),
            (position.y / size.height).coerceIn(0f, 1f),
        )
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            move(down.position)
            drag(down.id) { change ->
                change.consume()
                move(change.position)
            }
            currentEnd()
        }
    }
}

@Composable
private fun HexField(color: Int, onPick: (Int) -> Unit) {
    val typed = rememberTextFieldState(hex(color))
    val currentColor by rememberUpdatedState(color)
    val currentPick by rememberUpdatedState(onPick)
    val description = stringResource(MR.strings.book_hex)
    // Follows the colour when it's picked elsewhere, without rewriting what's being typed
    LaunchedEffect(color) {
        if (parseHex(typed.text) != color) typed.setTextAndPlaceCursorAtEnd(hex(color))
    }
    LaunchedEffect(Unit) {
        snapshotFlow { parseHex(typed.text) }.collect { parsed ->
            if (parsed != null && parsed != currentColor) currentPick(parsed)
        }
    }
    BasicTextField(
        state = typed,
        inputTransformation = InputTransformation {
            val digits = asCharSequence()
                .filter { it.isDigit() || it.uppercaseChar() in 'A'..'F' }
                .toString()
                .take(6)
            replace(0, length, "#${digits.uppercase()}")
        },
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = FontFamily.Monospace,
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done,
        ),
        modifier = Modifier
            .width(100.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics { contentDescription = description },
    )
}

/** The colour written as six hex digits, or null while it isn't complete. */
private fun parseHex(text: CharSequence): Int? {
    val digits = text.removePrefix("#")
    if (digits.length != 6) return null
    return digits.toString().toIntOrNull(16)?.let { 0xFF000000.toInt() or it }
}

private fun toHsv(color: Int): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(color, it) }

private fun hex(color: Int): String = "#%06X".format(color and 0xFFFFFF)
