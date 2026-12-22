package mihon.feature.books.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBarTitle
import eu.kanade.presentation.components.SearchToolbar
import eu.kanade.presentation.library.components.rememberLibraryItemStyle
import kotlinx.serialization.json.Json
import mihon.core.navigation.BookCatalogRoute
import mihon.core.navigation.BookRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.WebViewRoute
import mihon.domain.book.model.Book
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookFacet
import mihon.domain.book.model.BookSection
import mihon.feature.books.components.BookConflictHost
import mihon.feature.books.components.BookErrorContent
import mihon.feature.books.components.BookGridItem
import mihon.feature.books.components.BookPill
import mihon.feature.books.components.BookPlaceholder
import mihon.feature.books.components.BookSectionRow
import mihon.feature.books.components.messageRes
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Public
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.GroupPosition
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.util.plus

private const val PLACEHOLDER_COUNT = 12

/** How many items from the end the next page is asked for. */
private const val LOAD_AHEAD = 9

@Composable
fun BookCatalogScreen(route: BookCatalogRoute) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<BookCatalogViewModel, BookCatalogViewModel.Factory> { create(route) }
    val state by viewModel.state.collectAsStateWithLifecycle()

    BookCatalogContent(
        state = state,
        coverAuthorization = viewModel::coverAuthorization,
        navigateUp = navigator::pop,
        onQueryChange = viewModel::setQuery,
        onSearch = viewModel::search,
        onClickFacet = viewModel::selectFacet,
        onClickSection = {
            navigator.push(BookCatalogRoute(route.catalogId, url = it.url, title = it.title))
        },
        onClickBook = { navigator.push(BookRoute(route.catalogId, Json.encodeToString(it))) },
        onRefresh = viewModel::refresh,
        onVerify = { navigator.push(WebViewRoute(it.url, useSystemUserAgent = true)) },
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
        onRetryMore = viewModel::retryMore,
    )
    BookConflictHost()
}

@Composable
fun BookCatalogContent(
    state: BookCatalogViewModel.State,
    coverAuthorization: (String?) -> String?,
    navigateUp: () -> Unit,
    onQueryChange: (String?) -> Unit,
    onSearch: (String) -> Unit,
    onClickFacet: (BookFacet) -> Unit,
    onClickSection: (BookSection) -> Unit,
    onClickBook: (Book) -> Unit,
    onRefresh: () -> Unit,
    onVerify: (BookCatalogError.Verification) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryMore: () -> Unit,
) {
    Scaffold(
        topBarScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
        topBar = { scrollBehavior ->
            SearchToolbar(
                titleContent = { AppBarTitle(state.title) },
                navigateUp = navigateUp,
                searchEnabled = state.searchable,
                searchQuery = state.query,
                onChangeSearchQuery = onQueryChange,
                onSearch = onSearch,
                scrollBehavior = scrollBehavior,
                largeTitle = true,
            )
        },
    ) { contentPadding ->
        val isEmpty = state.books.isEmpty() && state.sections.isEmpty()
        val error = state.error
        when {
            error != null && isEmpty -> EmptyScreen(
                message = stringResource(error.messageRes),
                modifier = Modifier.padding(contentPadding),
                actions = listOfNotNull(
                    if (error is BookCatalogError.Verification) {
                        EmptyScreenAction(
                            stringRes = MR.strings.book_ocean_verify,
                            icon = MaterialSymbols.Rounded.Public,
                            onClick = { onVerify(error) },
                        )
                    } else {
                        null
                    },
                    EmptyScreenAction(
                        stringRes = MR.strings.action_retry,
                        icon = MaterialSymbols.Rounded.Refresh,
                        onClick = onRetry,
                    ),
                ),
            )
            !state.loading && isEmpty && state.nextUrl == null -> EmptyScreen(
                stringRes = if (state.query != null) MR.strings.book_no_results else MR.strings.book_nothing_here,
                modifier = Modifier.padding(contentPadding),
            )
            else -> PullRefresh(
                refreshing = state.refreshing,
                enabled = !state.loading,
                onRefresh = onRefresh,
                indicatorPadding = PaddingValues(top = contentPadding.calculateTopPadding()),
            ) {
                BookGrid(
                    state = state,
                    contentPadding = contentPadding,
                    coverAuthorization = coverAuthorization,
                    onClickFacet = onClickFacet,
                    onClickSection = onClickSection,
                    onClickBook = onClickBook,
                    onRetry = onRetry,
                    onLoadMore = onLoadMore,
                    onRetryMore = onRetryMore,
                )
            }
        }
    }
}

