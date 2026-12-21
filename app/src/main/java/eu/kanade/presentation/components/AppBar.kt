package eu.kanade.presentation.components

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults.rememberTooltipPositionProvider
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.drop
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.MoreVert
import mihon.icons.materialsymbols.rounded.Search
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.clearFocusOnSoftKeyboardHide
import tachiyomi.presentation.core.util.runOnEnterKeyPressed
import tachiyomi.presentation.core.util.secondaryItemAlpha
import tachiyomi.presentation.core.util.showSoftKeyboard
import kotlin.math.roundToInt

@Composable
fun AppBar(
    title: String?,

    modifier: Modifier = Modifier,
    backgroundColor: Color? = null,
    // Text
    subtitle: String? = null,
    // Up button
    navigateUp: (() -> Unit)? = null,
    navigationIcon: ImageVector? = null,
    // Menu
    actions: @Composable RowScope.() -> Unit = {},
    // Action mode
    actionModeCounter: Int = 0,
    onCancelActionMode: () -> Unit = {},
    actionModeActions: @Composable RowScope.() -> Unit = {},

    scrollBehavior: TopAppBarScrollBehavior? = null,
    largeTitle: Boolean = false,
) {
    val isActionMode by remember(actionModeCounter) {
        derivedStateOf { actionModeCounter > 0 }
    }

    AppBar(
        modifier = modifier,
        backgroundColor = backgroundColor,
        titleContent = {
            if (isActionMode) {
                AppBarTitle(actionModeCounter.toString())
            } else {
                AppBarTitle(title, subtitle = subtitle)
            }
        },
        navigateUp = navigateUp,
        navigationIcon = navigationIcon,
        actions = {
            if (isActionMode) {
                actionModeActions()
            } else {
                actions()
            }
        },
        isActionMode = isActionMode,
        onCancelActionMode = onCancelActionMode,
        scrollBehavior = scrollBehavior,
        largeTitle = largeTitle,
    )
}

/**
 * @param largeTitle Shows the title large under the bar, collapsing into a small centred title as content scrolls
 * under it. Give it an exit-until-collapsed [scrollBehavior].
 * @param showLargeTitle Whether the large title is shown in [largeTitle] mode, such as not while searching.
 */
@Composable
fun AppBar(
    // Title
    titleContent: @Composable () -> Unit,

    modifier: Modifier = Modifier,
    backgroundColor: Color? = null,
    // Up button
    navigateUp: (() -> Unit)? = null,
    navigationIcon: ImageVector? = null,
    // Menu
    actions: @Composable RowScope.() -> Unit = {},
    // Action mode
    isActionMode: Boolean = false,
    onCancelActionMode: () -> Unit = {},

    scrollBehavior: TopAppBarScrollBehavior? = null,
    largeTitle: Boolean = false,
    showLargeTitle: Boolean = largeTitle && !isActionMode,
) {
    val navigationIconContent: @Composable () -> Unit = {
        if (isActionMode) {
            IconButton(onClick = onCancelActionMode) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Close,
                    contentDescription = stringResource(MR.strings.action_cancel),
                )
            }
        } else {
            navigateUp?.let {
                IconButton(onClick = it) {
                    UpIcon(navigationIcon = navigationIcon)
                }
            }
        }
    }
    val containerColor = backgroundColor ?: MaterialTheme.colorScheme.surfaceColorAtElevation(
        elevation = if (isActionMode) 3.dp else 0.dp,
    )

    if (largeTitle) {
        LargeTitleTopAppBar(
            titleContent = titleContent,
            navigationIcon = navigationIconContent,
            actions = actions,
            showLargeTitle = showLargeTitle,
            containerColor = containerColor,
            scrollBehavior = scrollBehavior,
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier,
    ) {
        TopAppBar(
            navigationIcon = navigationIconContent,
            title = titleContent,
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = containerColor),
            scrollBehavior = scrollBehavior,
        )
    }
}

