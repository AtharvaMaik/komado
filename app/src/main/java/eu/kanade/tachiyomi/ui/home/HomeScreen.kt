package eu.kanade.tachiyomi.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.result.LocalResultEventBus
import androidx.navigation3.runtime.result.ResultEffect
import eu.kanade.domain.ui.model.StartScreen
import eu.kanade.domain.ui.model.TabLabelsMode
import eu.kanade.presentation.util.rememberAnimatedVectorPainter
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.browse.BrowseShowExtensionsEvent
import eu.kanade.tachiyomi.ui.browse.BrowseTab
import eu.kanade.tachiyomi.ui.history.HistoryTab
import eu.kanade.tachiyomi.ui.library.LibrarySearchEvent
import eu.kanade.tachiyomi.ui.library.LibraryTab
import eu.kanade.tachiyomi.ui.more.MoreTab
import eu.kanade.tachiyomi.ui.updates.UpdatesTab
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.Serializable
import mihon.app.di.appGraph
import mihon.core.navigation.DownloadQueueRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.core.navigation.Navigator
import mihon.core.navigation.NavigatorDisplay
import mihon.core.navigation.predictiveBackPop
import mihon.core.navigation.rememberNavigator
import mihon.core.navigation.rememberPredictiveBackNavEntryDecorator
import mihon.presentation.core.util.isTabletUi
import soup.compose.material.motion.animation.materialFadeThroughIn
import soup.compose.material.motion.animation.materialFadeThroughOut
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.LocalFloatingBarInset
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

@Serializable
sealed interface TopLevelRoute : NavKey {

    val reselectEventKey: String
        get() = "TabReselectEvent:$this"

    @Composable
    fun options(isSelected: Boolean): TabOptions

    @Serializable
    data object Library : TopLevelRoute {
        @Composable
        override fun options(isSelected: Boolean): TabOptions {
            val image = AnimatedImageVector.animatedVectorResource(R.drawable.animated_library)
            return TabOptions(
                title = stringResource(MR.strings.label_library),
                icon = rememberAnimatedVectorPainter(image, isSelected),
            )
        }
    }

    @Serializable
    data object Updates : TopLevelRoute {
        @Composable
        override fun options(isSelected: Boolean): TabOptions {
            val image = AnimatedImageVector.animatedVectorResource(R.drawable.animated_updates)
            return TabOptions(
                title = stringResource(MR.strings.label_recent_updates),
                icon = rememberAnimatedVectorPainter(image, isSelected),
            )
        }
    }

    @Serializable
    data object History : TopLevelRoute {
        @Composable
        override fun options(isSelected: Boolean): TabOptions {
            val image = AnimatedImageVector.animatedVectorResource(R.drawable.animated_history)
            return TabOptions(
                title = stringResource(MR.strings.label_recent_manga),
                icon = rememberAnimatedVectorPainter(image, isSelected),
            )
        }
    }

    @Serializable
    data object Browse : TopLevelRoute {
        @Composable
        override fun options(isSelected: Boolean): TabOptions {
            val enter = AnimatedImageVector.animatedVectorResource(R.drawable.animated_browse_enter)
            val exit = AnimatedImageVector.animatedVectorResource(R.drawable.animated_browse_exit)
            return TabOptions(
                title = stringResource(MR.strings.browse),
                icon = rememberAnimatedVectorPainter(enter, exit, isSelected),
            )
        }
    }

