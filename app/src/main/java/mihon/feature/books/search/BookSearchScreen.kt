package mihon.feature.books.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.SearchToolbar
import eu.kanade.presentation.library.components.rememberLibraryItemStyle
import kotlinx.serialization.json.Json
import mihon.core.navigation.BookCatalogRoute
import mihon.core.navigation.BookRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.book.model.Book
import mihon.domain.book.model.BookCatalog
import mihon.feature.books.components.BookConflictHost
import mihon.feature.books.components.BookErrorContent
import mihon.feature.books.components.BookGridItem
import mihon.feature.books.components.BookPlaceholder
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen

private val RowCoverWidth = 112.dp

@Composable
fun BookSearchScreen() {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<BookSearchViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    BookSearchContent(
        state = state,
        coverAuthorization = viewModel::coverAuthorization,
        navigateUp = navigator::pop,
        onQueryChange = viewModel::setQuery,
        onSearch = viewModel::search,
        onClickSeeAll = { navigator.push(BookCatalogRoute(it.catalog.id, query = it.term)) },
        onClickBook = { catalog, book -> navigator.push(BookRoute(catalog.id, Json.encodeToString(book))) },
        onRetry = viewModel::retry,
    )
    BookConflictHost()
}

@Composable
fun BookSearchContent(
    state: BookSearchViewModel.State,
    coverAuthorization: (BookCatalog, String?) -> String?,
    navigateUp: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onClickSeeAll: (BookSearchViewModel.CatalogResult) -> Unit,
    onClickBook: (BookCatalog, Book) -> Unit,
    onRetry: (BookSearchViewModel.CatalogResult) -> Unit,
) {
    Scaffold(
        topBar = {
            SearchToolbar(
                searchQuery = state.query,
                onChangeSearchQuery = { onQueryChange(it.orEmpty()) },
                placeholderText = stringResource(MR.strings.book_search_all),
                onSearch = onSearch,
                // Closing the field leaves the screen, which is nothing but the search
                onClickCloseSearch = navigateUp,
                navigateUp = navigateUp,
            )
        },
    ) { contentPadding ->
        if (state.results.isEmpty()) {
            EmptyScreen(
                stringRes = MR.strings.book_search_prompt,
                modifier = Modifier.padding(contentPadding),
            )
            return@Scaffold
        }
        val coverShape = rememberLibraryItemStyle().coverShape
        LazyColumn(contentPadding = contentPadding) {
            items(state.results, key = { it.catalog.id }) { result ->
                ResultHeader(result, onClickSeeAll = { onClickSeeAll(result) })
                val books = result.books
                when {
                    result.error != null -> BookErrorContent(result.error, onRetry = { onRetry(result) })
                    books == null -> LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        userScrollEnabled = false,
                    ) {
                        items(count = 4) {
                            BookPlaceholder(coverShape, Modifier.width(RowCoverWidth))
                        }
                    }
                    books.isEmpty() -> Text(
                        text = stringResource(MR.strings.book_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    else -> LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(books, key = { it.key }) { book ->
                            BookGridItem(
                                book = book,
                                coverShape = coverShape,
                                authorization = coverAuthorization(result.catalog, book.coverUrl),
                                inLibrary = state.libraryBooks.find(result.catalog.id, book) != null,
                                onClick = { onClickBook(result.catalog, book) },
                                modifier = Modifier.width(RowCoverWidth),
                            )
                        }
                    }
                }
            }
            if (state.unsearchable.isNotEmpty()) {
                item(key = "unsearchable") {
                    Text(
                        text = stringResource(
                            MR.strings.book_search_unavailable,
                            state.unsearchable.joinToString(),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultHeader(result: BookSearchViewModel.CatalogResult, onClickSeeAll: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = result.catalog.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!result.books.isNullOrEmpty()) {
            TextButton(onClick = onClickSeeAll) {
                Text(text = stringResource(MR.strings.book_see_all))
            }
        }
    }
}
