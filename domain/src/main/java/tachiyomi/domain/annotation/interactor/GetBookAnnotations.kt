package tachiyomi.domain.annotation.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.annotation.repository.BookAnnotationRepository

@Inject
class GetBookAnnotations(
    private val repository: BookAnnotationRepository,
) {

    fun subscribe(chapterId: Long): Flow<List<BookAnnotation>> {
        return repository.getByChapterIdAsFlow(chapterId)
    }
}
