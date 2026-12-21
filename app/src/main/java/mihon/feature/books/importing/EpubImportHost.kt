package mihon.feature.books.importing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.more.settings.screen.SettingsDataScreen
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import mihon.core.navigation.MangaRoute
import mihon.core.navigation.Navigator
import mihon.feature.books.components.BookConflictDialog
import tachiyomi.source.local.EpubConflict

/** Shows how an import is going over whichever screen is up, and opens the book once a single one is in. */
@Composable
fun EpubImportHost(navigator: Navigator, modifier: Modifier = Modifier) {
    val viewModel = metroViewModel<EpubImportViewModel>()
    val importer = viewModel.importer
    val state by importer.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val storagePicker = SettingsDataScreen.storageLocationPicker(
        storageDirPref = viewModel.storageDirectory,
        onPicked = { importer.answerStorageFolder(true) },
    )

    LaunchedEffect(state.open) {
        val open = state.open ?: return@LaunchedEffect
        importer.onOpened()
        if (open.chapterId != null) {
            context.startActivity(ReaderActivity.newIntent(context, open.mangaId, open.chapterId))
        } else {
            navigator.push(MangaRoute(open.mangaId))
        }
    }

    state.progress?.let {
        EpubImportProgress(progress = it, onCancel = importer::cancel, modifier = modifier)
    }

    when (val question = state.question) {
        EpubImportState.Question.StorageFolder -> EpubStorageFolderDialog(
            onSelect = { storagePicker.launch(null) },
            onDismiss = { importer.answerStorageFolder(false) },
        )
        is EpubImportState.Question.Conflict -> BookConflictDialog(
            title = question.title,
            onReplace = { importer.resolveConflict(EpubConflict.Replace) },
            onKeepBoth = { importer.resolveConflict(EpubConflict.KeepBoth) },
            onDismiss = { importer.resolveConflict(null) },
        )
        null -> state.report?.let { EpubImportReport(report = it, onDismiss = importer::dismissReport) }
    }
}