    @Serializable
    data object More : TopLevelRoute {
        @Composable
        override fun options(isSelected: Boolean): TabOptions {
            val enter = AnimatedImageVector.animatedVectorResource(R.drawable.animated_more_enter)
            val exit = AnimatedImageVector.animatedVectorResource(R.drawable.animated_more_exit)
            return TabOptions(
                title = stringResource(MR.strings.label_more),
                icon = rememberAnimatedVectorPainter(enter, exit, isSelected),
            )
        }
    }
}

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val uiPreferences = remember { context.appGraph.uiPreferences }
    val startRoute = remember { uiPreferences.startScreen.get().route }
    val tabNavigator = rememberNavigator(startRoute)
    val navigator = LocalNavigator.current
    val resultEventBus = LocalResultEventBus.current
    val tabletUi = isTabletUi()
    val tabLabels by uiPreferences.tabLabels.collectAsState()
    // Phones get the floating bar drawn over the content instead of the scaffold's bar
    val navigationSuiteType = if (tabletUi) {
        NavigationSuiteType.NavigationRail
    } else {
        NavigationSuiteType.None
    }
    val navigationSuiteState = rememberNavigationSuiteScaffoldState()
    LaunchedEffect(navigationSuiteState, tabletUi) {
        if (tabletUi) navigationSuiteState.show()
    }
    var floatingBarVisible by rememberSaveable { mutableStateOf(true) }

    ResultEffect<ShowBottomNavEvent> {
        floatingBarVisible = it.visible
        if (tabletUi || it.visible) {
            navigationSuiteState.show()
        } else {
            navigationSuiteState.hide()
        }
    }

    NavigationSuiteScaffold(
        navigationSuiteType = navigationSuiteType,
        state = navigationSuiteState,
        navigationSuiteColors = NavigationSuiteDefaults.colors(
            navigationRailContainerColor = MaterialTheme.colorScheme
                .surfaceColorAtElevation(3.dp),
        ),
        navigationItemVerticalArrangement = Arrangement.Center,
        navigationItems = {
            TABS.fastForEach { NavigationSuiteItem(it, tabNavigator, navigationSuiteType) }
        },
    ) {
        val floatingBarInset = if (!tabletUi && floatingBarVisible) {
            floatingBarHeight(tabLabels) + FloatingBarMargin * 2
        } else {
            0.dp
        }
        Box(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalFloatingBarInset provides floatingBarInset) {
                TabsDisplay(tabNavigator)
            }
            if (!tabletUi) {
                FloatingTabBar(
                    currentTab = tabNavigator.current,
                    tabLabels = tabLabels,
                    visible = floatingBarVisible,
                    onTabClick = { tab ->
                        if (tabNavigator.current != tab) {
                            tabNavigator.replaceAll(tab)
                        } else {
                            resultEventBus.sendResult(resultKey = tab.reselectEventKey, result = Unit)
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }

    ResultEffect<TabEvent> {
        val route = when (it) {
            is TabEvent.Library -> {
                if (it.query != null) resultEventBus.sendResult(LibrarySearchEvent(it.query))
                TopLevelRoute.Library
            }
            TabEvent.Updates -> TopLevelRoute.Updates
            TabEvent.History -> TopLevelRoute.History
            is TabEvent.Browse -> {
                if (it.toExtensions) resultEventBus.sendResult(BrowseShowExtensionsEvent)
                TopLevelRoute.Browse
            }
            is TabEvent.More -> TopLevelRoute.More
        }
        tabNavigator.replaceAll(route)

        if (it is TabEvent.Library && it.mangaIdToOpen != null) {
            navigator.push(MangaRoute(it.mangaIdToOpen))
        }
        if (it is TabEvent.More && it.toDownloads) {
            navigator.push(DownloadQueueRoute)
        }
    }
}

@Composable
private fun TabsDisplay(tabNavigator: Navigator) {
    val tabStateHolder = rememberSaveableStateHolder()
    NavigatorDisplay(
        navigator = tabNavigator,
        entryDecorators = listOf(
            remember(tabStateHolder) {
                NavEntryDecorator { entry ->
                    tabStateHolder.SaveableStateProvider(entry.contentKey) { entry.Content() }
                }
            },
            rememberPredictiveBackNavEntryDecorator(tabNavigator),
        ),
        transitionSpec = { spec },
        popTransitionSpec = { spec },
        predictivePopTransitionSpec = { predictiveBackPop() },
        entryProvider = entryProvider {
            entry<TopLevelRoute.Library> {
                LibraryTab()
            }

            entry<TopLevelRoute.Updates> {
                UpdatesTab()
            }

            entry<TopLevelRoute.History> {
                HistoryTab()
            }

            entry<TopLevelRoute.Browse> {
                BrowseTab()
            }

            entry<TopLevelRoute.More> {
                MoreTab()
            }
        },
    )
}

/**
 * The phone tab bar: a rounded, translucent pill floating above the content, with the selected tab marked by a tinted
 * pill that springs between tabs.
 */
@Composable
private fun FloatingTabBar(
    currentTab: NavKey?,
    tabLabels: TabLabelsMode,
    visible: Boolean,
    onTabClick: (TopLevelRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically(BarOffsetSpring) { it * 2 } + fadeIn(BarFadeSpring),
        exit = slideOutVertically(BarOffsetSpring) { it * 2 } + fadeOut(BarFadeSpring),
    ) {
        val selectedIndex = TABS.indexOf(currentTab)
        val indicatorPosition = animateFloatAsState(
            targetValue = selectedIndex.toFloat(),
            animationSpec = BarSpring,
            label = "tabIndicator",
        )
        val indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        Row(
            modifier = Modifier
                .windowInsetsPadding(
                    WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                )
                .padding(horizontal = 16.dp, vertical = FloatingBarMargin)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .height(floatingBarHeight(tabLabels))
                .shadow(elevation = 10.dp, shape = CircleShape, ambientColor = BarShadow, spotColor = BarShadow)
                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f), CircleShape)
                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), CircleShape)
                .drawBehind {
                    if (selectedIndex < 0) return@drawBehind
                    // Reads the animated position only while drawing, so the indicator moves without recomposing
                    val inset = FloatingBarPadding.toPx()
                    val itemWidth = (size.width - inset * 2) / TABS.size
                    val itemHeight = size.height - inset * 2
                    drawRoundRect(
                        color = indicatorColor,
                        topLeft = Offset(inset + indicatorPosition.value * itemWidth, inset),
                        size = Size(itemWidth, itemHeight),
                        cornerRadius = CornerRadius(itemHeight / 2),
                    )
                }
                .padding(FloatingBarPadding),
        ) {
            TABS.fastForEach { tab ->
                val selected = tab == currentTab
                FloatingTabItem(
                    tab = tab,
                    selected = selected,
                    tabLabels = tabLabels,
                    onClick = { onTabClick(tab) },
                )
            }
        }
    }
}

