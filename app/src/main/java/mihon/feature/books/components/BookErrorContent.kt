package mihon.feature.books.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.WebViewRoute
import mihon.domain.book.model.BookCatalogError
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** An error inside a page that has other content, with a way to try again. */
@Composable
fun BookErrorContent(error: BookCatalogError, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(error.messageRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (error is BookCatalogError.Verification) VerifyOceanAccess(error)
        TextButton(onClick = onRetry) {
            Text(text = stringResource(MR.strings.action_retry))
        }
    }
}

@Composable
fun VerifyOceanAccess(error: BookCatalogError.Verification) {
    val navigator = LocalNavigator.current
    TextButton(onClick = { navigator.push(WebViewRoute(error.url, useSystemUserAgent = true)) }) {
        Text(stringResource(MR.strings.book_ocean_verify))
    }
}
