package eu.kanade.presentation.more.settings.screen.data

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.data.sync.InvalidSnapshot
import eu.kanade.tachiyomi.data.sync.PrivateSession
import eu.kanade.tachiyomi.data.sync.ReadingSyncService
import eu.kanade.tachiyomi.data.sync.SyncReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

class ReadingSyncScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val model = rememberScreenModel { SyncModel(context.applicationContext) }
        val status by model.state.collectAsState()
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
            if (it != null) model.select(it)
        }
        var password by remember { mutableStateOf("") }
        var repeat by remember { mutableStateOf("") }
        val valid = password.length >= 12 && password.isNotBlank() && password == repeat
        Scaffold(
            topBar = {
                AppBar(
                    title = stringResource(MR.strings.omx_sync),
                    navigateUp = navigator::pop,
                    scrollBehavior = it,
                )
            },
        ) { padding ->
            Column(
                Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(stringResource(MR.strings.omx_instructions), style = MaterialTheme.typography.bodyLarge)
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                try {
                                    picker.launch(status.folder)
                                } catch (_: Exception) {
                                    model.pickerError()
                                }
                            },
                            enabled = !status.busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(if (status.folder == null) MR.strings.omx_choose else MR.strings.omx_change))
                        }
                        status.folder?.let {
                            Text(it.lastPathSegment.orEmpty().substringAfterLast('/'), style = MaterialTheme.typography.labelLarge)
                        }
                        PasswordField(password, MR.strings.omx_password, !status.busy) { password = it }
                        PasswordField(repeat, MR.strings.omx_repeat, !status.busy) { repeat = it }
                        val hint = when {
                            repeat.isNotEmpty() && password != repeat -> MR.strings.omx_mismatch
                            else -> MR.strings.omx_pass_hint
                        }
                        Text(stringResource(hint), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(stringResource(MR.strings.omx_rules), style = MaterialTheme.typography.bodyMedium)
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = status.folder != null && valid && !status.busy,
                    onClick = {
                        model.start(password.toCharArray())
                        password = ""
                        repeat = ""
                    },
                ) { Text(stringResource(MR.strings.omx_now)) }
                if (status.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                val result = status.result
                val error = status.error
                val message = when {
                    error != null -> stringResource(error)
                    status.busy -> stringResource(MR.strings.omx_busy)
                    result != null -> stringResource(MR.strings.omx_report, result.chapters, result.saved) +
                        "\n" + stringResource(if (result.published) MR.strings.omx_written else MR.strings.omx_unchanged)
                    else -> null
                }
                if (message != null) {
                    Text(
                        message,
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (error == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun PasswordField(value: String, title: StringResource, enabled: Boolean, set: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 256) set(it) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(title)) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = PasswordVisualTransformation(),
    )
}

private data class SyncState(
    val folder: Uri? = null,
    val busy: Boolean = false,
    val error: StringResource? = null,
    val result: SyncReport? = null,
)

private class SyncModel(private val context: Context) : StateScreenModel<SyncState>(SyncState()) {
    fun select(uri: Uri) {
        mutableState.value = SyncState(folder = uri)
    }

    fun pickerError() {
        mutableState.value = SyncState(error = MR.strings.file_picker_error)
    }

    fun start(password: CharArray) {
        val folder = state.value.folder ?: return
        if (state.value.busy) return
        mutableState.value = SyncState(folder, busy = true)
        screenModelScope.launch(Dispatchers.IO) {
            try {
                val report = ReadingSyncService(context).synchronize(folder, password)
                mutableState.value = SyncState(folder, result = report)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: PrivateSession) {
                mutableState.value = SyncState(folder, error = MR.strings.omx_incognito)
            } catch (_: InvalidSnapshot) {
                mutableState.value = SyncState(folder, error = MR.strings.omx_unlock_error)
            } catch (_: Exception) {
                mutableState.value = SyncState(folder, error = MR.strings.omx_error)
            } finally {
                password.fill(0.toChar())
            }
        }
    }
}