@Composable
private fun LargeTitleTopAppBar(
    titleContent: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    showLargeTitle: Boolean,
    containerColor: Color,
    scrollBehavior: TopAppBarScrollBehavior?,
    modifier: Modifier,
) {
    val state = scrollBehavior?.state
    val largeTitleHeightPx = with(LocalDensity.current) { LargeTitleHeight.toPx() }
    if (state != null) {
        SideEffect {
            val limit = if (showLargeTitle) -largeTitleHeightPx else 0f
            if (state.heightOffsetLimit != limit) state.heightOffsetLimit = limit
        }
    }
    // Read only in layout and drawing lambdas, so collapsing doesn't recompose the bar
    val collapsedFraction = { if (showLargeTitle) state?.collapsedFraction ?: 0f else 1f }
    val separatorColor = MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(containerColor)
                val separatorAlpha = if (showLargeTitle) collapsedFraction() else 0f
                if (separatorAlpha > 0f) {
                    val strokeWidth = 0.5.dp.toPx()
                    drawLine(
                        color = separatorColor.copy(alpha = separatorColor.alpha * separatorAlpha),
                        start = Offset(0f, size.height - strokeWidth / 2),
                        end = Offset(size.width, size.height - strokeWidth / 2),
                        strokeWidth = strokeWidth,
                    )
                }
            }
            .windowInsetsPadding(TopAppBarDefaults.windowInsets),
    ) {
        CenteredTitleBar(
            navigationIcon = navigationIcon,
            actions = actions,
            titleAlpha = { ((collapsedFraction() - 0.5f) * 2f).coerceIn(0f, 1f) },
            title = {
                ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp)) {
                    titleContent()
                }
            },
        )
        if (showLargeTitle) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clipToBounds()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val heightOffset = state?.heightOffset ?: 0f
                        val visibleHeight = (placeable.height + heightOffset).roundToInt().coerceAtLeast(0)
                        layout(placeable.width, visibleHeight) {
                            placeable.place(0, visibleHeight - placeable.height)
                        }
                    }
                    .height(LargeTitleHeight)
                    .graphicsLayer { alpha = (1f - collapsedFraction() * 1.5f).coerceIn(0f, 1f) }
                    .padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
                contentAlignment = Alignment.BottomStart,
            ) {
                ProvideTextStyle(MaterialTheme.typography.headlineLarge) {
                    titleContent()
                }
            }
        }
    }
}

/**
 * A bar with the title centred on the screen, moved aside only as far as needed to clear the icons.
 */
@Composable
private fun CenteredTitleBar(
    navigationIcon: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    titleAlpha: () -> Float,
    title: @Composable () -> Unit,
) {
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .height(CompactBarHeight)
            .padding(horizontal = 4.dp),
        content = {
            Box { navigationIcon() }
            Box(modifier = Modifier.graphicsLayer { alpha = titleAlpha() }) { title() }
            Row(verticalAlignment = Alignment.CenterVertically, content = actions)
        },
    ) { measurables, constraints ->
        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val navigationPlaceable = measurables[0].measure(looseConstraints)
        val actionsPlaceable = measurables[2].measure(looseConstraints)
        val gap = 12.dp.roundToPx()
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val titleMaxWidth = (width - navigationPlaceable.width - actionsPlaceable.width - gap * 2).coerceAtLeast(0)
        val titlePlaceable = measurables[1].measure(looseConstraints.copy(maxWidth = titleMaxWidth))
        val titleMinX = navigationPlaceable.width + gap
        val titleMaxX = (width - actionsPlaceable.width - gap - titlePlaceable.width).coerceAtLeast(titleMinX)
        val titleX = ((width - titlePlaceable.width) / 2).coerceIn(titleMinX, titleMaxX)
        layout(width, height) {
            navigationPlaceable.placeRelative(0, (height - navigationPlaceable.height) / 2)
            titlePlaceable.placeRelative(titleX, (height - titlePlaceable.height) / 2)
            actionsPlaceable.placeRelative(width - actionsPlaceable.width, (height - actionsPlaceable.height) / 2)
        }
    }
}

private val CompactBarHeight = 56.dp
private val LargeTitleHeight = 52.dp

@Composable
fun AppBarTitle(
    title: String?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Column(modifier = modifier) {
        title?.let {
            Text(
                text = it,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        subtitle?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.basicMarquee(
                    repeatDelayMillis = 2_000,
                ),
            )
        }
    }
}

@Composable
fun AppBarActions(
    actions: List<AppBar.AppBarAction>,
) {
    var showMenu by remember { mutableStateOf(false) }

    actions.filterIsInstance<AppBar.Action>().forEach {
        TooltipBox(
            positionProvider = rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = {
                PlainTooltip {
                    Text(it.title)
                }
            },
            state = rememberTooltipState(),
            focusable = false,
        ) {
            IconButton(
                onClick = it.onClick,
                enabled = it.enabled,
            ) {
                Icon(
                    imageVector = it.icon,
                    tint = it.iconTint ?: LocalContentColor.current,
                    contentDescription = it.title,
                )
            }
        }
    }

    val overflowActions = actions.filterIsInstance<AppBar.OverflowAction>()
    if (overflowActions.isNotEmpty()) {
        TooltipBox(
            positionProvider = rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = {
                PlainTooltip {
                    Text(stringResource(MR.strings.action_menu_overflow_description))
                }
            },
            state = rememberTooltipState(),
            focusable = false,
        ) {
            IconButton(
                onClick = { showMenu = !showMenu },
            ) {
                Icon(
                    MaterialSymbols.Rounded.MoreVert,
                    contentDescription = stringResource(MR.strings.action_menu_overflow_description),
                )
            }
        }

        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
        ) {
            overflowActions.forEach {
                DropdownMenuItem(
                    onClick = {
                        it.onClick()
                        showMenu = false
                    },
                    text = { Text(it.title, fontWeight = FontWeight.Normal) },
                )
            }
        }
    }
}

/**
 * @param searchEnabled Set to false if you don't want to show search action.
 * @param searchQuery If null, use normal toolbar.
 * @param placeholderText If null, [MR.strings.action_search_hint] is used.
 */
