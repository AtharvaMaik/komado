package eu.kanade.presentation.reader.book

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.epub.BookReaderActions
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderPreferences
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderViewModel
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.ContentCopy
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Share
import org.json.JSONObject
import org.readium.r2.shared.publication.Locator
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** What opens over the page for selected text and for the highlights on it. */
@Composable
internal fun AnnotationOverlays(
    state: EpubReaderViewModel.State,
    preferences: EpubReaderPreferences,
    actions: BookReaderActions,
) {
    val selection = state.selection
    if (selection?.action == EpubReaderViewModel.SelectionAction.HIGHLIGHT) {
        Box(modifier = Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) {
            FloatingSurface(modifier = Modifier.padding(bottom = 24.dp)) {
                Row(modifier = Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    HighlightColors(selected = preferences.highlightColor.get()) {
                        actions.highlight(selection.locator, it)
                    }
                    BarButton(
                        MaterialSymbols.Rounded.Close,
                        MR.strings.action_cancel,
                        onClick = actions::cancelSelection,
                    )
                }
            }
        }
    }

    ReaderPanel(
        visible = selection?.action == EpubReaderViewModel.SelectionAction.NOTE,
        onDismiss = actions::cancelSelection,
        heightFraction = null,
        scrim = true,
    ) {
        if (selection != null) NewNote(selection.locator, actions)
    }

    val editing = state.annotations.find { it.id == state.editingId }
    ReaderPanel(
        visible = editing != null,
        onDismiss = { val _ = actions.dismiss() },
        heightFraction = null,
        scrim = true,
    ) {
        if (editing != null) EditAnnotation(editing, actions)
    }
}

@Composable
private fun HighlightColors(selected: Int, onPick: (Int) -> Unit) {
    val names = listOf(
        MR.strings.book_yellow,
        MR.strings.book_green,
        MR.strings.book_blue,
        MR.strings.book_pink,
    )
    EpubReaderPreferences.HIGHLIGHT_COLORS.forEachIndexed { index, color ->
        val name = stringResource(names[index])
        ColorDot(
            color = color,
            selected = color == selected,
            modifier = Modifier
                .clickable(role = Role.RadioButton) { onPick(color) }
                .semantics { contentDescription = name },
        )
    }
}

@Composable
private fun NewNote(locator: Locator, actions: BookReaderActions) {
    val note = rememberTextFieldState()
    Column(modifier = Modifier.padding(horizontal = PanelInset).padding(bottom = 16.dp)) {
        Quote(locator)
        NoteField(note, focused = true)
        Button(
            onClick = { actions.saveNote(locator, note.text.toString()) },
            enabled = note.text.isNotBlank(),
            modifier = Modifier.align(Alignment.End).padding(top = 12.dp),
        ) {
            Text(stringResource(MR.strings.action_save))
        }
    }
}

@Composable
private fun EditAnnotation(annotation: BookAnnotation, actions: BookReaderActions) {
    val note = key(annotation.id) { rememberTextFieldState(annotation.note) }
    var color by remember(annotation.id) { mutableIntStateOf(annotation.color) }
    val locator = remember(annotation.id) { Locator.fromJSON(JSONObject(annotation.locator)) } ?: return
    Column(modifier = Modifier.padding(horizontal = PanelInset).padding(bottom = 16.dp)) {
        Quote(locator)
        Row { HighlightColors(selected = color) { color = it } }
        NoteField(note, focused = false)
        Row(modifier = Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            BarButton(MaterialSymbols.Rounded.Delete, MR.strings.action_delete) {
                actions.deleteAnnotation(annotation.id)
            }
            BarButton(MaterialSymbols.Rounded.ContentCopy, MR.strings.action_copy_to_clipboard) {
                actions.copyText(locator.text.highlight.orEmpty())
            }
            BarButton(MaterialSymbols.Rounded.Share, MR.strings.book_share_quote) {
                actions.shareQuote(annotation.id, color)
            }
            Box(modifier = Modifier.weight(1f))
            Button(onClick = { actions.updateAnnotation(annotation.id, color, note.text.toString()) }) {
                Text(stringResource(MR.strings.action_save))
            }
        }
    }
}

@Composable
private fun Quote(locator: Locator) {
    Text(
        text = locator.text.highlight.orEmpty(),
        style = MaterialTheme.typography.bodyMedium,
        fontStyle = FontStyle.Italic,
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

@Composable
private fun NoteField(note: TextFieldState, focused: Boolean) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (focused) focusRequester.requestFocus()
    }
    BasicTextField(
        state = note,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester),
        decorator = { field ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .heightIn(min = 88.dp, max = 160.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                if (note.text.isEmpty()) {
                    Text(
                        text = stringResource(MR.strings.book_note_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                field()
            }
        },
    )
}
