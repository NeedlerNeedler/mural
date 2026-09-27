package chat.mural.core

import org.junit.Assert.*
import org.junit.Test

class ImprovingTest {
    private fun session(at: Double, speech: String = "Hoy he ido al mercado con mi hermana") = SessionRecord(languageID = "es", startedAt = at).also {
        it.append(Fragment(speaker = Speaker.user, text = speech, startMS = 0, endMS = 1000)); it.endedAt = at + 60
    }
    private fun mistake(s: SessionRecord) = Mistake(sessionID = s.id, passageID = "p", languageID = "es", category = MistakeCategory.agreement,
        pattern = "gender of -ma nouns", said = "la problema", corrected = "el problema", explanation = "", createdAt = s.endedAt!!)

    @Test fun cleanConversationsCountOnlyAnalysedLaterSpeech() {
        val first = session(0.0); val second = session(1000.0)
        val later = listOf(session(2000.0), session(3000.0), session(4000.0, "ok"), session(5000.0))
        val all = listOf(first, second) + later
        var personal = PersonalArchive(mistakes = listOf(mistake(first), mistake(second)))
        all.forEach { personal = personal.copy(analysed = personal.analysed + (it.id to MistakeLog.revision(it))) }
        val pattern = MistakeLog.patterns(personal.mistakes, "es").single()
        assertEquals(3, MistakeLog.cleanConversations(pattern, all, personal))  // "ok" has no learner speech
        assertEquals(2, MistakeLog.cleanConversations(pattern, all, personal.copy(analysed = personal.analysed - later.last().id)))

        // Outgrown errors drop out of the conversation background and practice suggestions.
        assertFalse(PersonalContext.voice(personal, all, "es").contains("gender of -ma nouns"))
        assertTrue(Practice.suggestions(personal, "es", 0, sessions = all).none { it.reason == PracticeSuggestion.Reason.mistakes })
        val recent = personal.copy(analysed = personal.analysed - later.last().id)
        assertTrue(PersonalContext.voice(recent, all, "es").contains("gender of -ma nouns"))
    }
}
