package tachiyomi.domain.font.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.font.model.CustomFont
import tachiyomi.domain.font.repository.CustomFontRepository

@Inject
class GetCustomFonts(
    private val repository: CustomFontRepository,
) {

    fun subscribe(): Flow<List<CustomFont>> {
        return repository.subscribe()
    }
}
