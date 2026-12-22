package tachiyomi.domain.annotation.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.annotation.model.BookNote
import tachiyomi.domain.annotation.repository.BookAnnotationRepository

@Inject
class GetAllBookNotes(
    private val repository: BookAnnotationRepository,
) {

    fun subscribe(): Flow<List<BookNote>> {
        return repository.getAllNotesAsFlow()
    }
}
