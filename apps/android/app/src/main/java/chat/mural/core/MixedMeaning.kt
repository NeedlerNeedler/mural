package chat.mural.core

/**
 * Fading meanings: known words stay in the learning language inside the English meaning, and a sentence
 * made almost entirely of known words shows no meaning until tapped.
 */
object MixedMeaning {
    /** Share of a sentence's content words that must be known before its meaning is tucked away. */
    const val HIDE_AT = 0.9
    private const val MAX_PROMPT_WORDS = 200

    fun token(text: String) = text.lowercase().canonical().trim { !it.isLetter() }

    /** Words recalled on different days, understood repeatedly or used unaided twice, plus the learner's own marks. */
    fun known(words: List<WordState>, overrides: Map<String, Boolean>): Set<String> {
        val learned = words.filter { it.bars >= 2 || it.understandingCount >= 3 || it.independentCount >= 2 }
            .flatMap { listOf(token(it.lemma), token(it.form)) }
        return (learned + overrides.filterValues { it }.keys.map(::token)).filter { it.isNotEmpty() && overrides[it] != false }.toSet()
    }

    /** Appended to the translation instructions; empty when nothing is known yet. */
    fun instructions(language: LanguageModule, known: Set<String>): String {
        if (known.isEmpty()) return ""
        val list = known.sortedBy { it.length }.take(MAX_PROMPT_WORDS).joinToString(", ")
        return "\nMixed-language mode: the learner already knows these ${language.name} words: $list. " +
            "Wherever one of them (or a form of it) appears in the transcript, keep that word in ${language.name} exactly as written instead of translating it; " +
            "translate everything else. The result should read as natural sentences with those ${language.name} words woven in."
    }

    /** Fraction of content words in [text] that are known. Function words count as known. */
    fun coverage(text: String, known: Set<String>, languageID: String): Double {
        val tokens = text.split(Regex("[^\\p{L}'’]+")).map(::token).filter { it.isNotEmpty() }
        val content = tokens.filterNot { it in function(languageID) }
        if (tokens.size < 3) return 0.0
        if (content.isEmpty()) return 1.0
        return content.count { it in known }.toDouble() / content.size
    }

    fun hide(text: String, known: Set<String>, languageID: String) = coverage(text, known, languageID) >= HIDE_AT

    private val spanish = setOf("el", "la", "los", "las", "un", "una", "unos", "unas", "de", "del", "a", "al", "en", "y", "e", "o", "u",
        "que", "con", "por", "para", "es", "no", "sí", "si", "me", "te", "se", "le", "les", "lo", "nos", "mi", "tu", "su", "mis", "tus", "sus",
        "yo", "tú", "él", "ella", "muy", "más", "pero", "como", "qué", "hola")
    private fun function(languageID: String) = if (languageID == "es") spanish else emptySet()
}
