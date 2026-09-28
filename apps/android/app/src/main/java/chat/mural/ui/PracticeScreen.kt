package chat.mural.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import chat.mural.MuralViewModel
import chat.mural.R
import chat.mural.core.*

@Composable
fun PracticeScreen(vm: MuralViewModel) {
    val lesson = vm.practice.lesson
    if (lesson == null) PracticeHome(vm) else LessonFlow(vm, lesson)
}

@Composable
private fun PracticeHome(vm: MuralViewModel) {
    val practice = vm.practice
    val suggestions = remember(Ref(vm.personal.archive), Ref(vm.archive.sessions), vm.language.id) { practice.suggestions() }
    val topics = Curriculum.topics(vm.language.id)
    val progress = vm.personal.archive.topics
    LazyColumn(Modifier.fillMaxSize().testTag("practice-screen").padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 120.dp)) {
        item { PageHeading(stringResource(R.string.words_eyebrow, vm.language.name), stringResource(R.string.practice_title), stringResource(R.string.practice_subtitle), Modifier.padding(top = 20.dp)) }
        practice.error?.let { item { Text(it, color = MuralColors.Red, style = MaterialTheme.typography.bodySmall, modifier = Modifier.clickable { practice.dismissError() }) } }
        if (suggestions.isNotEmpty()) {
            item { SectionLabel(stringResource(R.string.practice_for_you)) }
            items(suggestions, key = { "s-" + it.key }) { s ->
                PracticeCard(s.title, stringResource(when (s.reason) {
                    PracticeSuggestion.Reason.due -> R.string.practice_reason_due
                    PracticeSuggestion.Reason.mistakes -> R.string.practice_reason_mistakes
                    PracticeSuggestion.Reason.next -> R.string.practice_reason_next
                }), if (s.reason == PracticeSuggestion.Reason.next) MuralColors.Lilac else MuralColors.Butter,
                    loading = practice.preparing == s.key, enabled = practice.preparing == null) { practice.start(s) }
            }
        }
        if (topics.isNotEmpty()) {
            item { SectionLabel(stringResource(R.string.practice_all_topics)) }
            items(topics, key = { "t-" + it.key }) { t ->
                val p = progress[t.key]
                val status = when {
                    p == null -> t.description
                    p.dueAt <= nowSeconds() -> stringResource(R.string.practice_topic_due, (p.lastScore * 100).toInt())
                    else -> stringResource(R.string.practice_topic_done, (p.lastScore * 100).toInt(), formatDate(p.dueAt))
                }
                PracticeCard(t.title, status, MuralColors.Surface, loading = practice.preparing == t.key, enabled = practice.preparing == null) {
                    practice.start(PracticeSuggestion(t.key, t.title, PracticeSuggestion.Reason.next, LessonSource.chosen, topic = t))
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SectionLabel(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, color = MuralColors.Secondary, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun PracticeCard(title: String, detail: String, color: Color, loading: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Surface(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).testTag("practice-card"),
        shape = RoundedCornerShape(20.dp), color = color) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(detail, color = MuralColors.Secondary, style = MaterialTheme.typography.bodySmall)
            }
            if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MuralColors.Orange)
            else MuralIcon(MuralSymbol.ChevronRight, Modifier.size(18.dp), color = MuralColors.Secondary)
        }
    }
}

@Composable
private fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, modifier.fillMaxWidth().height(52.dp), enabled = enabled, shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = MuralColors.Orange, contentColor = MuralColors.Ink)) {
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun LessonFlow(vm: MuralViewModel, lesson: Lesson) {
    val practice = vm.practice
    val index = practice.index
    // Registered at screen level, not inside a list item, so a recogniser result is never dropped.
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(practice::answer)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp).testTag("lesson")) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftRoundButton(MuralSymbol.Close, stringResource(R.string.practice_close), onClick = vm::closeLesson, diameter = 40.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(lesson.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                if (index in lesson.exercises.indices) Text(stringResource(R.string.practice_progress, index + 1, lesson.exercises.size),
                    style = MaterialTheme.typography.labelSmall, color = MuralColors.Secondary)
            }
        }
        if (vm.lessonCall || vm.isRunning) LiveTeacherBar(vm)
        val sideBySide = isWideLayout() && index >= 0
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        // On the unfolded screen the explanation stays in view beside the exercises.
        if (sideBySide) Surface(Modifier.weight(.9f).padding(bottom = 110.dp), shape = RoundedCornerShape(24.dp), color = MuralColors.Surface) {
            Text(lesson.explanation, Modifier.padding(20.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodyLarge)
        }
        LazyColumn(Modifier.weight(1.1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 120.dp)) {
            when {
                index < 0 -> {
                    item { Surface(shape = RoundedCornerShape(24.dp), color = MuralColors.Surface) {
                        Text(lesson.explanation, Modifier.padding(20.dp), style = MaterialTheme.typography.bodyLarge)
                    } }
                    if (vm.lessonCall || vm.isRunning) item {
                        PrimaryButton(stringResource(if (vm.state == "connecting") R.string.practice_live_connecting else R.string.practice_start),
                            Modifier.testTag("lesson-start"), enabled = vm.state != "connecting", onClick = vm::beginLesson)
                    } else {
                        item { PrimaryButton(stringResource(R.string.practice_start_live), Modifier.testTag("lesson-start-live"), onClick = vm::startLessonCall) }
                        item { Text(stringResource(R.string.practice_live_note), style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary) }
                        item { MuralTextButton(onClick = practice::begin, modifier = Modifier.testTag("lesson-start")) { Text(stringResource(R.string.practice_start_quiet)) } }
                    }
                }
                index < lesson.exercises.size -> item(key = "exercise-$index") {
                    ExerciseView(vm, lesson.exercises[index], onListen = speech::launch)
                }
                else -> item { LessonSummary(vm, lesson) }
            }
        }
        }
    }
}

