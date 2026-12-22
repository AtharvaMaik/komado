package mihon.feature.books.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.CancellationException
import mihon.data.book.catalogHost
import mihon.data.book.oceanCover
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * A book's cover, or one drawn from its [title] and [author] when the catalog has none.
 *
 * @param authorization header for a cover that needs the catalog's login.
 * @param large whether the cover is big enough for larger lettering.
 */
@Composable
fun BookCover(
    url: String?,
    title: String,
    author: String?,
    shape: Shape,
    modifier: Modifier = Modifier,
    authorization: String? = null,
    large: Boolean = false,
) {
    var retryImage by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { failed = false }
    val coverModifier = modifier
        .aspectRatio(2f / 3f)
        .clip(shape)
    if (url == null || failed) {
        DrawnCover(title, author, large, coverModifier)
        return
    }

    val context = LocalContext.current
    val image: Any? = if (retryImage) {
        key(url) {
            val bytes by produceState<ByteArray?>(null) {
                try {
                    value = oceanCover(context, url)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                }
            }
            bytes
        }
    } else {
        url
    }
    if (image == null) {
        DrawnCover(title, author, large, coverModifier)
        return
    }
    val request = remember(image, authorization) {
        ImageRequest.Builder(context)
            .data(image)
            .crossfade(true)
            .apply {
                if (image is String && authorization != null) {
                    httpHeaders(NetworkHeaders.Builder().set("Authorization", authorization).build())
                }
            }
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceContainerHighest),
        onError = {
            if (!retryImage && url.toHttpUrlOrNull()?.catalogHost() == true) retryImage = true else failed = true
        },
        contentScale = ContentScale.Crop,
        modifier = coverModifier,
    )
}

@Composable
private fun DrawnCover(title: String, author: String?, large: Boolean, modifier: Modifier) {
    // Dark enough for white lettering whatever the hue
    val color = remember(title) {
        Color.hsv(hue = (title.hashCode().mod(360)).toFloat(), saturation = 0.45f, value = 0.42f)
    }
    val padding = if (large) 14.dp else 8.dp
    Box(
        modifier = modifier
            .background(color)
            .padding(padding / 2)
            .border(1.dp, Color.White.copy(alpha = 0.3f))
            // The title is read out next to the cover
            .clearAndSetSemantics {},
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding / 2),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val titleStyle = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall
            Text(
                text = title,
                style = titleStyle.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold),
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(top = padding / 2),
            )
            if (author != null) {
                Text(
                    text = author,
                    style = if (large) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
