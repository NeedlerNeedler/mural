package chat.mural.core

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class ScaleWithMeTest {
    private val utc = ZoneOffset.UTC
    private val day = LocalDate.of(2026, 9, 28)
    private val noon = (day.atStartOfDay(utc).toEpochSecond() + 12 * 3600) - APPLE_EPOCH_UNIX_SECONDS

    @Test fun spendingEstimatesVoiceTextAndSearch() {
        val s = SessionRecord(languageID = "es", startedAt = noon, voiceSeconds = 600.0, inputTokens = 1_000_000, outputTokens = 100_000, searchCalls = 2)
        assertEquals(0.5 + 0.1 + 0.05 + 0.02, Spending.session(s), 1e-9)
        val yesterday = s.copy(id = java.util.UUID.randomUUID().toString(), startedAt = noon - 86400)
        var personal = Spending.recordText(PersonalArchive(), day, 200_000, 20_000)
        assertEquals(0.67 + 0.03, Spending.day(listOf(s, yesterday), personal, day, utc), 1e-9)
        assertEquals(0.67 * 2 + 0.03, Spending.month(listOf(s, yesterday), personal, day, utc), 1e-9)
        personal = (1..500).fold(personal) { p, i -> Spending.recordText(p, day.minusDays(i.toLong()), 1, 1) }
        assertEquals(400, personal.textSpend.size)
        assertTrue(day.toString() in personal.textSpend)
        assertEquals("$0.70", Spending.format(0.7))
    }

    @Test fun dailyLimitLeavesWholeVoiceMinutes() {
        assertNull(Spending.minutesLeft(null, 3.0))
        assertEquals(10, Spending.minutesLeft(1.0, 0.5))
        assertEquals(0, Spending.minutesLeft(1.0, 1.2))
        assertNull(PersonalArchiveCodec.decode("""{"version":1}""").dailyLimitUSD)
    }

    @Test fun pacingFollowsThePathButNeverBelowShownAbility() {
        assertEquals(1, LevelPacing.level(1, 0))
        assertEquals(5, LevelPacing.level(1, 2))
        assertEquals(7, LevelPacing.level(7, 1))
        assertEquals(10, LevelPacing.level(10, 5))
        assertTrue(LevelPacing.instruction(2).contains("slowly"))
        assertTrue(LevelPacing.instruction(10).contains("native speed"))
    }

    @Test fun fadingWordsAreRecycledIntoLessons() {
        val input = Practice.lessonInput("x", "", 3, emptyList(), emptyList(), emptyList(), recycle = listOf("mercado", "hermana"))
        assertTrue(input.contains("WORDS TO RECYCLE") && input.contains("mercado, hermana"))
        assertFalse(Practice.lessonInput("x", "", 3, emptyList(), emptyList(), emptyList()).contains("RECYCLE"))
    }
}
