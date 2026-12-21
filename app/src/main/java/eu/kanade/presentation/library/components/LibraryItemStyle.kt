package eu.kanade.presentation.library.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import mihon.app.di.appGraph
import tachiyomi.domain.library.service.LibraryPreferences.ContinueReadingButtonPosition
import tachiyomi.domain.library.service.LibraryPreferences.CoverCornerRadius
import tachiyomi.domain.library.service.LibraryPreferences.GridSpacing
import tachiyomi.presentation.core.util.collectAsState

/** How the library draws its items, read once per grid or list rather than per item. */
@Immutable
internal data class LibraryItemStyle(
    val coverShape: Shape,
    val gridSpacing: Dp,
    val continueReadingAtStart: Boolean,
)

@Composable
internal fun rememberLibraryItemStyle(): LibraryItemStyle {
    val context = LocalContext.current
    val preferences = remember { context.appGraph.libraryPreferences }
    val cornerRadius by preferences.coverCornerRadius.collectAsState()
    val gridSpacing by preferences.gridSpacing.collectAsState()
    val continueReadingPosition by preferences.continueReadingButtonPosition.collectAsState()
    return remember(cornerRadius, gridSpacing, continueReadingPosition) {
        LibraryItemStyle(
            coverShape = cornerRadius.shape,
            gridSpacing = when (gridSpacing) {
                GridSpacing.Compact -> 4.dp
                GridSpacing.Comfortable -> 12.dp
            },
            continueReadingAtStart = continueReadingPosition == ContinueReadingButtonPosition.Start,
        )
    }
}

private val SmallCoverShape = RoundedCornerShape(4.dp)
private val MediumCoverShape = RoundedCornerShape(10.dp)
private val LargeCoverShape = RoundedCornerShape(16.dp)

private val CoverCornerRadius.shape: Shape
    get() = when (this) {
        CoverCornerRadius.Square -> RectangleShape
        CoverCornerRadius.Small -> SmallCoverShape
        CoverCornerRadius.Medium -> MediumCoverShape
        CoverCornerRadius.Large -> LargeCoverShape
    }
