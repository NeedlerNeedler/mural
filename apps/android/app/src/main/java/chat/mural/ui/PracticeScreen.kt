package chat.mural.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.delay

@Composable
fun PracticeScreen(vm: MuralViewModel) {
    val lesson = vm.practice.lesson
    if (lesson == null) PracticeHome(vm) else LessonFlow(vm, lesson)
}

@Composable
private fun PracticeHome(vm: MuralViewModel) {
    val practice = vm.practice
    val personal = vm.personal.archive
    val languageID = vm.language.id
    val suggestions = remember(Ref(personal), Ref(vm.archive.sessions), languageID) { practice.suggestions() }
        .filter { it.reason != PracticeSuggestion.Reason.next }
    val levels = LearningPath.levels(languageID)
    val current = LearningPath.currentLevel(personal, languageID)
    var openLevel by rememberSaveable { mutableStateOf<Int?>(null) }
    var custom by rememberSaveable { mutableStateOf("") }
    fun unitSuggestion(t: GrammarTopic) = PracticeSuggestion(t.key, t.title, PracticeSuggestion.Reason.next, LessonSource.chosen, topic = t)
    LazyColumn(Modifier.fillMaxSize().testTag("practice-screen").padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 120.dp)) {
        item { PageHeading(stringResource(R.string.words_eyebrow, vm.language.name), stringResource(R.string.practice_title), stringResource(R.string.practice_subtitle), Modifier.padding(top = 20.dp)) }
        practice.error?.let { item { Text(it, color = MuralColors.Red, style = MaterialTheme.typography.bodySmall, modifier = Modifier.clickable { practice.dismissError() }) } }
        levels.getOrNull(current - 1)?.let { level -> item { PathCard(vm, level, ::unitSuggestion) } }
        if (suggestions.isNotEmpty()) {
            item { SectionLabel(stringResource(R.string.practice_for_you)) }
            items(suggestions, key = { "s-" + it.key }) { s ->
                PracticeCard(s.title, stringResource(if (s.reason == PracticeSuggestion.Reason.due) R.string.practice_reason_due else R.string.practice_reason_mistakes),
                    MuralColors.Butter, loading = practice.preparing == s.key, enabled = practice.preparing == null) { practice.start(s) }
            }
        }
        item { SectionLabel(stringResource(R.string.practice_custom_title)) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MuralTextField(custom, { custom = it.take(120) }, Modifier.fillMaxWidth().testTag("practice-custom-input"),
                    label = { Text(stringResource(R.string.practice_custom_hint)) }, singleLine = true)
                PrimaryButton(stringResource(if (practice.preparing?.startsWith("custom:") == true) R.string.practice_preparing else R.string.practice_custom_make),
                    Modifier.testTag("practice-custom-make"), enabled = custom.isNotBlank() && practice.preparing == null) {
                    practice.start(Practice.customSuggestion(custom)); custom = ""
                }
            }
        }
        val mine = personal.topics.values.filter { it.key.startsWith("custom:") && it.languageID == languageID }.sortedByDescending { it.lastPracticed }.take(10)
        items(mine, key = { "c-" + it.key }) { t ->
            PracticeCard(t.title, stringResource(R.string.practice_topic_done, (t.lastScore * 100).toInt(), formatDate(t.dueAt)), MuralColors.Surface,
                loading = practice.preparing == t.key, enabled = practice.preparing == null) { practice.start(Practice.customRepeat(t)) }
        }
        if (levels.isNotEmpty()) {
            item { SectionLabel(stringResource(R.string.practice_path_title)) }
            items(levels, key = { "l-" + it.number }) { level ->
                LevelRow(vm, level, current, open = (openLevel ?: current) == level.number,
                    onToggle = { openLevel = if ((openLevel ?: current) == level.number) 0 else level.number }, unitSuggestion = ::unitSuggestion)
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** The current level: progress, and either the next unit or the level check. */
@Composable
private fun PathCard(vm: MuralViewModel, level: PathLevel, unitSuggestion: (GrammarTopic) -> PracticeSuggestion) {
    val personal = vm.personal.archive
    val done = level.units.count { LearningPath.unitDone(personal, it.key) }
    val next = LearningPath.nextUnit(personal, vm.language.id)
    val lastCheck = personal.levelChecks.values.filter { it.level == level.number && it.languageID == vm.language.id }.maxByOrNull { it.at }
    Surface(Modifier.fillMaxWidth().testTag("path-card"), shape = RoundedCornerShape(26.dp), color = MuralColors.Lilac) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.practice_level_label, level.number, LearningPath.LEVELS), style = MaterialTheme.typography.labelMedium, color = MuralColors.Secondary)
            Text(level.title, style = MaterialTheme.typography.headlineSmall)
            Text(level.goal, color = MuralColors.Secondary)
            androidx.compose.material3.LinearProgressIndicator(progress = { done.toFloat() / level.units.size }, modifier = Modifier.fillMaxWidth(),
                color = MuralColors.Orange, trackColor = MuralColors.Surface)
            Text(stringResource(R.string.practice_units_done, done, level.units.size), style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary)
            if (lastCheck != null && !lastCheck.passed && lastCheck.feedback.isNotBlank())
                Text(stringResource(R.string.practice_check_not_yet, lastCheck.feedback), style = MaterialTheme.typography.bodySmall)
            next?.let { personal.topics[it.key] }?.let { p ->
                Text(stringResource(R.string.practice_unit_attempts, p.lessons, (p.bestScore * 100).toInt(), (LearningPath.UNIT_PASS * 100).toInt()),
                    style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary)
            }
            if (next != null) PrimaryButton(stringResource(R.string.practice_continue_unit, next.title), Modifier.testTag("path-continue"),
                enabled = vm.practice.preparing == null) { vm.practice.start(unitSuggestion(next)) }
            else if (LearningPath.readyForCheck(personal, vm.language.id)) PrimaryButton(stringResource(R.string.practice_take_check, LearningPath.CHECK_MINUTES),
                Modifier.testTag("path-check"), enabled = !vm.isRunning) { vm.startLevelCheck(level.number) }
            else Text(stringResource(R.string.practice_path_complete), style = MaterialTheme.typography.titleMedium)
            if (vm.practice.preparing == next?.key && next != null) CircularProgressIndicator(Modifier.size(20.dp).align(Alignment.CenterHorizontally), strokeWidth = 2.dp, color = MuralColors.Orange)
            Text(stringResource(R.string.practice_path_how, (LearningPath.UNIT_PASS * 100).toInt(), LearningPath.CHECK_MINUTES),
                style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary)
        }
    }
}

