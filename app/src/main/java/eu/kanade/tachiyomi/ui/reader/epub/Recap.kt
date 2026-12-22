package eu.kanade.tachiyomi.ui.reader.epub

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.content.Content
import org.readium.r2.shared.publication.services.content.content

/** Reminds the reader of a book left for [daysAway] days what they read last. */
@Immutable
data class Recap(val daysAway: Int, val text: String)

/** Days away from a book after which it opens with a recap. */
const val RECAP_AFTER_DAYS = 2

private const val RECAP_LENGTH = 420

/** The text right before [from], or an empty string at the start of the book. */
@OptIn(ExperimentalReadiumApi::class)
suspend fun Publication.textBefore(from: Locator): String = withContext(Dispatchers.IO) {
    val elements = content(from)?.iterator() ?: return@withContext ""
    val paragraphs = ArrayDeque<String>()
    while (paragraphs.sumOf { it.length } < RECAP_LENGTH && elements.hasPrevious()) {
        val text = (elements.previous() as? Content.TextElement)?.text?.trim()
        if (!text.isNullOrEmpty()) paragraphs.addFirst(text)
    }
    lastSentences(paragraphs.joinToString("\n\n"), RECAP_LENGTH)
}

/** Chinese and Japanese put no space after a sentence. */
private val SENTENCE_END = Regex("""(?<=[.!?…]["'”’)]?)\s+|(?<=[。！？][」』”’）]?)(?![。！？」』”’）])\s*""")

/** How long the rest of a cut off word can be, beyond which the text has no spaces to go by. */
private const val WORD_LENGTH = 40

/** The end of [text], at most [length] long and starting with a whole sentence, or a whole word if it can't. */
fun lastSentences(text: String, length: Int): String {
    if (text.length <= length) return text
    val end = text.takeLast(length)
    val sentence = SENTENCE_END.find(end)
    val isEarly = sentence != null && sentence.range.last < length / 2
    if (isEarly) return end.substring(sentence.range.last + 1)
    val space = end.indexOf(' ')
    return "…" + if (space in 0..WORD_LENGTH) end.substring(space + 1) else end
}
