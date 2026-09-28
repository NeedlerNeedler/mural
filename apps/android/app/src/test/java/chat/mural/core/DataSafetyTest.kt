package chat.mural.core

import org.junit.Assert.*
import org.junit.Test

class DataSafetyTest {
    private fun m(pattern: String, at: Double, session: String = "s") = Mistake(sessionID = session, passageID = "p", languageID = "es",
        category = MistakeCategory.agreement, pattern = pattern, said = "x$at", corrected = "y", explanation = "", createdAt = at)

    @Test fun damagedOrNewerFilesAreNotSilentlyReplaced() {
        assertNull(PersonalArchiveCodec.tryDecode("{broken"))
        assertNull(PersonalArchiveCodec.tryDecode("""{"version":2}"""))
        assertNotNull(PersonalArchiveCodec.tryDecode("""{"version":1,"profile":"Nurse."}"""))
        val old = PersonalArchiveCodec.tryDecode("""{"version":1,"topics":{"t":{"key":"t","title":"T","languageID":"es","lastPracticed":1,"lastScore":1,"intervalDays":4,"lessons":1}}}""")!!
        assertEquals(0, old.topics["t"]!!.streak)
    }

    @Test fun similarLabelsJoinTheExistingPattern() {
        val existing = listOf("Gender of nouns ending in -ma", "por vs para")
        assertEquals("Gender of nouns ending in -ma", MistakeLog.canonicalPattern("gender of nouns ending in -ma", existing))
        assertEquals("Gender of nouns ending in -ma", MistakeLog.canonicalPattern("Gender with nouns ending in -ma", existing))
        assertEquals("por vs para", MistakeLog.canonicalPattern("Por versus para", existing))
        assertEquals("ser vs estar with feelings", MistakeLog.canonicalPattern("ser vs estar with feelings", existing))
        val s = SessionRecord(languageID = "es").also { it.append(Fragment(id = "u", speaker = Speaker.user, text = "la problema es grande", startMS = 0, endMS = 1)); it.endedAt = 5.0 }
        val kept = MistakeLog.validate(listOf(MistakeLog.Proposal("u", MistakeCategory.agreement, "gender of nouns ending in -ma", "la problema", "el problema", "")), s, existing)
        assertEquals("Gender of nouns ending in -ma", kept.single().pattern)
    }

    @Test fun compactionBoundsGrowthAndDropsOrphanReviewState() {
        val many = (1..20).map { m("gender", it.toDouble()) } + m("por vs para", 100.0)
        val topics = mapOf("mistake:gone" to TopicProgress("mistake:gone", "g", "es", 0.0, 1.0, 3.0, 1),
            "mistake:gender" to TopicProgress("mistake:gender", "g", "es", 0.0, 1.0, 3.0, 1),
            "ser-estar" to TopicProgress("ser-estar", "s", "es", 0.0, 1.0, 3.0, 1))
        val c = MistakeLog.compact(PersonalArchive(mistakes = many, topics = topics))
        assertEquals(MistakeLog.MAX_EXAMPLES_PER_PATTERN, c.mistakes.count { it.pattern == "gender" })
        assertEquals(20.0, c.mistakes.filter { it.pattern == "gender" }.maxOf { it.createdAt }, 0.0)
        assertEquals(setOf("mistake:gender", "ser-estar"), c.topics.keys)
    }

    @Test fun staleTopicIdeasAreIgnored() {
        val now = 100.0 * 86400
        val stale = NextTopic("es", "Old idea", "s", now - 8 * 86400)
        assertFalse(stale.fresh(now))
        assertEquals(DailySuggestion.Kind.lesson, Daily.suggestion(PersonalArchive(nextTopic = stale), emptyList(), "es", 0, now).kind)
    }
}
