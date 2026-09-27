package chat.mural.core

import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class DailySuggestionTest {
    private val utc = ZoneOffset.UTC
    private val now = 800_000_000.0 + 12 * 3600  // midday, UTC
    private fun talked(at: Double) = SessionRecord(languageID = "es", startedAt = at).also {
        it.append(Fragment(speaker = Speaker.user, text = "Hola, ¿qué tal?", startMS = 0, endMS = 1000)); it.endedAt = at + 60
    }
    private val topic = NextTopic("es", "Your trip to Madrid", "Ask about their plans.", now - 86400)
    private fun lessonToday() = Lesson(languageID = "es", topicKey = "ser-estar", title = "Ser or estar", source = LessonSource.next,
        explanation = "", exercises = emptyList(), completedAt = now - 60)

    @Test fun talkFirstThenPracticeThenTalkAgain() {
        val personal = PersonalArchive(nextTopic = topic)
        assertEquals(DailySuggestion(DailySuggestion.Kind.talk, "Your trip to Madrid"), Daily.suggestion(personal, emptyList(), "es", 0, now, utc))
        val afterTalk = Daily.suggestion(personal, listOf(talked(now - 3600)), "es", 0, now, utc)
        assertEquals(DailySuggestion.Kind.lesson, afterTalk.kind)
        assertEquals("present-regular", afterTalk.key)
        val both = Daily.suggestion(personal.copy(lessons = listOf(lessonToday())), listOf(talked(now - 3600)), "es", 0, now, utc)
        assertEquals(DailySuggestion.Kind.talk, both.kind)
    }

    @Test fun yesterdayDoesNotCountAndDueReviewsWin() {
        val due = TopicProgress("ser-estar", "Ser or estar", "es", now - 5 * 86400, .5, 3.0, 1)
        val s = Daily.suggestion(PersonalArchive(topics = mapOf(due.key to due)), listOf(talked(now - 86400)), "es", 1, now, utc)
        assertEquals(DailySuggestion(DailySuggestion.Kind.review, "Ser or estar", "ser-estar"), s)
    }

    @Test fun otherLanguagesAndEmptyDataFallBackToFreeTalk() {
        assertEquals(DailySuggestion.Kind.free, Daily.suggestion(PersonalArchive(nextTopic = topic), emptyList(), "fr", 0, now, utc).kind)
    }

    @Test fun newerTopicIdeasAreNotReplacedByReanalysedOldConversations() {
        val old = talked(now - 10 * 86400); val recent = talked(now - 3600)
        val response = { t: String -> MistakeLog.Response(emptyList(), nextTopicTitle = t, nextTopicSituation = "Situation.") }
        var p = MistakeLog.record(PersonalArchive(), recent, emptyList(), next = response("Recent").nextTopic(recent))
        p = MistakeLog.record(p, old, emptyList(), next = response("Old").nextTopic(old))
        assertEquals("Recent", p.nextTopic!!.title)
        assertNull(response("").nextTopic(recent))
        assertEquals("next", p.nextTopic!!.theme().id)
    }
}
