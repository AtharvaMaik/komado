package eu.kanade.presentation.reader.book

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.ui.reader.epub.BookAlign
import eu.kanade.tachiyomi.ui.reader.epub.BookColumns
import eu.kanade.tachiyomi.ui.reader.epub.BookFont
import eu.kanade.tachiyomi.ui.reader.epub.BookTheme
import eu.kanade.tachiyomi.ui.reader.epub.BookWeight
import eu.kanade.tachiyomi.ui.reader.epub.CornerNumber
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderPreferences
import eu.kanade.tachiyomi.ui.reader.epub.PageTurn
import eu.kanade.tachiyomi.ui.reader.epub.TapZones
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Palette
import mihon.icons.materialsymbols.rounded.Remove
import tachiyomi.core.common.preference.Preference
import tachiyomi.domain.font.model.CustomFont
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.SegmentedControl
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import kotlin.math.roundToInt

private val RULER_LINES = (0..5).toList()

internal enum class AppearanceTab { TEXT, LAYOUT, COLORS }

/** Which colour the picker is changing. */
internal enum class PickedColor { TEXT, PAGE }

/**
 * The settings of how the book looks. They apply to the page above as they change.
 */
@Composable
internal fun AppearancePanel(
    preferences: EpubReaderPreferences,
    customFonts: List<CustomFont> = emptyList(),
    initialTab: AppearanceTab = AppearanceTab.TEXT,
    initialPicking: PickedColor? = null,
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    var picking by rememberSaveable { mutableStateOf(initialPicking) }

    val pickedColor = picking
    if (pickedColor != null) {
        BackHandler { picking = null }
        ColorPicker(preferences, pickedColor, onBack = { picking = null })
        return
    }

    SegmentedControl(
        selectedIndex = tab.ordinal,
        segmentCount = AppearanceTab.entries.size,
        onSegmentClick = { tab = AppearanceTab.entries[it] },
    ) { index, _ ->
        val title = when (AppearanceTab.entries[index]) {
            AppearanceTab.TEXT -> MR.strings.book_tab_text
            AppearanceTab.LAYOUT -> MR.strings.book_layout
            AppearanceTab.COLORS -> MR.strings.book_tab_colors
        }
        Text(stringResource(title), maxLines = 1)
    }
    val scrollState = remember(tab) { androidx.compose.foundation.ScrollState(0) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .padding(bottom = 16.dp),
    ) {
        when (tab) {
            AppearanceTab.TEXT -> TextSettings(preferences, customFonts)
            AppearanceTab.LAYOUT -> LayoutSettings(preferences)
            AppearanceTab.COLORS -> ColorSettings(preferences, onPick = { picking = it })
        }
        TextButton(
            onClick = {
                when (tab) {
                    AppearanceTab.TEXT -> preferences.resetText()
                    AppearanceTab.LAYOUT -> preferences.resetLayout()
                    AppearanceTab.COLORS -> preferences.resetColors()
                }
            },
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp),
        ) {
            Text(stringResource(MR.strings.book_reset))
        }
    }
}

@Composable
private fun TextSettings(preferences: EpubReaderPreferences, customFonts: List<CustomFont>) {
    val fontSize by preferences.fontSize.collectAsState()
    val font by preferences.font.collectAsState()
    val customFont by preferences.customFont.collectAsState()
    val weight by preferences.fontWeight.collectAsState()
    val align by preferences.textAlign.collectAsState()
    val hyphens by preferences.hyphens.collectAsState()
    val publisherStyles by preferences.publisherStyles.collectAsState()

    SizeStepper(
        size = fontSize,
        onChange = { preferences.fontSize.set(it.coerceIn(EpubReaderPreferences.FONT_SIZES)) },
    )
    FontCards(
        selected = font,
        onSelect = {
            preferences.customFont.delete()
            preferences.font.set(it)
        },
        customFonts = customFonts,
        selectedCustom = customFonts.find { it.id == customFont },
        onSelectCustom = { preferences.customFont.set(it.id) },
    )

    PanelLabel(stringResource(MR.strings.book_weight))
    Choices(BookWeight.entries, weight, { stringResource(it.titleRes) }, preferences.fontWeight::set)

    SwitchRow(
        title = stringResource(MR.strings.book_own_styling),
        checked = publisherStyles,
        onCheckedChange = preferences.publisherStyles::set,
    )
    val lineHeight = stringResource(MR.strings.book_line_height)
    PreferenceSlider(preferences, preferences.lineHeight, lineHeight, 10..22) { "%.1f".format(it / 10f) }
    val letterSpacing = stringResource(MR.strings.book_letter_spacing)
    PreferenceSlider(preferences, preferences.letterSpacing, letterSpacing, 0..20) { "%.2f".format(it / 100f) }
    val wordSpacing = stringResource(MR.strings.book_word_spacing)
    PreferenceSlider(preferences, preferences.wordSpacing, wordSpacing, 0..10) { "%.1f".format(it / 10f) }
    val auto = stringResource(MR.strings.book_auto)
    val paragraphSpacing = stringResource(MR.strings.book_paragraph_spacing)
    PreferenceSlider(preferences, preferences.paragraphSpacing, paragraphSpacing, -1..20) {
        if (it == EpubReaderPreferences.AUTO) auto else "%.1f".format(it / 10f)
    }
    val indent = stringResource(MR.strings.book_indent)
    PreferenceSlider(preferences, preferences.paragraphIndent, indent, -1..30) {
        if (it == EpubReaderPreferences.AUTO) auto else "%.1f".format(it / 10f)
    }

    PanelLabel(stringResource(MR.strings.book_alignment))
    Choices(BookAlign.entries, align, { stringResource(it.titleRes) }) {
        preferences.setLayoutStyle(preferences.textAlign, it)
    }
    SwitchRow(
        title = stringResource(MR.strings.book_hyphenation),
        checked = hyphens,
        onCheckedChange = { preferences.setLayoutStyle(preferences.hyphens, it) },
    )
}

