package mihon.core.archive

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import java.io.Closeable
import java.io.File
import java.io.InputStream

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
        val items = packageDocument.select("manifest > item")
            .filter { it.attr("media-type").startsWith("image/") }
        val epub3Cover = items.firstOrNull { "cover-image" in it.attr("properties").split(' ') }
        val epub2CoverId = packageDocument.getElementsByTag("meta")
            .firstOrNull { it.attr("name") == "cover" }
            ?.attr("content")
        val epub2Cover = epub2CoverId?.let { id -> items.firstOrNull { it.attr("id") == id } }
        val coverHref = (epub3Cover ?: epub2Cover)?.attr("href")
        if (coverHref != null) {
            return resolveZipPath(getParentDirectory(packageHref), coverHref)
        }
        return getImagesFromPages(getPagesFromDocument(packageDocument)).firstOrNull()
    }

    /**
     * Whether this epub is a book of text rather than pages of images. Fixed layout books and books whose pages hold
     * no text are read as images.
     */
    fun isTextBook(): Boolean {
        val isFixedLayout = packageDocument.getElementsByTag("meta").any {
            it.attr("property") == "rendition:layout" && it.text().trim() == "pre-paginated"
        }
        if (isFixedLayout) return false

        val pages = getPagesFromDocument(packageDocument)
        if (pages.isEmpty()) return false
        // Spread over the book, as the first pages are often an image only cover and title page
        val sampledPages = List(TEXT_SAMPLE_PAGES) { pages[it * pages.lastIndex / (TEXT_SAMPLE_PAGES - 1)] }
            .distinct()
        val basePath = getParentDirectory(packageHref)
        return sampledPages.any { page ->
            val document = getInputStream(resolveZipPath(basePath, page))?.use { Jsoup.parse(it, null, "") }
            val textLength = document?.body()?.text()?.length ?: 0
            textLength >= TEXT_PAGE_MIN_LENGTH
        }
    }

    /**
     * Returns all the pages from the epub.
     */
    private fun getPagesFromDocument(document: Document): List<String> {
        val pages = document.select("manifest > item")
            .filter { node -> "application/xhtml+xml" == node.attr("media-type") }
            .associateBy { it.attr("id") }

        val spine = document.select("spine > itemref").map { it.attr("idref") }
        return spine.mapNotNull { pages[it] }.map { it.attr("href") }
    }

    /**
     * Returns all the images contained in every page from the epub.
     */
    private fun getImagesFromPages(pages: List<String>): Sequence<String> {
        val basePath = getParentDirectory(packageHref)
        return pages.asSequence().flatMap { page ->
            val entryPath = resolveZipPath(basePath, page)
            val document = getInputStream(entryPath)!!.use { Jsoup.parse(it, null, "") }
            val imageBasePath = getParentDirectory(entryPath)

            document.allElements.mapNotNull {
                when (it.tagName()) {
                    "img" -> resolveZipPath(imageBasePath, it.attr("src"))
                    "image" -> resolveZipPath(imageBasePath, it.attr("xlink:href"))
                    else -> null
                }
            }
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
        val resolvedPath = File(fixedBasePath, fixedRelativePath).canonicalPath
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
    }
}