@Composable
private fun LevelRow(vm: MuralViewModel, level: PathLevel, current: Int, open: Boolean, onToggle: () -> Unit, unitSuggestion: (GrammarTopic) -> PracticeSuggestion) {
    val personal = vm.personal.archive
    val passed = level.number <= LearningPath.passedLevel(personal, vm.language.id)
    val status = stringResource(when { passed -> R.string.practice_level_passed; level.number == current -> R.string.practice_level_current; else -> R.string.practice_level_later })
    Surface(Modifier.fillMaxWidth().clickable(onClick = onToggle).testTag("path-level"), shape = RoundedCornerShape(20.dp),
        color = if (passed) MuralColors.Sage else MuralColors.Surface) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.practice_level_row, level.number, level.title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(status, style = MaterialTheme.typography.labelSmall, color = MuralColors.Secondary)
            }
            if (open) {
                level.units.forEach { unit ->
                    val p = personal.topics[unit.key]
                    Row(Modifier.fillMaxWidth().clickable(enabled = vm.practice.preparing == null) { vm.practice.start(unitSuggestion(unit)) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (LearningPath.unitDone(personal, unit.key)) "✓" else "·", fontWeight = FontWeight.Bold, color = MuralColors.Orange)
                        Column(Modifier.weight(1f)) {
                            Text(unit.title, style = MaterialTheme.typography.bodyLarge)
                            Text(p?.let { stringResource(R.string.practice_unit_best, (it.bestScore * 100).toInt()) } ?: unit.description,
                                style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary)
                        }
                        if (vm.practice.preparing == unit.key) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MuralColors.Orange)
                    }
                }
                if (!passed && level.number > current) MuralTextButton(onClick = { vm.startLevelCheck(level.number) }, enabled = !vm.isRunning) {
                    Text(stringResource(R.string.practice_skip_with_check))
                }
            }
        }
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
    // Back (and the close button) leave the lesson itself, asking first once answers would be lost.
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val midLesson = index in lesson.exercises.indices && lesson.results.isNotEmpty()
    fun leave() { if (midLesson) confirmLeave = true else vm.leaveLesson() }
    BackHandler { leave() }
    if (confirmLeave) AlertDialog(onDismissRequest = { confirmLeave = false },
        title = { Text(stringResource(R.string.practice_leave_title)) }, text = { Text(stringResource(R.string.practice_leave_detail)) },
        confirmButton = { MuralTextButton(onClick = { confirmLeave = false; vm.leaveLesson() }, modifier = Modifier.testTag("lesson-leave")) { Text(stringResource(R.string.practice_leave)) } },
        dismissButton = { MuralTextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.practice_keep_going)) } })
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp).testTag("lesson")) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftRoundButton(MuralSymbol.Close, stringResource(R.string.practice_close), onClick = ::leave, diameter = 40.dp)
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
    // A correct spoken answer moves straight on; anything else waits so the feedback can be read.
    val spoken = exercise.kind == ExerciseKind.speak || (vm.lessonCall && exercise.kind != ExerciseKind.choice && !typeInstead)
    LaunchedEffect(result) {
        if (result?.verdict == Verdict.correct && spoken) { delay(AUTO_ADVANCE_MS); if (practice.current == result) practice.next() }
    }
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
                // Submit on its own once the learner has finished speaking (no new words for a moment).
                LaunchedEffect(said) {
                    // A clearly right answer goes quickly; anything else needs a real attempt (two or more words) and a longer pause,
                    // so a quick "vale" or "¿qué?" to the teacher is not taken as the answer.
                    val right = said.isNotBlank() && Practice.localVerdict(exercise, said) == Verdict.correct
                    val attempt = said.trim().split(Regex("\\s+")).count { it.any(Char::isLetter) } >= 2
                    if (right || attempt) {
                        delay(if (right) AUTO_SUBMIT_RIGHT_MS else AUTO_SUBMIT_MS)
                        if (practice.current == null && !practice.checking) practice.answer(said)
                    }
                }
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
        PathStep(vm, lesson)
        if (vm.isRunning) Text(stringResource(R.string.practice_live_goodbye), color = MuralColors.Secondary)
        // On the path, the next lesson is the main step; talking stays one tap away.
        else if (lesson.callSessionID == null && LearningPath.levelOf(vm.language.id, lesson.topicKey) != null)
            MuralTextButton(onClick = { vm.practiseByTalking(lesson) }, modifier = Modifier.testTag("lesson-talk")) { Text(stringResource(R.string.practice_talk)) }
        else if (lesson.callSessionID == null) PrimaryButton(stringResource(R.string.practice_talk), Modifier.testTag("lesson-talk")) { vm.practiseByTalking(lesson) }
        MuralTextButton(onClick = vm::leaveLesson) { Text(stringResource(R.string.practice_done)) }
    }
}

