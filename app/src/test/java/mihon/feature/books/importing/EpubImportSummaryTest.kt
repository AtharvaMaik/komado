package mihon.feature.books.importing

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class EpubImportSummaryTest {

    @Test
    fun `counts added books, books already there and failures by name`() {
        val summary = EpubImportSummary()
            .withImported(wasThere = false)
            .withImported(wasThere = false)
            .withImported(wasThere = true)
            .withFailure("locked.epub", EpubImportError.Protected)
            .withFailure("broken.epub", EpubImportError.Damaged)

        summary.added shouldBe 2
        summary.alreadyThere shouldBe 1
        summary.failed shouldBe listOf(
            FailedEpub("locked.epub", EpubImportError.Protected),
            FailedEpub("broken.epub", EpubImportError.Damaged),
        )
        summary.total shouldBe 5
    }
}
