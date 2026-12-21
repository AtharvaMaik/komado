package eu.kanade.presentation.manga.components

import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.scale
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.ktx.DynamicScheme
import com.materialkolor.ktx.themeColorOrNull
import com.materialkolor.toColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.presentation.core.util.collectAsState

/**
 * [content] in a colour scheme seeded from [manga]'s cover when "Colors from cover" is on, keeping the app theme's
 * shapes, type and motion. The app's colours show until the cover's are known.
 */
@Composable
fun MangaCoverTheme(manga: Manga?, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val graph = remember { context.appGraph }
    val enabled by remember { graph.libraryPreferences.coverBasedColors }.collectAsState()
    val amoled by remember { graph.uiPreferences.themeDarkAmoled }.collectAsState()
    val isDark = isSystemInDarkTheme()

    val cover = remember(manga?.id, manga?.thumbnailUrl, manga?.coverLastModified) { manga?.asMangaCover() }
    var seed by remember(cover) { mutableStateOf(cover?.let(CoverSeedColors::cached)) }
    LaunchedEffect(cover, enabled) {
        if (!enabled || cover == null || seed != null) return@LaunchedEffect
        seed = CoverSeedColors.extract(context, cover)
    }

    val coverColorScheme = remember(seed, isDark, amoled) {
        seed?.color?.let { color ->
            DynamicScheme(
                seedColor = Color(color),
                isDark = isDark,
                specVersion = ColorSpec.SpecVersion.SPEC_2025,
                style = PaletteStyle.TonalSpot,
            )
                .toColorScheme(isAmoled = amoled && isDark)
        }
    }

    MaterialExpressiveTheme(
        colorScheme = coverColorScheme.takeIf { enabled } ?: MaterialTheme.colorScheme,
        motionScheme = MaterialTheme.motionScheme,
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
        content = content,
    )
}

/** The seed colour of each manga's cover, or a null [color] for a cover without a usable one. */
private class CoverSeed(val coverKey: String, val color: Int?)

private object CoverSeedColors {

    private val cache = LruCache<Long, CoverSeed>(CACHE_SIZE)

    // Quantizing scales with pixels, and the seed is the same at thumbnail size
    private const val SAMPLE_SIZE = 112
    private const val CACHE_SIZE = 256

    fun cached(cover: MangaCover): CoverSeed? {
        return cache.get(cover.mangaId)?.takeIf { it.coverKey == cover.key }
    }

    suspend fun extract(context: Context, cover: MangaCover): CoverSeed? {
        val request = ImageRequest.Builder(context)
            .data(cover)
            .size(SAMPLE_SIZE)
            .allowHardware(false)
            .memoryCachePolicy(CachePolicy.READ_ONLY)
            .build()
        val result = context.imageLoader.execute(request) as? SuccessResult ?: return null
        val seed = withContext(Dispatchers.Default) {
            val bitmap = result.image.toBitmap()
            val sample = if (bitmap.width > SAMPLE_SIZE || bitmap.height > SAMPLE_SIZE) {
                val scale = SAMPLE_SIZE.toFloat() / maxOf(bitmap.width, bitmap.height)
                val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
                val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
                bitmap.scale(width, height)
            } else {
                bitmap
            }
            CoverSeed(cover.key, sample.asImageBitmap().themeColorOrNull()?.toArgb())
        }
        cache.put(cover.mangaId, seed)
        return seed
    }

    private val MangaCover.key: String
        get() = "$url;$lastModified"
}
