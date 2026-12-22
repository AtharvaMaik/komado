package eu.kanade.tachiyomi.ui.reader.epub.readaloud

import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class SentenceQueueTest {

    /** A book whose reading starts at the second of its stretches. */
    private fun queue(): SentenceQueue<String> {
        val after = ArrayDeque(listOf(listOf("c", "d"), emptyList(), listOf("e")))
        val before = ArrayDeque(listOf(emptyList(), listOf("a", "b")))
        return SentenceQueue(forward = { after.removeFirstOrNull() }, backward = { before.removeFirstOrNull() })
    }

    @Test
    fun `reads on across stretches, empty ones too, and ends after the last`() = runTest {
        val queue = queue()
        val read = mutableListOf<String>()

        while (true) {
            read += queue.current() ?: break
            queue.next()
        }

        read shouldBe listOf("c", "d", "e")
    }

    @Test
    fun `goes back before where it started`() = runTest {
        val queue = queue()

        queue.current() shouldBe "c"
        queue.previous()
        queue.current() shouldBe "b"
        queue.previous()
        queue.previous()

        queue.current() shouldBe "a"
    }

    @Test
    fun `steps back from the end of the book`() = runTest {
        val queue = queue()
        repeat(5) { queue.next() }

        queue.current() shouldBe null
        queue.previous()

        queue.current() shouldBe "e"
    }

    @Test
    fun `long sentences are cut between words`() {
        splitForSpeech("one two three", limit = 8) shouldBe listOf("one two", "three")
        splitForSpeech("abcdefghij", limit = 4) shouldBe listOf("abcd", "efgh", "ij")
        splitForSpeech("  ", limit = 4) shouldBe emptyList()
    }
}