@Composable
private fun ExerciseView(vm: MuralViewModel, exercise: Exercise, onListen: (Intent) -> Unit) {
    val practice = vm.practice
    val result = practice.current
    var typed by rememberSaveable { mutableStateOf("") }
    var typeInstead by rememberSaveable { mutableStateOf(false) }
    var speechUnavailable by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(when (exercise.kind) {
            ExerciseKind.choice -> R.string.practice_kind_choice
            ExerciseKind.type -> R.string.practice_kind_type
            ExerciseKind.speak -> R.string.practice_kind_speak
        }), style = MaterialTheme.typography.labelMedium, color = MuralColors.Secondary)
        Text(exercise.prompt, style = MaterialTheme.typography.headlineSmall)
        when {
            exercise.kind == ExerciseKind.choice -> exercise.options.forEach { option ->
                val chosen = result?.answer == option
                val right = result != null && option == exercise.answers.first()
                Surface(Modifier.fillMaxWidth().clickable(enabled = result == null) { practice.answer(option) }.testTag("lesson-option"),
                    shape = RoundedCornerShape(18.dp), color = when {
                        right -> MuralColors.Sage; chosen -> MuralColors.Peach; else -> MuralColors.Surface
                    }) { Text(option, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge) }
            }
            vm.lessonCall && vm.isRunning && exercise.kind != ExerciseKind.choice && !typeInstead && result == null -> {
                val said = vm.learnerSpeechSince(practice.shownAt)
                Text(stringResource(R.string.practice_say_to_mural), color = MuralColors.Secondary)
                if (said.isNotBlank()) {
                    Surface(shape = RoundedCornerShape(18.dp), color = MuralColors.Surface) {
                        Text(said, Modifier.padding(16.dp).fillMaxWidth(), style = MaterialTheme.typography.bodyLarge)
                    }
                    PrimaryButton(stringResource(R.string.practice_use_speech), Modifier.testTag("lesson-use-speech"),
                        enabled = !practice.checking) { practice.answer(said) }
                }
                if (practice.checking) CircularProgressIndicator(Modifier.size(20.dp).align(Alignment.CenterHorizontally), strokeWidth = 2.dp, color = MuralColors.Orange)
                MuralTextButton(onClick = { typeInstead = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.practice_type_instead))
                }
            }
            exercise.kind == ExerciseKind.speak && !typeInstead && result == null -> {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(76.dp).clickable(enabled = !practice.checking) {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, vm.language.locale)
                            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                        try { onListen(intent) } catch (_: ActivityNotFoundException) { speechUnavailable = true; typeInstead = true }
                    }.testTag("lesson-speak"), contentAlignment = Alignment.Center) {
                        Surface(Modifier.fillMaxSize(), shape = CircleShape, color = MuralColors.Orange) {}
                        if (practice.checking) CircularProgressIndicator(Modifier.size(25.dp), color = MuralColors.Ink, strokeWidth = 2.dp)
                        else MuralIcon(MuralSymbol.Mic, Modifier.size(30.dp))
                    }
                }
                MuralTextButton(onClick = { typeInstead = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.practice_type_instead))
                }
            }
            result == null -> {
                if (speechUnavailable) Text(stringResource(R.string.practice_speech_unavailable), style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary)
                MuralTextField(typed, { typed = it.take(300) }, Modifier.fillMaxWidth().testTag("lesson-input"), singleLine = true,
                    enabled = !practice.checking,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
                PrimaryButton(stringResource(R.string.practice_check), Modifier.testTag("lesson-check"),
                    enabled = typed.isNotBlank() && !practice.checking) { practice.answer(typed) }
                if (practice.checking) CircularProgressIndicator(Modifier.size(20.dp).align(Alignment.CenterHorizontally), strokeWidth = 2.dp, color = MuralColors.Orange)
            }
            else -> if (exercise.kind != ExerciseKind.choice) Surface(shape = RoundedCornerShape(18.dp), color = MuralColors.Surface) {
                Text(result.answer, Modifier.padding(16.dp).fillMaxWidth(), style = MaterialTheme.typography.bodyLarge)
            }
        }
        result?.let { r ->
            Surface(shape = RoundedCornerShape(20.dp), color = when (r.verdict) {
                Verdict.correct -> MuralColors.Sage; Verdict.close -> MuralColors.Butter; Verdict.wrong -> MuralColors.Peach
            }, modifier = Modifier.testTag("lesson-feedback")) {
                Column(Modifier.padding(18.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(when (r.verdict) {
                        Verdict.correct -> R.string.practice_correct; Verdict.close -> R.string.practice_close_enough; Verdict.wrong -> R.string.practice_wrong
                    }), style = MaterialTheme.typography.titleMedium)
                    if (r.feedback.isNotBlank()) Text(r.feedback)
                    if (r.verdict != Verdict.correct) Text(stringResource(R.string.practice_answer, exercise.answers.first()), fontWeight = FontWeight.SemiBold)
                    if (exercise.explanation.isNotBlank()) Text(exercise.explanation, style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary)
                }
            }
            PrimaryButton(stringResource(R.string.practice_continue), Modifier.testTag("lesson-next")) { typed = ""; typeInstead = false; practice.next() }
        }
    }
}

