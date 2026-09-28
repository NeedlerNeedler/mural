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
