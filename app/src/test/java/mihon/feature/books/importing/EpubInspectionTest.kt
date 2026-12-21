package mihon.feature.books.importing

import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.source.local.EpubProblem
import tachiyomi.source.local.findEpubProblem
import tachiyomi.source.local.hasZipEnd
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubInspectionTest {

    private val container = """
        <container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0">
          <rootfiles><rootfile full-path="OPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles>
        </container>
    """.trimIndent()

    private val packageDocument = """
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
          <manifest><item id="c1" href="text/chapter%201.xhtml" media-type="application/xhtml+xml"/></manifest>
          <spine><itemref idref="c1"/></spine>
        </package>
    """.trimIndent()

    private val book = mapOf(
        "mimetype" to "application/epub+zip",
        "META-INF/container.xml" to container,
        "OPS/book.opf" to packageDocument,
        "OPS/text/chapter 1.xhtml" to "<html/>",
    )

    private fun problemOf(files: Map<String, String>): EpubProblem? {
        return findEpubProblem(files.keys) { files[it]?.byteInputStream() }
    }

    private fun encryption(algorithm: String) = """
        <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container"
            xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
          <enc:EncryptedData>
            <enc:EncryptionMethod Algorithm="$algorithm"/>
            <enc:CipherData><enc:CipherReference URI="OPS/fonts/a.otf"/></enc:CipherData>
          </enc:EncryptedData>
        </encryption>
    """.trimIndent()

    @Test
    fun `recognises an epub by what's inside`() {
        problemOf(book).shouldBeNull()
        problemOf(book - "mimetype").shouldBeNull()
    }

    @Test
    fun `reads a package that prefixes its namespace`() {
        val prefixed = packageDocument
            .replace("<package", "<opf:package")
            .replace("<manifest", "<opf:manifest")
            .replace("<item ", "<opf:item ")
            .replace("<itemref", "<opf:itemref")

        problemOf(book + ("OPS/book.opf" to prefixed)).shouldBeNull()
    }

    @Test
    fun `a zip without an epub container isn't a book`() {
        problemOf(mapOf("001.jpg" to "", "002.jpg" to "")) shouldBe EpubProblem.NotEpub
    }

    @Test
    fun `a book missing its package or pages is damaged`() {
        problemOf(book - "OPS/book.opf") shouldBe EpubProblem.Damaged
        problemOf(book - "OPS/text/chapter 1.xhtml") shouldBe EpubProblem.Damaged
        problemOf(book + ("META-INF/container.xml" to "not xml")) shouldBe EpubProblem.Damaged
    }

    @Test
    fun `an oversized package is refused rather than read into memory`() {
        val bloated = packageDocument + " ".repeat(6 * 1024 * 1024)

        problemOf(book + ("OPS/book.opf" to bloated)) shouldBe EpubProblem.Damaged
    }

    @Test
    fun `font obfuscation isn't copy protection`() {
        val idpf = encryption("http://www.idpf.org/2008/embedding")
        val adobe = encryption("http://ns.adobe.com/pdf/enc#RC")

        problemOf(book + ("META-INF/encryption.xml" to idpf)).shouldBeNull()
        problemOf(book + ("META-INF/encryption.xml" to adobe)).shouldBeNull()
    }

    @Test
    fun `encrypted content and a rights file mean the book is protected`() {
        val aes = encryption("http://www.w3.org/2001/04/xmlenc#aes128-cbc")

        problemOf(book + ("META-INF/encryption.xml" to aes)) shouldBe EpubProblem.Protected
        problemOf(book + ("META-INF/rights.xml" to "<rights/>")) shouldBe EpubProblem.Protected
    }

    @Test
    fun `a cut off download lacks the end of the zip`() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("mimetype"))
            zip.write("application/epub+zip".toByteArray())
        }
        val zip = bytes.toByteArray()

        hasZipEnd(zip).shouldBeTrue()
        hasZipEnd(zip.copyOf(zip.size / 2)).shouldBeFalse()
        hasZipEnd(ByteArray(0)).shouldBeFalse()
    }
}
