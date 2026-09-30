package chat.mural.core

import org.junit.Assert.*
import org.junit.Test

class LearningPathTest {
    private fun progress(key: String, score: Double) = TopicProgress(key, key, "es", 0.0, score, 3.0, 1)
    private fun passAll(level: Int) = LearningPath.levels("es")[level - 1].units.associate { it.key to progress(it.key, .9) }

    @Test fun tenLevelsWithUniqueUnitsKeepEarlierTopicKeys() {
        val levels = LearningPath.levels("es")
        assertEquals(10, levels.size)
        val keys = levels.flatMap { it.units }.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        listOf("present-regular", "gender-agreement", "ser-estar", "present-irregular", "gustar", "reflexive", "near-future", "preterite",
            "imperfect", "preterite-imperfect", "present-perfect", "por-para", "object-pronouns", "future-conditional", "commands",
            "present-subjunctive", "imperfect-subjunctive", "si-clauses").forEach { assertTrue(it, it in keys) }
        assertTrue(LearningPath.levels("fr").isEmpty())
    }

    @Test fun unitsCompleteAtSeventyPercentBestScoreAndLeadToTheCheck() {
        var personal = PersonalArchive()
        assertEquals("greetings", LearningPath.nextUnit(personal, "es")!!.key)
        personal = personal.copy(topics = mapOf("greetings" to progress("greetings", .65)))
        assertEquals("greetings", LearningPath.nextUnit(personal, "es")!!.key)
        // A later weaker lesson does not undo a completed unit.
        personal = personal.copy(topics = mapOf("greetings" to progress("greetings", .5).copy(best = .85)))
        assertEquals("gender-agreement", LearningPath.nextUnit(personal, "es")!!.key)
        personal = personal.copy(topics = passAll(1))
        assertNull(LearningPath.nextUnit(personal, "es"))
        assertTrue(LearningPath.readyForCheck(personal, "es"))
        assertEquals(1, LearningPath.currentLevel(personal, "es"))
    }

    @Test fun movingOnTicksAUnitOffAndSurvivesLaterLessons() {
        var personal = PersonalArchive(topics = mapOf("greetings" to progress("greetings", .5)))
        assertEquals("greetings", LearningPath.nextUnit(personal, "es")!!.key)
        personal = LearningPath.moveOn(personal, "greetings")
        assertEquals("gender-agreement", LearningPath.nextUnit(personal, "es")!!.key)
        // A review lesson on the same unit keeps the choice; untried units can't be moved past.
        val review = Lesson(languageID = "es", topicKey = "greetings", title = "g", source = LessonSource.review, explanation = "e",
            exercises = List(4) { Exercise(ExerciseKind.type, "p", answers = listOf("a")) }, results = List(4) { ExerciseResult(it, "x", Verdict.wrong) })
        assertTrue(Practice.complete(personal, review).topics["greetings"]!!.movedOn)
        assertEquals(personal, LearningPath.moveOn(personal, "numbers-age"))
        assertEquals(1, LearningPath.levelOf("es", "greetings")!!.number)
        assertNull(LearningPath.levelOf("es", "custom:tapas"))
        // Older files without the field still load.
        val old = PersonalArchiveCodec.decode(PersonalArchiveCodec.encode(personal).replace(",\"movedOn\":true", "").also { assertFalse(it.contains("movedOn\":true")) })
        assertEquals("greetings", LearningPath.nextUnit(old, "es")!!.key)
    }

    @Test fun conversationsFollowTheCurrentLevelWithoutAskingPermission() {
        val focus = ConversationStyle.pathFocus(PersonalArchive(topics = mapOf("greetings" to progress("greetings", .9))), "es")
        assertTrue(focus.contains("level 1") && focus.contains("Gender and agreement") && !focus.contains("Greetings and introductions"))
        assertTrue(focus.contains("next level (Everyday life"))
        assertEquals("", ConversationStyle.pathFocus(PersonalArchive(), "fr"))
        assertTrue(ConversationStyle.ENGAGING.contains("Never ask whether they would like"))
    }

