package tachiyomi.domain.font.service

import java.nio.ByteBuffer

/** The bytes of a font file at an offset, or null if the file ends before them. */
typealias FontReader = (offset: Long, length: Int) -> ByteArray?

/** Whether the file starts like a single TrueType or OpenType font. Collections and web fonts don't count. */
fun hasFontHeader(read: FontReader): Boolean {
    val header = read(0, OFFSET_TABLE_SIZE)?.let(ByteBuffer::wrap) ?: return false
    val version = header.getInt(0)
    val tableCount = header.getShort(4).toInt() and 0xFFFF
    return (version == TRUE_TYPE || version == OPEN_TYPE || version == APPLE_TRUE_TYPE) && tableCount > 0
}

/** The extension that fits the file's outlines. */
fun fontExtension(read: FontReader): String {
    val version = read(0, 4)?.let { ByteBuffer.wrap(it).getInt(0) }
    return if (version == OPEN_TYPE) "otf" else "ttf"
}

/**
 * The family the font calls itself, followed by its style unless it's the regular one, from the name table. Null if
 * it has none that can be read.
 */
fun fontName(read: FontReader): String? {
    if (!hasFontHeader(read)) return null
    val tableCount = read(4, 2)?.let { ByteBuffer.wrap(it).getShort(0).toInt() and 0xFFFF } ?: return null
    val directory = read(OFFSET_TABLE_SIZE.toLong(), tableCount * TABLE_RECORD_SIZE)?.let(ByteBuffer::wrap)
        ?: return null
    val record = (0..<tableCount)
        .map { it * TABLE_RECORD_SIZE }
        .firstOrNull { directory.getInt(it) == NAME_TAG }
        ?: return null
    val tableOffset = directory.getInt(record + 8).toLong() and 0xFFFFFFFF
    val tableLength = directory.getInt(record + 12)
    if (tableLength !in NAME_HEADER_SIZE..MAX_NAME_TABLE_SIZE) return null
    val table = read(tableOffset, tableLength)?.let(ByteBuffer::wrap) ?: return null

    val names = readNames(table)
    // The typographic family and style, when given, group more faces than the older four-style ones
    val family = names[TYPOGRAPHIC_FAMILY] ?: names[FAMILY] ?: return null
    val style = if (TYPOGRAPHIC_FAMILY in names) names[TYPOGRAPHIC_STYLE] ?: names[STYLE] else names[STYLE]
    return if (style == null || style.lowercase() in PLAIN_STYLES) family else "$family $style"
}

private fun readNames(table: ByteBuffer): Map<Int, String> {
    fun unsigned(offset: Int) = table.getShort(offset).toInt() and 0xFFFF
    val count = unsigned(2)
    val stringsStart = unsigned(4)
    val best = mutableMapOf<Int, Pair<Int, String>>()
    for (index in 0..<count) {
        val record = NAME_HEADER_SIZE + index * NAME_RECORD_SIZE
        if (record + NAME_RECORD_SIZE > table.limit()) break
        val platform = unsigned(record)
        val language = unsigned(record + 4)
        val nameId = unsigned(record + 6)
        val length = unsigned(record + 8)
        val start = stringsStart + unsigned(record + 10)
        if (nameId !in WANTED_NAMES || start + length > table.limit()) continue
        val (rank, charset) = when {
            platform == WINDOWS && language == ENGLISH_US -> 0 to Charsets.UTF_16BE
            platform == UNICODE -> 1 to Charsets.UTF_16BE
            platform == WINDOWS -> 2 to Charsets.UTF_16BE
            platform == MACINTOSH -> 3 to Charsets.ISO_8859_1
            else -> continue
        }
        val text = String(table.array(), start, length, charset)
            .filterNot { it.isISOControl() }
            .trim()
            .take(MAX_NAME_LENGTH)
        if (text.isNotEmpty() && rank < (best[nameId]?.first ?: Int.MAX_VALUE)) best[nameId] = rank to text
    }
    return best.mapValues { it.value.second }
}

private const val OFFSET_TABLE_SIZE = 12
private const val TABLE_RECORD_SIZE = 16
private const val NAME_HEADER_SIZE = 6
private const val NAME_RECORD_SIZE = 12
private const val MAX_NAME_TABLE_SIZE = 1 shl 20
private const val MAX_NAME_LENGTH = 60

private const val TRUE_TYPE = 0x00010000
private const val OPEN_TYPE = 0x4F54544F // "OTTO"
private const val APPLE_TRUE_TYPE = 0x74727565 // "true"
private const val NAME_TAG = 0x6E616D65 // "name"

private const val UNICODE = 0
private const val MACINTOSH = 1
private const val WINDOWS = 3
private const val ENGLISH_US = 0x409

private const val FAMILY = 1
private const val STYLE = 2
private const val TYPOGRAPHIC_FAMILY = 16
private const val TYPOGRAPHIC_STYLE = 17
private val WANTED_NAMES = setOf(FAMILY, STYLE, TYPOGRAPHIC_FAMILY, TYPOGRAPHIC_STYLE)
private val PLAIN_STYLES = setOf("regular", "normal", "book", "roman")
