package chat.mural.core

import java.time.LocalDate
import java.time.ZoneId

/**
 * Estimated OpenAI spend from recorded usage (prices checked September 2026): voice $0.05/min billed per second,
 * GPT-6 Luna $0.10 / $0.50 per million input/output tokens, web search $0.01 per call. An estimate, not a bill.
 */
object Spending {
    const val VOICE_PER_MINUTE = 0.05
    private const val INPUT_PER_TOKEN = 0.10 / 1_000_000
    private const val OUTPUT_PER_TOKEN = 0.50 / 1_000_000
    private const val PER_SEARCH = 0.01
    val DAILY_LIMITS = listOf(0.5, 1.0, 2.0, 3.0, 5.0)
    /** US dollars with cents, e.g. $0.42. */
    fun format(amount: Double): String = "$" + String.format(java.util.Locale.US, "%.2f", amount)

    fun text(input: Int, output: Int) = input * INPUT_PER_TOKEN + output * OUTPUT_PER_TOKEN
    fun session(s: SessionRecord) = s.voiceSeconds / 60 * VOICE_PER_MINUTE + text(s.inputTokens, s.outputTokens) + s.searchCalls * PER_SEARCH

    /** Spend on [day]: conversations started that day plus lesson work that isn't tied to a conversation. */
    fun day(sessions: List<SessionRecord>, personal: PersonalArchive, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()) =
        sessions.filter { Daily.day(it.startedAt, zone) == day }.sumOf(::session) + (personal.textSpend[day.toString()] ?: 0.0)

    fun month(sessions: List<SessionRecord>, personal: PersonalArchive, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Double {
        val prefix = today.toString().take(7)
        return sessions.filter { Daily.day(it.startedAt, zone).toString().startsWith(prefix) }.sumOf(::session) +
            personal.textSpend.filterKeys { it.startsWith(prefix) }.values.sum()
    }

    /** Records lesson and grading usage by day, keeping about a year. */
    fun recordText(personal: PersonalArchive, day: LocalDate, input: Int, output: Int): PersonalArchive {
        val key = day.toString()
        val next = personal.textSpend + (key to (personal.textSpend[key] ?: 0.0) + text(input, output))
        return personal.copy(textSpend = next.toSortedMap().entries.toList().takeLast(400).associate { it.key to it.value })
    }

    /** Whole minutes of voice the daily limit still allows today, or null when there is no limit. */
    fun minutesLeft(limit: Double?, spentToday: Double): Int? =
        limit?.let { ((it - spentToday) / VOICE_PER_MINUTE).toInt().coerceAtLeast(0) }
}

/** How the conversation partner should pitch its speech for the learner's level. */
object LevelPacing {
    /** Path level, but never below what conversation evidence already shows (challenge 0-5 → roughly levels 1-10). */
    fun level(pathLevel: Int, challenge: Int) = maxOf(pathLevel, 1 + 2 * challenge.coerceIn(0, 5)).coerceIn(1, LearningPath.LEVELS)

    fun instruction(level: Int): String = "The learner is around level $level of 10. " + when (level) {
        in 1..3 -> "Speak slowly and clearly in short, simple sentences with everyday words, mostly in the present tense. Rephrase rather than repeat when they are lost."
        in 4..6 -> "Speak at a moderate pace in everyday Spanish from Spain, using past tenses and common expressions naturally."
        in 7..8 -> "Speak at a natural pace with richer vocabulary and the occasional idiom from Spain."
        else -> "Speak at natural native speed and register, colloquial Spanish from Spain with idioms and humour; simplify only when asked."
    }
}
