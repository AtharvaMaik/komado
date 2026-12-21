package tachiyomi.source.local

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URLDecoder

/** Why a file can't be read as a book. */
enum class EpubProblem {
    NotEpub,
    Damaged,
    Protected,
}

private const val CONTAINER_PATH = "META-INF/container.xml"
private const val ENCRYPTION_PATH = "META-INF/encryption.xml"
private const val RIGHTS_PATH = "META-INF/rights.xml"

// Far above any real package or encryption listing, and small enough that a zip bomb can't exhaust memory
private const val MAX_XML_BYTES = 5 * 1024 * 1024

/** Scrambling embedded fonts is allowed in books anyone can read. */
private val FONT_OBFUSCATION = setOf(
    "http://www.idpf.org/2008/embedding",
    "http://ns.adobe.com/pdf/enc#RC",
)

/**
 * What stops the zip holding [entries] from being read as an epub, or null when nothing does. [open] reads an entry.
 */
fun findEpubProblem(entries: Set<String>, open: (String) -> InputStream?): EpubProblem? {
    if (CONTAINER_PATH !in entries) return EpubProblem.NotEpub
    if (RIGHTS_PATH in entries) return EpubProblem.Protected
    if (ENCRYPTION_PATH in entries) {
        val encryption = readXml(open, ENCRYPTION_PATH) ?: return EpubProblem.Damaged
        if (hasEncryptedContent(encryption)) return EpubProblem.Protected
    }

    val packagePath = readXml(open, CONTAINER_PATH)
        ?.elements("rootfile")
        ?.firstOrNull()
        ?.attr("full-path")
        ?.takeIf { it in entries }
        ?: return EpubProblem.Damaged
    val packageDocument = readXml(open, packagePath) ?: return EpubProblem.Damaged

    val items = packageDocument.elements("item").associateBy { it.attr("id") }
    val basePath = packagePath.substringBeforeLast('/', "")
    val hasPage = packageDocument.elements("itemref")
        .mapNotNull { items[it.attr("idref")] }
        .any { resolveEntry(basePath, it.attr("href")) in entries }
    return if (hasPage) null else EpubProblem.Damaged
}

/** Whether [tail], the last bytes of a zip, holds the record a zip ends with. A cut off download has none. */
fun hasZipEnd(tail: ByteArray): Boolean {
    return (tail.size - 4 downTo 0).any {
        tail[it] == 'P'.code.toByte() && tail[it + 1] == 'K'.code.toByte() &&
            tail[it + 2] == 5.toByte() && tail[it + 3] == 6.toByte()
    }
}

private fun hasEncryptedContent(encryption: Document): Boolean {
    return encryption.elements("EncryptedData").any { data ->
        data.elements("EncryptionMethod").firstOrNull()?.attr("Algorithm") !in FONT_OBFUSCATION
    }
}

/** The elements called [name], whatever namespace prefix the file gives them. */
private fun Element.elements(name: String): List<Element> {
    return allElements.filter { it.tagName().substringAfter(':') == name }
}

private fun readXml(open: (String) -> InputStream?, path: String): Document? {
    val bytes = open(path)?.use { input ->
        val buffer = ByteArray(8192)
        val output = ByteArrayOutputStream()
        while (output.size() <= MAX_XML_BYTES) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
        }
        output.toByteArray()
    }
    if (bytes == null || bytes.size > MAX_XML_BYTES) return null
    return Jsoup.parse(bytes.inputStream(), null, "", Parser.xmlParser())
}

private fun resolveEntry(basePath: String, href: String): String {
    val decoded = try {
        URLDecoder.decode(href.substringBefore('#').replace("+", "%2B"), "UTF-8")
    } catch (e: IllegalArgumentException) {
        href
    }
    val parts = ArrayDeque<String>()
    "$basePath/$decoded".split('/').forEach {
        when (it) {
            "", "." -> {}
            ".." -> parts.removeLastOrNull()
            else -> parts.addLast(it)
        }
    }
    return parts.joinToString("/")
}
