package eu.kanade.tachiyomi.ui.reader.epub

import io.kotest.matchers.shouldBe
import kotlinx.datetime.LocalTime
import org.junit.jupiter.api.Test

class EveningWarmthTest {

    @Test
    fun `is off during the day`() {
        eveningWarmth(LocalTime(7, 0)) shouldBe 0
        eveningWarmth(LocalTime(12, 0)) shouldBe 0
        eveningWarmth(LocalTime(19, 0)) shouldBe 0
    }

    @Test
    fun `rises through the evening and stays for the night`() {
        eveningWarmth(LocalTime(20, 30)) shouldBe 20
        eveningWarmth(LocalTime(22, 0)) shouldBe 40
        eveningWarmth(LocalTime(0, 0)) shouldBe 40
        eveningWarmth(LocalTime(5, 59)) shouldBe 40
    }

    @Test
    fun `fades in the morning`() {
        eveningWarmth(LocalTime(6, 30)) shouldBe 20
    }
}
