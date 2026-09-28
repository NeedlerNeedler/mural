package chat.mural.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import chat.mural.MuralViewModel
import chat.mural.R
import chat.mural.core.MistakeCategory
import chat.mural.core.MistakeLog
import chat.mural.core.MistakePattern
import chat.mural.core.Practice

/** Switches the Words tab between vocabulary and the mistake log. */
@Composable
fun WordsMistakesToggle(showMistakes: Boolean, onChange: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(false to R.string.words_tab_title, true to R.string.mistakes_tab_title).forEach { (value, label) ->
            FilterChip(selected = showMistakes == value, onClick = { onChange(value) },
                label = { Text(stringResource(label)) }, shape = RoundedCornerShape(50),
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MuralColors.Peach),
                modifier = Modifier.testTag(if (value) "toggle-mistakes" else "toggle-words"))
        }
    }
}

@Composable
fun MistakesScreen(vm: MuralViewModel, onShowWords: () -> Unit, standalone: Boolean = true) {
    val personal = vm.personal.archive
    val sessions = vm.archive.sessions
    val patterns = remember(Ref(personal), vm.language.id) { vm.personal.patterns(vm.language.id) }
    val clean = remember(Ref(sessions), Ref(personal), vm.language.id) { MistakeLog.cleanCounter(sessions, personal, vm.language.id) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(
        Modifier.fillMaxSize().testTag("mistakes-screen").padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 120.dp),
    ) {
        item { PageHeading(stringResource(R.string.words_eyebrow, vm.language.name), stringResource(R.string.mistakes_title), stringResource(R.string.mistakes_subtitle), Modifier.padding(top = 20.dp)) }
        if (standalone) item { WordsMistakesToggle(true) { if (!it) onShowWords() } }
        if (vm.personal.analysing) item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MuralColors.Orange)
                Text(stringResource(R.string.mistakes_analysing), style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary)
            }
        }
        if (patterns.isEmpty()) item {
            Surface(shape = RoundedCornerShape(28.dp), color = MuralColors.Sage) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MuralIcon(MuralSymbol.Leaf, Modifier.size(34.dp), color = MuralColors.Secondary)
                    Text(stringResource(R.string.mistakes_empty_title), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.mistakes_empty_subtitle), color = MuralColors.Secondary)
                }
            }
        } else items(patterns, key = { it.key }) { pattern ->
            val practised = personal.topics[Practice.mistakeKey(pattern)]
            PatternCard(pattern, expanded == pattern.key, clean(pattern), practised?.lastScore) { expanded = if (expanded == pattern.key) null else pattern.key }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun PatternCard(pattern: MistakePattern, open: Boolean, clean: Int, lessonScore: Double?, onToggle: () -> Unit) {
    val improving = clean >= MistakeLog.IMPROVING_AFTER
    val latest = pattern.examples.first()
    Surface(Modifier.fillMaxWidth().clickable(onClick = onToggle).animateContentSize().testTag("mistake-pattern"),
        shape = RoundedCornerShape(20.dp), color = when { improving -> MuralColors.Sage; pattern.sessions > 1 -> MuralColors.Butter; else -> MuralColors.Surface }) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(pattern.pattern, style = MaterialTheme.typography.titleLarge)
            Text(categoryName(pattern.category) + " · " +
                pluralStringResource(R.plurals.mistakes_times, pattern.examples.size, pattern.examples.size) + " · " +
                pluralStringResource(R.plurals.mistakes_conversations, pattern.sessions, pattern.sessions),
                style = MaterialTheme.typography.labelSmall, color = MuralColors.Secondary)
            if (improving) Text(pluralStringResource(R.plurals.mistakes_improving, clean, clean), style = MaterialTheme.typography.labelMedium, color = MuralColors.Ink)
            lessonScore?.let { Text(stringResource(R.string.mistakes_practised, (it * 100).toInt()), style = MaterialTheme.typography.labelSmall, color = MuralColors.Secondary) }
            (if (open) pattern.examples else listOf(latest)).forEach { m ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(m.said, color = MuralColors.Red, textDecoration = TextDecoration.LineThrough)
                    Text("→ " + m.corrected, fontWeight = FontWeight.SemiBold)
                    if (m.explanation.isNotBlank()) Text(m.explanation, style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary)
                    if (open) Text(formatDate(m.createdAt), style = MaterialTheme.typography.labelSmall, color = MuralColors.Secondary)
                }
            }
            if (!open && pattern.examples.size > 1) Text(stringResource(R.string.mistakes_show_all), style = MaterialTheme.typography.labelSmall, color = MuralColors.Orange)
        }
    }
}

@Composable
private fun categoryName(category: MistakeCategory) = stringResource(when (category) {
    MistakeCategory.agreement -> R.string.mistakes_category_agreement
    MistakeCategory.verb_form -> R.string.mistakes_category_verb_form
    MistakeCategory.tense_mood -> R.string.mistakes_category_tense_mood
    MistakeCategory.ser_estar -> R.string.mistakes_category_ser_estar
    MistakeCategory.preposition -> R.string.mistakes_category_preposition
    MistakeCategory.word_choice -> R.string.mistakes_category_word_choice
    MistakeCategory.false_friend -> R.string.mistakes_category_false_friend
    MistakeCategory.word_order -> R.string.mistakes_category_word_order
    MistakeCategory.other -> R.string.mistakes_category_other
})

/** "I know this word": known words stay in the learning language inside meanings. */
@Composable
internal fun KnownWordToggle(known: Boolean, onChange: (Boolean) -> Unit) {
    FilterChip(selected = known, onClick = { onChange(!known) }, shape = RoundedCornerShape(50),
        label = { Text(stringResource(if (known) R.string.words_known else R.string.words_mark_known)) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MuralColors.Sage),
        modifier = Modifier.testTag("known-word-toggle"))
}
