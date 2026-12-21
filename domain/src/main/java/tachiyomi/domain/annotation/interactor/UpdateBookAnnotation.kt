package tachiyomi.domain.annotation.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.annotation.repository.BookAnnotationRepository

@Inject
class UpdateBookAnnotation(
    private val repository: BookAnnotationRepository,
) {

    suspend fun await(annotation: BookAnnotation) {
        repository.update(annotation)
    }
}
