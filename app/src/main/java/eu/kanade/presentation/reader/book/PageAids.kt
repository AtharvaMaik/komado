package eu.kanade.presentation.reader.book

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderPreferences
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderViewModel
import eu.kanade.tachiyomi.ui.reader.epub.ReadingRuler
import eu.kanade.tachiyomi.ui.reader.epub.rulerHeight
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/** A soft band over a few lines of the page, to keep one's place. It takes no touches. */
@Composable
internal fun RulerBand(
    state: EpubReaderViewModel.State,
    preferences: EpubReaderPreferences,
    textColor: Color,
) {
    val lines by preferences.rulerLines.collectAsState()
    val fontSize by preferences.fontSize.collectAsState()
    val lineHeight by preferences.lineHeight.collectAsState()
    if (lines <= 0 || state.pageBottom <= state.pageTop) return

    val density = LocalDensity.current
    val height = rulerHeight(lines, fontSize, lineHeight, density.density * density.fontScale)
    val ruler = ReadingRuler(state.pageTop.toFloat(), state.pageBottom.toFloat(), height)
    val centre = state.rulerY?.let(ruler::centreAt) ?: ruler.first()
    Canvas(modifier = Modifier.fillMaxSize()) {
        val top = centre - height / 2
        // No edges, as a line across the band would strike through the text
        drawRect(color = textColor.copy(alpha = 0.1f), topLeft = Offset(0f, top), size = Size(size.width, height))
    }
}

/** Says how bright the screen is while it's dragged along the edge. */
@Composable
internal fun BrightnessLevel(percent: Int, modifier: Modifier = Modifier) {
    FloatingSurface(modifier = modifier) {
        Text(
            text = "${stringResource(MR.strings.book_brightness)} $percent%",
            style = MaterialTheme.typography.labelLarge.tabular,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }
}
