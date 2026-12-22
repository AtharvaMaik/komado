package tachiyomi.domain.font.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.font.repository.CustomFontRepository

@Inject
class RemoveCustomFont(
    private val repository: CustomFontRepository,
) {

    suspend fun await(id: String) {
        repository.remove(id)
    }
}
