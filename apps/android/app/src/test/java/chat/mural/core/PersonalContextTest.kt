package chat.mural.core

import org.junit.Assert.*
import org.junit.Test

class PersonalContextTest {
    private fun session(start: Double, language: String = "es") = SessionRecord(languageID = language, startedAt = start).also {
        it.append(Fragment(id = "u-$start", speaker = Speaker.user, text = "Yo es contento con la problema", startMS = 0, endMS = 1000))
        it.endedAt = start + 60
    }
    private fun mistake(session: SessionRecord, pattern: String) = Mistake(sessionID = session.id, passageID = "u", languageID = session.languageID,
        category = MistakeCategory.agreement, pattern = pattern, said = "la problema", corrected = "el problema", explanation = "", createdAt = session.startedAt)

    @Test fun emptyWhenNothingKnownOrSwitchedOff() {
        assertEquals("", PersonalContext.voice(PersonalArchive(), emptyList(), "es"))
        val personal = PersonalArchive(profile = "Works as a nurse.", useInConversations = false)
        assertEquals("", PersonalContext.voice(personal, emptyList(), "es"))
    }

    @Test fun includesProfileLatestRecapInThisLanguageAndTopErrors() {
        val older = session(100.0); val newer = session(200.0); val french = session(300.0, "fr")
        val personal = PersonalArchive(profile = "Works as a nurse. Visiting Madrid in May.",
            summaries = mapOf(older.id to "Talked about work.", newer.id to "Planned the Madrid trip.", french.id to "Parlé du fromage."),
            mistakes = listOf(mistake(older, "gender of -ma nouns"), mistake(newer, "gender of -ma nouns"), mistake(newer, "por vs para"),
                mistake(newer, "ser vs estar"), mistake(newer, "gustar")))
        val text = PersonalContext.voice(personal, listOf(older, newer, french), "es")
        assertTrue(text.contains("About the learner: Works as a nurse."))
        assertTrue(text.contains("Last conversation: Planned the Madrid trip."))
        assertFalse(text.contains("fromage"))
        assertTrue(text.contains("gender of -ma nouns (correct: \"el problema\")"))
        assertFalse(text.contains("la problema"))  // never prime the wrong form
        // At most three patterns, recurring first.
        val errors = text.lines().single { it.startsWith("Rules") }
        assertTrue(errors.indexOf("gender of -ma nouns") < errors.indexOf("por vs para") || !errors.contains("por vs para"))
        assertEquals(3, errors.split(";").size)
        assertTrue(text.lines().size <= 5)
    }

    @Test fun wrapUpTimingAndText() {
        assertEquals(60, PersonalContext.wrapUpLeadSeconds(5))
        assertEquals(30, PersonalContext.wrapUpLeadSeconds(2))
        val spanish = LanguageRegistry.get("es")!!
        val plain = PersonalContext.wrapUp(spanish, PersonalArchive())
        assertTrue(plain.contains(spanish.name) && plain.contains("goodbye") && !plain.contains("recurring"))
        val s = session(1.0)
        assertTrue(PersonalContext.wrapUp(spanish, PersonalArchive(mistakes = listOf(mistake(s, "por vs para")))).contains("por vs para"))
    }
}
