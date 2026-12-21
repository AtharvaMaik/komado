package eu.kanade.presentation.library.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import eu.kanade.core.preference.PreferenceMutableState
import eu.kanade.tachiyomi.ui.library.LibraryFolderView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.presentation.core.components.material.PullRefresh
import kotlin.time.Duration.Companion.seconds

/** The library as nested folders, in place of [LibraryContent]'s category tabs. */
@Composable
fun LibraryFolderContent(
    folderView: LibraryFolderView,
    searchQuery: String?,
    selection: Set<Long>,
    contentPadding: PaddingValues,
    hasActiveFilters: Boolean,
    onClickFolder: (Long?) -> Unit,
    onClickManga: (Long) -> Unit,
    onContinueReadingClicked: ((LibraryManga) -> Unit)?,
    onToggleSelection: (Category, LibraryManga) -> Unit,
    onToggleRangeSelection: (Category, LibraryManga) -> Unit,
    onRefresh: suspend () -> Boolean,
    onGlobalSearchClicked: () -> Unit,
    getDisplayMode: () -> PreferenceMutableState<LibraryDisplayMode>,
    getColumnsForOrientation: (Boolean) -> PreferenceMutableState<Int>,
) {
    Column(
        modifier = Modifier.padding(
            top = contentPadding.calculateTopPadding(),
            start = contentPadding.calculateStartPadding(LocalLayoutDirection.current),
            end = contentPadding.calculateEndPadding(LocalLayoutDirection.current),
        ),
    ) {
        if (!folderView.isRoot) {
            LibraryFolderPathBar(path = folderView.path, onClickFolder = onClickFolder)
        }

        val scope = rememberCoroutineScope()
        var isRefreshing by remember { mutableStateOf(false) }
        PullRefresh(
            refreshing = isRefreshing,
            enabled = selection.isEmpty(),
            onRefresh = {
                scope.launch {
                    if (!onRefresh()) return@launch
                    // Fake refresh status but hide it after a second as it's a long running task
                    isRefreshing = true
                    delay(1.seconds)
                    isRefreshing = false
                }
            },
        ) {
            // Each folder keeps its own scroll position rather than inheriting the previous one's
            key(folderView.folder.id) {
                LibraryFolderItems(
                    folderView = folderView,
                    searchQuery = searchQuery,
                    selection = selection,
                    contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
                    hasActiveFilters = hasActiveFilters,
                    onClickFolder = { onClickFolder(it.id) },
                    onClickManga = { manga ->
                        if (selection.isNotEmpty()) {
                            onToggleSelection(folderView.folder, manga)
                        } else {
                            onClickManga(manga.manga.id)
                        }
                    },
                    onLongClickManga = { onToggleRangeSelection(folderView.folder, it) },
                    onContinueReadingClicked = onContinueReadingClicked,
                    onGlobalSearchClicked = onGlobalSearchClicked,
                    getDisplayMode = getDisplayMode,
                    getColumnsForOrientation = getColumnsForOrientation,
                )
            }
        }
    }
}

@Composable
private fun LibraryFolderItems(
    folderView: LibraryFolderView,
    searchQuery: String?,
    selection: Set<Long>,
    contentPadding: PaddingValues,
    hasActiveFilters: Boolean,
    onClickFolder: (Category) -> Unit,
    onClickManga: (LibraryManga) -> Unit,
    onLongClickManga: (LibraryManga) -> Unit,
    onContinueReadingClicked: ((LibraryManga) -> Unit)?,
    onGlobalSearchClicked: () -> Unit,
    getDisplayMode: () -> PreferenceMutableState<LibraryDisplayMode>,
    getColumnsForOrientation: (Boolean) -> PreferenceMutableState<Int>,
) {
    if (folderView.subFolders.isEmpty() && folderView.items.isEmpty()) {
        LibraryPagerEmptyScreen(
            searchQuery = searchQuery,
            hasActiveFilters = hasActiveFilters,
            contentPadding = contentPadding,
            onGlobalSearchClicked = onGlobalSearchClicked,
        )
        return
    }

    val displayMode by remember { getDisplayMode() }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val columns by remember(isLandscape) { getColumnsForOrientation(isLandscape) }

    when (displayMode) {
        LibraryDisplayMode.List -> {
            LibraryList(
                items = folderView.items,
                contentPadding = contentPadding,
                selection = selection,
                onClick = onClickManga,
                onLongClick = onLongClickManga,
                onClickContinueReading = onContinueReadingClicked,
                searchQuery = searchQuery,
                onGlobalSearchClicked = onGlobalSearchClicked,
                folders = folderView.subFolders,
                onClickFolder = onClickFolder,
            )
        }
        LibraryDisplayMode.CompactGrid, LibraryDisplayMode.CoverOnlyGrid -> {
            LibraryCompactGrid(
                items = folderView.items,
                showTitle = displayMode is LibraryDisplayMode.CompactGrid,
                columns = columns,
                contentPadding = contentPadding,
                selection = selection,
                onClick = onClickManga,
                onLongClick = onLongClickManga,
                onClickContinueReading = onContinueReadingClicked,
                searchQuery = searchQuery,
                onGlobalSearchClicked = onGlobalSearchClicked,
                folders = folderView.subFolders,
                onClickFolder = onClickFolder,
            )
        }
        LibraryDisplayMode.ComfortableGrid -> {
            LibraryComfortableGrid(
                items = folderView.items,
                columns = columns,
                contentPadding = contentPadding,
                selection = selection,
                onClick = onClickManga,
                onLongClick = onLongClickManga,
                onClickContinueReading = onContinueReadingClicked,
                searchQuery = searchQuery,
                onGlobalSearchClicked = onGlobalSearchClicked,
                folders = folderView.subFolders,
                onClickFolder = onClickFolder,
            )
        }
    }
}
