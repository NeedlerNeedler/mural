package chat.mural.core

import org.junit.Assert.*
import org.junit.Test

class MistakeLogTest {
    private fun session(text: String = "Yo es muy contento con la problema", ended: Boolean = true): SessionRecord {
        val s = SessionRecord(languageID = "es")
        s.append(Fragment(id = "a1", speaker = Speaker.assistant, text = "¿Qué tal?", startMS = 0, endMS = 1000))
        s.append(Fragment(id = "u1", speaker = Speaker.user, text = text, startMS = 5000, endMS = 7000))
        if (ended) s.endedAt = s.startedAt + 60
        return s
    }
    private fun proposal(said: String, corrected: String, passage: String = "u1", pattern: String = "ser vs estar with emotions") =
        MistakeLog.Proposal(passage, MistakeCategory.ser_estar, pattern, said, corrected, "Use estar for feelings.")

    @Test fun keepsOnlyMistakesQuotedFromTheLearner() {
        val s = session()
        val kept = MistakeLog.validate(listOf(
            proposal("Yo es muy contento", "Estoy muy contento"),
            proposal("la problema", "el problema", pattern = "gender of -ma nouns"),
            proposal("¿Qué tal?", "¿Qué tal estás?", passage = "a1"),     // assistant speech
            proposal("yo soy triste", "estoy triste"),                    // not in transcript
            proposal("con la problema", "con la problema"),               // no change
            proposal("la problema", "el problema", passage = "missing"),  // unknown passage
            proposal("la problema", "el problema", pattern = " "),        // no pattern
        ), s)
        assertEquals(listOf("Yo es muy contento", "la problema"), kept.map { it.said })
        assertTrue(kept.all { it.sessionID == s.id && it.languageID == "es" && it.createdAt == s.endedAt })
    }

    @Test fun matchingIgnoresCaseAndUnicodeForm() {
        val s = session("Me gusta el café con leche mucho")
        assertEquals(1, MistakeLog.validate(listOf(proposal("EL CAFÉ CON LECHE MUCHO", "me gusta mucho el café con leche")), s).size)
    }

    @Test fun capsAndDeduplicatesPerSession() {
        val s = session((1..12).joinToString(" ") { "palabra$it" })
        val many = (1..12).map { proposal("palabra$it", "palabra") } + proposal("palabra1", "palabra")
        assertEquals(MistakeLog.MAX_PER_SESSION, MistakeLog.validate(many, s).size)
    }

    @Test fun correctedPassageNeedsFreshAnalysisAndReplacesOldMistakes() {
        val s = session()
        var p = MistakeLog.record(PersonalArchive(), s, MistakeLog.validate(listOf(proposal("la problema", "el problema")), s))
        assertFalse(MistakeLog.needsAnalysis(s, p))
        s.correctFragment("u1", "Estoy contento con el problema")
        assertTrue(MistakeLog.needsAnalysis(s, p))
        p = MistakeLog.record(p, s, emptyList())
        assertTrue(p.mistakes.isEmpty())
        assertFalse(MistakeLog.needsAnalysis(s, p))
    }

    @Test fun unfinishedAndRepeatedlyFailingSessionsAreSkipped() {
        assertFalse(MistakeLog.needsAnalysis(session(ended = false), PersonalArchive()))
        val s = session(); var p = PersonalArchive()
        repeat(MistakeLog.MAX_ATTEMPTS) { assertTrue(MistakeLog.needsAnalysis(s, p)); p = MistakeLog.recordFailure(p, s.id) }
        assertFalse(MistakeLog.needsAnalysis(s, p))
        assertTrue(MistakeLog.hasLearnerSpeech(s))
        assertFalse(MistakeLog.hasLearnerSpeech(session("ok")))
    }

