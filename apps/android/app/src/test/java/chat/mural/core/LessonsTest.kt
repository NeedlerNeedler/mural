package chat.mural.core

import org.junit.Assert.*
import org.junit.Test

class LessonsTest {
    private val spanish = LanguageRegistry.get("es")!!
    private fun gen(kind: ExerciseKind, prompt: String = "Translate: I was tired", options: List<String> = emptyList(), answers: List<String> = listOf("Estaba cansado")) =
        Practice.GeneratedExercise(kind, prompt, options, answers, "Imperfect for states.")
    private val suggestion = PracticeSuggestion("imperfect", "Imperfect (past)", PracticeSuggestion.Reason.next, LessonSource.next, Curriculum.topic("es", "imperfect"))
    private fun lesson(vararg exercises: Practice.GeneratedExercise) = Practice.lesson(Practice.Generated("Imperfect", "Use it for states.", exercises.toList()), suggestion, "es")

    @Test fun malformedExercisesAreDroppedAndShortLessonsRejected() {
        val good = gen(ExerciseKind.type)
        val choice = gen(ExerciseKind.choice, "Yo ___ cansado", listOf("estaba", "estuve", "estoy"), listOf("estaba"))
        val badChoice = gen(ExerciseKind.choice, "Yo ___", listOf("a", "b"), listOf("c"))
        val empty = gen(ExerciseKind.speak, answers = listOf(" "))
        assertNull(lesson(good, choice, badChoice, empty))
        val l = lesson(good, choice, badChoice, empty, good.copy(kind = ExerciseKind.speak, options = listOf("x")), good)!!
        assertEquals(4, l.exercises.size)
        assertTrue(l.exercises.filter { it.kind != ExerciseKind.choice }.all { it.options.isEmpty() })
        assertEquals("imperfect", l.topicKey)
    }

    @Test fun localVerdictsHandleCaseAccentsAndPunctuation() {
        val typed = Exercise(ExerciseKind.type, "p", answers = listOf("¿Cómo estás?", "Qué tal"))
        assertEquals(Verdict.correct, Practice.localVerdict(typed, "  cómo ESTÁS "))
        assertEquals(Verdict.close, Practice.localVerdict(typed, "como estas"))
        assertNull(Practice.localVerdict(typed, "¿Cómo está usted?"))
        assertEquals(Verdict.wrong, Practice.localVerdict(typed, " "))
        val spoken = typed.copy(kind = ExerciseKind.speak)
        assertEquals(Verdict.correct, Practice.localVerdict(spoken, "Como estas"))
        val choice = Exercise(ExerciseKind.choice, "p", listOf("por", "para"), listOf("para"))
        assertEquals(Verdict.correct, Practice.localVerdict(choice, "para"))
        assertEquals(Verdict.wrong, Practice.localVerdict(choice, "por"))
    }

    @Test fun spacedReviewIntervalsFollowScores() {
        fun done(correct: Int, of: Int = 4) = Lesson(languageID = "es", topicKey = "t", title = "T", source = LessonSource.next, explanation = "e",
            exercises = List(of) { Exercise(ExerciseKind.type, "p", answers = listOf("a")) },
            results = List(of) { ExerciseResult(it, "a", if (it < correct) Verdict.correct else Verdict.wrong) })
        assertEquals(1.0, Practice.progress(null, done(1), 0.0).intervalDays, 0.0)
        assertEquals(2.0, Practice.progress(null, done(3), 0.0).intervalDays, 0.0)
        val first = Practice.progress(null, done(4), 0.0)
        assertEquals(3.0, first.intervalDays, 0.0)
        val second = Practice.progress(first, done(4), 0.0)
        assertEquals(7.5, second.intervalDays, 1e-9); assertEquals(2, second.streak)
        val lapse = Practice.progress(second, done(1), 0.0)
        assertEquals(1.0, lapse.intervalDays, 0.0); assertEquals(0, lapse.streak); assertEquals(1, lapse.lapses)
        val recovered = Practice.progress(Practice.progress(lapse, done(4), 0.0), done(4), 0.0)
        assertEquals(3.0 * 2.3, recovered.intervalDays, 1e-9)  // a lapse lowers the ease
        assertEquals(2, Practice.progress(second, done(3), 0.0).streak)  // shaky keeps the streak
        assertEquals(2, Practice.progress(first, done(4), 0.0).lessons)
        val close = done(0).copy(results = List(4) { ExerciseResult(it, "a", Verdict.close) })
        assertEquals(.5, close.score, 1e-9)
    }

    @Test fun suggestionsPutDueTopicsThenMistakesThenNextStep() {
        val now = 100.0 * 86400
        val mistake = Mistake(sessionID = "s", passageID = "p", languageID = "es", category = MistakeCategory.agreement,
            pattern = "gender of -ma nouns", said = "la problema", corrected = "el problema", explanation = "", createdAt = now - 10)
        var personal = PersonalArchive(mistakes = listOf(mistake))
        var s = Practice.suggestions(personal, "es", level = 0, now = now)
        assertEquals(listOf(PracticeSuggestion.Reason.mistakes, PracticeSuggestion.Reason.next), s.map { it.reason })
        assertEquals("present-regular", s.last().key)

        val weak = TopicProgress("ser-estar", "Ser or estar", "es", now - 2 * 86400, .4, 1.0, 1)
        personal = personal.copy(topics = mapOf(weak.key to weak))
        s = Practice.suggestions(personal, "es", level = 1, now = now)
        assertEquals(PracticeSuggestion.Reason.due, s.first().reason)
        assertEquals("ser-estar", s.first().key)
        assertEquals(3, s.size)

        // A practised mistake stays quiet until it is due and has recurred since.
        val practised = TopicProgress("mistake:gender of -ma nouns", "g", "es", now, 1.0, 4.0, 1)
        s = Practice.suggestions(PersonalArchive(mistakes = listOf(mistake), topics = mapOf(practised.key to practised)), "es", 0, now)
        assertTrue(s.none { it.reason == PracticeSuggestion.Reason.mistakes })
        assertTrue(Practice.suggestions(PersonalArchive(), "fr", 0, now).isEmpty())
    }

