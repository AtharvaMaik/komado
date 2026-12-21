package mihon.feature.books.importing

import androidx.lifecycle.ViewModel
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import tachiyomi.domain.storage.service.StoragePreferences

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class EpubImportViewModel(
    val importer: EpubImporter,
    storagePreferences: StoragePreferences,
) : ViewModel() {

    val storageDirectory = storagePreferences.baseStorageDirectory
}
