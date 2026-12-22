package tachiyomi.data.font

import android.content.Context
import android.graphics.Typeface
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.font.model.CustomFont
import tachiyomi.domain.font.model.CustomFontAddResult
import tachiyomi.domain.font.repository.CustomFontRepository
import tachiyomi.domain.font.service.FontReader
import tachiyomi.domain.font.service.fontExtension
import tachiyomi.domain.font.service.fontName
import tachiyomi.domain.font.service.hasFontHeader
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.DigestInputStream
import java.security.MessageDigest

/**
 * Keeps each font as `fonts/<id>.<extension>`, with the name it was picked under beside it for fonts that don't name
 * themselves.
 */
@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class CustomFontRepositoryImpl(
    context: Context,
) : CustomFontRepository {

    private val directory = File(context.filesDir, "fonts")
    private val mutex = Mutex()
    private val fonts = MutableStateFlow<List<CustomFont>?>(null)

    override fun subscribe(): Flow<List<CustomFont>> = flow {
        mutex.withLock { if (fonts.value == null) fonts.value = load() }
        emitAll(fonts.filterNotNull())
    }.flowOn(Dispatchers.IO)

    override suspend fun add(fileName: String, open: () -> InputStream?): CustomFontAddResult {
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    copy(fileName, open).also { fonts.value = load() }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    logcat(LogPriority.ERROR, e)
                    CustomFontAddResult.Failed
                }
            }
        }
    }

    override suspend fun remove(id: String) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                directory.listFiles().orEmpty()
                    .filter { it.nameWithoutExtension == id }
                    .forEach { it.delete() }
                fonts.value = load()
            }
        }
    }

    private fun copy(fileName: String, open: () -> InputStream?): CustomFontAddResult {
        directory.mkdirs()
        val part = File(directory, PART_NAME)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val input = open() ?: return CustomFontAddResult.Failed
            DigestInputStream(input, digest).use { source ->
                part.outputStream().use { target ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var size = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        size += count
                        if (size > MAX_SIZE) return CustomFontAddResult.TooLarge
                        target.write(buffer, 0, count)
                    }
                }
            }
            val (isFont, extension) = part.withReader { read -> hasFontHeader(read) to fontExtension(read) }
            if (!isFont || !canDraw(part)) return CustomFontAddResult.NotAFont

            val id = digest.digest().take(ID_BYTES).joinToString("") { "%02x".format(it) }
            load().find { it.id == id }?.let { return CustomFontAddResult.AlreadyAdded(it) }
            val file = File(directory, "$id.$extension")
            File(directory, "$id.$LABEL_EXTENSION").writeText(File(fileName).nameWithoutExtension)
            if (!part.renameTo(file)) return CustomFontAddResult.Failed
            return CustomFontAddResult.Added(toFont(file))
        } finally {
            part.delete()
        }
    }

    private fun canDraw(file: File): Boolean {
        return runCatching { Typeface.Builder(file).build() }.getOrNull() != null
    }

    private fun load(): List<CustomFont> {
        return directory.listFiles().orEmpty()
            .filter { it.extension in FONT_EXTENSIONS }
            .map(::toFont)
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    private fun toFont(file: File): CustomFont {
        val id = file.nameWithoutExtension
        val name = runCatching { file.withReader(::fontName) }.getOrNull()
            ?: File(directory, "$id.$LABEL_EXTENSION").takeIf { it.isFile }?.readText()?.takeIf { it.isNotBlank() }
            ?: id
        return CustomFont(id, name, file)
    }

    private fun <T> File.withReader(block: (FontReader) -> T): T {
        return RandomAccessFile(this, "r").use { file ->
            block { offset, length ->
                if (offset < 0 || length < 0 || offset + length > file.length()) {
                    null
                } else {
                    file.seek(offset)
                    ByteArray(length).also(file::readFully)
                }
            }
        }
    }

    private companion object {
        /** Room for a font covering Chinese, Japanese and Korean. */
        const val MAX_SIZE = 30L * 1024 * 1024
        const val ID_BYTES = 8
        const val PART_NAME = "adding.part"
        const val LABEL_EXTENSION = "label"
        val FONT_EXTENSIONS = setOf("ttf", "otf")
    }
}
