package tachiyomi.source.local

import android.content.Context
import android.net.Uri
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.UnmeteredSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import logcat.LogPriority
import mihon.core.archive.EpubReader
import mihon.core.archive.archiveReader
import mihon.core.archive.epubReader
import nl.adaptivity.xmlutil.core.AndroidXmlReader
import nl.adaptivity.xmlutil.serialization.XML
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.storage.extension
import tachiyomi.core.common.storage.nameWithoutExtension
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.core.metadata.comicinfo.COMIC_INFO_FILE
import tachiyomi.core.metadata.comicinfo.ComicInfo
import tachiyomi.core.metadata.comicinfo.copyFromComicInfo
import tachiyomi.core.metadata.comicinfo.getComicInfo
import tachiyomi.core.metadata.comicinfo.toScanlators
import tachiyomi.core.metadata.tachiyomi.MangaDetails
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.source.local.filter.OrderBy
import tachiyomi.source.local.image.LocalCoverManager
import tachiyomi.source.local.io.Archive
import tachiyomi.source.local.io.Format
import tachiyomi.source.local.io.LocalSourceFileSystem
import tachiyomi.source.local.metadata.fillMetadata
import java.io.DataInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.days
import tachiyomi.domain.source.model.Source as DomainSource

@Inject
@SingleIn(AppScope::class)
class LocalSource(
    private val context: Context,
    private val fileSystem: LocalSourceFileSystem,
    private val coverManager: LocalCoverManager,
    private val json: Json,
    private val xml: XML,
) : Source, UnmeteredSource {

    @Suppress("PrivatePropertyName")
    private val PopularFilters = FilterList(OrderBy.Popular(context))

    @Suppress("PrivatePropertyName")
    private val LatestFilters = FilterList(OrderBy.Latest(context))

    /** Whether each epub is a text book, keyed by [textBookKey], so each file is only inspected once. */
    private val textBooks = ConcurrentHashMap<String, Boolean>()

    override val name: String = context.stringResource(MR.strings.local_source)

    override val id: Long = ID

    override val language: String = "und"

    override fun toString() = name

    override val supportsLatest: Boolean = true

    // Browse related
    override suspend fun getPopularManga(page: Int) = getSearchManga(page, "", PopularFilters)

    override suspend fun getLatestUpdates(page: Int) = getSearchManga(page, "", LatestFilters)

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage = withContext(
        Dispatchers.IO,
    ) {
        val lastModifiedLimit = if (filters === LatestFilters) {
            System.currentTimeMillis() - LATEST_THRESHOLD
        } else {
            0L
        }

        var mangaDirs = fileSystem.getFilesInBaseDirectory()
            // Filter out files that are hidden and is not a folder
            .filter { it.isDirectory && !it.name.orEmpty().startsWith('.') }
            .distinctBy { it.name }
            .filter {
                if (lastModifiedLimit == 0L && query.isBlank()) {
                    true
                } else if (lastModifiedLimit == 0L) {
                    it.name.orEmpty().contains(query, ignoreCase = true)
                } else {
                    it.lastModified() >= lastModifiedLimit
                }
            }

        filters.forEach { filter ->
            when (filter) {
                is OrderBy.Popular -> {
                    mangaDirs = if (filter.state!!.ascending) {
                        mangaDirs.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name.orEmpty() })
                    } else {
                        mangaDirs.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name.orEmpty() })
                    }
                }
                is OrderBy.Latest -> {
                    mangaDirs = if (filter.state!!.ascending) {
                        mangaDirs.sortedBy(UniFile::lastModified)
                    } else {
                        mangaDirs.sortedByDescending(UniFile::lastModified)
                    }
                }
                else -> {
                    /* Do nothing */
                }
            }
        }

        val mangas = mangaDirs
            .map { mangaDir ->
                async {
                    SManga.create().apply {
                        title = mangaDir.name.orEmpty()
                        url = mangaDir.name.orEmpty()

                        // Try to find the cover
                        coverManager.find(mangaDir.name.orEmpty())?.let {
                            thumbnail_url = it.uri.toString()
                        }
                    }
                }
            }
            .awaitAll()

        MangasPage(mangas, false)
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = SMangaUpdate(
        manga = { if (fetchDetails) getMangaDetails(manga) else manga },
        chapters = { if (fetchChapters) getChapterList(manga) else chapters },
    )

    // Manga details related
    private suspend fun getMangaDetails(manga: SManga): SManga = withContext(Dispatchers.IO) {
        coverManager.find(manga.url)?.let {
            manga.thumbnail_url = it.uri.toString()
        }

        // Augment manga details based on metadata files
        try {
            val mangaDir = fileSystem.getMangaDirectory(manga.url) ?: error("${manga.url} is not a valid directory")
            val mangaDirFiles = mangaDir.listFiles().orEmpty()

            val comicInfoFile = mangaDirFiles
                .firstOrNull { it.name == COMIC_INFO_FILE }
            val noXmlFile = mangaDirFiles
                .firstOrNull { it.name == ".noxml" }
            val legacyJsonDetailsFile = mangaDirFiles
                .firstOrNull { it.extension == "json" }

            when {
                // Top level ComicInfo.xml
                comicInfoFile != null -> {
                    noXmlFile?.delete()
                    setMangaDetailsFromComicInfoFile(comicInfoFile.openInputStream(), manga)
                }

                // Old custom JSON format
                // TODO: remove support for this entirely after a while
                legacyJsonDetailsFile != null -> {
                    json.decodeFromStream<MangaDetails>(legacyJsonDetailsFile.openInputStream()).run {
                        title?.let { manga.title = it }
                        author?.let { manga.author = it }
                        artist?.let { manga.artist = it }
                        description?.let { manga.description = it }
                        genre?.let { manga.genres = it }
                        status?.let { manga.status = it }
                    }
                    // Replace with ComicInfo.xml file
                    val comicInfo = manga.getComicInfo()
                    mangaDir
                        .createFile(COMIC_INFO_FILE)
                        ?.openOutputStream()
                        ?.use {
                            val comicInfoString = xml.encodeToString(ComicInfo.serializer(), comicInfo)
                            it.write(comicInfoString.toByteArray())
                            legacyJsonDetailsFile.delete()
                        }
                }

                // Copy ComicInfo.xml from chapter archive to top level if found
                noXmlFile == null -> {
                    val chapterArchives = mangaDirFiles.filter(Archive::isSupported)

                    val copiedFile = copyComicInfoFileFromChapters(chapterArchives, mangaDir)
                    if (copiedFile != null) {
                        setMangaDetailsFromComicInfoFile(copiedFile.openInputStream(), manga)
                    } else {
                        // Avoid re-scanning
                        mangaDir.createFile(".noxml")
                    }
                }
            }
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e) { "Error setting manga details from local metadata for ${manga.title}" }
        }

        return@withContext manga
    }

    private fun <T> getComicInfoForChapter(chapter: UniFile, block: (InputStream) -> T): T? {
        return if (chapter.isDirectory) {
            chapter.findFile(COMIC_INFO_FILE)?.openInputStream()?.use(block)
        } else {
            chapter.archiveReader(context).use { reader ->
                reader.getInputStream(COMIC_INFO_FILE)?.use(block)
            }
        }
    }

    private fun copyComicInfoFileFromChapters(chapterArchives: List<UniFile>, folder: UniFile): UniFile? {
        for (chapter in chapterArchives) {
            val file = getComicInfoForChapter(chapter) f@{ stream ->
                return@f copyComicInfoFile(stream, folder)
            }
            if (file != null) return file
        }
        return null
    }

    private fun copyComicInfoFile(comicInfoFileStream: InputStream, folder: UniFile): UniFile? {
        return folder.createFile(COMIC_INFO_FILE)?.apply {
            openOutputStream().use { outputStream ->
                comicInfoFileStream.use { it.copyTo(outputStream) }
            }
        }
    }

    private fun parseComicInfo(stream: InputStream): ComicInfo {
        return AndroidXmlReader(stream, StandardCharsets.UTF_8.name()).use {
            xml.decodeFromReader<ComicInfo>(it)
        }
    }

    private fun setMangaDetailsFromComicInfoFile(stream: InputStream, manga: SManga) {
        manga.copyFromComicInfo(parseComicInfo(stream))
    }

    private fun setChapterDetailsFromComicInfoFile(stream: InputStream, chapter: SChapter) {
        val comicInfo = parseComicInfo(stream)

        comicInfo.title?.let { chapter.name = it.value }
        comicInfo.number?.value?.let { chapter.number = it.trim() }
        comicInfo.volume?.value?.let { chapter.volume = it.trim() }
        comicInfo.languageISO?.value?.trim()?.takeIf { it.isNotEmpty() }?.let { chapter.language = it }
        comicInfo.translator?.let { chapter.scanlators = it.toScanlators() }

        // only bother with partial dates if the year is not null, abandon date parsing otherwise
        val year = comicInfo.year?.value?.takeIf { it > 0 }?.toString()?.padStart(4, '0') ?: return
        val month = (comicInfo.month?.value?.coerceIn(1, 12) ?: 1).toString().padStart(2, '0')
        val day = (comicInfo.day?.value?.coerceIn(1, 31) ?: 1).toString().padStart(2, '0')

        val dateInstant = try {
            LocalDate.parse("$year-$month-$day").atStartOfDayIn(TimeZone.currentSystemDefault())
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            null
        }
        dateInstant?.let { chapter.date_upload = it.toEpochMilliseconds() }
    }

    // Chapters
    private suspend fun getChapterList(manga: SManga): List<SChapter> = withContext(Dispatchers.IO) {
        // An empty list would remove the chapters with their progress, over a folder that may only be out of reach
        val files = fileSystem.getMangaDirectory(manga.url)?.listFiles()
            ?: throw FileNotFoundException(context.stringResource(MR.strings.local_folder_not_found))
        val chapters = files.toList()
            // Only keep supported formats
            .filterNot { it.name.orEmpty().startsWith('.') }
            .filter { it.isDirectory || Archive.isSupported(it) || it.extension.equals("epub", true) }
            .map { chapterFile ->
                SChapter.create().apply {
                    url = "${manga.url}/${chapterFile.name}"
                    name = if (chapterFile.isDirectory) {
                        chapterFile.name
                    } else {
                        chapterFile.nameWithoutExtension
                    }.orEmpty()
                    date_upload = chapterFile.lastModified()

                    try {
                        val format = Format.valueOf(chapterFile)
                        if (format is Format.Epub) {
                            format.file.epubReader(context).use { epub ->
                                epub.fillMetadata(manga, this)
                                val _ = textBooks.getOrPut(format.file.textBookKey()) { epub.isTextBook() }
                            }
                        } else {
                            val _ = getComicInfoForChapter(chapterFile) { stream ->
                                setChapterDetailsFromComicInfoFile(stream, this)
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logcat(LogPriority.ERROR, e) { "Failed to read metadata for ${chapterFile.name}" }
                    }
                }
            }
            .sortedWith { c1, c2 ->
                c2.name.compareToCaseInsensitiveNaturalOrder(c1.name)
            }

        // Copy the cover from the first chapter found if not available
        if (manga.thumbnail_url.isNullOrBlank()) {
            chapters.lastOrNull()?.let { chapter ->
                updateCover(chapter, manga)
            }
        }

        chapters
    }

    /**
     * Whether this [chapter] is an epub of text, read in the book reader rather than as pages of images.
     */
    suspend fun isTextBook(chapter: SChapter): Boolean = withContext(Dispatchers.IO) {
        val format = getFormat(chapter) as? Format.Epub ?: return@withContext false
        textBooks.getOrPut(format.file.textBookKey()) {
            format.file.epubReader(context).use { it.isTextBook() }
        }
    }

    private fun UniFile.textBookKey() = "$uri:${lastModified()}"

    /**
     * Copies the epub at [uri] into the local source folder as `<title>/<title>.epub`, with its details and cover.
     * A book already there is not copied again, and another one under its title is only touched as [onConflict] says.
     */
    suspend fun importEpub(
        uri: Uri,
        onConflict: EpubConflict = EpubConflict.Ask,
    ): EpubImport = withContext(Dispatchers.IO) {
        val baseDirectory = fileSystem.getBaseDirectory() ?: return@withContext EpubImport.NoFolder
        val pickedFile = UniFile.fromUri(context, uri) ?: error("Failed to open $uri")
        findProblem(pickedFile)?.let { return@withContext EpubImport.Rejected(it) }
        pickedFile.epubReader(context).use { epub ->
            val book = readBookIdentity(
                packageDocument = epub.packageDocument,
                fileName = pickedFile.nameWithoutExtension.orEmpty(),
                size = pickedFile.length(),
            )
            if (onConflict != EpubConflict.Replace) {
                findSameBook(baseDirectory, book)?.let { (name, fileName) ->
                    val manga = epub.toSManga(name)
                    return@withContext EpubImport.Imported(manga, "$name/$fileName", alreadyThere = true)
                }
            }

            val titleName = buildBookName(book.title)
            val titleDirectory = baseDirectory.findFile(titleName)
            val isImported = titleDirectory?.findFile("$titleName$EPUB_EXTENSION") != null
            if (isImported && onConflict == EpubConflict.Ask) return@withContext EpubImport.Exists(book.title)

            // A folder of other books under the same title isn't added to
            val needsOwnName = if (isImported) {
                onConflict == EpubConflict.KeepBoth
            } else {
                titleDirectory?.listFiles().orEmpty().any(::isBookFile)
            }
            val name = if (needsOwnName) {
                generateSequence(2) { it + 1 }
                    .map { buildBookName(book.title, suffix = " ($it)") }
                    .first { baseDirectory.findFile(it) == null }
            } else {
                titleName
            }
            copyBook(pickedFile, baseDirectory, name)

            val manga = epub.toSManga(name)
            // The book is in place by now, and one without a cover is better than a failed import
            try {
                epub.getCoverImage()?.let { coverManager.update(manga, epub.getInputStream(it)!!) }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Error saving cover of $name" }
            }
            book.identifier?.let { rememberIdentifier(baseDirectory, it, name) }
            EpubImport.Imported(manga, "$name/$name$EPUB_EXTENSION", alreadyThere = false)
        }
    }

    private fun EpubReader.toSManga(name: String): SManga {
        return SManga.create().also {
            it.url = name
            it.title = name
            fillMetadata(it, SChapter.create())
        }
    }

    private fun findProblem(file: UniFile): EpubProblem? {
        val isZip = file.openInputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }
        if (!isZip) return EpubProblem.NotEpub
        if (!hasZipEnd(readTail(file))) return EpubProblem.Damaged
        return try {
            file.archiveReader(context).use { reader ->
                val entries = reader.useEntries { entries -> entries.map { it.name }.toSet() }
                findEpubProblem(entries) { reader.getInputStream(it) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e)
            EpubProblem.Damaged
        }
    }

    private fun readTail(file: UniFile): ByteArray {
        // The end record is followed by a comment of at most 65535 bytes
        val tail = ByteArray(minOf(file.length(), 65_557L).toInt())
        DataInputStream(file.openInputStream()).use { input ->
            var toSkip = file.length() - tail.size
            while (toSkip > 0) {
                val skipped = input.skip(toSkip)
                if (skipped <= 0) break
                toSkip -= skipped
            }
            input.readFully(tail)
        }
        return tail
    }

    /**
     * The folder and file name of [book] if the library folder already has it. Only folders named after its title, and
     * the one its identifier was last imported to, are opened, rather than every book.
     */
    private fun findSameBook(baseDirectory: UniFile, book: BookIdentity): Pair<String, String>? {
        val rememberedName = book.identifier?.let { readIdentifiers(baseDirectory)[it] }
        val candidates = baseDirectory.listFiles().orEmpty().filter {
            val name = it.name.orEmpty()
            val suffix = COPY_SUFFIX.find(name)?.value.orEmpty()
            // The title can end in a number of its own
            val titleNames = setOf(buildBookName(book.title), buildBookName(book.title, suffix))
            (name == rememberedName || titleNames.any { title -> title.equals(name, ignoreCase = true) }) &&
                it.isDirectory
        }
        for (directory in candidates) {
            val files = directory.listFiles().orEmpty().filter { it.extension.equals("epub", true) }
            for (file in files) {
                val existing = try {
                    file.epubReader(context).use {
                        readBookIdentity(it.packageDocument, file.nameWithoutExtension.orEmpty(), file.length())
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.WARN, e) { "Failed to read ${file.name}" }
                    continue
                }
                if (isSameBook(book, existing)) return directory.name.orEmpty() to file.name.orEmpty()
            }
        }
        return null
    }

    /** Folder names by book identifier. An entry may be out of date, so the folder is always checked. */
    private fun readIdentifiers(baseDirectory: UniFile): Map<String, String> {
        return try {
            baseDirectory.findFile(IDENTIFIERS_FILE)
                ?.openInputStream()
                ?.use { json.decodeFromStream<Map<String, String>>(it) }
                .orEmpty()
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e)
            emptyMap()
        }
    }

    private fun rememberIdentifier(baseDirectory: UniFile, identifier: String, name: String) {
        try {
            val identifiers = readIdentifiers(baseDirectory) + (identifier to name)
            // Writing over a file doesn't shorten it with every storage provider
            baseDirectory.findFile(IDENTIFIERS_FILE)?.delete()
            baseDirectory.createFile(IDENTIFIERS_FILE)
                ?.openOutputStream()
                ?.use { it.write(json.encodeToString(identifiers).toByteArray()) }
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e)
        }
    }

    private fun buildBookName(title: String, suffix: String = ""): String {
        val maxBytes = DiskUtil.MAX_FILE_NAME_BYTES - EPUB_EXTENSION.length - suffix.length
        return DiskUtil.buildValidFilename(title, maxBytes = maxBytes) + suffix
    }

    private fun isBookFile(file: UniFile): Boolean {
        return file.isDirectory || Archive.isSupported(file) || file.extension.equals("epub", true)
    }

    /** Copies the book next to the one it replaces, which is only deleted once the new one is in place. */
    private fun copyBook(source: UniFile, baseDirectory: UniFile, name: String) {
        val isNewDirectory = baseDirectory.findFile(name) == null
        val directory = baseDirectory.createDirectory(name) ?: error("Failed to create $name")
        val fileName = "$name$EPUB_EXTENSION"
        val partialName = "$fileName.part"
        val replacedName = "$fileName.old"
        directory.findFile(partialName)?.delete()
        var replaced: UniFile? = null
        var isCopied = false
        try {
            val partial = directory.createFile(partialName) ?: error("Failed to create $partialName")
            source.openInputStream().use { input ->
                partial.openOutputStream().use { output -> input.copyTo(output) }
            }
            directory.findFile(fileName)?.let { existing ->
                directory.findFile(replacedName)?.delete()
                check(existing.renameTo(replacedName)) { "Failed to rename $fileName" }
                replaced = existing
            }
            check(partial.renameTo(fileName)) { "Failed to rename $partialName" }
            isCopied = true
            replaced?.delete()
        } finally {
            if (!isCopied) {
                if (isNewDirectory) directory.delete() else directory.findFile(partialName)?.delete()
                replaced?.renameTo(fileName)
            }
        }
    }

    // Filters
    override fun getFilterList() = FilterList(OrderBy.Popular(context))

    // Unused stuff
    override suspend fun getPageList(chapter: SChapter): List<Page> = throw UnsupportedOperationException("Unused")

    fun getFormat(chapter: SChapter): Format {
        try {
            val (mangaDirName, chapterName) = chapter.url.split('/', limit = 2)
            return fileSystem.getBaseDirectory()
                ?.findFile(mangaDirName)
                ?.findFile(chapterName)
                ?.let(Format.Companion::valueOf)
                ?: throw Exception(context.stringResource(MR.strings.chapter_not_found))
        } catch (e: Format.UnknownFormatException) {
            throw Exception(context.stringResource(MR.strings.local_invalid_format))
        } catch (e: Exception) {
            throw e
        }
    }

    @IgnorableReturnValue
    private fun updateCover(chapter: SChapter, manga: SManga): UniFile? {
        return try {
            when (val format = getFormat(chapter)) {
                is Format.Directory -> {
                    val entry = format.file.listFiles()
                        ?.sortedWith { f1, f2 ->
                            f1.name.orEmpty().compareToCaseInsensitiveNaturalOrder(
                                f2.name.orEmpty(),
                            )
                        }
                        ?.find {
                            !it.isDirectory && ImageUtil.isImage(it.name) { it.openInputStream() }
                        }

                    entry?.let { coverManager.update(manga, it.openInputStream()) }
                }
                is Format.Archive -> {
                    format.file.archiveReader(context).use { reader ->
                        val entry = reader.useEntries { entries ->
                            entries
                                .sortedWith { f1, f2 -> f1.name.compareToCaseInsensitiveNaturalOrder(f2.name) }
                                .find { it.isFile && ImageUtil.isImage(it.name) { reader.getInputStream(it.name)!! } }
                        }

                        entry?.let { coverManager.update(manga, reader.getInputStream(it.name)!!) }
                    }
                }
                is Format.Epub -> {
                    format.file.epubReader(context).use { epub ->
                        val entry = epub.getCoverImage()

                        entry?.let { coverManager.update(manga, epub.getInputStream(it)!!) }
                    }
                }
            }
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e) { "Error updating cover for ${manga.title}" }
            null
        }
    }

    companion object {
        const val ID = 0L
        const val HELP_URL = "https://mihon.app/docs/guides/local-source/"

        private val LATEST_THRESHOLD = 7.days.inWholeMilliseconds

        private const val EPUB_EXTENSION = ".epub"

        private const val IDENTIFIERS_FILE = ".epub-identifiers.json"

        /** The number given to a second book of the same title. */
        private val COPY_SUFFIX = Regex(""" \(\d+\)$""")
    }
}

fun Manga.isLocal(): Boolean = source == LocalSource.ID

fun Source.isLocal(): Boolean = id == LocalSource.ID

fun DomainSource.isLocal(): Boolean = id == LocalSource.ID
