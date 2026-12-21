package eu.kanade.presentation.reader.book

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import eu.kanade.tachiyomi.ui.reader.epub.BookColors
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderPreferences
import eu.kanade.tachiyomi.ui.reader.epub.blend
import eu.kanade.tachiyomi.ui.reader.epub.contrast
import eu.kanade.tachiyomi.ui.reader.epub.readableText
import tachiyomi.presentation.core.util.collectAsState

/** The colours of the page being read, following every setting that changes them. */
@Composable
fun rememberBookColors(preferences: EpubReaderPreferences): BookColors {
    val systemDark = isSystemInDarkTheme()
    val theme by preferences.theme.collectAsState()
    val customText by preferences.customText.collectAsState()
    val customPage by preferences.customPage.collectAsState()
    val matchSystem by preferences.matchSystem.collectAsState()
    val lightTheme by preferences.lightTheme.collectAsState()
    val darkTheme by preferences.darkTheme.collectAsState()
    return remember(systemDark, theme, customText, customPage, matchSystem, lightTheme, darkTheme) {
        preferences.colors(systemDark)
    }
}

/**
 * Draws the reader's menus in the colours of the page, so the reader looks like one surface.
 */
@Composable
fun BookTheme(colors: BookColors, content: @Composable () -> Unit) {
    val appAccent = MaterialTheme.colorScheme.primary
    val colorScheme = remember(colors, appAccent) { bookColorScheme(colors, appAccent.toArgb()) }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
    ) {
        // Not everything sits on a surface that would set it
        CompositionLocalProvider(LocalContentColor provides colorScheme.onSurface, content = content)
    }
}

private const val TEXT_MIN_CONTRAST = 4.5
private const val ACCENT_MIN_CONTRAST = 3.5
private const val ACCENT_MAX_DARK_CONTRAST = 6.0

private fun bookColorScheme(colors: BookColors, appAccent: Int): ColorScheme {
    val page = colors.page
    // The menus stay legible even when the picked colours don't, so they can be changed back
    val failing = contrast(colors.text, page) < TEXT_MIN_CONTRAST
    val text = if (failing) readableText(colors.text, page, 7.0) else colors.text
    var accent = readableText(appAccent, page, ACCENT_MIN_CONTRAST)
    if (colors.isDark) {
        // A pale accent would swallow the white thumb of a switch
        var step = 1
        while (contrast(accent, page) > ACCENT_MAX_DARK_CONTRAST && step <= 10) {
            accent = blend(accent, page, 0.05f)
            step++
        }
    }
    val lift = if (colors.isDark) 2.2f else 1f
    fun surface(amount: Float) = Color(blend(page, text, amount * lift))

    val onAccent = if (contrast(accent, -1) >= contrast(accent, page)) Color.White else Color(page)
    val base = if (colors.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Color(accent),
        onPrimary = onAccent,
        primaryContainer = Color(blend(page, accent, 0.18f)),
        onPrimaryContainer = Color(text),
        secondary = Color(accent),
        onSecondary = onAccent,
        secondaryContainer = Color(blend(page, accent, 0.18f)),
        onSecondaryContainer = Color(text),
        background = Color(page),
        onBackground = Color(text),
        surface = Color(page),
        onSurface = Color(text),
        surfaceVariant = surface(0.08f),
        onSurfaceVariant = Color(readableText(blend(text, page, 0.25f), page)),
        surfaceContainerLowest = Color(page),
        surfaceContainerLow = surface(0.025f),
        surfaceContainer = surface(0.04f),
        surfaceContainerHigh = surface(0.055f),
        surfaceContainerHighest = surface(0.09f),
        surfaceBright = if (colors.isDark) surface(0.16f) else Color(blend(page, -1, 0.7f)),
        outline = Color(blend(text, page, 0.55f)),
        outlineVariant = surface(0.11f),
        surfaceTint = Color.Transparent,
    )
}
