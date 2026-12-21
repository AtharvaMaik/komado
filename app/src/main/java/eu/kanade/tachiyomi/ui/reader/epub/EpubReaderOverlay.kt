package eu.kanade.tachiyomi.ui.reader.epub

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.reader.ReaderPageIndicator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.FormatListBulleted
import mihon.icons.materialsymbols.rounded.Settings
import org.readium.r2.shared.publication.Link
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.CheckboxItem
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.SettingsChipRow
import tachiyomi.presentation.core.components.SliderItem
import tachiyomi.presentation.core.components.material.Slider
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import kotlin.math.roundToInt

private val barsSlideAnimationSpec = spring(
    dampingRatio = 0.85f,
    stiffness = 400f,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)
private val barsFadeAnimationSpec = spring<Float>(stiffness = 400f)

private const val PERMILLE = 1000

/**
 * The menus drawn over the book: the app bars, the page indicator and the contents and settings sheets.
 */
@Composable
fun EpubReaderOverlay(
    state: EpubReaderViewModel.State,
    showPageNumber: Boolean,
    selectedTheme: EpubReaderPreferences.Theme,
    preferences: EpubReaderPreferences,
    onNavigateUp: () -> Unit,
    onSeek: (Float) -> Unit,
    onSelectLink: (Link) -> Unit,
    onOpenDialog: (EpubReaderViewModel.Dialog) -> Unit,
    onCloseDialog: () -> Unit,
) {
    val position = state.locator?.locations?.position ?: 0
    Box(modifier = Modifier.fillMaxSize()) {
        if (!state.menuVisible && showPageNumber) {
            ReaderPageIndicator(
                currentPage = position,
                totalPages = state.positionCount,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            )
        }

        EpubReaderAppBars(
            visible = state.menuVisible,
            bookTitle = state.manga?.title,
            chapterTitle = state.locator?.title ?: state.chapter?.name,
            progress = state.progress,
            onNavigateUp = onNavigateUp,
            onSeek = onSeek,
            onClickContents = { onOpenDialog(EpubReaderViewModel.Dialog.Contents) },
            onClickSettings = { onOpenDialog(EpubReaderViewModel.Dialog.Settings) },
        )
    }

    when (state.dialog) {
        EpubReaderViewModel.Dialog.Contents -> EpubContentsSheet(
            links = state.tableOfContents,
            currentHref = state.locator?.href?.toString(),
            onSelectLink = {
                onCloseDialog()
                onSelectLink(it)
            },
            onDismissRequest = onCloseDialog,
        )
        EpubReaderViewModel.Dialog.Settings -> EpubSettingsSheet(
            preferences = preferences,
            selectedTheme = selectedTheme,
            onDismissRequest = onCloseDialog,
        )
        null -> {}
    }
}