    @Test fun completingStoresLessonAndProgress() {
        val l = lesson(gen(ExerciseKind.type), gen(ExerciseKind.type), gen(ExerciseKind.type), gen(ExerciseKind.type))!!
            .let { it.copy(results = it.exercises.indices.map { i -> ExerciseResult(i, "x", Verdict.correct) }) }
        val p = Practice.complete(PersonalArchive(), l, 50.0)
        assertEquals(50.0, p.lessons.single().completedAt!!, 0.0)
        assertEquals(1.0, p.topics["imperfect"]!!.lastScore, 0.0)
        assertEquals(p, PersonalArchiveCodec.decode(PersonalArchiveCodec.encode(p)))
    }

    @Test fun teacherUpdatesStayWithinTheCommandLimitAndHideNothingFromTheScreen() {
        val l = lesson(gen(ExerciseKind.type, prompt = "x".repeat(399), answers = listOf("a".repeat(200))), gen(ExerciseKind.type), gen(ExerciseKind.type), gen(ExerciseKind.type))!!
        assertTrue(LessonTeacher.shown(l, 0).length <= 1000)
        assertTrue(LessonTeacher.answered(ExerciseResult(0, "y".repeat(900), Verdict.wrong, "z".repeat(900))).length <= 1000)
        assertTrue(LessonTeacher.session(l, spanish).contains("LESSON MODE"))
        assertTrue(LessonTeacher.greeting(l, spanish).contains(spanish.name))
        assertTrue(Practice.talkingTheme(l).situation.contains(l.title))
    }

    @Test fun lessonPromptCarriesPersonalContext() {
        val input = Practice.lessonInput("ser or estar", "Nurse in Leeds.", 2,
            listOf(Mistake(sessionID = "s", passageID = "p", languageID = "es", category = MistakeCategory.ser_estar, pattern = "ser vs estar",
                said = "soy cansado", corrected = "estoy cansado", explanation = "")), listOf("cansado"), emptyList())
        assertTrue(input.contains("Nurse in Leeds.") && input.contains("\"soy cansado\" → \"estoy cansado\"") && input.contains("cansado"))
        assertTrue(Practice.lessonSchema().toString().contains("\"additionalProperties\":false"))
        assertTrue(Practice.lessonInstructions(spanish, "English").contains("speak"))
    }
}

class LessonFeedbackTest {
    private val lesson = Lesson(languageID = "es", topicKey = "ser-estar", title = "Ser or estar", source = LessonSource.next, explanation = "e",
        exercises = listOf(Exercise(ExerciseKind.type, "Say: I am tired", answers = listOf("Estoy cansado")),
            Exercise(ExerciseKind.choice, "Yo ___ de Leeds", listOf("soy", "estoy"), listOf("soy")),
            Exercise(ExerciseKind.speak, "Say: she is happy", answers = listOf("Está contenta"))),
        results = listOf(ExerciseResult(0, "Soy cansado", Verdict.wrong), ExerciseResult(1, "soy", Verdict.correct), ExerciseResult(2, "esta contenta", Verdict.close)),
        callSessionID = "call-1")

    @Test fun weakPointsListMissedAndNearlyRightExercises() {
        val weak = lesson.weakPoints()
        assertEquals(2, weak.size)
        assertTrue(weak[0].contains("\"Soy cansado\"") && weak[0].contains("expected \"Estoy cansado\""))
        assertTrue(weak[1].contains("close"))
    }

    @Test fun nextLessonAndCallAnalysisCarryThePreviousAttempt() {
        val input = Practice.lessonInput("ser or estar", "", 1, emptyList(), emptyList(), emptyList(), lesson.weakPoints())
        assertTrue(input.contains("LAST TIME ON THIS TOPIC") && input.contains("Soy cansado"))
        assertFalse(Practice.lessonInput("x", "", 1, emptyList(), emptyList(), emptyList()).contains("LAST TIME"))
        val context = LessonTeacher.analysisContext(lesson)
        assertTrue(context.contains("live lesson on Ser or estar") && context.contains("Soy cansado"))
        val call = SessionRecord(id = "call-1", languageID = "es")
        assertTrue(MistakeLog.input(call, "", context).contains("LESSON: this conversation was a live lesson"))
        assertFalse(MistakeLog.input(call).contains("LESSON:"))
    }

    @Test fun finishingTellsTheTeacherToSayGoodbyeWithoutAQuestion() {
        val text = LessonTeacher.finished(lesson)
        assertTrue(text.contains("say goodbye") && text.contains("do not ask a question"))
        assertEquals(lesson, PersonalArchiveCodec.decode(PersonalArchiveCodec.encode(Practice.complete(PersonalArchive(), lesson, 5.0))).lessons.single().copy(completedAt = null))
    }
}
