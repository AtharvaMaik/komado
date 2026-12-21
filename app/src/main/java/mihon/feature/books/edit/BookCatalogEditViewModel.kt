package mihon.feature.books.edit

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.domain.book.interactor.CheckBookCatalog
import mihon.domain.book.interactor.GetBookCatalogs
import mihon.domain.book.interactor.SaveBookCatalog
import mihon.domain.book.model.BookCatalog
import mihon.domain.book.model.BookCatalogError
import mihon.domain.book.model.BookCatalogException
import mihon.domain.book.service.normalizeCatalogAddress
import tachiyomi.core.common.util.system.logcat
import java.util.UUID

@AssistedInject
class BookCatalogEditViewModel(
    @Assisted private val catalogId: String?,
    getBookCatalogs: GetBookCatalogs,
    private val checkBookCatalog: CheckBookCatalog,
    private val saveBookCatalog: SaveBookCatalog,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(catalogId: String?): BookCatalogEditViewModel
    }

    val state: StateFlow<State>
        field = MutableStateFlow(State())

    private var checking: Job? = null

    init {
        val editing = catalogId?.let(getBookCatalogs::await)
        if (editing != null) {
            state.value = State(
                isNew = false,
                address = editing.url,
                name = editing.name,
                username = editing.username.orEmpty(),
                password = getBookCatalogs.password(editing.id).orEmpty(),
            )
        }
    }

    // What was checked no longer holds once the address or login changes
    fun setAddress(address: String) = edit { it.copy(address = address, check = Check.Idle) }

    fun setName(name: String) = state.update { it.copy(name = name) }

    fun setUsername(username: String) = edit { it.copy(username = username, check = Check.Idle) }

    fun setPassword(password: String) = edit { it.copy(password = password, check = Check.Idle) }

    fun dismissHttpWarning() = state.update { it.copy(check = Check.Idle) }

    fun check(allowHttpLogin: Boolean = false) {
        val input = state.value
        val url = normalizeCatalogAddress(input.address)
        if (url == null) {
            state.update { it.copy(check = Check.InvalidAddress) }
            return
        }
        val hasLogin = input.username.isNotBlank()
        if (hasLogin && !url.isHttps && !allowHttpLogin) {
            state.update { it.copy(check = Check.ConfirmHttp) }
            return
        }
        state.update { it.copy(check = Check.Checking) }
        val catalog = BookCatalog(
            id = catalogId ?: UUID.randomUUID().toString(),
            name = input.name.trim(),
            url = url.toString(),
            username = input.username.trim().takeIf { hasLogin },
        )
        val password = input.password.takeIf { hasLogin }
        checking?.cancel()
        checking = viewModelScope.launch {
            val result = try {
                val found = checkBookCatalog.await(catalog, password)
                val checked = catalog.copy(searchTemplate = found.searchTemplate)
                Check.Success(checked, found.title.ifBlank { url.host })
            } catch (e: CancellationException) {
                throw e
            } catch (e: BookCatalogException) {
                logcat(LogPriority.WARN, e)
                Check.Failed(e.error)
            }
            state.update {
                val name = if (result is Check.Success) it.name.ifBlank { result.title } else it.name
                it.copy(name = name, check = result)
            }
        }
    }

    /** Saves the checked catalog, and returns whether there was one. */
    fun save(): Boolean {
        val current = state.value
        val success = current.check as? Check.Success ?: return false
        val name = current.name.trim().ifEmpty { success.title }
        val password = current.password.takeIf { success.catalog.username != null }
        saveBookCatalog.await(success.catalog.copy(name = name), password)
        return true
    }

    private fun edit(change: (State) -> State) {
        checking?.cancel()
        state.update(change)
    }

    @Immutable
    data class State(
        val isNew: Boolean = true,
        val address: String = "",
        val name: String = "",
        val username: String = "",
        val password: String = "",
        val check: Check = Check.Idle,
    )

    sealed interface Check {
        data object Idle : Check
        data object InvalidAddress : Check

        /** A password is about to go over plain http, which the user has to agree to. */
        data object ConfirmHttp : Check
        data object Checking : Check
        data class Failed(val error: BookCatalogError) : Check
        data class Success(val catalog: BookCatalog, val title: String) : Check
    }
}