@Composable
private fun LessonSummary(vm: MuralViewModel, lesson: Lesson) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(20.dp))
        MuralOrb(modifier = Modifier.size(120.dp))
        Text(stringResource(R.string.practice_score, lesson.correctCount, lesson.exercises.size), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(when {
            lesson.score >= .85 -> R.string.practice_summary_good
            lesson.score >= .6 -> R.string.practice_summary_ok
            else -> R.string.practice_summary_again
        }), color = MuralColors.Secondary, modifier = Modifier.widthIn(max = 420.dp))
        lesson.callSessionID?.let { callID -> CallReview(vm, callID) }
        if (vm.isRunning) Text(stringResource(R.string.practice_live_goodbye), color = MuralColors.Secondary)
        else if (lesson.callSessionID == null) PrimaryButton(stringResource(R.string.practice_talk), Modifier.testTag("lesson-talk")) { vm.practiseByTalking(lesson) }
        MuralTextButton(onClick = vm::closeLesson) { Text(stringResource(R.string.practice_done)) }
    }
}

/** The live call during a lesson: Mural's latest words, with mute and end, keeping the conversation look. */
@Composable
private fun LiveTeacherBar(vm: MuralViewModel) {
    val said = vm.session?.passages?.lastOrNull { it.speaker == Speaker.assistant }?.text.orEmpty()
    Surface(Modifier.fillMaxWidth().padding(bottom = 10.dp).testTag("lesson-live"), shape = RoundedCornerShape(24.dp), color = MuralColors.Peach.copy(alpha = .55f)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MuralOrb(energy = maxOf(vm.outputLevel.toFloat(), vm.inputLevel.toFloat() * .45f),
                listening = vm.state == "active" && !vm.isMuted, active = vm.state != "closing", modifier = Modifier.size(52.dp))
            Column(Modifier.weight(1f)) {
                Text(when {
                    vm.state == "connecting" -> stringResource(R.string.practice_live_connecting)
                    said.isNotBlank() -> said
                    vm.isRunning -> stringResource(R.string.practice_live_listening)
                    else -> stringResource(R.string.practice_live_ended)
                }, style = MaterialTheme.typography.bodyMedium, maxLines = 4)
                if (vm.archive.preferences.meaningVisible && vm.meaning.isNotBlank() && said.isNotBlank())
                    Text(vm.meaning, style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary, maxLines = 3)
            }
            if (vm.isRunning) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SoftRoundButton(if (vm.isMuted) MuralSymbol.MicOff else MuralSymbol.Mic,
                    stringResource(if (vm.isMuted) R.string.talk_mic_unmute_desc else R.string.talk_mic_mute_desc), onClick = vm::toggleMute, diameter = 38.dp)
                SoftRoundButton(MuralSymbol.End, stringResource(R.string.talk_end_label), onClick = { vm.end() }, diameter = 38.dp)
            }
        }
    }
}

/** What the analysis of the lesson call found, once it has run. */
@Composable
private fun CallReview(vm: MuralViewModel, callID: String) {
    val personal = vm.personal.archive
    val slips = personal.mistakes.filter { it.sessionID == callID }
    val done = callID in personal.analysed
    if (!done && callID in personal.failures) return
    Surface(Modifier.fillMaxWidth().testTag("lesson-call-review"), shape = RoundedCornerShape(20.dp), color = MuralColors.Surface) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.practice_from_call), style = MaterialTheme.typography.titleMedium)
            when {
                !done -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MuralColors.Orange)
                    Text(stringResource(R.string.practice_reviewing_call), style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary)
                }
                slips.isEmpty() -> Text(stringResource(R.string.practice_call_clean), color = MuralColors.Secondary)
                else -> slips.forEach { m ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(m.said, color = MuralColors.Red, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
                        Text("→ " + m.corrected, fontWeight = FontWeight.SemiBold)
                        if (m.explanation.isNotBlank()) Text(m.explanation, style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary)
                    }
                }
            }
        }
    }
}
