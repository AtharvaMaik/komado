package eu.kanade.presentation.library.components

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import eu.kanade.presentation.category.visualName
import tachiyomi.domain.category.model.Category
import tachiyomi.presentation.core.components.material.PillTabRow
import tachiyomi.presentation.core.components.material.SegmentedTabRow
import tachiyomi.presentation.core.components.material.TabText

@Composable
internal fun LibraryTabs(
    categories: List<Category>,
    pagerState: PagerState,
    getItemCountForCategory: (Category) -> Int?,
    onTabItemClick: (Int) -> Unit,
) {
    val names = categories.map { it.visualName }
    val segmented = remember(names) {
        names.size <= MAX_SEGMENTS && names.sumOf { it.length } <= MAX_SEGMENTED_TITLE_LENGTH
    }
    val tab: @Composable (Int, Boolean) -> Unit = { index, _ ->
        TabText(
            text = names[index],
            badgeCount = getItemCountForCategory(categories[index]),
        )
    }
    if (segmented) {
        SegmentedTabRow(
            pagerState = pagerState,
            tabCount = categories.size,
            onTabClick = onTabItemClick,
            tab = tab,
        )
    } else {
        PillTabRow(
            pagerState = pagerState,
            tabCount = categories.size,
            onTabClick = onTabItemClick,
            tab = tab,
        )
    }
}

private const val MAX_SEGMENTS = 4

// Past this many characters in all, segments get too narrow on a phone to show their titles
private const val MAX_SEGMENTED_TITLE_LENGTH = 28
