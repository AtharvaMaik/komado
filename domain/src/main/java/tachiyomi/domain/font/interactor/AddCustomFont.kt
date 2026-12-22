package tachiyomi.domain.font.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.font.model.CustomFontAddResult
import tachiyomi.domain.font.repository.CustomFontRepository
import java.io.InputStream

@Inject
class AddCustomFont(
    private val repository: CustomFontRepository,
) {

    suspend fun await(fileName: String, open: () -> InputStream?): CustomFontAddResult {
        return repository.add(fileName, open)
    }
}
