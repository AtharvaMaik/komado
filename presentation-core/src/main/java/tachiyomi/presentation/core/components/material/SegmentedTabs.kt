package tachiyomi.presentation.core.components.material

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Tabs for a pager as a segmented control: equal segments on a rounded track, with a thumb that follows the pager
 * while it's swiped. Suits a few short titles; use [PillTabRow] otherwise.
 */
@Composable
fun SegmentedTabRow(
    pagerState: PagerState,
    tabCount: Int,
    onTabClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    tab: @Composable (index: Int, selected: Boolean) -> Unit,
) {
    SegmentedControlLayout(
        selectedIndex = pagerState.currentPage,
        segmentCount = tabCount,
        thumbPosition = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
        onSegmentClick = onTabClick,
        modifier = modifier,
        segment = tab,
    )
}

/**
 * A segmented control for choosing one of a few options, with a thumb that springs to the selected segment.
 */
@Composable
fun SegmentedControl(
    selectedIndex: Int,
    segmentCount: Int,
    onSegmentClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    segment: @Composable (index: Int, selected: Boolean) -> Unit,
) {
    val animatedPosition = animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 400f),
        label = "segmentThumb",
    )
    SegmentedControlLayout(
        selectedIndex = selectedIndex,
        segmentCount = segmentCount,
        thumbPosition = { animatedPosition.value },
        onSegmentClick = onSegmentClick,
        modifier = modifier,
        segment = segment,
    )
}

@Composable
private fun SegmentedControlLayout(
    selectedIndex: Int,
    segmentCount: Int,
    thumbPosition: () -> Float,
    onSegmentClick: (Int) -> Unit,
    modifier: Modifier,
    segment: @Composable (index: Int, selected: Boolean) -> Unit,
) {
    val lastIndex = (segmentCount - 1).coerceAtLeast(0).toFloat()
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    // Dark schemes have no surface clearly lighter than the track, so the thumb is lifted from the track instead
    val thumbColor = if (isSystemInDarkTheme()) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f).compositeOver(trackColor)
    } else {
        MaterialTheme.colorScheme.surfaceBright
    }
    Box(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(36.dp)
            .clip(CircleShape)
            .background(trackColor)
            .padding(2.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(1f / segmentCount.coerceAtLeast(1))
                // Reads the position only while placing, so the thumb moves without recomposing
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        val x = thumbPosition().coerceIn(0f, lastIndex) * placeable.width
                        placeable.placeRelative(x.roundToInt(), 0)
                    }
                }
                .shadow(elevation = 1.dp, shape = CircleShape)
                .background(thumbColor, CircleShape),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            repeat(segmentCount) { index ->
                val selected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable { onSegmentClick(index) }
                        .semantics {
                            role = Role.Tab
                            this.selected = selected
                        }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    TabLabel(selected = selected, color = MaterialTheme.colorScheme.onSurface) {
                        segment(index, selected)
                    }
                }
            }
        }
    }
}

/**
 * Tabs for a pager as a scrolling row of pills, the selected one tinted with the accent colour.
 */
@Composable
fun PillTabRow(
    pagerState: PagerState,
    tabCount: Int,
    onTabClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    tab: @Composable (index: Int, selected: Boolean) -> Unit,
) {
    val selectedIndex = pagerState.currentPage
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 1).coerceAtLeast(0))
    LaunchedEffect(selectedIndex) {
        // Keeps the previous pill in view so it's clear there's more to the left
        listState.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0))
    }

    val selectedContainer = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    val unselectedContainer = MaterialTheme.colorScheme.surfaceContainerHighest
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(count = tabCount) { index ->
            val selected = index == selectedIndex
            val containerColor = animateColorAsState(
                targetValue = if (selected) selectedContainer else unselectedContainer,
                animationSpec = spring(stiffness = 400f),
                label = "pillContainer",
            )
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(CircleShape)
                    .drawBehind {
                        drawRoundRect(
                            color = containerColor.value,
                            cornerRadius = CornerRadius(size.height / 2),
                        )
                    }
                    .clickable { onTabClick(index) }
                    .semantics {
                        role = Role.Tab
                        this.selected = selected
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                val contentColor = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                TabLabel(selected = selected, color = contentColor) {
                    tab(index, selected)
                }
            }
        }
    }
}

@Composable
private fun TabLabel(
    selected: Boolean,
    color: Color,
    content: @Composable () -> Unit,
) {
    val style = MaterialTheme.typography.labelLarge.copy(
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
    )
    CompositionLocalProvider(LocalContentColor provides color) {
        ProvideTextStyle(value = style, content = content)
    }
}
