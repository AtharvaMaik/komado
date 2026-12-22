package eu.kanade.presentation.reader.book

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.epub.Recap
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

/** What was read last, for picking up a book after a while. */
@Composable
internal fun RecapCard(recap: Recap, onContinue: () -> Unit, modifier: Modifier = Modifier) {
    FloatingSurface(modifier = modifier.widthIn(max = 420.dp), shape = RoundedCornerShape(24.dp)) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(text = stringResource(MR.strings.book_recap_title), style = MaterialTheme.typography.titleMedium)
            Text(
                text = pluralStringResource(MR.plurals.book_recap_away, recap.daysAway, recap.daysAway),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                text = recap.text,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Serif,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(vertical = 12.dp)
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState()),
            )
            Button(onClick = onContinue, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(MR.strings.book_recap_continue))
            }
        }
    }
}