@Composable
fun SearchToolbar(
    searchQuery: String?,
    onChangeSearchQuery: (String?) -> Unit,
    modifier: Modifier = Modifier,
    titleContent: @Composable () -> Unit = {},
    navigateUp: (() -> Unit)? = null,
    searchEnabled: Boolean = true,
    placeholderText: String? = null,
    onSearch: (String) -> Unit = {},
    onClickCloseSearch: () -> Unit = { onChangeSearchQuery(null) },
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    largeTitle: Boolean = false,
) {
    val focusRequester = remember { FocusRequester() }
    val searchFieldState = rememberTextFieldState(searchQuery.orEmpty())
    val currentOnChangeSearchQuery by rememberUpdatedState(onChangeSearchQuery)
    val searchOpen by rememberUpdatedState(searchQuery != null)

    LaunchedEffect(searchFieldState) {
        snapshotFlow { searchFieldState.text.toString() }
            .drop(1)
            .collect { if (searchOpen) currentOnChangeSearchQuery(it) }
    }
    LaunchedEffect(searchQuery) {
        when {
            searchQuery == null -> searchFieldState.clearText()
            searchQuery != searchFieldState.text.toString() -> {
                searchFieldState.setTextAndPlaceCursorAtEnd(searchQuery)
            }
        }
    }

    AppBar(
        modifier = modifier,
        titleContent = {
            if (searchQuery == null) return@AppBar titleContent()

            val keyboardController = LocalSoftwareKeyboardController.current
            val focusManager = LocalFocusManager.current
            val inputModeManager = LocalInputModeManager.current

            val searchAndClearFocus: () -> Unit = f@{
                val query = searchFieldState.text.toString()
                if (query.isBlank()) return@f
                onSearch(query)
                focusManager.clearFocus()
                keyboardController?.hide()
                if (inputModeManager.inputMode == InputMode.Keyboard) {
                    focusManager.moveFocus(FocusDirection.Next)
                }
            }

            BasicTextField(
                state = searchFieldState,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .runOnEnterKeyPressed(action = searchAndClearFocus)
                    .showSoftKeyboard(remember { searchQuery.isEmpty() })
                    .clearFocusOnSoftKeyboardHide(),
                textStyle = MaterialTheme.typography.titleMedium.copy(
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Normal,
                    fontSize = 18.sp,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = { searchAndClearFocus() },
                lineLimits = TextFieldLineLimits.SingleLine,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.onBackground),
                interactionSource = interactionSource,
                decorator = TextFieldDefaults.decorator(
                    state = searchFieldState,
                    enabled = true,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    outputTransformation = null,
                    interactionSource = interactionSource,
                    placeholder = {
                        Text(
                            modifier = Modifier.secondaryItemAlpha(),
                            text = (placeholderText ?: stringResource(MR.strings.action_search_hint)),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Normal,
                            ),
                        )
                    },
                    container = {},
                ),
            )
        },
        navigateUp = if (searchQuery == null) navigateUp else onClickCloseSearch,
        actions = {
            key("search") {
                val onClick = { onChangeSearchQuery("") }

                if (!searchEnabled) {
                    // Don't show search action
                } else if (searchQuery == null) {
                    TooltipBox(
                        positionProvider = rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                        tooltip = {
                            PlainTooltip {
                                Text(stringResource(MR.strings.action_search))
                            }
                        },
                        state = rememberTooltipState(),
                        focusable = false,
                    ) {
                        IconButton(
                            onClick = onClick,
                        ) {
                            Icon(
                                MaterialSymbols.Rounded.Search,
                                contentDescription = stringResource(MR.strings.action_search),
                            )
                        }
                    }
                } else if (searchQuery.isNotEmpty()) {
                    TooltipBox(
                        positionProvider = rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                        tooltip = {
                            PlainTooltip {
                                Text(stringResource(MR.strings.action_reset))
                            }
                        },
                        state = rememberTooltipState(),
                        focusable = false,
                    ) {
                        IconButton(
                            onClick = {
                                searchFieldState.clearText()
                                onClick()
                                focusRequester.requestFocus()
                            },
                        ) {
                            Icon(
                                MaterialSymbols.Rounded.Close,
                                contentDescription = stringResource(MR.strings.action_reset),
                            )
                        }
                    }
                }
            }

            key("actions") { actions() }
        },
        isActionMode = false,
        scrollBehavior = scrollBehavior,
        largeTitle = largeTitle,
        showLargeTitle = largeTitle && searchQuery == null,
    )
}

@Composable
fun UpIcon(
    modifier: Modifier = Modifier,
    navigationIcon: ImageVector? = null,
) {
    val icon = navigationIcon
        ?: MaterialSymbols.AutoMirroredRounded.ArrowBack
    Icon(
        imageVector = icon,
        contentDescription = stringResource(MR.strings.action_bar_up_description),
        modifier = modifier,
    )
}

sealed interface AppBar {
    sealed interface AppBarAction

    data class Action(
        val title: String,
        val icon: ImageVector,
        val iconTint: Color? = null,
        val onClick: () -> Unit,
        val enabled: Boolean = true,
    ) : AppBarAction

    data class OverflowAction(
        val title: String,
        val onClick: () -> Unit,
    ) : AppBarAction
}
