package mihon.feature.books.fonts

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.domain.font.interactor.AddCustomFont
import tachiyomi.domain.font.interactor.GetCustomFonts
import tachiyomi.domain.font.interactor.RemoveCustomFont
import tachiyomi.domain.font.model.CustomFont
import tachiyomi.domain.font.model.CustomFontAddResult

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class BookFontsViewModel(
    // The application context, which lives as long as the process does
    @SuppressLint("StaticFieldLeak")
    private val context: Context,
    getCustomFonts: GetCustomFonts,
    private val addCustomFont: AddCustomFont,
    private val removeCustomFont: RemoveCustomFont,
) : ViewModel() {

    /** The files of the last pick that weren't added. */
    private val rejected = MutableStateFlow<List<Rejected>>(emptyList())

    val state = combine(getCustomFonts.subscribe(), rejected) { fonts, rejected ->
        State(fonts, rejected)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), State())

    fun add(uris: List<Uri>) {
        viewModelScope.launch {
            rejected.value = emptyList()
            uris.forEach { uri ->
                val fileName = withContext(Dispatchers.IO) { UniFile.fromUri(context, uri)?.name }
                    ?: uri.lastPathSegment.orEmpty()
                val result = addCustomFont.await(fileName) { context.contentResolver.openInputStream(uri) }
                if (result !is CustomFontAddResult.Added) {
                    rejected.update { it + Rejected(fileName, result) }
                }
            }
        }
    }

    fun remove(font: CustomFont) {
        viewModelScope.launch { removeCustomFont.await(font.id) }
    }

    fun dismissRejected() {
        rejected.value = emptyList()
    }

    @Immutable
    data class State(
        /** Null while loading. */
        val fonts: List<CustomFont>? = null,
        val rejected: List<Rejected> = emptyList(),
    )

    data class Rejected(val fileName: String, val reason: CustomFontAddResult)
}
