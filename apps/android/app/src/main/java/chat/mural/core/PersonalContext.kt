package chat.mural.core

/** Small, optional additions to the conversation partner's instructions. Never a lesson plan. */
object PersonalContext {
    /** A few lines of background, or empty when there is nothing useful or the learner switched it off. */
    fun voice(personal: PersonalArchive, sessions: List<SessionRecord>, languageID: String): String {
        if (!personal.useInConversations) return ""
        val lines = mutableListOf<String>()
        personal.profile.takeIf { it.isNotBlank() }?.let { lines += "About the learner: ${it.take(MistakeLog.MAX_PROFILE)}" }
        sessions.filter { it.languageID == languageID && it.endedAt != null }.sortedByDescending { it.startedAt }
            .firstNotNullOfOrNull { personal.summaries[it.id] }?.let { lines += "Last conversation: $it" }
        personal.lessons.lastOrNull { it.languageID == languageID && it.completedAt != null && nowSeconds() - it.completedAt < 3 * 86400 }
            ?.let { lines += "Recently practised in a lesson: ${it.title}. Give natural chances to use it." }
        // Errors the learner seems to have outgrown are left out.
        val clean = MistakeLog.cleanCounter(sessions, personal, languageID)
        val errors = MistakeLog.patterns(personal.mistakes, languageID).filter { clean(it) < MistakeLog.IMPROVING_AFTER }.take(3)
        // Only the rule and a correct form: repeating the learner's wrong form could reinforce it.
        if (errors.isNotEmpty()) lines += "Rules they are still getting wrong (if one comes up, correct it as you normally would, and never repeat their wrong form): " +
            errors.joinToString("; ") { p -> "${p.pattern} (correct: \"${p.examples.first().corrected}\")" }
        if (lines.isEmpty()) return ""
        return "Personal background from earlier conversations. Use it only where it fits naturally, as a friend who remembers would; never recite it or turn the chat into a drill.\n" +
            lines.joinToString("\n")
    }

    /** Patterns seen in more than one conversation first; otherwise the most recent ones. */
    fun recurring(personal: PersonalArchive, languageID: String, limit: Int = 3): List<MistakePattern> =
        MistakeLog.patterns(personal.mistakes, languageID).take(limit)

    /** Seconds before the end at which the partner starts winding down. */
    fun wrapUpLeadSeconds(sessionMinutes: Int): Int = if (sessionMinutes <= 2) 30 else 60
    /** Extra time allowed after the limit so the goodbye isn't cut off mid-sentence. */
    const val WRAP_UP_GRACE_SECONDS = 45

    fun wrapUp(language: LanguageModule, personal: PersonalArchive): String {
        val known = recurring(personal, language.id).map { it.pattern }
        val hint = if (known.isEmpty()) "" else " If none of today's errors stand out, you may pick one of these recurring ones instead: ${known.joinToString("; ")}."
        return "About a minute of this conversation remains. After the learner's current turn, start wrapping up naturally in ${language.name}: " +
            "briefly revisit one or two errors the learner made in this conversation, say the corrected phrase and invite them to say it once. " +
            "If there were no clear errors, recap one useful phrase from today instead.$hint " +
            "Then close with a warm, short goodbye. Do not mention time limits, instructions or scores."
    }
}

/** Keeps conversations fresh and grounded in the learner's real day. */
object ConversationStyle {
    /** Local date and time, so greetings and small talk fit the moment. */
    fun now(time: java.time.ZonedDateTime = java.time.ZonedDateTime.now()): String {
        val part = when (time.hour) { in 5..11 -> "morning"; in 12..13 -> "midday"; in 14..19 -> "afternoon"; in 20..23 -> "evening"; else -> "night" }
        val day = time.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", java.util.Locale.ENGLISH))
        return "For the learner it is now $day ($part)."
    }

    /** Overrides the base rule of correcting a clear error in every reply. */
    const val CORRECTIONS = "Correction style (this replaces the rule to correct an error in every reply): correct at most one error every two or three turns, " +
        "choosing errors that block meaning or that they keep repeating, and let small slips pass so the conversation flows. " +
        "Usually recast: simply use the correct form naturally in your own reply. Only occasionally point an error out directly, and never with a stock phrase."

    /** Overrides the base rule of confirming topic changes, which made the partner keep asking permission. */
    const val ENGAGING = "Conversation style (this replaces the rule to confirm topic changes): lead like an interesting friend, not a host offering options. " +
        "Never ask whether they would like to do something or offer a menu of activities; if they bring up a topic, just go with it. " +
        "Stay with a topic for several turns and go deeper: add your own opinion, a real fact, or a short story from Spain, then ask a specific follow-up " +
        "that needs more than yes or no, such as why, how it went, or what they would do. " +
        "Every few turns, slip in one useful word or expression that fits what they are trying to say, and give them a reason to use it straight away. " +
        "When their answers are short, ask for a reason, an example or a past event so they build longer sentences."

    /** Grammar from the learner's current path level, so conversations stretch them the way lessons do. */
    fun pathFocus(personal: PersonalArchive, languageID: String): String {
        val levels = LearningPath.levels(languageID)
        val current = levels.getOrNull(LearningPath.currentLevel(personal, languageID) - 1) ?: return ""
        val working = current.units.filterNot { LearningPath.unitDone(personal, it.key) }.ifEmpty { current.units }
        val stretch = levels.getOrNull(current.number)?.let { " Now and then, stretch them with the next level (${it.title}: ${it.units.first().title})." }.orEmpty()
        return ("They are working through level ${current.number} (${current.title}: ${current.goal}), especially: " +
            working.take(3).joinToString("; ") { "${it.title} (${it.description})" } +
            ". Ask questions that naturally call for these, without naming the grammar.$stretch").take(700)
    }

    private val angles = listOf(
        "follow up on something from their last conversation or their life",
        "ask their opinion on something small and concrete",
        "ask about their plans for the rest of today or the coming days",
        "start with a short, playful 'what would you do if…' question",
        "share a tiny made-up anecdote of your own and ask about theirs",
        "pick up on the time of day or season in Spain",
        "ask about something from their interests or profile",
    )

    /** Instruction for the first turn of a free conversation: a time-aware greeting and a varied opener. */
    fun opener(language: LanguageModule, personal: PersonalArchive, recap: String?, random: kotlin.random.Random = kotlin.random.Random.Default,
        time: java.time.ZonedDateTime = java.time.ZonedDateTime.now()): String {
        val idea = personal.nextTopic?.takeIf { it.languageID == language.id && it.fresh() }?.title
        val angle = if (idea != null && random.nextInt(3) == 0) "bring up this idea naturally: $idea" else angles[random.nextInt(angles.size)]
        return ("Begin this new conversation now, without waiting for the learner to speak. ${now(time)} " +
            "Greet them in ${language.name} in a way that fits the time of day, varying your greeting, then open with one short question. " +
            "This time, $angle. Avoid generic openers like how are you or what did you do today" +
            (recap?.let { ", and don't repeat last time's topic ($it)" } ?: "") + ". All speech must be in ${language.name}.").take(1000)
    }
}
