package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Neutral greys with a single blue accent. Containers stay grey in AMOLED mode so cards still stand out on true black.
 */
internal object CalmColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFF0A84FF),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF0A3A70),
        onPrimaryContainer = Color(0xFFD9EAFF),
        secondary = Color(0xFFEBEBF5),
        onSecondary = Color(0xFF1C1C1E),
        secondaryContainer = Color(0xFF3A3A3C),
        onSecondaryContainer = Color(0xFFFFFFFF),
        tertiary = Color(0xFF0A84FF),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFF0A3A70),
        onTertiaryContainer = Color(0xFFD9EAFF),
        error = Color(0xFFFF453A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF121214),
        onBackground = Color(0xFFFFFFFF),
        surface = Color(0xFF121214),
        onSurface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFF2C2C2E),
        onSurfaceVariant = Color(0xFF98989F),
        outline = Color(0xFF7C7C80),
        outlineVariant = Color(0xFF38383A),
        inverseSurface = Color(0xFFF2F2F7),
        inverseOnSurface = Color(0xFF1C1C1E),
        inversePrimary = Color(0xFF007AFF),
        surfaceTint = Color(0xFF8E8E93),
        surfaceDim = Color(0xFF121214),
        surfaceBright = Color(0xFF3A3A3C),
        surfaceContainerLowest = Color(0xFF0B0B0C),
        surfaceContainerLow = Color(0xFF1C1C1E),
        surfaceContainer = Color(0xFF1C1C1E),
        surfaceContainerHigh = Color(0xFF2C2C2E),
        surfaceContainerHighest = Color(0xFF3A3A3C),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF007AFF),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD9EAFF),
        onPrimaryContainer = Color(0xFF001D3D),
        secondary = Color(0xFF3C3C43),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE5E5EA),
        onSecondaryContainer = Color(0xFF1C1C1E),
        tertiary = Color(0xFF007AFF),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFD9EAFF),
        onTertiaryContainer = Color(0xFF001D3D),
        error = Color(0xFFFF3B30),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        background = Color(0xFFF2F2F7),
        onBackground = Color(0xFF000000),
        surface = Color(0xFFF2F2F7),
        onSurface = Color(0xFF000000),
        surfaceVariant = Color(0xFFE5E5EA),
        onSurfaceVariant = Color(0xFF6C6C70),
        outline = Color(0xFF8E8E93),
        outlineVariant = Color(0xFFC6C6C8),
        inverseSurface = Color(0xFF1C1C1E),
        inverseOnSurface = Color(0xFFF2F2F7),
        inversePrimary = Color(0xFF0A84FF),
        surfaceTint = Color(0xFF8E8E93),
        surfaceDim = Color(0xFFDCDCE1),
        surfaceBright = Color(0xFFFFFFFF),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFFFFF),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFFFFFFF),
        surfaceContainerHighest = Color(0xFFE5E5EA),
    )
}