    @Test fun passingAHigherCheckSkipsAhead() {
        val s = SessionRecord(languageID = "es").also { it.endedAt = 10.0 }
        var personal = PersonalArchive(levelCheckSessions = mapOf(s.id to 4))
        personal = MistakeLog.record(personal, s, emptyList(), levelCheck = true to " Great past tenses. ")
        assertEquals(4, LearningPath.passedLevel(personal, "es"))
        assertEquals(5, LearningPath.currentLevel(personal, "es"))
        assertEquals("imperfect", LearningPath.nextUnit(personal, "es")!!.key)
        assertEquals("Great past tenses.", personal.levelChecks[s.id]!!.feedback)
        // A failed check records feedback without passing; deleting the conversation removes both.
        val failed = SessionRecord(languageID = "es").also { it.endedAt = 20.0 }
        personal = MistakeLog.record(personal.copy(levelCheckSessions = personal.levelCheckSessions + (failed.id to 5)), failed, emptyList(), levelCheck = false to "Mix up tenses.")
        assertEquals(5, LearningPath.currentLevel(personal, "es"))
        assertTrue(MistakeLog.forget(personal, setOf(s.id)).levelChecks.keys == setOf(failed.id))
        // Ordinary conversations never produce a check result.
        val plain = SessionRecord(languageID = "es").also { it.endedAt = 30.0 }
        assertEquals(personal.levelChecks, MistakeLog.record(personal, plain, emptyList(), levelCheck = null).levelChecks)
    }

    @Test fun checkThemeAndContextNameTheLevelSkills() {
        val level = LearningPath.levels("es")[4]
        val theme = LearningPath.checkTheme(level)
        assertEquals("level-check-5", theme.id)
        assertTrue(theme.situation.contains("Preterite or imperfect") && theme.situation.contains("never mention a test"))
        assertTrue(LearningPath.checkContext(level).contains("LEVEL CHECK") && MistakeLog.schema().toString().contains("levelCheckPassed"))
    }

    @Test fun lessonsAdaptToTheLastScoreAndCustomLessonsGetStableKeys() {
        fun input(score: Double?) = Practice.lessonInput("x", "", 3, emptyList(), emptyList(), emptyList(), lastScore = score)
        assertTrue(input(.95).contains("more challenging"))
        assertTrue(input(.3).contains("gentler"))
        assertTrue(input(.7).contains("similar level"))
        assertFalse(input(null).contains("DIFFICULTY"))
        val a = Practice.customSuggestion("Ordering at a tapas bar!"); val b = Practice.customSuggestion(" ordering at a tapas bar ")
        assertEquals("custom:ordering-at-a-tapas-bar", a.key); assertEquals(a.key, b.key)
        assertTrue(Practice.focus(a).contains("tapas"))
        val old = PersonalArchiveCodec.decode("""{"version":1}""")
        assertTrue(old.levelChecks.isEmpty() && old.levelCheckSessions.isEmpty())
    }
}

class PathReviewFixesTest {
    @Test fun customLessonsKeepTheirKeyAndWording() {
        val request = Practice.customSuggestion("Ordering at a tapas bar")
        val generated = Practice.Generated("Tapas: pedir con cortesía", "e", List(4) { Practice.GeneratedExercise(ExerciseKind.type, "p", emptyList(), listOf("a"), "") })
        val lesson = Practice.lesson(generated, request, "es")!!
        assertEquals("Ordering at a tapas bar", lesson.title)
        val progress = Practice.complete(PersonalArchive(), lesson).topics[request.key]!!
        assertEquals(request.key, Practice.customRepeat(progress).key)
    }

    @Test fun noLevelCheckOnceThePathIsComplete() {
        val s = SessionRecord(languageID = "es").also { it.endedAt = 1.0 }
        val done = MistakeLog.record(PersonalArchive(levelCheckSessions = mapOf(s.id to 10)), s, emptyList(), levelCheck = true to "")
        assertEquals(10, LearningPath.passedLevel(done, "es"))
        assertFalse(LearningPath.readyForCheck(done, "es"))
    }
}