    @Test fun patternsGroupAcrossConversationsAndRankRecurringFirst() {
        fun m(session: String, pattern: String, at: Double) = Mistake(sessionID = session, passageID = "p", languageID = "es",
            category = MistakeCategory.agreement, pattern = pattern, said = "x", corrected = "y", explanation = "", createdAt = at)
        val mistakes = listOf(m("s1", "Gender of -ma nouns", 1.0), m("s2", "gender of  -ma nouns", 2.0),
            m("s3", "por vs para", 9.0), m("s3", "Gender of -ma nouns", 3.0).copy(languageID = "fr"))
        val patterns = MistakeLog.patterns(mistakes, "es")
        assertEquals(listOf(2, 1), patterns.map { it.sessions })
        assertEquals("gender of  -ma nouns", patterns.first().pattern)
        assertEquals(2.0, patterns.first().lastSeen, 0.0)
    }

    @Test fun forgettingAndPruningRemoveDeletedConversations() {
        val a = session(); val b = session()
        var p = MistakeLog.record(PersonalArchive(), a, MistakeLog.validate(listOf(proposal("la problema", "el problema")), a))
        p = MistakeLog.record(p, b, MistakeLog.validate(listOf(proposal("la problema", "el problema")), b))
        p = MistakeLog.recordFailure(p, "gone")
        assertEquals(listOf(b.id), MistakeLog.prune(p, listOf(b)).mistakes.map { it.sessionID })
        assertTrue(MistakeLog.prune(p, listOf(b)).failures.isEmpty())
        assertEquals(setOf(a.id), MistakeLog.forget(p, setOf(b.id)).analysed.keys)
    }

    @Test fun summaryAndProfileAreKeptBoundedAndBlankProfileKeepsThePreviousOne() {
        val s = session()
        var p = MistakeLog.record(PersonalArchive(profile = "Old."), s, emptyList(), " Talked about food. ", "x".repeat(2000))
        assertEquals("Talked about food.", p.summaries[s.id])
        assertEquals(MistakeLog.MAX_PROFILE, p.profile.length)
        p = MistakeLog.record(p, s, emptyList(), "", " ")
        assertEquals(MistakeLog.MAX_PROFILE, p.profile.length)
        assertNull(p.summaries[s.id])
        p = MistakeLog.record(p, s, emptyList(), "Again.", "")
        assertEquals(emptyMap<String, String>(), MistakeLog.forget(p, setOf(s.id)).summaries)
        assertTrue(MistakeLog.input(s, "Likes cycling.").contains("PREVIOUS PROFILE: Likes cycling."))
        assertTrue(MistakeLog.input(s).contains("PREVIOUS PROFILE: (none yet)"))
    }

    @Test fun olderPersonalFilesStillDecode() {
        val old = """{"version":1,"mistakes":[],"analysed":{"a":"x"},"failures":{}}"""
        val decoded = PersonalArchiveCodec.decode(old)
        assertEquals(mapOf("a" to "x"), decoded.analysed)
        assertTrue(decoded.useInConversations)
        assertEquals("", decoded.profile)
    }

    @Test fun archiveRoundTripsAndDamagedFilesStartEmpty() {
        val s = session()
        val p = MistakeLog.record(PersonalArchive(), s, MistakeLog.validate(listOf(proposal("la problema", "el problema")), s))
        assertEquals(p, PersonalArchiveCodec.decode(PersonalArchiveCodec.encode(p)))
        assertEquals(PersonalArchive(), PersonalArchiveCodec.decode("{not json"))
        assertEquals(PersonalArchive(), PersonalArchiveCodec.decode("""{"version":99}"""))
        assertEquals(1, PersonalArchiveCodec.decode("""{"version":1,"mistakes":[],"future":true}""").version)
    }

    @Test fun promptInputMarksOnlyLearnerPassagesAndSchemaIsStrict() {
        val input = MistakeLog.input(session())
        assertTrue(input.contains("USER [id=u1]: Yo es muy contento"))
        assertTrue(input.contains("MURAL: ¿Qué tal?"))
        val schema = MistakeLog.schema().toString()
        assertTrue(schema.contains("\"additionalProperties\":false") && schema.contains("ser_estar"))
        val known = MistakeLog.instructions(LanguageRegistry.get("es")!!, "English", listOf("por vs para"))
        assertTrue(known.contains("por vs para"))
    }
}
