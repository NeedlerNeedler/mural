package chat.mural.core

import kotlinx.serialization.Serializable

/** A speaking-focused path of ten levels. Unit keys match earlier grammar topics, so existing progress carries over. */
data class PathLevel(val number: Int, val title: String, val goal: String, val units: List<GrammarTopic>)

@Serializable
data class LevelCheckResult(val level: Int, val passed: Boolean, val feedback: String, val at: Double = nowSeconds(), val languageID: String = "es")

object LearningPath {
    const val LEVELS = 10
    /** A lesson score that ticks a unit off; the level check is the real gate, so units need not be perfect. */
    const val UNIT_PASS = .7
    const val CHECK_MINUTES = 6

    private fun u(level: Int, key: String, title: String, description: String) = GrammarTopic(key, title, description, level)

    private val spanish = listOf(
        PathLevel(1, "First steps", "Introduce yourself and talk about simple facts", listOf(
            u(1, "greetings", "Greetings and introductions", "hola, me llamo, soy de, encantado, ¿y tú?"),
            u(1, "gender-agreement", "Gender and agreement", "el/la, adjective endings, tricky nouns like el problema"),
            u(1, "numbers-age", "Numbers, age and prices", "tengo treinta años, ¿cuánto cuesta?, numbers to 100"),
            u(1, "present-regular", "Present tense: regular verbs", "-ar, -er and -ir verbs in the present"))),
        PathLevel(2, "Everyday life", "Describe your day, likes and where things are", listOf(
            u(2, "ser-estar", "Ser or estar", "identity and traits versus states, location and feelings"),
            u(2, "present-irregular", "Present tense: irregular verbs", "tener, ir, hacer, stem changes like quiero and puedo"),
            u(2, "gustar", "Gustar and similar verbs", "me gusta, te encanta, le interesa"),
            u(2, "reflexive", "Daily routine with reflexive verbs", "levantarse, ducharse, acostarse"),
            u(2, "questions", "Asking questions", "qué, quién, dónde, cuándo, cómo, por qué, cuánto"))),
        PathLevel(3, "Plans and places", "Make plans, give directions and talk about time", listOf(
            u(3, "near-future", "Plans with ir a", "voy a + infinitive for plans"),
            u(3, "hay-estar", "Hay or está", "hay un bar, el bar está en la esquina"),
            u(3, "time-dates", "Time, dates and frequency", "a las tres, el lunes, siempre, a veces, nunca"),
            u(3, "obligation", "Needs and obligations", "tener que, hay que, necesitar, deber"),
            u(3, "possessives", "Possessives and demonstratives", "mi, tu, nuestro, este, ese, aquel"))),
        PathLevel(4, "What happened", "Talk about finished events", listOf(
            u(4, "present-perfect", "Present perfect", "he comido, ya he estado, as used in Spain"),
            u(4, "preterite", "Preterite: regular verbs", "hablé, comí, viví for finished actions"),
            u(4, "preterite-irregular", "Preterite: irregular verbs", "fui, tuve, hice, estuve, dije"),
            u(4, "time-markers", "Past time markers", "ayer, anoche, la semana pasada, hace dos años"))),
        PathLevel(5, "Telling stories", "Tell a story with background and events", listOf(
            u(5, "imperfect", "Imperfect", "past habits and descriptions: hablaba, era, había"),
            u(5, "preterite-imperfect", "Preterite or imperfect", "choosing between the two past tenses in a story"),
            u(5, "connectors", "Story connectors", "entonces, luego, mientras, de repente, al final"),
            u(5, "past-continuous", "What was happening", "estaba hablando cuando sonó el teléfono"))),
        PathLevel(6, "Precision", "Say exactly what you mean", listOf(
            u(6, "por-para", "Por or para", "cause, exchange and route versus purpose, deadline and destination"),
            u(6, "object-pronouns", "Object pronouns", "lo, la, le, se lo and where they go"),
            u(6, "comparisons", "Comparisons", "más que, menos que, tan como, el mejor"),
            u(6, "prepositions", "Common prepositions", "a, en, de, con, sin, hasta, desde with verbs"))),
        PathLevel(7, "Future and politeness", "Talk about the future and ask nicely", listOf(
            u(7, "future-conditional", "Future and conditional", "hablaré, hablaría, predictions and hypotheses"),
            u(7, "commands", "Commands", "tú, usted and vosotros imperatives, positive and negative"),
            u(7, "polite-requests", "Polite requests", "¿podría…?, me gustaría, quería"))),
        PathLevel(8, "Wishes and opinions", "Share opinions, wishes and doubts", listOf(
            u(8, "present-subjunctive", "Present subjunctive", "forms, and wishes: quiero que vengas"),
            u(8, "subjunctive-emotion", "Subjunctive for feelings and doubt", "me alegra que, dudo que, no creo que"),
            u(8, "opinions", "Giving and defending opinions", "creo que, en mi opinión, estoy de acuerdo, sin embargo"))),
        PathLevel(9, "Nuance", "Hypotheticals and complex sentences", listOf(
            u(9, "imperfect-subjunctive", "Imperfect subjunctive", "si tuviera, quería que fueras"),
            u(9, "si-clauses", "If clauses", "real and hypothetical conditions"),
            u(9, "relative-clauses", "Relative clauses", "que, quien, donde, lo que, el que"))),
        PathLevel(10, "Fluency", "Discuss, persuade and sound natural", listOf(
            u(10, "reported-speech", "Reported speech", "dijo que, me preguntó si, tense shifts"),
            u(10, "discourse-markers", "Sounding natural", "pues, o sea, bueno, es que, vamos"),
            u(10, "debate", "Discussing and persuading", "arguing a point, conceding, concluding"),
            u(10, "idioms", "Everyday expressions from Spain", "estar hecho polvo, ¡qué guay!, echar de menos"))),
    )

