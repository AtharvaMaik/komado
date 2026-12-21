package eu.kanade.presentation.more.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import eu.kanade.presentation.more.settings.screen.SearchableSettings
import eu.kanade.presentation.more.settings.widget.PreferenceGroupHeader
import kotlinx.coroutines.delay
import tachiyomi.presentation.core.components.GroupPosition
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.components.groupedItem
import kotlin.time.Duration.Companion.seconds

/**
 * Preference Screen composable which contains a list of [Preference] items
 * @param items [Preference] items which should be displayed on the preference screen. An item can be a single [PreferenceItem] or a group ([Preference.PreferenceGroup])
 * @param modifier [Modifier] to be applied to the preferenceScreen layout
 */
@Composable
fun PreferenceScreen(
    items: List<Preference>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val state = rememberLazyListState()
    val highlightKey = SearchableSettings.highlightKey
    if (highlightKey != null) {
        LaunchedEffect(Unit) {
            val i = items.findHighlightedIndex(highlightKey)
            if (i >= 0) {
                delay(0.5.seconds)
                state.animateScrollToItem(i)
            }
            SearchableSettings.highlightKey = null
        }
    }

    ScrollbarLazyColumn(
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
    ) {
        val topLevelPositions = topLevelGroupPositions(items)
        items.fastForEachIndexed { i, preference ->
            when (preference) {
                // Create Preference Group
                is Preference.PreferenceGroup -> {
                    if (!preference.visible) return@fastForEachIndexed

                    item {
                        Column {
                            PreferenceGroupHeader(
                                title = preference.title,
                                highlighted = preference.title == highlightKey,
                            )
                        }
                    }
                    val positions = groupPositions(preference.preferenceItems)
                    itemsIndexed(preference.preferenceItems) { index, item ->
                        GroupedPreferenceItem(
                            item = item,
                            position = positions[index],
                            highlightKey = highlightKey,
                        )
                    }
                    item {
                        Spacer(modifier = Modifier.height(if (i < items.lastIndex) 12.dp else 24.dp))
                    }
                }

                // Create Preference Item
                is Preference.PreferenceItem<*, *> -> item {
                    GroupedPreferenceItem(
                        item = preference,
                        position = topLevelPositions[i],
                        highlightKey = highlightKey,
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupedPreferenceItem(
    item: Preference.PreferenceItem<*, *>,
    position: GroupPosition?,
    highlightKey: String?,
) {
    val modifier = if (position != null) Modifier.groupedItem(position) else Modifier
    Box(modifier = modifier) {
        PreferenceItem(
            item = item,
            highlightKey = highlightKey,
        )
    }
}

/** Positions of [items] in their inset group, skipping hidden ones. */
private fun groupPositions(items: List<Preference.PreferenceItem<*, *>>): List<GroupPosition?> {
    val visibleCount = items.count { it.visible }
    var visibleIndex = 0
    return items.map { item ->
        if (item.visible) GroupPosition.of(visibleIndex++, visibleCount) else null
    }
}

/** Positions for items outside groups, where each run of consecutive items forms its own inset group. */
private fun topLevelGroupPositions(items: List<Preference>): List<GroupPosition?> {
    val positions = MutableList<GroupPosition?>(items.size) { null }
    var runStart = 0
    while (runStart < items.size) {
        if (items[runStart] !is Preference.PreferenceItem<*, *>) {
            runStart++
            continue
        }
        var runEnd = runStart
        while (runEnd < items.size && items[runEnd] is Preference.PreferenceItem<*, *>) runEnd++
        val run = items.subList(runStart, runEnd).filterIsInstance<Preference.PreferenceItem<*, *>>()
        groupPositions(run).forEachIndexed { offset, position -> positions[runStart + offset] = position }
        runStart = runEnd
    }
    return positions
}

private fun List<Preference>.findHighlightedIndex(highlightKey: String): Int {
    return flatMap {
        if (it is Preference.PreferenceGroup) {
            buildList<String?> {
                add(it.title) // Header
                addAll(it.preferenceItems.map { groupItem -> groupItem.title })
                add(null) // Spacer
            }
        } else {
            listOf(it.title)
        }
    }.indexOfFirst { it == highlightKey }
}