@Composable
private fun BookGrid(
    state: BookCatalogViewModel.State,
    contentPadding: PaddingValues,
    coverAuthorization: (String?) -> String?,
    onClickFacet: (BookFacet) -> Unit,
    onClickSection: (BookSection) -> Unit,
    onClickBook: (Book) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryMore: () -> Unit,
) {
    val coverShape = rememberLibraryItemStyle().coverShape
    val gridState = rememberLazyGridState()
    LoadMoreEffect(gridState, state.nextUrl, state.books.size, state.sections.size, onLoadMore)

    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding + PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.facets.isNotEmpty()) {
            fullSpanItem(key = "facets") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .bleed(16.dp)
                        .padding(bottom = 8.dp),
                ) {
                    items(state.facets, key = { "${it.group}/${it.url}" }) { facet ->
                        BookPill(text = facet.title, selected = facet.active, onClick = { onClickFacet(facet) })
                    }
                }
            }
        }
        state.error?.let { error ->
            fullSpanItem(key = "error") { BookErrorContent(error, onRetry) }
        }
        itemsIndexed(
            items = state.sections,
            key = { _, section -> "section/${section.url}" },
            span = { _, _ -> GridItemSpan(maxLineSpan) },
            contentType = { _, _ -> "section" },
        ) { index, section ->
            BookSectionRow(
                title = section.title,
                description = section.description,
                position = GroupPosition.of(index, state.sections.size),
                onClick = { onClickSection(section) },
                modifier = Modifier.bleed(16.dp),
            )
        }
        if (state.sections.isNotEmpty()) {
            fullSpanItem(key = "sectionsEnd") { Box(Modifier.padding(bottom = 16.dp)) }
        }

        if (state.loading) {
            items(count = PLACEHOLDER_COUNT, key = { "placeholder/$it" }) {
                BookPlaceholder(coverShape, Modifier.padding(bottom = 16.dp))
            }
        } else {
            items(
                items = state.books,
                key = { book -> "book/${book.key}" },
                contentType = { "book" },
            ) { book ->
                BookGridItem(
                    book = book,
                    coverShape = coverShape,
                    authorization = coverAuthorization(book.coverUrl),
                    inLibrary = state.libraryBooks.find(state.catalogId, book) != null,
                    onClick = { onClickBook(book) },
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            }
        }

        if (state.loadingMore) {
            fullSpanItem(key = "more") {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                }
            }
        }
        state.moreError?.let { error ->
            fullSpanItem(key = "moreError") { BookErrorContent(error, onRetryMore) }
        }
    }
}

private fun LazyGridScope.fullSpanItem(key: String, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = key) { content() }
}

/** Widens a full width grid item past the grid's side padding of [inset]. */
private fun Modifier.bleed(inset: Dp): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth + inset.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) {
        placeable.place((constraints.maxWidth - width) / 2, 0)
    }
}

/** Asks for the next page once the end is near, also when a page adds too little to scroll. */
@Composable
private fun LoadMoreEffect(
    gridState: LazyGridState,
    nextUrl: String?,
    bookCount: Int,
    sectionCount: Int,
    onLoadMore: () -> Unit,
) {
    val isNearEnd by remember(gridState) {
        derivedStateOf {
            val layout = gridState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            lastVisible >= layout.totalItemsCount - LOAD_AHEAD
        }
    }
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(isNearEnd, nextUrl, bookCount, sectionCount) {
        if (isNearEnd && nextUrl != null) currentOnLoadMore()
    }
}
