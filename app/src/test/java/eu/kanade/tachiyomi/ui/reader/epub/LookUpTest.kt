package eu.kanade.tachiyomi.ui.reader.epub

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class LookUpTest {

    @Test
    fun `asks the edition of the book's language, with the term encoded`() {
        wikipediaUrl("fr-CA", " café & crème ") shouldBe
            "https://fr.wikipedia.org/wiki/Special:Search?search=caf%C3%A9+%26+cr%C3%A8me"
    }

    @Test
    fun `falls back to English without a usable language`() {
        listOf(null, "", "und", "x1").forEach { language ->
            wikipediaUrl(language, "lamp") shouldBe "https://en.wikipedia.org/wiki/Special:Search?search=lamp"
        }
    }

    @Test
    fun `leaves out apps that already have an entry`() {
        val translator = OtherApp("Ask Translator", "translator")
        val dictionary = OtherApp("Dictionary", "dictionary")
        val apps = listOf(translator, OtherApp("define", "other"), dictionary, OtherApp("Dictionary", "second"))

        distinctApps(apps, titles = listOf("Define"), handled = setOf("translator")) shouldBe listOf(dictionary)
    }
}