@Composable
private fun RowScope.FloatingTabItem(
    tab: TopLevelRoute,
    selected: Boolean,
    tabLabels: TabLabelsMode,
    onClick: () -> Unit,
) {
    val options = tab.options(selected)
    val showLabel = when (tabLabels) {
        TabLabelsMode.ALWAYS -> true
        TabLabelsMode.SELECTED -> selected
        TabLabelsMode.NEVER -> false
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badge = tabBadge(tab)
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BadgedBox(badge = { badge?.invoke() }) {
            Icon(
                painter = options.icon,
                contentDescription = options.title.takeUnless { showLabel },
                tint = contentColor,
            )
        }
        AnimatedVisibility(
            visible = showLabel,
            enter = expandVertically(BarSizeSpring) + fadeIn(BarFadeSpring),
            exit = shrinkVertically(BarSizeSpring) + fadeOut(BarFadeSpring),
        ) {
            val density = LocalDensity.current
            val fontScale = density.fontScale.coerceAtMost(MAX_LABEL_FONT_SCALE)
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                Text(
                    text = options.title,
                    color = contentColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

private fun floatingBarHeight(tabLabels: TabLabelsMode): Dp {
    return if (tabLabels == TabLabelsMode.NEVER) 56.dp else 64.dp
}

/** Larger labels would be cut off by the tabs beside them. */
private const val MAX_LABEL_FONT_SCALE = 1.15f

private val FloatingBarMargin = 8.dp
private val FloatingBarPadding = 6.dp
private val BarShadow = Color.Black.copy(alpha = 0.18f)
private val BarSpring = spring<Float>(dampingRatio = 0.85f, stiffness = 400f)
private val BarFadeSpring = spring<Float>(stiffness = 400f)
private val BarOffsetSpring =
    spring(dampingRatio = 0.85f, stiffness = 400f, visibilityThreshold = IntOffset.VisibilityThreshold)
private val BarSizeSpring =
    spring(dampingRatio = 0.85f, stiffness = 400f, visibilityThreshold = IntSize.VisibilityThreshold)

private val StartScreen.route: TopLevelRoute
    get() = when (this) {
        StartScreen.LIBRARY -> TopLevelRoute.Library
        StartScreen.UPDATES -> TopLevelRoute.Updates
        StartScreen.HISTORY -> TopLevelRoute.History
        StartScreen.BROWSE -> TopLevelRoute.Browse
        StartScreen.MORE -> TopLevelRoute.More
    }

@Composable
private fun NavigationSuiteItem(
    tab: TopLevelRoute,
    tabNavigator: Navigator,
    navigationSuiteType: NavigationSuiteType,
) {
    val resultEventBus = LocalResultEventBus.current
    val selected = tabNavigator.current == tab
    val options = tab.options(selected)

    NavigationSuiteItem(
        navigationSuiteType = navigationSuiteType,
        selected = selected,
        onClick = {
            if (!selected) {
                tabNavigator.replaceAll(tab)
            } else {
                resultEventBus.sendResult(
                    resultKey = tab.reselectEventKey,
                    result = Unit,
                )
            }
        },
        icon = {
            Icon(
                painter = options.icon,
                contentDescription = options.title,
            )
        },
        label = {
            Text(
                text = options.title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        badge = tabBadge(tab),
    )
}

@Composable
private fun tabBadge(tab: TopLevelRoute): (@Composable () -> Unit)? {
    val context = LocalContext.current
    val count by produceState(initialValue = 0, tab) {
        val graph = context.appGraph
        when (tab) {
            is TopLevelRoute.Updates -> {
                combine(
                    graph.libraryPreferences.newShowUpdatesCount.changes(),
                    graph.libraryPreferences.newUpdatesCount.changes(),
                ) { show, count ->
                    if (show) count else 0
                }
                    .collectLatest { value = it }
            }

            is TopLevelRoute.Browse -> {
                graph.sourcePreferences.extensionUpdatesCount.changes()
                    .collectLatest { value = it }
            }

            else -> value = 0
        }
    }
    if (count <= 0) return null
    return {
        Badge {
            val desc = when (tab) {
                is TopLevelRoute.Updates -> pluralStringResource(
                    MR.plurals.notification_chapters_generic,
                    count = count,
                    count,
                )

                is TopLevelRoute.Browse -> pluralStringResource(
                    MR.plurals.update_check_notification_ext_updates,
                    count = count,
                    count,
                )

                else -> null
            }
            Text(
                text = count.toString(),
                modifier = Modifier.semantics {
                    if (desc != null) contentDescription = desc
                },
            )
        }
    }
}

sealed interface TabEvent {
    data class Library(val mangaIdToOpen: Long? = null, val query: String? = null) : TabEvent
    data object Updates : TabEvent
    data object History : TabEvent
    data class Browse(val toExtensions: Boolean = false) : TabEvent
    data class More(val toDownloads: Boolean) : TabEvent
}

@Suppress("ConstPropertyName")
private const val TabFadeDuration = 200

data class ShowBottomNavEvent(val visible: Boolean)

data class TabOptions(
    val title: String,
    val icon: Painter,
)

private val spec = materialFadeThroughIn(
    initialScale = 1f,
    durationMillis = TabFadeDuration,
) togetherWith materialFadeThroughOut(durationMillis = TabFadeDuration)

private val TABS: List<TopLevelRoute> = listOf(
    TopLevelRoute.Library,
    TopLevelRoute.Updates,
    TopLevelRoute.History,
    TopLevelRoute.Browse,
    TopLevelRoute.More,
)
