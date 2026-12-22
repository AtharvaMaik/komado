package eu.kanade.tachiyomi.ui.reader.epub

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.ActionMode
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withStarted
import eu.kanade.presentation.reader.book.BookReaderOverlay
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.saver.Image
import eu.kanade.tachiyomi.data.saver.Location
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.ui.reader.epub.readaloud.OnPage
import eu.kanade.tachiyomi.ui.reader.epub.readaloud.whereOnPage
import eu.kanade.tachiyomi.util.system.copyToClipboard
import eu.kanade.tachiyomi.util.system.isNightMode
import eu.kanade.tachiyomi.util.system.toShareIntent
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.view.setComposeContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import org.json.JSONObject
import org.readium.r2.navigator.DecorableNavigator
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.css.FontStyle
import org.readium.r2.navigator.epub.css.FontWeight
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.preferences.ReadingProgression
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.util.collectAsState
import java.io.IOException
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Reads epubs of text, laid out by Readium's navigator with the reader's menus drawn over it.
 */
@OptIn(ExperimentalReadiumApi::class)
class EpubReaderActivity : BaseActivity() {

    companion object {
        fun newIntent(context: Context, mangaId: Long, chapterId: Long): Intent {
            return Intent(context, EpubReaderActivity::class.java).apply {
                putExtra(EpubReaderViewModel.EXTRA_MANGA, mangaId)
                putExtra(EpubReaderViewModel.EXTRA_CHAPTER, chapterId)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        }

        private const val NAVIGATOR_TAG = "epub_navigator"
        private const val ANNOTATIONS_GROUP = "annotations"
        private const val SEARCH_GROUP = "search"
        private const val SEARCH_TINT = 0xFFFF9F43.toInt()
        private const val READ_ALOUD_GROUP = "read_aloud"
        private const val READ_ALOUD_TINT = 0xFF6FB1E8.toInt()

        /** How long a jump takes to settle before reading on from what it shows. */
        private val JUMP_DELAY = 600.milliseconds

        private val LOAD_TIMEOUT = 10.seconds
        private val WARMTH_INTERVAL = 1.minutes

        /** How often the book is laid out again while a setting is dragged. */
        private val LAYOUT_INTERVAL = 80.milliseconds

        private const val PAGE_TOP_PADDING_DP = 16
        private const val PAGE_BOTTOM_PADDING_DP = 40
        private const val EDGE_ZONE = 0.25f
        private const val DEFAULT_BRIGHTNESS = 50
        private val CENTER_ZONE = 0.33f..0.67f
    }

    private val graph: AppGraph by lazy { metroGraph() }

    private val viewModel by viewModels<EpubReaderViewModel> { graph.viewModelFactory }

    private val preferences get() = viewModel.preferences

    private val windowInsetsController by lazy { WindowInsetsControllerCompat(window, window.decorView) }

    private val navigatorContainerId = View.generateViewId()

    private var selectionMode: ActionMode? = null

    /** Whether the touch going on paused scrolling or page turning, so it does nothing else. */
    private var touchPausedHandsFree = false

    private lateinit var pageTurner: PageTurner

    private var brightnessAtDragStart = 0

    /** The sentence last turned to, so paused reading doesn't pull the reader back to it. */
    private var followedSentence: Locator? = null

    private val navigator: EpubNavigatorFragment?
        get() = supportFragmentManager.findFragmentByTag(NAVIGATOR_TAG) as? EpubNavigatorFragment

    private val selectionMenu by lazy { BookSelectionMenu(this, ::onSelectionAction) }

    /** The menu over selected text, keeping hold of its mode so picking an entry can close it. */
    private val selectionCallback = object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: android.view.Menu): Boolean {
            selectionMode = mode
            return selectionMenu.onCreateActionMode(mode, menu)
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: android.view.Menu) =
            selectionMenu.onPrepareActionMode(mode, menu)

        override fun onActionItemClicked(mode: ActionMode, item: android.view.MenuItem) =
            selectionMenu.onActionItemClicked(mode, item)

