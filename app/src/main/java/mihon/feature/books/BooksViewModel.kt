package mihon.feature.books

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.stateIn
import mihon.domain.book.interactor.GetBookCatalogs
import mihon.domain.book.interactor.RemoveBookCatalog
import mihon.domain.book.model.BookCatalog
import kotlin.time.Duration.Companion.seconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class BooksViewModel(
    getBookCatalogs: GetBookCatalogs,
    private val removeBookCatalog: RemoveBookCatalog,
) : ViewModel() {

    val catalogs = getBookCatalogs.subscribe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), BookCatalog.BuiltIn)

    fun remove(catalog: BookCatalog) = removeBookCatalog.await(catalog.id)
}
