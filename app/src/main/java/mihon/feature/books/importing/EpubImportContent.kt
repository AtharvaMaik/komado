package mihon.feature.books.importing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

/** A card that floats above the tab bar, leaving the app usable while books are imported. */
@Composable
fun EpubImportProgress(progress: EpubImportState.Progress, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val counted = (progress as? EpubImportState.Progress.Importing)?.takeIf { it.total > 1 }
    Surface(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 16.dp, end = 16.dp, bottom = 88.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        // This color matches the surface variant in some themes, which would grey out the text
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 10.dp,
    ) {
        Column(
            modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = when {
                        counted != null -> {
                            stringResource(MR.strings.epub_importing_count, counted.current, counted.total)
                        }
                        progress is EpubImportState.Progress.Importing -> stringResource(MR.strings.epub_importing)
                        else -> stringResource(MR.strings.epub_import_preparing)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
                TextButton(onClick = onCancel) { Text(text = stringResource(MR.strings.action_cancel)) }
            }
            val barModifier = Modifier
                .fillMaxWidth()
                .padding(end = 12.dp)
            if (counted != null) {
                LinearProgressIndicator(
                    progress = { (counted.current - 1f) / counted.total },
                    modifier = barModifier,
                )
            } else {
                LinearProgressIndicator(modifier = barModifier)
            }
        }
    }
}

@Composable
fun EpubStorageFolderDialog(onSelect: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(MR.strings.epub_import_folder_title)) },
        text = { Text(text = stringResource(MR.strings.epub_import_pick_folder)) },
        confirmButton = {
            TextButton(onClick = onSelect) {
                Text(text = stringResource(MR.strings.onboarding_storage_action_select))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(MR.strings.action_cancel)) }
        },
    )
}

@Composable
fun EpubImportReport(report: EpubImportState.Report, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            val title = when (report) {
                is EpubImportState.Report.Failed -> MR.strings.epub_import_error
                is EpubImportState.Report.Finished -> MR.strings.epub_import_finished
            }
            Text(text = stringResource(title))
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (report) {
                    is EpubImportState.Report.Failed -> FailedBook(report.book)
                    is EpubImportState.Report.Finished -> Summary(report.summary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(MR.strings.action_ok)) }
        },
    )
}

@Composable
private fun Summary(summary: EpubImportSummary) {
    if (summary.total == 0) {
        Text(text = stringResource(MR.strings.epub_import_none_found))
        return
    }
    Column {
        Text(text = pluralStringResource(MR.plurals.epub_import_added, summary.added, summary.added))
        if (summary.alreadyThere > 0) {
            Text(
                text = pluralStringResource(
                    MR.plurals.epub_import_already_there,
                    summary.alreadyThere,
                    summary.alreadyThere,
                ),
            )
        }
        if (summary.failed.isNotEmpty()) {
            val failed = summary.failed.size
            Text(
                text = pluralStringResource(MR.plurals.epub_import_failed, failed, failed),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    summary.failed.forEach { FailedBook(it) }
}

@Composable
private fun FailedBook(book: FailedEpub) {
    Column {
        if (book.name.isNotEmpty()) {
            Text(
                text = book.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(text = stringResource(book.error.messageRes))
    }
}

private val EpubImportError.messageRes: StringResource
    get() = when (this) {
        EpubImportError.NotEpub -> MR.strings.epub_error_not_epub
        EpubImportError.Damaged -> MR.strings.epub_error_damaged
        EpubImportError.Protected -> MR.strings.epub_error_protected
        EpubImportError.TooLarge -> MR.strings.epub_error_too_large
        EpubImportError.Unreadable -> MR.strings.epub_error_unreadable
        EpubImportError.NoFolder -> MR.strings.epub_import_pick_folder
        EpubImportError.Failed -> MR.strings.book_error_import
    }
