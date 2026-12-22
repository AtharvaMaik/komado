package mihon.feature.books.book

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.library.components.rememberLibraryItemStyle
import eu.kanade.presentation.more.settings.screen.SettingsDataScreen
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import mihon.core.navigation.BookCatalogRoute
import mihon.core.navigation.BookRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookLink
import mihon.feature.books.components.BookConflictHost
import mihon.feature.books.components.BookCover
import mihon.feature.books.components.BookErrorContent
import mihon.feature.books.components.BookPill
import mihon.feature.books.components.BookSectionRow
import mihon.feature.books.components.VerifyOceanAccess
import mihon.feature.books.components.messageRes
import mihon.feature.books.download.BookDownload
import mihon.feature.books.download.BookDownloadError
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Book
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Download
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.GroupPosition
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import java.util.Locale

@Composable
fun BookScreen(route: BookRoute) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val viewModel = assistedMetroViewModel<BookViewModel, BookViewModel.Factory> {
        create(route.catalogId, route.book)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val pickFolder = SettingsDataScreen.storageLocationPicker(
        storageDirPref = viewModel.storageDirectory,
        onPicked = viewModel::download,
    )

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                BookViewModel.Event.PickFolder -> {
                    val result = snackbarHostState.showSnackbar(
                        message = context.stringResource(MR.strings.epub_import_pick_folder),
                        actionLabel = context.stringResource(MR.strings.onboarding_storage_action_select),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) pickFolder.launch(null)
                }
                is BookViewModel.Event.Read -> {
                    context.startActivity(ReaderActivity.newIntent(context, event.mangaId, event.chapterId))
                }
                is BookViewModel.Event.OpenEntry -> navigator.push(MangaRoute(event.mangaId))
            }
        }
    }

    BookContent(
        state = state,
        snackbarHostState = snackbarHostState,
        coverAuthorization = viewModel::coverAuthorization,
        navigateUp = navigator::pop,
        onDownload = viewModel::download,
        onCancel = viewModel::cancelDownload,
        onRead = viewModel::read,
        onRetryDetails = viewModel::loadDetails,
        onClickSubject = { navigator.push(BookCatalogRoute(route.catalogId, query = it)) },
        onClickRelated = { navigator.push(BookCatalogRoute(route.catalogId, url = it.url, title = it.title)) },
    )
    state.verification?.let { OceanDownloadDialog(it, viewModel::finishVerification) }
    BookConflictHost()
}