@Composable
private fun <T> Choices(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    SegmentedControl(
        selectedIndex = options.indexOf(selected),
        segmentCount = options.size,
        onSegmentClick = { onSelect(options[it]) },
    ) { index, _ ->
        Text(label(options[index]), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** For more options than fit side by side. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceChips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(
        modifier = Modifier.padding(horizontal = PanelInset),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            ChoiceChip(text = label(option), selected = option == selected, onClick = { onSelect(option) })
        }
    }
}

/** A- and A+ around the size, repeating while held. */
@Composable
private fun SizeStepper(size: Int, onChange: (Int) -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PanelInset, vertical = 4.dp)
            .height(52.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepButton(
                icon = MaterialSymbols.Rounded.Remove,
                textSize = 14,
                description = stringResource(MR.strings.book_smaller),
                onStep = { onChange(size - 1) },
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${size * 10}%",
                style = MaterialTheme.typography.titleMedium.tabular,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(72.dp),
            )
            StepButton(
                icon = MaterialSymbols.Rounded.Add,
                textSize = 22,
                description = stringResource(MR.strings.book_larger),
                onStep = { onChange(size + 1) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    textSize: Int,
    description: String,
    onStep: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentStep by rememberUpdatedState(onStep)
    val scope = rememberCoroutineScope()
    Row(
        modifier = modifier
            .fillMaxHeight()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    var repeated = false
                    val repeat = scope.launch {
                        delay(400)
                        repeated = true
                        while (true) {
                            currentStep()
                            delay(120)
                        }
                    }
                    val up = waitForUpOrCancellation()
                    repeat.cancel()
                    if (up != null && !repeated) currentStep()
                }
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
                onClick {
                    currentStep()
                    true
                }
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "A", fontSize = textSize.sp, fontFamily = FontFamily.Serif)
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.padding(start = 2.dp).size(14.dp))
    }
}

/** The fonts, each shown in its own typeface. */
@Composable
private fun FontCards(
    selected: BookFont,
    onSelect: (BookFont) -> Unit,
    customFonts: List<CustomFont>,
    selectedCustom: CustomFont?,
    onSelectCustom: (CustomFont) -> Unit,
) {
    val assets = LocalContext.current.assets
    val typefaces = remember {
        BookFont.entries.associateWith { font ->
            val file = when (font) {
                BookFont.OPEN_DYSLEXIC -> "readium/fonts/OpenDyslexic-Regular.otf"
                else -> font.assets?.regular
            }
            when {
                file != null -> FontFamily(Font(file, assets))
                font == BookFont.MONOSPACE -> FontFamily.Monospace
                else -> FontFamily.Default
            }
        }
    }
    val customTypefaces = remember(customFonts) { customFonts.associate { it.id to FontFamily(Font(it.file)) } }
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        val index = selectedCustom?.let { customFonts.indexOf(it) } ?: (customFonts.size + selected.ordinal)
        listState.scrollToItem((index - 1).coerceAtLeast(0))
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = PanelInset, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(customFonts, key = { it.id }) { font ->
            FontCard(
                name = font.name,
                typeface = customTypefaces[font.id],
                selected = font == selectedCustom,
                onClick = { onSelectCustom(font) },
            )
        }
        items(BookFont.entries, key = { it.name }) { font ->
            FontCard(
                name = stringResource(font.titleRes),
                typeface = typefaces[font],
                selected = selectedCustom == null && font == selected,
                onClick = { onSelect(font) },
            )
        }
    }
}