        override fun onDestroyActionMode(mode: ActionMode) {
            selectionMode = null
            selectionMenu.onDestroyActionMode(mode)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        registerSecureActivity(this)
        // A navigator the system restores has no book to show, so it's replaced once the book is open
        supportFragmentManager.fragmentFactory = EpubNavigatorFragment.createDummyFactory()
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        windowInsetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        super.onCreate(savedInstanceState)

        navigator?.let { restoredNavigator -> supportFragmentManager.commitNow { remove(restoredNavigator) } }

        if (!viewModel.hasValidArgs) {
            finish()
            return
        }

        val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        viewModel.onDeviceChange(systemDark = isNightMode(), landscape = landscape)

        setContentView(createContentView())
        applyColors()
        observeState()
    }

    /** Reopening the book on screen, as from the read aloud notification, keeps it as it is. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val chapterId = intent.getLongExtra(EpubReaderViewModel.EXTRA_CHAPTER, -1)
        if (chapterId == this.intent.getLongExtra(EpubReaderViewModel.EXTRA_CHAPTER, -1)) return
        finish()
        startActivity(Intent(intent).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
    }

    private fun createContentView(): View {
        val overlay = ComposeView(this).apply {
            setComposeContent {
                val state by viewModel.state.collectAsState()
                val zenless by viewModel.readerPreferences.zenlessReader.collectAsState()
                BookReaderOverlay(
                    state = state,
                    preferences = preferences,
                    zenless = zenless,
                    actions = viewModel,
                )
            }
        }
        val navigatorContainer = FragmentContainerView(this).apply { id = navigatorContainerId }
        navigatorContainer.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            viewModel.onPageLayout(view.paddingTop, view.height - view.paddingBottom)
        }
        val page = BookPageLayout(this, ::onTouchPage, brightnessDrag) { pageTurner }
        val turnView = PageTurnView(this)
        page.addView(navigatorContainer)
        page.addView(turnView)
        pageTurner = PageTurner(
            page = navigatorContainer,
            turnView = turnView,
            scope = lifecycleScope,
            preferences = preferences,
            navigator = ::navigator,
            isSelecting = { selectionMode != null },
            onDecided = { navigator?.let { viewModel.onLocatorChange(it.currentLocator.value) } },
        )
        val warmth = View(this).apply { visibility = View.GONE }
        combine(preferences.warmth.changes(), automaticWarmth(), ::maxOf)
            .conflate()
            .onEach {
                warmth.setWarmth(it)
                delay(LAYOUT_INTERVAL)
            }
            .launchIn(lifecycleScope)
        return FrameLayout(this).apply {
            addView(page)
            addView(overlay)
            addView(warmth)
            padPage(this, navigatorContainer)
        }
    }

    /** The warmth for the time of day, or none when that's off. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun automaticWarmth(): Flow<Int> = preferences.eveningWarmth.changes().transformLatest { isOn ->
        while (isOn) {
            emit(eveningWarmth(Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).time))
            delay(WARMTH_INTERVAL)
        }
        emit(0)
    }

    private fun onTouchPage() {
        touchPausedHandsFree = viewModel.state.value.handsFree?.running == true
        viewModel.pauseHandsFree()
    }

    private val brightnessDrag = object : BookPageLayout.EdgeDrag {
        override fun isEnabled() = preferences.edgeBrightness.get()

        override fun onStart() {
            brightnessAtDragStart = preferences.brightness.get().takeIf { it >= 0 } ?: DEFAULT_BRIGHTNESS
            viewModel.showBrightness(brightnessAtDragStart)
        }

        override fun onDrag(fraction: Float) {
            val percent = (brightnessAtDragStart + fraction * 100).roundToInt().coerceIn(0, 100)
            if (percent != preferences.brightness.get()) preferences.brightness.set(percent)
            viewModel.showBrightness(percent)
        }

        override fun onEnd() = viewModel.showBrightness(null)
    }

    private fun applyBrightness(percent: Int) {
        window.attributes = window.attributes.apply {
            screenBrightness = if (percent < 0) {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            } else {
                // Zero would turn some screens off
                percent.coerceAtLeast(1) / 100f
            }
        }
    }

    /**
     * Keeps the text clear of the screen's edges and the corner number. The padding ignores whether the system bars
     * show, so opening the menu doesn't lay the book out again.
     */
    private fun padPage(root: View, navigatorContainer: View) {
        val density = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
            val types = if (isFullscreen()) {
                WindowInsetsCompat.Type.displayCutout()
            } else {
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            }
            val insets = windowInsets.getInsetsIgnoringVisibility(types)
            navigatorContainer.updatePadding(
                left = insets.left,
                top = insets.top + (PAGE_TOP_PADDING_DP * density).roundToInt(),
                right = insets.right,
                bottom = insets.bottom + (PAGE_BOTTOM_PADDING_DP * density).roundToInt(),
            )
            windowInsets
        }
    }

    private fun observeState() {
        viewModel.state
            .map { it.publication }
            .filterNotNull()
            .distinctUntilChanged()
            // A book can finish opening after the app was left, when fragments can't be added
            .onEach { publication -> withStarted { attachNavigator(publication) } }
            .launchIn(lifecycleScope)

        viewModel.state
            .map { Triple(it.publication, it.annotations, it.searchHighlight) }
            .distinctUntilChanged()
            .onEach { (publication, annotations, searchHighlight) ->
                if (publication != null) applyDecorations(annotations, searchHighlight)
            }
            .launchIn(lifecycleScope)

        viewModel.state
            .map { it.error }
            .filterNotNull()
            .distinctUntilChanged()
            .onEach { error ->
                logcat(LogPriority.ERROR, error)
                toast(MR.strings.book_open_error)
                finish()
            }
            .launchIn(lifecycleScope)

        viewModel.state
            .map { it.menuVisible }
            .distinctUntilChanged()
            .onEach(::applyMenuVisibility)
            .launchIn(lifecycleScope)

        viewModel.commands
            .onEach(::run)
            .launchIn(lifecycleScope)

        viewModel.epubPreferences
            .conflate()
            .onEach {
                navigator?.submitPreferences(it)
                applyColors()
                delay(LAYOUT_INTERVAL)
            }
            .launchIn(lifecycleScope)

        combine(
            preferences.keepScreenOn.changes(),
            viewModel.state.map { it.handsFree?.running == true }.distinctUntilChanged(),
        ) { always, handsFree -> always || handsFree }
            .onEach { keepOn ->
                if (keepOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            .launchIn(lifecycleScope)

        preferences.brightness.changes()
            .conflate()
            .onEach {
                applyBrightness(it)
                delay(LAYOUT_INTERVAL)
            }
            .launchIn(lifecycleScope)

        followReadAloud()
        runHandsFree()

        // Finish when incognito mode is disabled
        graph.basePreferences.incognitoMode.changes()
            .drop(1)
            .onEach { if (!it) finish() }
            .launchIn(lifecycleScope)
    }

    /** The first thing on the page the book opens at, once that has loaded and scrolled to its place. */
    private suspend fun awaitPageStart(navigator: EpubNavigatorFragment): Locator? = withTimeoutOrNull(LOAD_TIMEOUT) {
        while (navigator.firstVisibleElementLocator() == null) delay(JUMP_DELAY)
        delay(JUMP_DELAY)
        navigator.firstVisibleElementLocator()
    }

    private val paginationListener = object : EpubNavigatorFragment.PaginationListener {
        override fun onPageLoaded() {
            // Otherwise the first key pressed after a touch scrolls to the chapter's first link
            navigator?.publicationView?.webViews()?.forEach { it.settings.setNeedInitialFocus(false) }
        }
    }

    private fun attachNavigator(publication: Publication) {
        supportFragmentManager.fragmentFactory = EpubNavigatorFactory(publication).createFragmentFactory(
            initialLocator = viewModel.state.value.locator,
            initialPreferences = viewModel.currentEpubPreferences(),
            paginationListener = paginationListener,
            configuration = navigatorConfiguration(),
        )
        supportFragmentManager.commitNow {
            replace(navigatorContainerId, EpubNavigatorFragment::class.java, null, NAVIGATOR_TAG)
        }
        val navigator = navigator ?: return
        navigator.addInputListener(
            object : InputListener {
                override fun onTap(event: TapEvent): Boolean {
                    onPageTap(event)
                    return true
                }
            },
        )
        navigator.addDecorationListener(
            ANNOTATIONS_GROUP,
            object : DecorableNavigator.Listener {
                override fun onDecorationActivated(event: DecorableNavigator.OnActivatedEvent): Boolean {
                    val annotationId = event.decoration.id.toLongOrNull() ?: return false
                    viewModel.openAnnotation(annotationId)
                    return true
                }
            },
        )
        navigator.currentLocator
            .drop(1)
            .onEach { if (!pageTurner.isUndecided.value) viewModel.onLocatorChange(it) }
            .launchIn(lifecycleScope)
        navigator.overflow
            .onEach { viewModel.onLayoutChange(navigator.isRightToLeft, navigator.scrollsDown) }
            .launchIn(lifecycleScope)
        if (viewModel.isRecapDue) {
            lifecycleScope.launch { awaitPageStart(navigator)?.let { viewModel.recap(it) } }
        }
        // The marks can have loaded first
        lifecycleScope.launch {
            applyDecorations(viewModel.state.value.annotations, viewModel.state.value.searchHighlight)
        }
    }

    private fun navigatorConfiguration(): EpubNavigatorFragment.Configuration {
        val configuration = EpubNavigatorFragment.Configuration(
            servedAssets = listOf("fonts/.*"),
            selectionActionModeCallback = selectionCallback,
            shouldApplyInsetsPadding = false,
        )
        BookFont.entries.forEach { font ->
            val family = font.family ?: return@forEach
            val assets = font.assets ?: return@forEach
            configuration.addFontFamilyDeclaration(family) {
                fun face(file: String, style: FontStyle, weight: FontWeight) = addFontFace {
                    addSource(file)
                    setFontStyle(style)
                    val variableWeight = assets.variableWeight
                    if (variableWeight != null) setFontWeight(variableWeight) else setFontWeight(weight)
                }
                face(assets.regular, FontStyle.NORMAL, FontWeight.NORMAL)
                face(assets.italic, FontStyle.ITALIC, FontWeight.NORMAL)
                assets.bold?.let { face(it, FontStyle.NORMAL, FontWeight.BOLD) }
                assets.boldItalic?.let { face(it, FontStyle.ITALIC, FontWeight.BOLD) }
            }
        }
        // One file each, which the web view slants and thickens by itself
        viewModel.state.value.customFonts.forEach { font ->
            configuration.addFontFamilyDeclaration(font.family) {
                addFontFace {
                    addSource(font.url)
                    setFontStyle(FontStyle.NORMAL)
                    setFontWeight(FontWeight.NORMAL)
                }
            }
        }
        return configuration
    }

    /** Highlights the sentence being read, turning to it when it isn't on the page. */
    private fun followReadAloud() {
        lifecycleScope.launch {
            // With the screen off there's no page to move, so it catches up on the way back
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state
                    .map {
                        val sentence = it.readAloud?.sentence ?: it.heard
                        Triple(it.publication, sentence, it.selection != null || it.editingId != null) to
                            (it.readAloud != null)
                    }
                    .distinctUntilChanged()
                    .collectLatest { (page, aloud) ->
                        val (publication, sentence, busy) = page
                        if (publication == null) return@collectLatest
                        val navigator = navigator ?: return@collectLatest
                        val marks = listOfNotNull(sentence.takeIf { aloud }).map {
                            val style = Decoration.Style.Highlight(tint = READ_ALOUD_TINT)
                            Decoration(id = READ_ALOUD_GROUP, locator = it, style = style)
                        }
                        navigator.applyDecorations(marks, READ_ALOUD_GROUP)
                        // Turning the page would take away what's being written about
                        if (sentence == null || busy) return@collectLatest
                        val playing = viewModel.state.value.readAloud?.playing == true
                        if (!playing && sentence == followedSentence) return@collectLatest
                        followedSentence = sentence
                        // Letting go of a page would turn back from the wrong place
                        pageTurner.isUndecided.first { !it }
                        if (whereOnPage(navigator, publication, sentence) != OnPage.VISIBLE) {
                            navigator.go(sentence, animated = false)
                        }
                    }
            }
        }
    }

    private fun runHandsFree() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val scrolls = preferences.scroll.changes()
                val running = viewModel.state.map { it.handsFree?.running == true }.distinctUntilChanged()
                combine(running, scrolls, ::Pair).collectLatest { (run, scroll) ->
                    if (!run) return@collectLatest
                    val navigator = navigator ?: return@collectLatest
                    val publication = viewModel.state.value.publication ?: return@collectLatest
                    val runner = HandsFreeRunner(
                        navigator = navigator,
                        publication = publication,
                        turnPage = { pageTurner.turnAndWait(forward = true) },
                        onScrolled = viewModel::onScrolled,
                    )
                    val speed = { viewModel.state.value.handsFree?.speed ?: preferences.handsFreeSpeed.get() }
                    if (scroll) {
                        runner.scroll(speed)
                    } else {
                        runner.turnPages(speed)
                    }
                    // Only the end of the book stops it from inside
                    viewModel.stopHandsFree()
                }
            }
        }
    }

    /** Reads aloud from the first thing on the page. */
    private suspend fun readAloudHere() {
        val navigator = navigator ?: return
        val publication = viewModel.state.value.publication ?: return
        val from = navigator.firstVisibleElementLocator() ?: navigator.currentLocator.value
        viewModel.readAloudFrom(from) { whereOnPage(navigator, publication, it) == OnPage.BEFORE }
    }

    /** Carries on with the paused sentence, or from the page when the reader has since turned away from it. */
    private suspend fun resumeReadAloud() {
        val navigator = navigator ?: return
        val publication = viewModel.state.value.publication ?: return
        val sentence = viewModel.state.value.readAloud?.sentence
        val turnedAway = viewModel.pageTurnedSinceReadAloud &&
            sentence != null &&
            whereOnPage(navigator, publication, sentence) != OnPage.VISIBLE
        if (turnedAway) seekReadAloudToPage() else viewModel.resumeReadAloud()
    }

    private suspend fun seekReadAloudToPage() {
        val navigator = navigator ?: return
        val publication = viewModel.state.value.publication ?: return
        val from = navigator.firstVisibleElementLocator() ?: navigator.currentLocator.value
        viewModel.seekReadAloud(from) { whereOnPage(navigator, publication, it) == OnPage.BEFORE }
    }

    private suspend fun applyDecorations(annotations: List<BookAnnotation>, searchHighlight: Locator?) {
        val navigator = navigator ?: return
        val marks = annotations
            .filter { it.type != BookAnnotation.Type.BOOKMARK }
            .mapNotNull { annotation ->
                val locator = Locator.fromJSON(JSONObject(annotation.locator)) ?: return@mapNotNull null
                Decoration(
                    id = annotation.id.toString(),
                    locator = locator,
                    style = Decoration.Style.Highlight(tint = annotation.color),
                )
            }
        navigator.applyDecorations(marks, ANNOTATIONS_GROUP)
        val found = listOfNotNull(searchHighlight).map {
            Decoration(id = SEARCH_GROUP, locator = it, style = Decoration.Style.Highlight(tint = SEARCH_TINT))
        }
        navigator.applyDecorations(found, SEARCH_GROUP)
    }

    private fun onPageTap(event: TapEvent) {
        if (touchPausedHandsFree) return
        val state = viewModel.state.value
        val somethingOpen =
            state.cardOpen || state.recap != null || state.panel != null || state.selection != null ||
                state.editingId != null
        if (somethingOpen) {
            val _ = viewModel.dismiss()
            return
        }
        if (state.menuVisible) {
            viewModel.toggleMenu()
            return
        }

        val view = navigator?.publicationView ?: return
        val x = event.point.x / view.width
        val y = event.point.y / view.height
        val rightToLeft = navigator?.overflow?.value?.readingProgression == ReadingProgression.RTL
        // Which way the tap turns the page, or null if it doesn't
        val turn = when (preferences.tapZones.get()) {
            // Edges don't turn pages that scroll, as a tap near them is usually part of scrolling
            TapZones.EDGES -> when {
                preferences.scroll.get() -> null
                x < EDGE_ZONE -> rightToLeft
                x > 1 - EDGE_ZONE -> !rightToLeft
                else -> null
            }
            TapZones.FORWARD -> true.takeUnless { x in CENTER_ZONE && y in CENTER_ZONE }
            TapZones.OFF -> null
        }

        val ruler = readingRuler()
        if (turn != null) {
            pageTurner.turn(forward = turn)
            if (ruler != null) viewModel.moveRuler(if (turn) ruler.first() else ruler.last())
            return
        }
        if (ruler != null) {
            val viewTop = IntArray(2).also(view::getLocationInWindow)[1]
            val tapped = viewTop + event.point.y
            val centre = ruler.centreAt(state.rulerY ?: ruler.first())
            if (!ruler.covers(centre, tapped)) {
                viewModel.moveRuler(tapped)
                return
            }
        }
        viewModel.toggleMenu()
    }

    private fun readingRuler(): ReadingRuler? {
        val lines = preferences.rulerLines.get()
        val state = viewModel.state.value
        if (lines <= 0 || state.pageBottom <= state.pageTop) return null
        val height = rulerHeight(
            lines = lines,
            fontSize = preferences.fontSize.get(),
            lineHeight = preferences.lineHeight.get(),
            scaledDensity = resources.displayMetrics.density * resources.configuration.fontScale,
        )
        return ReadingRuler(state.pageTop.toFloat(), state.pageBottom.toFloat(), height)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val state = viewModel.state.value
        // Keys belong to whatever is open over the page, such as a text field
        val pageInFront = state.panel == null && state.selection == null && state.editingId == null &&
            !state.cardOpen && preferences.tutorialSeen.get()
        if (!pageInFront) return super.dispatchKeyEvent(event)

        // While it reads aloud the volume keys are for the voice
        val volumeDownIsForward = !preferences.volumeKeysInverted.get()
        val useVolumeKeys = preferences.volumeKeys.get() && !state.menuVisible && state.readAloud?.playing != true
        val rightToLeft = navigator?.overflow?.value?.readingProgression == ReadingProgression.RTL
        val forward = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> volumeDownIsForward.takeIf { useVolumeKeys }
            KeyEvent.KEYCODE_VOLUME_UP -> (!volumeDownIsForward).takeIf { useVolumeKeys }
            KeyEvent.KEYCODE_DPAD_RIGHT -> !rightToLeft
            KeyEvent.KEYCODE_DPAD_LEFT -> rightToLeft
            KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_SPACE -> true
            KeyEvent.KEYCODE_PAGE_UP -> false
            else -> null
        } ?: return super.dispatchKeyEvent(event)

        // Holding a key down would otherwise queue up turns that go on after it's let go
        val skipped = event.repeatCount > 0 && pageTurner.isTurning
        if (event.action == KeyEvent.ACTION_DOWN && !skipped) {
            viewModel.pauseHandsFree()
            pageTurner.turn(forward)
        }
        return true
    }

    private fun onSelectionAction(action: BookSelectionMenu.Action) {
        lifecycleScope.launch {
            val locator = navigator?.currentSelection()?.locator
            val text = locator?.text?.highlight
            navigator?.clearSelection()
            selectionMode?.finish()
            if (locator == null || text == null) return@launch
            when (action) {
                BookSelectionMenu.Action.Highlight ->
                    viewModel.startSelection(locator, EpubReaderViewModel.SelectionAction.HIGHLIGHT)
                BookSelectionMenu.Action.Note ->
                    viewModel.startSelection(locator, EpubReaderViewModel.SelectionAction.NOTE)
                BookSelectionMenu.Action.Copy -> copyToClipboard(text, text)
                BookSelectionMenu.Action.Wikipedia -> {
                    val language = viewModel.state.value.publication?.metadata?.languages?.firstOrNull()
                    selectionMenu.openWikipedia(language, text)
                }
                BookSelectionMenu.Action.Search -> {
                    viewModel.search(text)
                    viewModel.openPanel(EpubReaderViewModel.Panel.SEARCH)
                }
                is BookSelectionMenu.Action.External -> selectionMenu.send(action, text)
            }
        }
    }

    private fun run(command: EpubReaderViewModel.Command) {
        when (command) {
            is EpubReaderViewModel.Command.Go -> {
                navigator?.go(command.locator, animated = false)
                // Reading aloud carries on from where the reader jumped to
                if (viewModel.state.value.readAloud?.playing == true) {
                    // Paused meanwhile, so the voice can't turn back
                    viewModel.toggleReadAloud()
                    lifecycleScope.launch {
                        delay(JUMP_DELAY)
                        seekReadAloudToPage()
                    }
                }
            }
            EpubReaderViewModel.Command.ReadAloud -> lifecycleScope.launch { readAloudHere() }
            EpubReaderViewModel.Command.ResumeReadAloud -> lifecycleScope.launch { resumeReadAloud() }
            is EpubReaderViewModel.Command.OpenBook ->
                startActivity(newIntent(this, command.mangaId, command.chapterId))
            is EpubReaderViewModel.Command.Copy -> copyToClipboard(command.text, command.text)
            is EpubReaderViewModel.Command.Share -> {
                val share = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, command.text)
                startActivity(Intent.createChooser(share, null))
            }
            is EpubReaderViewModel.Command.ShareQuote -> lifecycleScope.launch { shareQuote(command.quote) }
            EpubReaderViewModel.Command.Close -> finish()
        }
    }

    private suspend fun shareQuote(quote: Quote) {
        val colors = preferences.colors(isNightMode())
        val customFonts = viewModel.state.value.customFonts
        try {
            val picture = withContext(Dispatchers.IO) {
                val card = drawQuoteCard(quote, colors, preferences.quoteTypeface(this@EpubReaderActivity, customFonts))
                // Its own file each time, as the app shared to last can still be reading it
                val name = "quote_${Clock.System.now().toEpochMilliseconds()}"
                graph.imageSaver.save(Image.Cover(card, name, Location.Cache))
            }
            startActivity(picture.toShareIntent(this))
        } catch (e: IOException) {
            logcat(LogPriority.ERROR, e)
            toast(MR.strings.book_share_quote_error)
        }
    }

    /** Gives the window and the system bar icons the page's colours, so the reader is one surface. */
    private fun applyColors() {
        val colors = preferences.colors(isNightMode())
        window.setBackgroundDrawable(colors.page.toDrawable())
        windowInsetsController.isAppearanceLightStatusBars = !colors.isDark
        windowInsetsController.isAppearanceLightNavigationBars = !colors.isDark
    }

    private fun isFullscreen(): Boolean {
        val readerPreferences = viewModel.readerPreferences
        return readerPreferences.fullscreen.get() || readerPreferences.zenlessReader.get()
    }

    private fun applyMenuVisibility(visible: Boolean) {
        if (visible) {
            windowInsetsController.show(WindowInsetsCompat.Type.systemBars())
        } else if (isFullscreen()) {
            windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.restartReadTimer()
        applyMenuVisibility(viewModel.state.value.menuVisible)
    }

    override fun onPause() {
        viewModel.pauseHandsFree()
        viewModel.saveHistory()
        super.onPause()
    }

    override fun onStop() {
        if (::pageTurner.isInitialized) pageTurner.releasePictures()
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyMenuVisibility(viewModel.state.value.menuVisible)
        }
    }

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                OVERRIDE_TRANSITION_CLOSE,
                R.anim.shared_axis_x_pop_enter,
                R.anim.shared_axis_x_pop_exit,
            )
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.shared_axis_x_pop_enter, R.anim.shared_axis_x_pop_exit)
        }
    }
}
