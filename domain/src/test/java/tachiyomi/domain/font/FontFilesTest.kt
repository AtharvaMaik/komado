package tachiyomi.domain.font

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.font.service.FontReader
import tachiyomi.domain.font.service.fontExtension
import tachiyomi.domain.font.service.fontName
import tachiyomi.domain.font.service.hasFontHeader
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

@Execution(ExecutionMode.CONCURRENT)
class FontFilesTest {

    private class Name(val id: Int, val text: String, val platform: Int = 3, val language: Int = 0x409)

    /** A font of one table, its names. */
    private fun font(vararg names: Name, version: Int = 0x00010000): ByteArray {
        val strings = ByteArrayOutputStream()
        val records = ByteArrayOutputStream()
        DataOutputStream(records).apply {
            names.forEach { name ->
                val charset = if (name.platform == 1) Charsets.ISO_8859_1 else Charsets.UTF_16BE
                val bytes = name.text.toByteArray(charset)
                writeShort(name.platform)
                writeShort(if (name.platform == 3) 1 else 0)
                writeShort(name.language)
                writeShort(name.id)
                writeShort(bytes.size)
                writeShort(strings.size())
                strings.write(bytes)
            }
        }
        val nameTable = ByteArrayOutputStream()
        DataOutputStream(nameTable).apply {
            writeShort(0)
            writeShort(names.size)
            writeShort(6 + records.size())
            write(records.toByteArray())
            write(strings.toByteArray())
        }
        val file = ByteArrayOutputStream()
        DataOutputStream(file).apply {
            writeInt(version)
            writeShort(1)
            repeat(3) { writeShort(0) }
            writeInt(0x6E616D65)
            writeInt(0)
            writeInt(28)
            writeInt(nameTable.size())
            write(nameTable.toByteArray())
        }
        return file.toByteArray()
    }

    private fun reader(bytes: ByteArray): FontReader = { offset, length ->
        if (offset < 0 || length < 0 || offset + length > bytes.size) {
            null
        } else {
            bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        }
    }

    @Test
    fun `takes the family and its style`() {
        fontName(reader(font(Name(1, "Garamond"), Name(2, "Regular")))) shouldBe "Garamond"
        fontName(reader(font(Name(1, "Garamond"), Name(2, "Bold Italic")))) shouldBe "Garamond Bold Italic"
    }

    @Test
    fun `prefers the typographic names and English`() {
        val bytes = font(
            Name(1, "Source Semi"),
            Name(16, "Quelle", language = 0x407),
            Name(16, "Source"),
            Name(2, "Regular"),
            Name(17, "Semibold"),
        )

        fontName(reader(bytes)) shouldBe "Source Semibold"
    }

    @Test
    fun `reads Macintosh names when there are no others`() {
        fontName(reader(font(Name(1, "Old Face", platform = 1, language = 0)))) shouldBe "Old Face"
    }

    @Test
    fun `knows fonts by how they start`() {
        hasFontHeader(reader(font())) shouldBe true
        hasFontHeader(reader(font(version = 0x4F54544F))) shouldBe true
        fontExtension(reader(font(version = 0x4F54544F))) shouldBe "otf"
        fontExtension(reader(font())) shouldBe "ttf"
        // A collection, a web font, an archive and an empty file
        hasFontHeader(reader(font(version = 0x74746366))) shouldBe false
        hasFontHeader(reader("wOF2 something long".toByteArray())) shouldBe false
        hasFontHeader(reader("PK\u0003\u0004 something long".toByteArray())) shouldBe false
        hasFontHeader(reader(ByteArray(0))) shouldBe false
    }

    @Test
    fun `a damaged font has no name rather than failing`() {
        val whole = font(Name(1, "Garamond"))

        for (length in 0..<whole.size) {
            val _ = fontName(reader(whole.copyOf(length)))
        }
        fontName(reader(whole.copyOf(40))) shouldBe null
        // Offsets and lengths pointing far outside the file
        val wild = whole.copyOf().also { bytes -> (20..27).forEach { bytes[it] = 0x7F } }
        fontName(reader(wild)) shouldBe null
        fontName(reader(font())) shouldBe null
    }
}
