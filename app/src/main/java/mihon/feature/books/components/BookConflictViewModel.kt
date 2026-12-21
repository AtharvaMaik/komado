package mihon.feature.books.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import mihon.feature.books.download.BookDownload
import mihon.feature.books.download.BookDownloader
import tachiyomi.source.local.EpubConflict

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class BookConflictViewModel(
    private val downloader: BookDownloader,
) : ViewModel() {

    val downloads = downloader.downloads

    fun resolve(key: String, onConflict: EpubConflict) = downloader.resolveConflict(key, onConflict)

    fun discard(key: String) = downloader.cancel(key)
}

/** Asks about a finished download whose title is taken, on whichever book screen is showing. */
@Composable
fun BookConflictHost() {
    val viewModel = metroViewModel<BookConflictViewModel>()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val (key, conflict) = downloads.entries
        .firstNotNullOfOrNull { (key, download) -> (download as? BookDownload.Conflict)?.let { key to it } }
        ?: return
    BookConflictDialog(
        title = conflict.title,
        onReplace = { viewModel.resolve(key, EpubConflict.Replace) },
        onKeepBoth = { viewModel.resolve(key, EpubConflict.KeepBoth) },
        onDismiss = { viewModel.discard(key) },
    )
}
