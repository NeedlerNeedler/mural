package chat.mural.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import chat.mural.MuralViewModel
import chat.mural.R
import chat.mural.core.MeaningRequest
import chat.mural.core.PersonalContext
import chat.mural.core.Speaker

/** True on the unfolded Fold (and tablets), where two panes fit side by side. */
@Composable
fun isWideLayout(): Boolean = LocalConfiguration.current.screenWidthDp >= 600

/** Beside Talk on a wide screen: the whole conversation so far with meanings, or what to watch for before starting. */
@Composable
fun LiveTranscriptPane(vm: MuralViewModel, modifier: Modifier = Modifier) {
    val session = vm.session
    val passages = session?.passages.orEmpty().filter { it.text.isNotBlank() }
    val meaningLanguage = vm.archive.preferences.meaningLanguage
    val list = rememberLazyListState()
    LaunchedEffect(passages.size) { if (passages.isNotEmpty()) list.animateScrollToItem(passages.size - 1) }
    Surface(modifier.fillMaxHeight().padding(top = 8.dp, end = 16.dp, bottom = 100.dp).testTag("live-transcript"),
        shape = RoundedCornerShape(28.dp), color = MuralColors.Surface.copy(alpha = .7f)) {
        if (passages.isEmpty()) Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.wide_transcript_empty), style = MaterialTheme.typography.titleMedium, color = MuralColors.Secondary)
            val watch = PersonalContext.recurring(vm.personal.archive, vm.language.id)
            if (watch.isNotEmpty()) {
                Text(stringResource(R.string.wide_watch_for), style = MaterialTheme.typography.titleLarge)
                watch.forEach { p ->
                    val example = p.examples.first()
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(p.pattern, fontWeight = FontWeight.SemiBold)
                        Text("${example.said} → ${example.corrected}", style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary)
                    }
                }
            }
        } else LazyColumn(state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(passages, key = { it.id }) { p ->
                val mine = p.speaker == Speaker.user
                Column(Modifier.fillMaxWidth().background(if (mine) MuralColors.SurfaceBright else MuralColors.Peach.copy(alpha = .6f), RoundedCornerShape(18.dp))
                    .padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(if (mine) R.string.history_speaker_you else R.string.history_speaker_mural),
                        style = MaterialTheme.typography.labelSmall, color = MuralColors.Secondary)
                    Text(p.text, style = MaterialTheme.typography.bodyLarge)
                    session?.translations?.get(MeaningRequest.cacheKey(p.revisionKey, meaningLanguage))?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MuralColors.Secondary)
                    }
                }
            }
        }
    }
}

/** A remember key compared by identity, so large immutable snapshots aren't deep-compared on every recomposition. */
internal class Ref(private val value: Any?) {
    override fun equals(other: Any?) = other is Ref && other.value === value
    override fun hashCode() = System.identityHashCode(value)
}

internal fun formatUSD(amount: Double): String = chat.mural.core.Spending.format(amount)