@Composable
fun BookContent(
    state: BookViewModel.State,
    snackbarHostState: SnackbarHostState,
    coverAuthorization: (String?) -> String?,
    navigateUp: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRead: () -> Unit,
    onRetryDetails: () -> Unit,
    onClickSubject: (String) -> Unit,
    onClickRelated: (BookLink) -> Unit,
) {
    val book = state.book
    Scaffold(
        topBar = { AppBar(title = null, navigateUp = navigateUp) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(contentPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val coverShape = rememberLibraryItemStyle().coverShape
            BookCover(
                url = book.coverUrl,
                title = book.title,
                author = book.authors.firstOrNull(),
                shape = coverShape,
                authorization = coverAuthorization(book.coverUrl),
                large = true,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .width(184.dp),
            )
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 20.dp),
                )
                if (book.authors.isNotEmpty()) {
                    Text(
                        text = book.authors.joinToString(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                val facts = bookFacts(state)
                if (facts.isNotEmpty()) {
                    Text(
                        text = facts,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                BookAction(
                    state = state,
                    onDownload = onDownload,
                    onCancel = onCancel,
                    onRead = onRead,
                    modifier = Modifier.padding(top = 20.dp),
                )
                state.detailsError?.let { BookErrorContent(it, onRetryDetails) }
                book.summary?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                    )
                }
            }

            if (book.subjects.isNotEmpty()) {
                SectionTitle(stringResource(MR.strings.book_subjects))
                FlowRow(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    // Pills that can be tapped already keep their distance with their touch target
                    verticalArrangement = Arrangement.spacedBy(if (state.searchable) 0.dp else 8.dp),
                ) {
                    book.subjects.forEach { subject ->
                        BookPill(
                            text = subject,
                            onClick = { onClickSubject(subject) }.takeIf { state.searchable },
                        )
                    }
                }
            }
            if (book.related.isNotEmpty()) {
                SectionTitle(stringResource(MR.strings.book_related))
                book.related.forEachIndexed { index, link ->
                    BookSectionRow(
                        title = link.title,
                        description = null,
                        position = GroupPosition.of(index, book.related.size),
                        onClick = { onClickRelated(link) },
                    )
                }
            }
            Box(Modifier.padding(bottom = 24.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 8.dp),
    )
}

/** Language, year and size, as far as the catalog tells them. */
@Composable
private fun bookFacts(state: BookViewModel.State): String {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val language = state.book.language?.let { code ->
        Locale.forLanguageTag(code).getDisplayLanguage(locale).ifEmpty { code }
    }
    val year = state.book.published?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
    val size = state.fileLength?.let { Formatter.formatShortFileSize(context, it) }
    return listOfNotNull(language, year, size).joinToString(" · ")
}

@Composable
private fun BookAction(
    state: BookViewModel.State,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val buttonModifier = Modifier
        .widthIn(max = 320.dp)
        .fillMaxWidth()
        .heightIn(min = 52.dp)
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (val download = state.download) {
            BookDownload.Queued -> ProgressButton(
                label = stringResource(MR.strings.book_download_queued),
                progress = null,
                onCancel = onCancel,
                modifier = buttonModifier,
            )
            is BookDownload.Downloading -> ProgressButton(
                label = download.progress
                    ?.let { stringResource(MR.strings.book_downloading_percent, (it * 100).toInt()) }
                    ?: stringResource(MR.strings.book_downloading),
                progress = download.progress,
                onCancel = onCancel,
                modifier = buttonModifier,
            )
            BookDownload.Importing, is BookDownload.Conflict -> FilledTonalButton(
                onClick = {},
                enabled = false,
                modifier = buttonModifier,
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(
                    text = stringResource(MR.strings.book_adding),
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            is BookDownload.Failed -> {
                val message = when (val error = download.error) {
                    is BookDownloadError.Catalog -> error.error.messageRes
                    BookDownloadError.NotABook -> MR.strings.book_error_not_epub
                    BookDownloadError.Protected -> MR.strings.epub_error_protected
                    BookDownloadError.NoFolder -> MR.strings.epub_import_pick_folder
                    BookDownloadError.Import -> MR.strings.book_error_import
                }
                Text(
                    text = stringResource(message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                val reason = (download.error as? BookDownloadError.Catalog)?.error
                if (reason is BookCatalogError.Verification) VerifyOceanAccess(reason)
                ActionButton(
                    label = stringResource(MR.strings.action_retry),
                    icon = MaterialSymbols.Rounded.Download,
                    onClick = onDownload,
                    modifier = buttonModifier,
                )
            }
            null -> IdleAction(state, onDownload, onRead, buttonModifier)
        }
    }
}

@Composable
private fun IdleAction(
    state: BookViewModel.State,
    onDownload: () -> Unit,
    onRead: () -> Unit,
    modifier: Modifier,
) {
    when {
        state.libraryMangaId != null -> ActionButton(
            label = stringResource(MR.strings.book_read),
            icon = MaterialSymbols.Rounded.Book,
            onClick = onRead,
            modifier = modifier,
        )
        state.loadingDetails -> FilledTonalButton(onClick = {}, enabled = false, modifier = modifier) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(
                text = stringResource(MR.strings.book_loading_details),
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        state.book.downloads.isNotEmpty() -> ActionButton(
            label = stringResource(MR.strings.book_download),
            icon = MaterialSymbols.Rounded.Download,
            onClick = onDownload,
            modifier = modifier,
        )
        // A failure to load the details says so itself
        state.detailsError == null -> Text(
            text = stringResource(MR.strings.book_not_free),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ActionButton(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier) {
    Button(onClick = onClick, modifier = modifier) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(start = ButtonDefaults.IconSpacing),
        )
    }
}

/** A button showing how far a download is, which cancels it. */
@Composable
private fun ProgressButton(label: String, progress: Float?, onCancel: () -> Unit, modifier: Modifier) {
    val cancelLabel = stringResource(MR.strings.book_download_cancel)
    FilledTonalButton(onClick = onCancel, modifier = modifier) {
        Box(contentAlignment = Alignment.Center) {
            val ringModifier = Modifier.size(28.dp)
            if (progress == null) {
                CircularProgressIndicator(ringModifier, strokeWidth = 2.5.dp)
            } else {
                CircularProgressIndicator(progress = { progress }, modifier = ringModifier, strokeWidth = 2.5.dp)
            }
            Icon(
                imageVector = MaterialSymbols.Rounded.Close,
                contentDescription = cancelLabel,
                modifier = Modifier.size(16.dp),
            )
        }
        Row(Modifier.padding(start = 12.dp)) {
            Text(text = label, style = MaterialTheme.typography.titleSmall)
        }
    }
}