@Composable
private fun EpubReaderAppBars(
    visible: Boolean,
    bookTitle: String?,
    chapterTitle: String?,
    progress: Float,
    onNavigateUp: () -> Unit,
    onSeek: (Float) -> Unit,
    onClickContents: () -> Unit,
    onClickSettings: () -> Unit,
) {
    val backgroundColor = MaterialTheme.colorScheme
        .surfaceColorAtElevation(3.dp)
        .copy(alpha = if (isSystemInDarkTheme()) 0.9f else 0.95f)

    Column(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(barsSlideAnimationSpec) { -it } + fadeIn(barsFadeAnimationSpec),
            exit = slideOutVertically(barsSlideAnimationSpec) { -it } + fadeOut(barsFadeAnimationSpec),
        ) {
            AppBar(
                modifier = Modifier.background(backgroundColor),
                backgroundColor = Color.Transparent,
                title = bookTitle,
                subtitle = chapterTitle,
                navigateUp = onNavigateUp,
                actions = {
                    AppBarActions(
                        listOf(
                            AppBar.Action(
                                title = stringResource(MR.strings.book_contents),
                                icon = MaterialSymbols.AutoMirroredRounded.FormatListBulleted,
                                onClick = onClickContents,
                            ),
                            AppBar.Action(
                                title = stringResource(MR.strings.action_settings),
                                icon = MaterialSymbols.Rounded.Settings,
                                onClick = onClickSettings,
                            ),
                        ),
                    )
                },
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(barsSlideAnimationSpec) { it } + fadeIn(barsFadeAnimationSpec),
            exit = slideOutVertically(barsSlideAnimationSpec) { it } + fadeOut(barsFadeAnimationSpec),
        ) {
            ProgressBar(
                progress = progress,
                onSeek = onSeek,
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .background(backgroundColor, CircleShape)
                    .padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
private fun ProgressBar(
    progress: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Shown while dragging, as the book only reports where it is once it's there
    var draggedPermille by remember { mutableStateOf<Int?>(null) }
    val shownPermille = draggedPermille ?: (progress * PERMILLE).roundToInt()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        Slider(
            value = shownPermille,
            onValueChange = { draggedPermille = it },
            valueRange = 0..PERMILLE,
            steps = 0,
            onValueChangeFinished = {
                draggedPermille?.let { onSeek(it.toFloat() / PERMILLE) }
                draggedPermille = null
            },
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${shownPermille / 10}%",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun EpubContentsSheet(
    links: List<Link>,
    currentHref: String?,
    onSelectLink: (Link) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val entries = remember(links) { flattenContents(links, depth = 0) }
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column {
            HeadingItem(MR.strings.book_contents)
            LazyColumn {
                items(entries) { (link, depth) ->
                    val isCurrent = currentHref != null && link.href.toString().substringBefore('#') == currentHref
                    Text(
                        text = link.title.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isCurrent) FontWeight.Bold else null,
                        color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.Unspecified,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectLink(link) }
                            .padding(
                                start = MaterialTheme.padding.medium + (depth * 16).dp,
                                end = MaterialTheme.padding.medium,
                                top = MaterialTheme.padding.small,
                                bottom = MaterialTheme.padding.small,
                            ),
                    )
                }
            }
        }
    }
}

private fun flattenContents(links: List<Link>, depth: Int): List<Pair<Link, Int>> {
    return links.flatMap { link -> listOf(link to depth) + flattenContents(link.children, depth + 1) }
}

@Composable
private fun EpubSettingsSheet(
    preferences: EpubReaderPreferences,
    selectedTheme: EpubReaderPreferences.Theme,
    onDismissRequest: () -> Unit,
) {
    val fontSize by preferences.fontSize.collectAsState()
    val font by preferences.font.collectAsState()
    val lineHeight by preferences.lineHeight.collectAsState()
    val margins by preferences.margins.collectAsState()
    val scroll by preferences.scroll.collectAsState()

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = MaterialTheme.padding.medium),
        ) {
            SettingsChipRow(MR.strings.pref_category_theme) {
                EpubReaderPreferences.Theme.entries.forEach { theme ->
                    FilterChip(
                        selected = theme == selectedTheme,
                        onClick = { preferences.theme.set(theme.name) },
                        label = { Text(stringResource(theme.titleRes)) },
                    )
                }
            }
            SettingsChipRow(MR.strings.book_layout) {
                FilterChip(
                    selected = !scroll,
                    onClick = { preferences.scroll.set(false) },
                    label = { Text(stringResource(MR.strings.book_layout_paginated)) },
                )
                FilterChip(
                    selected = scroll,
                    onClick = { preferences.scroll.set(true) },
                    label = { Text(stringResource(MR.strings.book_layout_scroll)) },
                )
            }
            SettingsChipRow(MR.strings.book_font) {
                EpubReaderPreferences.Font.entries.forEach { entry ->
                    FilterChip(
                        selected = entry == font,
                        onClick = { preferences.font.set(entry) },
                        label = { Text(stringResource(entry.titleRes)) },
                    )
                }
            }
            SliderItem(
                value = fontSize,
                valueRange = 5..25,
                label = stringResource(MR.strings.book_font_size),
                valueString = "${fontSize * 10}%",
                onChange = preferences.fontSize::set,
            )
            SliderItem(
                value = lineHeight,
                valueRange = 10..20,
                label = stringResource(MR.strings.book_line_height),
                valueString = "%.1f".format(lineHeight / 10f),
                onChange = {
                    preferences.lineHeight.set(it)
                    // The book's own styles would override it
                    preferences.publisherStyles.set(false)
                },
            )
            SliderItem(
                value = margins,
                valueRange = 0..20,
                label = stringResource(MR.strings.book_margins),
                valueString = "%.1f".format(margins / 10f),
                onChange = preferences.margins::set,
            )
            CheckboxItem(
                label = stringResource(MR.strings.book_publisher_styles),
                pref = preferences.publisherStyles,
            )
        }
    }
}
