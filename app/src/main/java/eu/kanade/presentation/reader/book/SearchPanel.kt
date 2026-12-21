package eu.kanade.presentation.reader.book

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.epub.BookReaderActions
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderViewModel
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import mihon.icons.materialsymbols.rounded.Close
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

/** The most of the text before a match that's shown, so the match stays in view. */
private const val CONTEXT_BEFORE = 60

/**
 * Searches the book's text, listing matches by chapter.
 */
@Composable
internal fun SearchPanel(search: EpubReaderViewModel.SearchState?, actions: BookReaderActions) {
    val query = rememberTextFieldState(search?.query.orEmpty())
    val currentSearch by rememberUpdatedState(search)
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (query.text.isEmpty()) focusRequester.requestFocus()
    }
    LaunchedEffect(Unit) {
        snapshotFlow { query.text.toString() }.collect { typed ->
            if (typed != currentSearch?.query.orEmpty()) actions.search(typed)
        }
    }

    Row(modifier = Modifier.padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        BarButton(
            icon = MaterialSymbols.AutoMirroredRounded.ArrowBack,
            label = MR.strings.action_bar_up_description,
            onClick = actions::closePanel,
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                .padding(start = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (query.text.isEmpty()) {
                    Text(
                        text = stringResource(MR.strings.book_search),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    state = query,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = { keyboard?.hide() },
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
            if (query.text.isNotEmpty()) {
                BarButton(MaterialSymbols.Rounded.Close, MR.strings.action_reset) { query.clearText() }
            }
        }
    }

    Box(modifier = Modifier.padding(top = 8.dp).height(2.dp).fillMaxWidth()) {
        if (search?.searching == true) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    if (search == null || search.query.isBlank()) return

    if (!search.searching) {
        val count = search.results.size
        Text(
            text = if (count == 0) {
                stringResource(MR.strings.no_results_found)
            } else {
                pluralStringResource(MR.plurals.book_matches, count, count)
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
    }

    LazyColumn {
        search.results.forEachIndexed { index, result ->
            if (index == 0 || search.results[index - 1].chapterTitle != result.chapterTitle) {
                item(key = "chapter-$index", contentType = "chapter") {
                    Text(
                        text = result.chapterTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = PanelInset, end = PanelInset, top = 16.dp, bottom = 4.dp),
                    )
                }
            }
            item(key = index, contentType = "match") {
                val text = buildAnnotatedString {
                    val before = result.before.takeLast(CONTEXT_BEFORE)
                    append(if (before.length < result.before.length) "…$before" else before)
                    val bold = SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    withStyle(bold) { append(result.match) }
                    append(result.after)
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { actions.openSearchResult(index) }
                        .padding(horizontal = PanelInset, vertical = 10.dp),
                )
            }
        }
    }
}
