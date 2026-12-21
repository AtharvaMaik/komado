package eu.kanade.tachiyomi.ui.reader.epub

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commitNow
import androidx.lifecycle.lifecycleScope
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.view.setComposeContent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.util.DirectionalNavigationAdapter
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Publication
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.util.collectAsState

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
    }

    private val graph: AppGraph by lazy { metroGraph() }

    private val viewModel by viewModels<EpubReaderViewModel> { graph.viewModelFactory }

    private val windowInsetsController by lazy { WindowInsetsControllerCompat(window, window.decorView) }

    private val navigatorContainerId = View.generateViewId()

    private val navigator: EpubNavigatorFragment?
        get() = supportFragmentManager.findFragmentByTag(NAVIGATOR_TAG) as? EpubNavigatorFragment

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

        val overlay = ComposeView(this).apply {
            setComposeContent {
                val state by viewModel.state.collectAsState()
                val epubPreferences by viewModel.epubPreferences.collectAsState()
                val showPageNumber by viewModel.readerPreferences.showPageNumber.collectAsState()
                val zenless by viewModel.readerPreferences.zenlessReader.collectAsState()
                val selectedTheme = remember(epubPreferences) { viewModel.preferences.getTheme() }
                EpubReaderOverlay(
                    state = state,
                    showPageNumber = showPageNumber && !zenless,
                    selectedTheme = selectedTheme,
                    preferences = viewModel.preferences,
                    onNavigateUp = ::finish,
                    onSeek = ::seek,
                    onSelectLink = { link -> navigator?.go(link, animated = false) },
                    onOpenDialog = viewModel::openDialog,
                    onCloseDialog = viewModel::closeDialog,
                )
            }
        }
        val root = FrameLayout(this).apply {
            addView(FragmentContainerView(context).apply { id = navigatorContainerId })
            addView(overlay)
        }
        setContentView(root)

        viewModel.state
            .map { it.publication }
            .filterNotNull()
            .distinctUntilChanged()
            .onEach(::attachNavigator)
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

        viewModel.epubPreferences
            .onEach { navigator?.submitPreferences(it) }
            .launchIn(lifecycleScope)

        // Finish when incognito mode is disabled
        graph.basePreferences.incognitoMode.changes()
            .drop(1)
            .onEach { if (!it) finish() }
            .launchIn(lifecycleScope)
    }

    private fun attachNavigator(publication: Publication) {
        supportFragmentManager.fragmentFactory = EpubNavigatorFactory(publication).createFragmentFactory(
            initialLocator = viewModel.state.value.locator,
            initialPreferences = viewModel.epubPreferences.value,
        )
        supportFragmentManager.commitNow {
            replace(navigatorContainerId, EpubNavigatorFragment::class.java, null, NAVIGATOR_TAG)
        }
        val navigator = navigator ?: return
        navigator.addInputListener(DirectionalNavigationAdapter(navigator, animatedTransition = true))
        navigator.addInputListener(
            object : InputListener {
                override fun onTap(event: TapEvent): Boolean {
                    viewModel.toggleMenu()
                    return true
                }
            },
        )
        navigator.currentLocator
            .drop(1)
            .onEach(viewModel::onLocatorChange)
            .launchIn(lifecycleScope)
    }

    private fun seek(progression: Float) {
        lifecycleScope.launch {
            val locator = viewModel.locate(progression) ?: return@launch
            navigator?.go(locator, animated = false)
        }
    }

    private fun applyMenuVisibility(visible: Boolean) {
        val readerPreferences = viewModel.readerPreferences
        val fullscreen = readerPreferences.fullscreen.get() || readerPreferences.zenlessReader.get()
        if (visible) {
            windowInsetsController.show(WindowInsetsCompat.Type.systemBars())
        } else if (fullscreen) {
            windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.restartReadTimer()
        applyMenuVisibility(viewModel.state.value.menuVisible)
    }

    override fun onPause() {
        viewModel.saveHistory()
        super.onPause()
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
