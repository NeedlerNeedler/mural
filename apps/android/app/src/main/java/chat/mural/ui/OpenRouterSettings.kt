package chat.mural.ui

import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import chat.mural.MuralViewModel
import chat.mural.R
import chat.mural.network.OpenRouterClient

/** Settings row label for the OpenRouter page. */
@Composable
internal fun openRouterSummary(vm: MuralViewModel): String =
    if (vm.useOpenRouter) OpenRouterClient.MODELS.firstOrNull { it.first == vm.openRouterModel }?.second ?: vm.openRouterModel
    else stringResource(R.string.settings_profile_off)

/** OpenRouter handles text work (mistake analysis, profile, lessons, grading). Voice always stays on OpenAI. */
@Composable
internal fun OpenRouterSettingsContent(vm: MuralViewModel) {
    var keyDialog by rememberSaveable { mutableStateOf(false) }
    var custom by rememberSaveable { mutableStateOf(if (OpenRouterClient.MODELS.none { it.first == vm.openRouterModel }) vm.openRouterModel else "") }
    val uri = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SettingsGroup(footer = stringResource(R.string.openrouter_note)) {
            SettingsSwitch(stringResource(R.string.openrouter_use), vm.useOpenRouter, "openrouter-use", vm::enableOpenRouter)
            SettingsDivider()
            SettingsRow(stringResource(R.string.openrouter_key),
                stringResource(if (vm.hasOpenRouterKey) R.string.settings_key_saved_short else R.string.settings_key_required))
            SettingsDivider()
            SettingsRow(stringResource(if (vm.hasOpenRouterKey) R.string.settings_replace_key else R.string.settings_save_key),
                chevron = true, modifier = Modifier.testTag("openrouter-save-key"), onClick = { keyDialog = true })
            SettingsDivider()
            SettingsRow(stringResource(R.string.openrouter_open_keys), onClick = { runCatching { uri.openUri("https://openrouter.ai/settings/keys") } })
            if (vm.hasOpenRouterKey) {
                SettingsDivider()
                SettingsRow(stringResource(R.string.settings_remove_key), tint = MuralColors.Red, onClick = vm::deleteOpenRouterKey)
            }
        }
        SettingsGroup(stringResource(R.string.openrouter_model)) {
            val options = OpenRouterClient.MODELS + listOfNotNull(vm.openRouterModel.takeIf { id -> OpenRouterClient.MODELS.none { it.first == id } }?.let { it to it })
            SettingsChoiceRow(stringResource(R.string.openrouter_model), openRouterSummaryModel(vm), vm.openRouterModel, options,
                "openrouter-model", true) { vm.chooseOpenRouterModel(it) }
            SettingsDivider()
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MuralTextField(custom, { custom = it.trim().take(100) }, Modifier.fillMaxWidth().testTag("openrouter-custom-model"),
                    singleLine = true, label = { Text(stringResource(R.string.openrouter_custom_model)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false))
                Button(onClick = { vm.chooseOpenRouterModel(custom) }, enabled = OpenRouterClient.validModel(custom)) { Text(stringResource(R.string.openrouter_use_model)) }
            }
        }
    }
    if (keyDialog) OpenRouterKeyDialog(vm, onDismiss = { keyDialog = false })
}

private fun openRouterSummaryModel(vm: MuralViewModel) =
    OpenRouterClient.MODELS.firstOrNull { it.first == vm.openRouterModel }?.second ?: vm.openRouterModel

@Composable
private fun OpenRouterKeyDialog(vm: MuralViewModel, onDismiss: () -> Unit) {
    // Starts empty even when a key exists; secrets never flow back into Compose state.
    var key by remember { mutableStateOf("") }
    Dialog(onDismissRequest = { key = ""; onDismiss() }) {
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            val wasSecure = window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_SECURE)?.let { it != 0 } ?: false
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            onDispose { if (!wasSecure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        }
        Surface(shape = RoundedCornerShape(28.dp), color = MuralColors.Surface) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                Text(stringResource(R.string.openrouter_key), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.openrouter_key_note), color = MuralColors.Secondary)
                MuralTextField(key, { key = it.take(500) }, Modifier.fillMaxWidth().testTag("openrouter-key-input").semantics { password() },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    label = { Text(stringResource(R.string.openrouter_key)) })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    MuralTextButton(onClick = { key = ""; onDismiss() }) { Text(stringResource(R.string.common_cancel)) }
                    Button(onClick = { vm.saveOpenRouterKey(key.trim()); key = ""; onDismiss() }, enabled = key.isNotBlank()) { Text(stringResource(R.string.common_save)) }
                }
            }
        }
    }
}
