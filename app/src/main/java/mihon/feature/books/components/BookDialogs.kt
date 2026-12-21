package mihon.feature.books.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Asks what to do with a book whose title is already in the library. */
@Composable
fun BookConflictDialog(
    title: String,
    onReplace: () -> Unit,
    onKeepBoth: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(MR.strings.book_conflict_title)) },
        text = { Text(text = stringResource(MR.strings.book_conflict_message, title)) },
        confirmButton = {
            TextButton(onClick = onKeepBoth) { Text(text = stringResource(MR.strings.book_conflict_keep_both)) }
            TextButton(onClick = onReplace) { Text(text = stringResource(MR.strings.book_conflict_replace)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(MR.strings.action_cancel)) }
        },
    )
}
