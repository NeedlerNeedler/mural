package chat.mural

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import chat.mural.core.*
import chat.mural.network.APIResult
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** One practice lesson at a time: explanation, exercises, then a score that feeds spaced review. Main-dispatcher confined. */
class PracticeController(
    private val scope: CoroutineScope,
    private val personal: PersonalLearning,
    private val language: () -> LanguageModule,
    private val meaningLanguage: () -> String,
    private val level: () -> Int,
    private val knownWords: () -> List<String>,
    private val canCall: () -> Boolean,
    private val sessions: () -> List<SessionRecord> = { emptyList() },
    /** The live call the lesson is being taught in, if any. */
    private val callSessionID: () -> String? = { null },
    /** Known words whose recall is fading, to be woven into lessons. */
    private val fadingWords: () -> List<String> = { emptyList() },
    private val respond: suspend (instructions: String, input: String, schema: JsonObject) -> APIResult,
    private val describe: (Throwable) -> String,
) {
    sealed interface Event {
        data class Shown(val lesson: Lesson, val index: Int) : Event
        data class Answered(val lesson: Lesson, val index: Int, val result: ExerciseResult) : Event
        data class Finished(val lesson: Lesson) : Event
    }
    /** Lets a live teacher follow along. */
    var onEvent: (Event) -> Unit = {}
    /** When the current exercise appeared, so live speech after it can be used as the answer. */
    var shownAt = 0.0; private set
    var lesson by mutableStateOf<Lesson?>(null); private set
    /** Key of the suggestion whose lesson is being written. */
    var preparing by mutableStateOf<String?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    /** -1 shows the explanation; exercises.size shows the summary. */
    var index by mutableIntStateOf(-1); private set
    var checking by mutableStateOf(false); private set
    val current get() = lesson?.let { l -> l.results.firstOrNull { it.index == index } }
    private var job: Job? = null
    private val json = Json { ignoreUnknownKeys = true }

    fun suggestions(): List<PracticeSuggestion> = Practice.suggestions(personal.archive, language().id, level(), sessions = sessions())

    fun start(suggestion: PracticeSuggestion) {
        if (preparing != null || checking) return
        if (!canCall()) { error = describe(IllegalStateException()); return }
        error = null; preparing = suggestion.key
        job = scope.launch {
            try {
                val module = language()
                val mistakes = suggestion.pattern?.examples
                    ?: MistakeLog.patterns(personal.archive.mistakes, module.id).take(4).flatMap { it.examples.take(1) }
                val recent = personal.archive.topics.values.filter { it.languageID == module.id }.sortedByDescending { it.lastPracticed }
                // Build on the last lesson on this topic: its missed exercises and the slips from its call.
                val previous = personal.archive.lessons.lastOrNull { it.topicKey == suggestion.key && it.languageID == module.id }
                val callSlips = previous?.callSessionID?.let { id -> personal.archive.mistakes.filter { it.sessionID == id } }.orEmpty()
                val result = respond(Practice.lessonInstructions(module, meaningLanguage()),
                    Practice.lessonInput(Practice.focus(suggestion), personal.archive.profile, level(), (callSlips + mistakes).distinctBy { it.said to it.corrected },
                        knownWords(), recent, previous?.weakPoints().orEmpty(), personal.archive.topics[suggestion.key]?.lastScore, fadingWords()),
                    Practice.lessonSchema())
                val generated = json.decodeFromString(Practice.Generated.serializer(), result.text)
                lesson = Practice.lesson(generated, suggestion, module.id) ?: throw IllegalStateException("Unusable lesson")
                index = -1
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) { error = describe(e) }
            finally { preparing = null }
        }
    }

    fun begin() { val l = lesson ?: return; index = 0; show(l) }
    private fun show(l: Lesson) { shownAt = nowSeconds(); onEvent(Event.Shown(l, index)) }

    fun answer(text: String) {
        val l = lesson ?: return
        val exercise = l.exercises.getOrNull(index) ?: return
        if (checking || current != null) return
        val clean = text.trim().take(300)
        Practice.localVerdict(exercise, clean)?.let { record(l, ExerciseResult(index, clean, it)); return }
        checking = true
        val at = index
        job = scope.launch {
            val graded = try {
                val module = language()
                val result = respond(Practice.gradeInstructions(module, meaningLanguage()), Practice.gradeInput(exercise, clean), Practice.gradeSchema())
                json.decodeFromString(Practice.Graded.serializer(), result.text)
            } catch (cancelled: CancellationException) { throw cancelled }
            // Without a judgment, a mismatch is shown as wrong alongside the expected answer; the learner can move on.
            catch (_: Exception) { Practice.Graded(Verdict.wrong, "") }
            finally { checking = false }
            if (lesson?.id == l.id && index == at) record(lesson!!, ExerciseResult(at, clean, graded.verdict, graded.feedback.take(300)))
        }
    }

    fun next() {
        val l = lesson ?: return
        if (current == null) return
        index++
        if (index >= l.exercises.size) {
            val done = l.copy(callSessionID = callSessionID())
            lesson = done
            personal.edit { Practice.complete(it, done) }; onEvent(Event.Finished(done))
        }
        else show(l)
    }

    fun close() { job?.cancel(); lesson = null; index = -1; checking = false; preparing = null; error = null }
    fun dismissError() { error = null }

    private fun record(l: Lesson, result: ExerciseResult) {
        val updated = l.copy(results = l.results.filterNot { it.index == result.index } + result)
        lesson = updated
        onEvent(Event.Answered(updated, result.index, result))
    }
}
