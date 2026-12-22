package eu.kanade.presentation.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import eu.kanade.presentation.category.components.CategoryFloatingActionButton
import eu.kanade.presentation.category.components.CategoryListItem
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.ui.category.CategoryScreenState
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.model.CategoryTree
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.components.material.topSmallPaddingValues
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.util.plus

@Composable
fun CategoryScreen(
    state: CategoryScreenState.Success,
    onClickCreate: () -> Unit,
    onClickRename: (Category) -> Unit,
    onClickDelete: (Category) -> Unit,
    onClickCreateSubFolder: (Category) -> Unit,
    onClickMove: (Category) -> Unit,
    onClickToggleHidden: (Category) -> Unit,
    onChangeOrder: (Category, Category) -> Unit,
    navigateUp: () -> Unit,
) {
    val lazyListState = rememberLazyListState()
    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.action_edit_categories),
                navigateUp = navigateUp,
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            CategoryFloatingActionButton(
                lazyListState = lazyListState,
                onCreate = onClickCreate,
            )
        },
    ) { paddingValues ->
        if (state.isEmpty) {
            EmptyScreen(
                stringRes = MR.strings.information_empty_category,
                modifier = Modifier.padding(paddingValues),
            )
            return@Scaffold
        }

        CategoryContent(
            nodes = state.nodes,
            hiddenIds = state.hiddenIds,
            lazyListState = lazyListState,
            paddingValues = paddingValues,
            onClickRename = onClickRename,
            onClickDelete = onClickDelete,
            onClickCreateSubFolder = onClickCreateSubFolder,
            onClickMove = onClickMove,
            onClickToggleHidden = onClickToggleHidden,
            onChangeOrder = onChangeOrder,
        )
    }
}

@Composable
private fun CategoryContent(
    nodes: List<CategoryTree.Node>,
    hiddenIds: Set<Long>,
    lazyListState: LazyListState,
    paddingValues: PaddingValues,
    onClickRename: (Category) -> Unit,
    onClickDelete: (Category) -> Unit,
    onClickCreateSubFolder: (Category) -> Unit,
    onClickMove: (Category) -> Unit,
    onClickToggleHidden: (Category) -> Unit,
    onChangeOrder: (Category, Category) -> Unit,
) {
    val nodesState = remember { nodes.toMutableStateList() }
    val reorderableState = rememberReorderableLazyListState(lazyListState, paddingValues) { from, to ->
        val item = nodesState[from.index]
        val target = nodesState[to.index]
        // Dragging only reorders a folder among its siblings, moving it elsewhere is done through "Move to"
        if (item.category.parentId != target.category.parentId) return@rememberReorderableLazyListState
        nodesState.add(to.index, nodesState.removeAt(from.index))
        onChangeOrder(item.category, target.category)
    }

    // Also once a drag ends, as an update during it is skipped
    LaunchedEffect(nodes, reorderableState.isAnyItemDragging) {
        if (!reorderableState.isAnyItemDragging) {
            nodesState.clear()
            nodesState.addAll(nodes)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = lazyListState,
        contentPadding = paddingValues +
            topSmallPaddingValues +
            PaddingValues(horizontal = MaterialTheme.padding.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        items(
            items = nodesState,
            key = { node -> node.category.key },
        ) { (category, depth) ->
            ReorderableItem(reorderableState, category.key) {
                CategoryListItem(
                    modifier = Modifier.animateItem(),
                    category = category,
                    depth = depth,
                    isHidden = category.id in hiddenIds,
                    onRename = { onClickRename(category) },
                    onDelete = { onClickDelete(category) },
                    onCreateSubFolder = { onClickCreateSubFolder(category) },
                    onMove = { onClickMove(category) },
                    onToggleHidden = { onClickToggleHidden(category) },
                )
            }
        }
    }
}

private val Category.key inline get() = "category-$id"
