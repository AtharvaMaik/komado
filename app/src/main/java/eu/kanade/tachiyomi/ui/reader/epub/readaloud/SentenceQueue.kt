package eu.kanade.tachiyomi.ui.reader.epub.readaloud

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * The sentences of a book around the one being read, loaded as they're reached. Each call of [forward] gives the
 * sentences of the next stretch of the book and [backward] of the one before what's loaded, or null at either end.
 */
class SentenceQueue<S>(
    private val forward: suspend () -> List<S>?,
    private val backward: suspend () -> List<S>?,
) {
    private val sentences = ArrayList<S>()
    private var index = 0

    /** The sentence being read, or null past the end of the book. */
    suspend fun current(): S? {
        while (index >= sentences.size) {
            // Cut short, the source would move on without its sentences being kept
            val more = withContext(NonCancellable) { forward() } ?: return null
            sentences += more
        }
        return sentences[index]
    }

    /** Moves to the sentence after [current], which stays put at the end of the book. */
    suspend fun next() {
        if (current() != null) index++
    }

    /** Moves to the sentence before, staying put at the start of the book. */
    suspend fun previous() {
        while (index == 0) {
            val more = withContext(NonCancellable) { backward() } ?: return
            sentences.addAll(0, more)
            index += more.size
        }
        index--
    }
}

/** Cuts [text] into parts of at most [limit] characters, between words where there are any. */
fun splitForSpeech(text: String, limit: Int): List<String> {
    val parts = mutableListOf<String>()
    var rest = text.trim()
    while (rest.length > limit) {
        val space = rest.lastIndexOf(' ', limit)
        val cut = if (space > 0) space else limit
        parts += rest.substring(0, cut).trim()
        rest = rest.substring(cut).trim()
    }
    if (rest.isNotEmpty()) parts += rest
    return parts
}
