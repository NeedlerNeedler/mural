package chat.mural

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import chat.mural.core.*
import chat.mural.network.APIResult
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** Private `personal.json`, separate from the shared learning archive. Excluded from backups like every app file. */
class PersonalRepository(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "personal.json"))
    fun load(): PersonalArchive =
        if (!file.baseFile.exists()) PersonalArchive()
        else PersonalArchiveCodec.decode(file.readFully().toString(Charsets.UTF_8))
    fun save(archive: PersonalArchive) {
        val stream = file.startWrite()
        try { stream.write(PersonalArchiveCodec.encode(archive).toByteArray(Charsets.UTF_8)); file.finishWrite(stream) }
        catch (e: Exception) { file.failWrite(stream); throw e }
    }
}

/**
 * Analyses finished conversations after they end. It never talks to the live conversation.
 * Main-dispatcher confined; one analysis runs at a time.
 */
class PersonalLearning(
    private val scope: CoroutineScope,
    private val load: suspend () -> PersonalArchive,
    private val store: suspend (PersonalArchive) -> Unit,
    private val sessions: () -> List<SessionRecord>,
    private val canCall: () -> Boolean,
    private val meaningLanguage: () -> String,
    private val respond: suspend (instructions: String, input: String, schema: JsonObject) -> APIResult,
    private val onUsage: (sessionID: String, APIResult) -> Unit = { _, _ -> },
) {
    var archive by mutableStateOf(PersonalArchive()); private set
    var analysing by mutableStateOf(false); private set
    /** True once personal.json has been loaded. */
    var isReady by mutableStateOf(false); private set
    /** Called after every saved change, e.g. to refresh the home-screen widget. */
    var onChanged: () -> Unit = {}
    private val writes = Mutex()
    private val queue = ArrayDeque<String>()
    private var worker: Job? = null
    private val json = Json { ignoreUnknownKeys = true }

    fun start() = scope.launch {
        archive = MistakeLog.prune(load(), sessions())
        isReady = true
        persist(); catchUp()
    }

    fun patterns(languageID: String) = MistakeLog.patterns(archive.mistakes, languageID)

    /** The newest finished conversations, bounded per launch to keep spending predictable,
     * analysed oldest first so the profile builds up in the order things happened. */
    fun catchUp(limit: Int = 10) {
        if (!isReady) return
        sessions().filter { MistakeLog.needsAnalysis(it, archive) }.sortedByDescending { it.startedAt }
            .take(limit).asReversed().forEach { enqueue(it.id) }
    }

    /** After the learner fixes a key or provider, give conversations that failed another chance. */
    fun retryFailed() {
        if (!isReady) return
        if (archive.failures.isNotEmpty()) update(archive.copy(failures = emptyMap()))
        catchUp()
    }
    fun updateProfile(text: String) { update(archive.copy(profile = text.take(MistakeLog.MAX_PROFILE))) }
    fun useInConversations(enabled: Boolean) { update(archive.copy(useInConversations = enabled)) }
    fun edit(change: (PersonalArchive) -> PersonalArchive) { update(change(archive)) }
    private fun update(next: PersonalArchive) { if (!isReady) return; archive = next; scope.launch { persist() } }

    fun enqueue(sessionID: String) {
        if (!isReady || sessionID in queue) return
        queue.addLast(sessionID)
        if (worker?.isActive != true) worker = scope.launch { drain() }
    }

    fun forget(sessionIDs: Set<String>) {
        queue.removeAll { it in sessionIDs }
        archive = MistakeLog.forget(archive, sessionIDs); scope.launch { persist() }
    }

    fun clear() { queue.clear(); worker?.cancel(); archive = PersonalArchive(); scope.launch { persist() } }

    private suspend fun drain() {
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (!canCall()) { queue.clear(); break }
            val session = sessions().firstOrNull { it.id == id } ?: continue
            if (!MistakeLog.needsAnalysis(session, archive)) continue
            analysing = true
            try { analyse(session) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { archive = MistakeLog.recordFailure(archive, id); persist() }
            finally { analysing = false }
        }
    }

    private suspend fun analyse(session: SessionRecord) {
        val language = LanguageRegistry.get(session.languageID) ?: return
        val response = if (!MistakeLog.hasLearnerSpeech(session)) MistakeLog.Response(emptyList()) else {
            val known = patterns(session.languageID).map { it.pattern }
            val result = respond(MistakeLog.instructions(language, meaningLanguage(), known),
                MistakeLog.input(session, archive.profile, archive.lessons.lastOrNull { it.callSessionID == session.id }?.let(LessonTeacher::analysisContext).orEmpty()),
                MistakeLog.schema())
            onUsage(session.id, result)
            json.decodeFromString(MistakeLog.Response.serializer(), result.text)
        }
        val found = MistakeLog.validate(response.mistakes, session)
        // The conversation may have been deleted or corrected while the request was running.
        val current = sessions().firstOrNull { it.id == session.id } ?: return
        if (MistakeLog.revision(current) != MistakeLog.revision(session)) return
        archive = MistakeLog.record(archive, session, found, response.summary, response.profile, response.nextTopic(session)); persist()
    }

    private suspend fun persist() {
        if (!isReady) return
        val snapshot = archive
        onChanged()
        // A failed write is not fatal: everything here can be re-derived from the conversations.
        try { writes.withLock { withContext(Dispatchers.IO) { store(snapshot) } } }
        catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
    }
}
