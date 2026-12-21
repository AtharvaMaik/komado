package mihon.feature.books

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.TabContent
import mihon.core.navigation.BookCatalogEditRoute
import mihon.core.navigation.BookCatalogRoute
import mihon.core.navigation.BookSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.book.model.BookCatalog
import mihon.feature.books.components.BookConflictHost
import mihon.feature.books.importing.rememberEpubPickers
import tachiyomi.i18n.MR

@Composable
fun booksTab(): TabContent {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<BooksViewModel>()
    val catalogs by viewModel.catalogs.collectAsStateWithLifecycle()

    return TabContent(
        titleRes = MR.strings.book_tab,
        content = { contentPadding, _ ->
            var removing by remember { mutableStateOf<BookCatalog?>(null) }
            val epubPickers = rememberEpubPickers()

            BooksScreen(
                catalogs = catalogs,
                contentPadding = contentPadding,
                onClickSearch = { navigator.push(BookSearchRoute) },
                onClickCatalog = { navigator.push(BookCatalogRoute(it.id)) },
                onClickAdd = { navigator.push(BookCatalogEditRoute()) },
                onClickEdit = { navigator.push(BookCatalogEditRoute(it.id)) },
                onClickRemove = { removing = it },
                onClickImportFiles = epubPickers.pickFiles,
                onClickImportFolder = epubPickers.pickFolder,
            )

            removing?.let { catalog ->
                RemoveCatalogDialog(
                    catalog = catalog,
                    onConfirm = {
                        viewModel.remove(catalog)
                        removing = null
                    },
                    onDismiss = { removing = null },
                )
            }
            BookConflictHost()
        },
    )
}