@Composable
private fun FontCard(name: String, typeface: FontFamily?, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .size(width = 92.dp, height = 76.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(selectionBorder(selected), RoundedCornerShape(16.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = "Aa", fontSize = 24.sp, lineHeight = 30.sp, fontFamily = typeface, maxLines = 1)
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun selectionBorder(selected: Boolean): BorderStroke {
    val scheme = MaterialTheme.colorScheme
    return if (selected) BorderStroke(2.dp, scheme.primary) else BorderStroke(0.5.dp, scheme.outlineVariant)
}

/** A quiet slider over a preference of whole steps. Spacing sliders turn the book's own styling off. */
@Composable
private fun PreferenceSlider(
    preferences: EpubReaderPreferences,
    preference: Preference<Int>,
    title: String,
    range: IntRange,
    changesStyle: Boolean = true,
    format: (Int) -> String,
) {
    val value by preference.collectAsState()
    var dragged by remember { mutableIntStateOf(Int.MIN_VALUE) }
    val shown = if (dragged == Int.MIN_VALUE) value else dragged
    val span = range.last - range.first

    fun valueAt(fraction: Float) = range.first + (fraction * span).roundToInt()
    fun apply(target: Int) {
        if (target == preference.get()) return
        if (changesStyle) preferences.setLayoutStyle(preference, target) else preference.set(target)
    }

    Column(modifier = Modifier.padding(horizontal = PanelInset, vertical = 2.dp)) {
        Row {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                text = format(shown),
                style = MaterialTheme.typography.bodyMedium.tabular,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ThinSlider(
            fraction = (shown - range.first) / span.toFloat(),
            onChange = {
                dragged = valueAt(it)
                apply(dragged)
            },
            onFinish = {
                apply(valueAt(it))
                dragged = Int.MIN_VALUE
            },
            description = title,
            modifier = Modifier.fillMaxWidth().height(32.dp),
        )
    }
}

@Composable
private fun LayoutSettings(preferences: EpubReaderPreferences) {
    val scroll by preferences.scroll.collectAsState()
    val pageTurn by preferences.pageTurn.collectAsState()
    val columns by preferences.columns.collectAsState()
    val tapZones by preferences.tapZones.collectAsState()
    val cornerNumber by preferences.cornerNumber.collectAsState()
    val volumeKeys by preferences.volumeKeys.collectAsState()
    val keepScreenOn by preferences.keepScreenOn.collectAsState()

    Row(
        modifier = Modifier.padding(horizontal = PanelInset, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ModeCard(
            title = stringResource(MR.strings.book_layout_paginated),
            scrolling = false,
            selected = !scroll,
            onClick = { preferences.scroll.set(false) },
            modifier = Modifier.weight(1f),
        )
        ModeCard(
            title = stringResource(MR.strings.book_layout_scroll),
            scrolling = true,
            selected = scroll,
            onClick = { preferences.scroll.set(true) },
            modifier = Modifier.weight(1f),
        )
    }

    if (!scroll) {
        PanelLabel(stringResource(MR.strings.book_animation))
        ChoiceChips(PageTurn.entries, pageTurn, { stringResource(it.titleRes) }, preferences.pageTurn::set)
    }
    PanelLabel(stringResource(MR.strings.book_columns))
    Choices(BookColumns.entries, columns, { stringResource(it.titleRes) }, preferences.columns::set)

    val margins = stringResource(MR.strings.book_margins)
    PreferenceSlider(preferences, preferences.margins, margins, 0..20, changesStyle = false) {
        "%.1f".format(it / 10f)
    }

    PanelLabel(stringResource(MR.strings.book_tap_zones))
    Choices(TapZones.entries, tapZones, { stringResource(it.titleRes) }, preferences.tapZones::set)

    PanelLabel(stringResource(MR.strings.book_corner_number))
    ChoiceChips(CornerNumber.entries, cornerNumber, { stringResource(it.titleRes) }, preferences.cornerNumber::set)
    Spacer(modifier = Modifier.height(4.dp))
    SwitchRow(stringResource(MR.strings.book_volume_keys), volumeKeys, preferences.volumeKeys::set)
    SwitchRow(stringResource(MR.strings.pref_keep_screen_on), keepScreenOn, preferences.keepScreenOn::set)
}

/** A small drawing of pages side by side, or of one long page. */
@Composable
private fun ModeCard(
    title: String,
    scrolling: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val lineColor = scheme.outline
    val pageColor = scheme.surface
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surfaceContainerHigh)
            .border(selectionBorder(selected), RoundedCornerShape(16.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(modifier = Modifier.size(width = 72.dp, height = 56.dp)) {
            val radius = CornerRadius(4.dp.toPx())
            fun page(x: Float, y: Float, width: Float, height: Float) {
                drawRoundRect(pageColor, Offset(x, y), Size(width, height), radius)
            }
            fun lines(x: Float, y: Float, width: Float, count: Int) {
                repeat(count) { line ->
                    drawRoundRect(
                        color = lineColor,
                        topLeft = Offset(x, y + line * 7.dp.toPx()),
                        size = Size(if (line % 3 == 2) width * 0.6f else width, 2.dp.toPx()),
                        cornerRadius = CornerRadius(1.dp.toPx()),
                    )
                }
            }
            val inset = 5.dp.toPx()
            if (scrolling) {
                val width = 40.dp.toPx()
                val left = (size.width - width) / 2
                page(left, 0f, width, size.height)
                lines(left + inset, inset, width - inset * 2, count = 8)
            } else {
                val width = (size.width - 4.dp.toPx()) / 2
                listOf(0f, width + 4.dp.toPx()).forEach { left ->
                    page(left, 0f, width, size.height)
                    lines(left + inset, inset + 2.dp.toPx(), width - inset * 2, count = 6)
                }
            }
        }
        Text(text = title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun ColorSettings(preferences: EpubReaderPreferences, onPick: (PickedColor) -> Unit) {
    val colors = rememberBookColors(preferences)
    val matchSystem by preferences.matchSystem.collectAsState()
    val lightTheme by preferences.lightTheme.collectAsState()
    val darkTheme by preferences.darkTheme.collectAsState()
    val dimImages by preferences.dimImages.collectAsState()
    val eveningWarmth by preferences.eveningWarmth.collectAsState()
    val edgeBrightness by preferences.edgeBrightness.collectAsState()
    val rulerLines by preferences.rulerLines.collectAsState()

    if (matchSystem) {
        PanelLabel(stringResource(MR.strings.book_light_theme))
        Swatches(preferences, lightTheme, preferences.lightTheme::set)
        PanelLabel(stringResource(MR.strings.book_dark_theme))
        Swatches(preferences, darkTheme, preferences.darkTheme::set)
    } else {
        Swatches(preferences, preferences.currentTheme(colors.isDark), preferences::selectTheme)
    }
    val system = stringResource(MR.strings.book_brightness_system)
    val brightness = stringResource(MR.strings.book_brightness)
    PreferenceSlider(preferences, preferences.brightness, brightness, -1..100, changesStyle = false) {
        if (it == EpubReaderPreferences.AUTO) system else "$it%"
    }
    val off = stringResource(MR.strings.off)
    val warmth = stringResource(MR.strings.book_warmth)
    PreferenceSlider(preferences, preferences.warmth, warmth, 0..100, changesStyle = false) {
        if (it == 0) off else "$it%"
    }
    SwitchRow(stringResource(MR.strings.book_evening_warmth), eveningWarmth, preferences.eveningWarmth::set)

    ColorRow(stringResource(MR.strings.book_text_color), colors.text) { onPick(PickedColor.TEXT) }
    ColorRow(stringResource(MR.strings.book_page_color), colors.page) { onPick(PickedColor.PAGE) }
    SwitchRow(stringResource(MR.strings.book_match_system), matchSystem, preferences.matchSystem::set)
    SwitchRow(stringResource(MR.strings.book_dim_images), dimImages, preferences.dimImages::set)
    SwitchRow(stringResource(MR.strings.book_edge_brightness), edgeBrightness, preferences.edgeBrightness::set)

    PanelLabel(stringResource(MR.strings.book_ruler))
    Choices(RULER_LINES, rulerLines, { if (it == 0) off else it.toString() }, preferences.rulerLines::set)
    if (rulerLines > 0) {
        Text(
            text = stringResource(MR.strings.book_ruler_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = PanelInset, vertical = 4.dp),
        )
    }
}

@Composable
private fun Swatches(preferences: EpubReaderPreferences, selected: BookTheme, onSelect: (BookTheme) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
        BookTheme.entries.forEach { theme ->
            val colors = preferences.colorsOf(theme)
            val isSelected = theme == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(theme) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .border(selectionBorder(isSelected), CircleShape)
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(Color(colors.page)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "Aa", color = Color(colors.text), fontSize = 14.sp, fontFamily = FontFamily.Serif)
                }
                Text(
                    text = stringResource(theme.titleRes),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ColorRow(title: String, color: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = false, role = Role.Button, onClick = onClick)
            .height(52.dp)
            .padding(horizontal = PanelInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Icon(
            imageVector = MaterialSymbols.Rounded.Palette,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(Color(color), CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        )
    }
}
