package eu.kanade.tachiyomi.ui.reader.epub

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.more.settings.screen.SettingsDataScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.domain.manga.interactor.ImportEpub
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.i18n.MR

private const val EPUB_MEDIA_TYPE = "application/epub+zip"

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class ImportEpubViewModel(
    private val storageManager: StorageManager,
    private val importEpub: ImportEpub,
    storagePreferences: StoragePreferences,
) : ViewModel() {

    val storageDirectory = storagePreferences.baseStorageDirectory

    private val eventChannel = Channel<Event>()
    val events = eventChannel.receiveAsFlow()

    fun start() {
        viewModelScope.launch {
            val hasFolder = withContext(Dispatchers.IO) { storageManager.getLocalSourceDirectory() != null }
            eventChannel.send(if (hasFolder) Event.PickBook else Event.PickFolder)
        }
    }

    fun import(uri: Uri) {
        viewModelScope.launch {
            eventChannel.send(Event.Importing)
            val event = try {
                importEpub(uri)?.let { Event.Imported(it.id) } ?: Event.PickFolder
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                logcat(LogPriority.ERROR, e)
                Event.Error
            }
            eventChannel.send(event)
        }
    }

    sealed interface Event {
        data object PickFolder : Event
        data object PickBook : Event
        data object Importing : Event
        data class Imported(val mangaId: Long) : Event
        data object Error : Event
    }
}

/**
 * Returns the action that imports an epub picked from the device into the library, asking for a storage folder first
 * when none is set. [onImported] gets the id of the imported entry.
 */
@Composable
fun rememberImportEpub(snackbarHostState: SnackbarHostState, onImported: (Long) -> Unit): () -> Unit {
    val viewModel = metroViewModel<ImportEpubViewModel>()
    val context = LocalContext.current
    val pickBook = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::import)
    }
    val pickFolder = SettingsDataScreen.storageLocationPicker(
        storageDirPref = viewModel.storageDirectory,
        onPicked = { pickBook.launch(arrayOf(EPUB_MEDIA_TYPE)) },
    )

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ImportEpubViewModel.Event.PickBook -> pickBook.launch(arrayOf(EPUB_MEDIA_TYPE))
                ImportEpubViewModel.Event.PickFolder -> launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = context.stringResource(MR.strings.epub_import_pick_folder),
                        actionLabel = context.stringResource(MR.strings.onboarding_storage_action_select),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) pickFolder.launch(null)
                }
                ImportEpubViewModel.Event.Importing -> launch {
                    snackbarHostState.showSnackbar(
                        message = context.stringResource(MR.strings.epub_importing),
                        duration = SnackbarDuration.Indefinite,
                    )
                }
                is ImportEpubViewModel.Event.Imported -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    onImported(event.mangaId)
                }
                ImportEpubViewModel.Event.Error -> launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.stringResource(MR.strings.epub_import_error))
                }
            }
        }
    }

    return remember(viewModel) { viewModel::start }
}
