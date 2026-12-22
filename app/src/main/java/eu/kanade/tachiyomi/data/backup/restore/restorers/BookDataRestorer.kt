package eu.kanade.tachiyomi.data.backup.restore.restorers

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.backup.models.BackupChapter
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.ui.reader.epub.EpubReaderPreferences
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.annotation.repository.BookAnnotationRepository
import tachiyomi.domain.annotation.service.parseBookPlace
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.reading.repository.BookReadingSessionRepository
import tachiyomi.source.local.LocalSource
import kotlin.math.roundToInt

/**
 * Restores what the book reader keeps: the exact place, the annotations and the reading sessions. Entries and chapters
 * are matched by url, so it runs once they're restored.
 */
@Inject
class BookDataRestorer(
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val annotationRepository: BookAnnotationRepository,
    private val sessionRepository: BookReadingSessionRepository,
    private val preferences: EpubReaderPreferences,
) {

    suspend fun restore(backupMangas: List<BackupManga>) {
        backupMangas
            // Books come from the local source, whose progress an older backup can move too
            .filter { it.source == LocalSource.ID || it.hasBookData() }
            .forEach { restore(it) }
    }

    private fun BackupManga.hasBookData(): Boolean {
        return bookSessions.isNotEmpty() ||
            chapters.any { it.bookPosition != null || it.bookAnnotations.isNotEmpty() }
    }

    private suspend fun restore(backupManga: BackupManga) {
        val manga = mangaRepository.getMangaByUrlAndSourceId(backupManga.url, backupManga.source) ?: return
        val chaptersByUrl = chapterRepository.getChapterByMangaId(manga.id).associateBy { it.url }

        backupManga.chapters.forEach { backupChapter ->
            val chapter = chaptersByUrl[backupChapter.url] ?: return@forEach
            restorePosition(chapter, backupChapter)
        }
        restoreAnnotations(manga.id, backupManga.chapters, chaptersByUrl)
        restoreSessions(manga.id, backupManga, chaptersByUrl)
    }

    /** Keeps whichever place is further into the book, as chapter progress is merged. */
    private fun restorePosition(chapter: Chapter, backupChapter: BackupChapter) {
        val preference = preferences.locator(chapter.id)
        val local = preference.get().takeIf { it.isNotEmpty() }
        val backup = backupChapter.bookPosition?.takeIf { it.isNotEmpty() }
        val localProgression = local?.let { parseBookPlace(it).progression }

        if (backup != null) {
            val backupProgression = parseBookPlace(backup).progression
            val isFurther = if (localProgression != null) {
                backupProgression > localProgression
            } else {
                // Progress from elsewhere may be further than the backup's place
                percent(backupProgression) >= chapter.lastPageRead - ROUNDING
            }
            if (isFurther) {
                preference.set(backup)
                return
            }
        }
        // The backup got further but has no place to go to, so the reader goes by the percentage
        if (localProgression != null && backupChapter.lastPageRead > percent(localProgression) + ROUNDING) {
            preference.delete()
        }
    }

    private fun percent(progression: Double) = (progression * 100).roundToInt()

    private suspend fun restoreAnnotations(
        mangaId: Long,
        backupChapters: List<BackupChapter>,
        chaptersByUrl: Map<String, Chapter>,
    ) {
        val incoming = backupChapters.flatMap { backupChapter ->
            val chapter = chaptersByUrl[backupChapter.url] ?: return@flatMap emptyList()
            backupChapter.bookAnnotations.mapNotNull { it.toAnnotation(chapter.id) }
        }
        if (incoming.isEmpty()) return

        val stored = annotationRepository.getByMangaIds(listOf(mangaId)).toMutableList()
        incoming.forEach { annotation ->
            if (stored.any { it.isSameMark(annotation) }) return@forEach
            annotationRepository.insert(annotation)
            stored += annotation
        }
    }

    /**
     * One made at the same moment and place is the same one, even if its note or colour changed since. A page only
     * needs one bookmark.
     */
    private fun BookAnnotation.isSameMark(other: BookAnnotation): Boolean {
        if (chapterId != other.chapterId || locator != other.locator) return false
        val bothBookmarks = type == BookAnnotation.Type.BOOKMARK && other.type == BookAnnotation.Type.BOOKMARK
        return bothBookmarks || createdAt == other.createdAt
    }

    private suspend fun restoreSessions(
        mangaId: Long,
        backupManga: BackupManga,
        chaptersByUrl: Map<String, Chapter>,
    ) {
        if (backupManga.bookSessions.isEmpty()) return
        val stored = sessionRepository.getByMangaIds(listOf(mangaId))
            .mapTo(mutableSetOf()) { it.chapterId to it.startedAt }
        backupManga.bookSessions.forEach { backupSession ->
            val chapter = chaptersByUrl[backupSession.chapterUrl] ?: return@forEach
            if (stored.add(chapter.id to backupSession.startedAt)) {
                sessionRepository.insert(backupSession.toSession(chapter.id))
            }
        }
    }

    private companion object {
        /** Percentages are rounded, and the place is saved a moment before the percentage is. */
        const val ROUNDING = 1
    }
}
