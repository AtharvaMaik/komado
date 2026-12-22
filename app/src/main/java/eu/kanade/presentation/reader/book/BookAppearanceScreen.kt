package eu.kanade.presentation.reader.book

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import mihon.app.di.appGraph
import mihon.core.navigation.LocalNavigator
import mihon.feature.books.fonts.BookFontsViewModel
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

/** The book reader's own settings sheet as a screen, so there's nothing to keep in step between the two. */
@Composable
fun BookAppearanceScreen() {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val preferences = remember { context.appGraph.epubReaderPreferences }
    val fonts by metroViewModel<BookFontsViewModel>().state.collectAsStateWithLifecycle()

    Scaffold(
        topBarScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(),
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.book_settings_title),
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(contentPadding)) {
            AppearancePanel(preferences, fonts.fonts.orEmpty())
        }
    }
}
