package mihon.feature.books.notes

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.tachiyomi.util.system.toShareIntent
import kotlinx.coroutines.launch
import mihon.core.navigation.LocalNavigator
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.annotation.service.BookNotesFormat
import tachiyomi.domain.annotation.service.exportFileName
import tachiyomi.i18n.MR

/** Stands for every book in the choice of what to export, as no chapter has this id. */
private const val ALL_BOOKS = 0L

@Composable
fun BookNotesScreen() {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<BookNotesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    /** The chapter whose notes are being exported, or [ALL_BOOKS]. */
    var exporting by rememberSaveable { mutableStateOf<Long?>(null) }
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var format by rememberSaveable { mutableStateOf(BookNotesFormat.MARKDOWN) }

    val contract = remember(format) { ActivityResultContracts.CreateDocument(format.mimeType) }
    val createDocument = rememberLauncherForActivityResult(contract) { uri ->
        val chapterId = exporting
        if (uri != null && chapterId != null) {
            viewModel.save(uri, chapterId.takeIf { it != ALL_BOOKS }, format)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                // Shown on the side, so the next deletion replaces it rather than waiting for it to go
                is BookNotesViewModel.Event.Deleted -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch {
                        val result = snackbarHostState.showSnackbar(
                            message = context.stringResource(MR.strings.book_notes_deleted),
                            actionLabel = context.stringResource(MR.strings.book_notes_undo),
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete(event.annotation)
                    }
                }
                is BookNotesViewModel.Event.Share -> {
                    context.startActivity(event.uri.toShareIntent(context, type = event.format.mimeType))
                }
                BookNotesViewModel.Event.Saved -> launch {
                    snackbarHostState.showSnackbar(context.stringResource(MR.strings.book_notes_exported))
                }
                BookNotesViewModel.Event.ExportFailed -> launch {
                    snackbarHostState.showSnackbar(context.stringResource(MR.strings.book_notes_export_failed))
                }
            }
        }
    }

    BookNotesContent(
        state = state,
        snackbarHostState = snackbarHostState,
        navigateUp = navigator::pop,
        onSearch = viewModel::search,
        onSelectType = viewModel::selectType,
        onSelectColor = viewModel::selectColor,
        onClearFilter = viewModel::clearFilter,
        onOpen = { context.startActivity(openBookNoteIntent(context, it)) },
        onDelete = viewModel::delete,
        onExport = { chapterId ->
            exporting = chapterId ?: ALL_BOOKS
            sheetOpen = true
        },
    )

    if (sheetOpen) {
        val chapterId = exporting
        AdaptiveSheet(onDismissRequest = { sheetOpen = false }) {
            val book = state.groups.find { it.chapterId == chapterId }?.title
            BookNotesExportOptions(
                bookTitle = book,
                format = format,
                onSelectFormat = { format = it },
                onSave = {
                    sheetOpen = false
                    val title = book ?: context.stringResource(MR.strings.book_notes_title)
                    createDocument.launch(exportFileName(title, format))
                },
                onShare = {
                    sheetOpen = false
                    viewModel.share(chapterId.takeIf { it != ALL_BOOKS }, format)
                },
            )
        }
    }
}
