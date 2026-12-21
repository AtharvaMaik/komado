package mihon.feature.books.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** A slowly pulsing fill that stands for content on its way. */
private fun Modifier.pulsing(): Modifier = composed {
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    val alpha by rememberInfiniteTransition(label = "placeholder").animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 800), RepeatMode.Reverse),
        label = "placeholderAlpha",
    )
    drawBehind { drawRect(color, alpha = alpha) }
}

/** A [BookGridItem] that hasn't loaded. */
@Composable
fun BookPlaceholder(coverShape: Shape, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(coverShape)
                .pulsing(),
        )
        TextPlaceholder(Modifier.padding(top = 10.dp).fillMaxWidth(0.85f))
        TextPlaceholder(Modifier.padding(top = 6.dp).fillMaxWidth(0.55f))
    }
}

@Composable
private fun TextPlaceholder(modifier: Modifier) {
    Box(
        modifier
            .height(10.dp)
            .clip(MaterialTheme.shapes.extraSmall)
            .pulsing(),
    )
}
