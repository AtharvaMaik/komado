package mihon.feature.books.importing

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import dev.zacsweers.metrox.viewmodel.metroViewModel
import mihon.domain.book.service.EPUB_MEDIA_TYPE

/** The ways of choosing books on the device. */
data class EpubPickers(
    val pickFiles: () -> Unit,
    val pickFolder: () -> Unit,
)

@Composable
fun rememberEpubPickers(): EpubPickers {
    val viewModel = metroViewModel<EpubImportViewModel>()
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.importer.importFiles(uris, fromOtherApp = false)
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(viewModel.importer::importFolder)
    }
    return EpubPickers(
        // Some providers don't know the type of an epub, and what's inside is checked anyway
        pickFiles = { files.launch(arrayOf(EPUB_MEDIA_TYPE, "application/octet-stream")) },
        pickFolder = { folder.launch(null) },
    )
}
