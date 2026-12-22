package tachiyomi.domain.font.repository

import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.font.model.CustomFont
import tachiyomi.domain.font.model.CustomFontAddResult
import java.io.InputStream

interface CustomFontRepository {

    /** The added fonts, ordered by name. */
    fun subscribe(): Flow<List<CustomFont>>

    /** Copies the font [open] reads. [fileName] names it if the font doesn't name itself. */
    suspend fun add(fileName: String, open: () -> InputStream?): CustomFontAddResult

    suspend fun remove(id: String)
}
