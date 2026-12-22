package eu.kanade.tachiyomi.ui.category

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.util.fastMap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.category.CategoryScreen
import eu.kanade.presentation.category.components.CategoryCreateDialog
import eu.kanade.presentation.category.components.CategoryDeleteDialog
import eu.kanade.presentation.category.components.CategoryRenameDialog
import eu.kanade.presentation.category.components.MoveToFolderDialog
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.flow.collectLatest
import mihon.core.navigation.LocalNavigator
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen

@Composable
fun CategoryScreen() {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<CategoryViewModel>()

    val state by viewModel.state.collectAsStateWithLifecycle()

    if (state is CategoryScreenState.Loading) {
        LoadingScreen()
        return
    }

    val successState = state as CategoryScreenState.Success

    CategoryScreen(
        state = successState,
        onClickCreate = { viewModel.showDialog(CategoryDialog.Create()) },
        onClickRename = { viewModel.showDialog(CategoryDialog.Rename(it)) },
        onClickDelete = { viewModel.showDialog(CategoryDialog.Delete(it)) },
        onClickCreateSubFolder = { viewModel.showDialog(CategoryDialog.Create(parent = it)) },
        onClickMove = { viewModel.showDialog(CategoryDialog.Move(it)) },
        onClickToggleHidden = viewModel::toggleHidden,
        onChangeOrder = viewModel::changeOrder,
        navigateUp = navigator::pop,
    )

    when (val dialog = successState.dialog) {
        null -> {}
        is CategoryDialog.Create -> {
            CategoryCreateDialog(
                onDismissRequest = viewModel::dismissDialog,
                onCreate = { viewModel.createCategory(it, dialog.parent?.id) },
                categories = successState.categories.fastMap { it.name },
                title = if (dialog.parent != null) {
                    stringResource(MR.strings.action_new_sub_folder_in, dialog.parent.name)
                } else {
                    stringResource(MR.strings.action_add_category)
                },
            )
        }
        is CategoryDialog.Move -> {
            MoveToFolderDialog(
                tree = successState.tree,
                initialFolderId = dialog.category.parentId,
                onDismissRequest = viewModel::dismissDialog,
                onConfirm = { viewModel.moveCategory(dialog.category, it) },
                disabledIds = successState.tree.descendantIds(dialog.category.id) + dialog.category.id,
            )
        }
        is CategoryDialog.Rename -> {
            CategoryRenameDialog(
                onDismissRequest = viewModel::dismissDialog,
                onRename = { viewModel.renameCategory(dialog.category, it) },
                categories = successState.categories.fastMap { it.name },
                category = dialog.category.name,
            )
        }
        is CategoryDialog.Delete -> {
            CategoryDeleteDialog(
                onDismissRequest = viewModel::dismissDialog,
                onDelete = { viewModel.deleteCategory(dialog.category.id) },
                category = dialog.category.name,
                subFolderCount = successState.tree.descendantIds(dialog.category.id).size,
            )
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collectLatest { event ->
            if (event is CategoryEvent.LocalizedMessage) {
                context.toast(event.stringRes)
            }
        }
    }
}
