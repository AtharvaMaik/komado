package mihon.core.archive

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.net.URLDecoder

/**
 * Wrapper over ArchiveReader to load files in epub format.
 */
class EpubReader(private val reader: ArchiveReader) : Closeable by reader {

    /**
     * Path separator used by this epub.
     */
    private val pathSeparator = getPathSeparator()

    /**
     * Returns an input stream for reading the contents of the specified zip file entry.
     */
    fun getInputStream(entryName: String): InputStream? {
        return reader.getInputStream(entryName)
    }

    private val packageHref by lazy { findPackageHref() }

    /**
     * The package document where all the files are listed.
     */
    val packageDocument: Document by lazy {
        getInputStream(packageHref)!!.use { Jsoup.parse(it, null, "", Parser.xmlParser()) }
    }

    /**
     * Returns the path of all the images found in the epub file.
     */
    fun getImagesFromPages(): List<String> {
        return getImagesFromPages(getPagesFromDocument(packageDocument)).toList()
    }

    private fun findPackageHref(): String {
        val meta = getInputStream(resolveZipPath("META-INF", "container.xml"))
        if (meta != null) {
            val metaDoc = meta.use { Jsoup.parse(it, null, "", Parser.xmlParser()) }
            val path = metaDoc.getElementsByTag("rootfile").first()?.attr("full-path")
            if (path != null) {
                return path
            }
        }
        return resolveZipPath("OEBPS", "content.opf")
    }

    /**
     * Returns the path of the cover image the package document declares, falling back to the first image of the
     * pages.
     */
    fun getCoverImage(): String? {
        val items = packageDocument.elements("item")
            .filter { it.attr("media-type").startsWith("image/") }
        val epub3Cover = items.firstOrNull { "cover-image" in it.attr("properties").split(' ') }
        val epub2CoverId = packageDocument.elements("meta")
            .firstOrNull { it.attr("name") == "cover" }
            ?.attr("content")
        val epub2Cover = epub2CoverId?.let { id -> items.firstOrNull { it.attr("id") == id } }
        val coverHref = (epub3Cover ?: epub2Cover)?.attr("href")
        if (coverHref != null) {
            val coverPath = resolveHref(getParentDirectory(packageHref), coverHref)
            if (hasEntry(coverPath)) return coverPath
        }
        return getImagesFromPages(getPagesFromDocument(packageDocument)).firstOrNull()
    }

    /**
     * Whether this epub is a book of text rather than pages of images. Fixed layout books and books whose pages are
     * mostly images without text are read as images.
     */
    fun isTextBook(): Boolean {
        val isFixedLayout = packageDocument.elements("meta").any {
            it.attr("property") == "rendition:layout" && it.text().trim() == "pre-paginated"
        }
        if (isFixedLayout) return false

        val pages = getPagesFromDocument(packageDocument)
        if (pages.isEmpty()) return false
        // The first page is often a cover, and the last of a book of images can be a colophon
        val innerPages = pages.drop(1).dropLast(1).ifEmpty { pages }
        // Spread over the book
        val sampledPages = List(TEXT_SAMPLE_PAGES) { innerPages[it * innerPages.lastIndex / (TEXT_SAMPLE_PAGES - 1)] }
            .distinct()
        val basePath = getParentDirectory(packageHref)
        val documents = sampledPages.mapNotNull { parsePage(resolveHref(basePath, it)) }
        val (textPages, otherPages) = documents.partition { it.body().text().length >= TEXT_PAGE_MIN_LENGTH }
        val imagePages = otherPages.count { page -> page.allElements.any { it.tagName() in IMAGE_TAGS } }
        return if (textPages.isEmpty()) imagePages == 0 else textPages.size >= imagePages
    }

    /**
     * Returns all the pages from the epub.
     */
    private fun getPagesFromDocument(document: Document): List<String> {
        val pages = document.elements("item")
            .filter { node -> "application/xhtml+xml" == node.attr("media-type") }
            .associateBy { it.attr("id") }

        val spine = document.elements("itemref").map { it.attr("idref") }
        return spine.mapNotNull { pages[it] }.map { it.attr("href") }
    }

    /**
     * Returns all the images contained in every page from the epub.
     */
    private fun getImagesFromPages(pages: List<String>): Sequence<String> {
        val basePath = getParentDirectory(packageHref)
        return pages.asSequence().flatMap { page ->
            val entryPath = resolveHref(basePath, page)
            val document = parsePage(entryPath) ?: return@flatMap emptySequence()
            val imageBasePath = getParentDirectory(entryPath)

            document.allElements.asSequence().mapNotNull {
                when (it.tagName()) {
                    "img" -> resolveHref(imageBasePath, it.attr("src"))
                    "image" -> resolveHref(imageBasePath, it.attr("xlink:href"))
                    else -> null
                }
            }
        }
    }

    /** The elements called [name], whatever namespace prefix the file gives them. */
    private fun Document.elements(name: String): List<Element> {
        return allElements.filter { it.tagName().substringAfter(':') == name }
    }

    private fun hasEntry(path: String): Boolean = getInputStream(path)?.use { true } ?: false

    /** Reads the page at [path], or only its start if it's larger than a page can sensibly be, as in a zip bomb. */
    private fun parsePage(path: String): Document? {
        val bytes = getInputStream(path)?.use { input ->
            val buffer = ByteArray(8192)
            val output = ByteArrayOutputStream()
            while (output.size() < MAX_PAGE_BYTES) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
        return bytes?.let { Jsoup.parse(it.inputStream(), null, "") }
    }

    /** Resolves a link of the book, which can be percent-encoded, unlike the names of the files. */
    private fun resolveHref(basePath: String, href: String): String {
        val path = resolveZipPath(basePath, href)
        if ('%' !in href || hasEntry(path)) return path
        return try {
            resolveZipPath(basePath, URLDecoder.decode(href.replace("+", "%2B"), "UTF-8"))
        } catch (e: IllegalArgumentException) {
            path
        }
    }

    /**
     * Returns the path separator used by the epub file.
     */
    private fun getPathSeparator(): String {
        val meta = getInputStream("META-INF\\container.xml")
        return if (meta != null) {
            meta.close()
            "\\"
        } else {
            "/"
        }
    }

    /**
     * Resolves a zip path from base and relative components and a path separator.
     */
    private fun resolveZipPath(basePath: String, relativePath: String): String {
        if (relativePath.startsWith(pathSeparator)) {
            // Path is absolute, so return as-is.
            return relativePath
        }

        var fixedBasePath = basePath.replace(pathSeparator, File.separator)
        if (!fixedBasePath.startsWith(File.separator)) {
            fixedBasePath = "${File.separator}$fixedBasePath"
        }

        val fixedRelativePath = relativePath.replace(pathSeparator, File.separator)
        val resolvedPath = File(fixedBasePath, fixedRelativePath).normalize().path
        return resolvedPath.replace(File.separator, pathSeparator).substring(1)
    }

    /**
     * Gets the parent directory of a path.
     */
    private fun getParentDirectory(path: String): String {
        val separatorIndex = path.lastIndexOf(pathSeparator)
        return if (separatorIndex >= 0) {
            path.substring(0, separatorIndex)
        } else {
            ""
        }
    }

    private companion object {
        const val TEXT_SAMPLE_PAGES = 5

        /** Enough text to tell a page of prose from a caption or a title. */
        const val TEXT_PAGE_MIN_LENGTH = 200

        const val MAX_PAGE_BYTES = 8 * 1024 * 1024
        val IMAGE_TAGS = setOf("img", "image")
    }
}
