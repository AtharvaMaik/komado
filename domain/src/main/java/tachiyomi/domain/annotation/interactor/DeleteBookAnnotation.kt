package tachiyomi.domain.annotation.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.annotation.repository.BookAnnotationRepository

@Inject
class DeleteBookAnnotation(
    private val repository: BookAnnotationRepository,
) {

    suspend fun await(id: Long) {
        repository.delete(id)
    }
}