/** Where a path lesson leaves the learner: the next unit, the level check, or another go at this unit. */
@Composable
private fun PathStep(vm: MuralViewModel, lesson: Lesson) {
    val personal = vm.personal.archive
    val languageID = vm.language.id
    val level = LearningPath.levelOf(languageID, lesson.topicKey) ?: return
    val unit = level.units.first { it.key == lesson.topicKey }
    val done = LearningPath.unitDone(personal, unit.key)
    val next = LearningPath.nextUnit(personal, languageID)
    fun suggestion(t: GrammarTopic) = PracticeSuggestion(t.key, t.title, PracticeSuggestion.Reason.next, LessonSource.next, topic = t)
    Surface(Modifier.fillMaxWidth().testTag("lesson-path-step"), shape = RoundedCornerShape(20.dp), color = if (done) MuralColors.Sage else MuralColors.Butter) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (done) stringResource(R.string.practice_unit_complete) else stringResource(R.string.practice_unit_not_yet, (LearningPath.UNIT_PASS * 100).toInt()),
                style = MaterialTheme.typography.titleMedium)
            when {
                done && next != null -> PrimaryButton(stringResource(R.string.practice_next_unit, next.title), Modifier.testTag("lesson-next-unit"),
                    enabled = vm.practice.preparing == null) { vm.startNextLesson(suggestion(next)) }
                done && LearningPath.readyForCheck(personal, languageID) -> {
                    Text(stringResource(R.string.practice_check_unlocked, LearningPath.CHECK_MINUTES), style = MaterialTheme.typography.bodySmall)
                    PrimaryButton(stringResource(R.string.practice_take_check, LearningPath.CHECK_MINUTES), Modifier.testTag("lesson-take-check"),
                        enabled = !vm.isRunning) { vm.startLevelCheck(LearningPath.currentLevel(personal, languageID)) }
                }
                !done -> {
                    PrimaryButton(stringResource(R.string.practice_try_again), Modifier.testTag("lesson-try-again"),
                        enabled = vm.practice.preparing == null) { vm.startNextLesson(suggestion(unit)) }
                    MuralTextButton(onClick = { vm.moveOnFrom(lesson) }, enabled = vm.practice.preparing == null,
                        modifier = Modifier.align(Alignment.CenterHorizontally).testTag("lesson-move-on")) { Text(stringResource(R.string.practice_move_on)) }
                }
            }
        }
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

private const val AUTO_SUBMIT_MS = 2500L
private const val AUTO_SUBMIT_RIGHT_MS = 1200L
private const val AUTO_ADVANCE_MS = 2500L
