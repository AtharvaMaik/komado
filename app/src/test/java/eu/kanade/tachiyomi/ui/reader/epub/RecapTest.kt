package eu.kanade.tachiyomi.ui.reader.epub

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class RecapTest {

    @Test
    fun `keeps a short text whole`() {
        lastSentences("One. Two.", length = 20) shouldBe "One. Two."
    }

    @Test
    fun `starts at a sentence`() {
        lastSentences("It was late already. He left. She stayed behind with the dog.", length = 45) shouldBe
            "He left. She stayed behind with the dog."
    }

    @Test
    fun `starts after a closing quote`() {
        lastSentences("He said \"go home now.\" Then the rain began and the lamps came on.", length = 60) shouldBe
            "Then the rain began and the lamps came on."
    }

    @Test
    fun `starts at a sentence without spaces between them`() {
        lastSentences("昨日は雨だった。「帰ろう。」彼は静かに立ち上がって部屋を出た。", length = 26) shouldBe
            "「帰ろう。」彼は静かに立ち上がって部屋を出た。"
        lastSentences("「帰ろう。」彼は静かに立ち上がって部屋を出た。", length = 20) shouldBe
            "彼は静かに立ち上がって部屋を出た。"
        lastSentences("ずっと前のことだ。\n\n何？！彼は静かに立ち上がって部屋を出た。", length = 28) shouldBe
            "何？！彼は静かに立ち上がって部屋を出た。"
        lastSentences("ずっと前の何？！彼は静かに立ち上がって部屋を出た。", length = 23) shouldBe
            "彼は静かに立ち上がって部屋を出た。"
    }

    @Test
    fun `keeps the text when a space only comes late`() {
        val words = "あ".repeat(100) + " いい"
        lastSentences(words, length = 90) shouldBe "…" + words.takeLast(90)
    }

    @Test
    fun `starts at a word when there's no sentence to start at`() {
        lastSentences("a very long line without any stop in it at all", length = 20) shouldBe "…stop in it at all"
    }
}
