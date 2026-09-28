package chat.mural.core

import java.time.Instant
import java.time.ZoneId

/** The one thing worth doing next, shown on the home-screen widget. */
data class DailySuggestion(val kind: Kind, val title: String, val key: String? = null) {
    enum class Kind { talk, review, lesson, free }
}

object Daily {
    fun day(seconds: Double, zone: ZoneId = ZoneId.systemDefault()) =
        Instant.ofEpochSecond((seconds + APPLE_EPOCH_UNIX_SECONDS).toLong()).atZone(zone).toLocalDate()

    /**
     * Talk first each day (on the suggested topic when there is one), then a lesson that is due or useful,
     * then back to talking. Nothing here is a streak or a score.
     */
    fun suggestion(personal: PersonalArchive, sessions: List<SessionRecord>, languageID: String, level: Int,
        now: Double = nowSeconds(), zone: ZoneId = ZoneId.systemDefault()): DailySuggestion {
        val today = day(now, zone)
        val talkedToday = sessions.any { it.languageID == languageID && day(it.startedAt, zone) == today && MistakeLog.hasLearnerSpeech(it) }
        val practisedToday = personal.lessons.any { l -> l.languageID == languageID && l.completedAt?.let { day(it, zone) == today } == true }
        val topic = personal.nextTopic?.takeIf { it.languageID == languageID && it.fresh(now) }
        val practice = Practice.suggestions(personal, languageID, level, now, sessions = sessions)
        val talk = topic?.let { DailySuggestion(DailySuggestion.Kind.talk, it.title) }
        val lesson = practice.firstOrNull()?.let {
            DailySuggestion(if (it.reason == PracticeSuggestion.Reason.due) DailySuggestion.Kind.review else DailySuggestion.Kind.lesson, it.title, it.key)
        }
        return when {
            !talkedToday && talk != null -> talk
            !practisedToday && lesson != null -> lesson
            talk != null -> talk
            else -> DailySuggestion(DailySuggestion.Kind.free, "")
        }
    }
}