    fun levels(languageID: String): List<PathLevel> = if (languageID == "es") spanish else emptyList()
    fun unit(languageID: String, key: String) = levels(languageID).flatMap { it.units }.firstOrNull { it.key == key }

    fun unitDone(personal: PersonalArchive, key: String) = personal.topics[key]?.let { it.bestScore >= UNIT_PASS || it.movedOn } == true

    /** Ticks a unit off without reaching the pass mark; it still comes back for review like any other topic. */
    fun moveOn(personal: PersonalArchive, key: String) =
        personal.topics[key]?.let { personal.copy(topics = personal.topics + (key to it.copy(movedOn = true))) } ?: personal

    /** The level a unit belongs to, or null for custom lessons and mistake practice. */
    fun levelOf(languageID: String, key: String) = levels(languageID).firstOrNull { l -> l.units.any { it.key == key } }

    /** Highest level whose check was passed; passing a check also passes the levels below it. */
    fun passedLevel(personal: PersonalArchive, languageID: String): Int =
        personal.levelChecks.values.filter { it.passed && it.languageID == languageID }.maxOfOrNull { it.level } ?: 0

    fun currentLevel(personal: PersonalArchive, languageID: String) = (passedLevel(personal, languageID) + 1).coerceAtMost(LEVELS)

    /** The first unfinished unit at the current level, or null when the level check is next. */
    fun nextUnit(personal: PersonalArchive, languageID: String): GrammarTopic? {
        val level = levels(languageID).getOrNull(currentLevel(personal, languageID) - 1) ?: return null
        return level.units.firstOrNull { !unitDone(personal, it.key) }
    }

    fun readyForCheck(personal: PersonalArchive, languageID: String): Boolean {
        val levels = levels(languageID)
        if (levels.isEmpty() || passedLevel(personal, languageID) >= LEVELS) return false
        return nextUnit(personal, languageID) == null
    }

    fun checkTheme(level: PathLevel): ConversationTheme = ConversationTheme("level-check-${level.number}", "Level ${level.number} check",
        level.goal, "sparkles", "Practice",
        ("A relaxed ${CHECK_MINUTES}-minute conversation that checks level ${level.number} (${level.title}): ${level.goal}. " +
            "Steer naturally so the learner has to use each of these: " + level.units.joinToString("; ") { "${it.title} (${it.description})" } +
            ". Ask open questions, one at a time, and let them do most of the talking. Correct gently as usual; never mention a test or a score.").take(1500), 0)

    /** Context for the analysis of a level-check conversation. */
    fun checkContext(level: PathLevel) = ("LEVEL CHECK: this conversation checked level ${level.number} (${level.title}): ${level.goal}. " +
        "Skills: " + level.units.joinToString("; ") { it.title } + ". Set levelCheckPassed true only if the learner used most of these skills " +
        "successfully in their own speech and communicated with at most minor errors. levelCheckFeedback: two short English sentences on what went well and what to practise.").take(1500)
}
