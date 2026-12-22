package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import tachiyomi.domain.annotation.model.BookAnnotation
import tachiyomi.domain.reading.model.BookReadingSession

/** A bookmark, highlight or note in a book. */
@Serializable
data class BackupBookAnnotation(
    @ProtoNumber(1) var type: Int = 0,
    @ProtoNumber(2) var locator: String = "",
    @ProtoNumber(3) var color: Int = 0,
    @ProtoNumber(4) var note: String = "",
    @ProtoNumber(5) var createdAt: Long = 0,
) {
    /** Null for a type this version doesn't know. */
    fun toAnnotation(chapterId: Long): BookAnnotation? {
        val annotationType = BookAnnotation.Type.entries.getOrNull(type) ?: return null
        if (locator.isEmpty()) return null
        return BookAnnotation(0, chapterId, annotationType, locator, color, note, createdAt)
    }
}

@Serializable
data class BackupBookSession(
    @ProtoNumber(1) var chapterUrl: String = "",
    @ProtoNumber(2) var startedAt: Long = 0,
    @ProtoNumber(3) var duration: Long = 0,
    @ProtoNumber(4) var positionsRead: Int = 0,
) {
    fun toSession(chapterId: Long) = BookReadingSession(
        chapterId = chapterId,
        startedAt = startedAt,
        durationMillis = duration.coerceAtLeast(0),
        positionsRead = positionsRead.coerceAtLeast(0),
    )
}

fun BookAnnotation.toBackupBookAnnotation() = BackupBookAnnotation(type.ordinal, locator, color, note, createdAt)

fun BookReadingSession.toBackupBookSession(chapterUrl: String) =
    BackupBookSession(chapterUrl, startedAt, durationMillis, positionsRead)
