package chat.mural.core

import org.junit.Assert.*
import org.junit.Test

class MixedMeaningTest {
    private fun word(lemma: String, form: String = lemma, bars: Int = 0, understood: Int = 0, independent: Int = 0) =
        WordState("es|$lemma|x", lemma, "m", form, "e", bars, understood, independent, 0.0, 0.0)

    @Test fun knownWordsComeFromEvidenceAndMarks() {
        val words = listOf(word("mercado", bars = 2), word("hermana", understood = 3), word("ir", "fui", independent = 2),
            word("playa", bars = 1), word("casa", bars = 3))
        val known = MixedMeaning.known(words, mapOf("playa" to true, "casa" to false, "Árbol" to true))
        assertEquals(setOf("mercado", "hermana", "ir", "fui", "playa", "árbol"), known)
    }

    @Test fun coverageIgnoresFunctionWordsAndNeedsEnoughWords() {
        val known = setOf("fui", "mercado", "hermana", "ayer")
        assertEquals(1.0, MixedMeaning.coverage("Ayer fui al mercado con mi hermana.", known, "es"), 1e-9)
        assertTrue(MixedMeaning.hide("¡Ayer fui al MERCADO con mi hermana!", known, "es"))
        assertFalse(MixedMeaning.hide("Ayer fui al mercado con mi prima y compramos fruta.", known, "es"))
        assertEquals(0.0, MixedMeaning.coverage("Hola", known, "es"), 0.0)
    }

    @Test fun instructionsListKnownWordsOnlyWhenThereAreAny() {
        val spanish = LanguageRegistry.get("es")!!
        assertEquals("", MixedMeaning.instructions(spanish, emptySet()))
        val text = MixedMeaning.instructions(spanish, setOf("mercado", "hermana"))
        assertTrue(text.contains("mercado") && text.contains("keep that word in Spanish"))
    }

    @Test fun oldPersonalFilesDefaultToFading() {
        val p = PersonalArchiveCodec.decode("""{"version":1}""")
        assertTrue(p.fadeMeanings); assertTrue(p.knownOverrides.isEmpty())
    }
}
