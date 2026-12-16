package eu.kanade.tachiyomi.ui.download

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.data.offline.ImportPlan
import eu.kanade.tachiyomi.data.offline.ImportReport
import eu.kanade.tachiyomi.data.offline.InvalidMihonBackup
import eu.kanade.tachiyomi.data.offline.MihonImport
import eu.kanade.tachiyomi.data.offline.OfflineLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

internal class ImportScreen : Screen() {
    @Composable
    override fun Content() {
        val nav = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val model = rememberScreenModel { ImportModel(context.applicationContext) }
        val state by model.state.collectAsState()
        val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            if (it != null) model.set(file = it)
        }
        val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
            if (it != null) model.set(tree = it)
        }
        var confirm by remember { mutableStateOf(false) }
        var exit by remember { mutableStateOf(false) }
        val leave: () -> Unit = {
            when {
                state.plan == null -> nav.pop()
                state.busy -> exit = true
                else -> model.set()
            }
        }
        BackHandler(enabled = state.plan != null, onBack = leave)
        if (confirm || exit) {
            AlertDialog(
                onDismissRequest = { confirm = false; exit = false },
                text = { Text(stringResource(if (confirm) MR.strings.om22_confirm_unlink else MR.strings.om22_cancel_import)) },
                confirmButton = {
                    TextButton(onClick = {
                        if (confirm) model.detach() else nav.pop()
                        confirm = false
                        exit = false
                    }) { Text(stringResource(MR.strings.action_ok)) }
                },
                dismissButton = {
                    TextButton(onClick = { confirm = false; exit = false }) { Text(stringResource(MR.strings.action_cancel)) }
                },
            )
        }
        Scaffold(topBar = {
            AppBar(title = stringResource(MR.strings.om22_import), navigateUp = leave, scrollBehavior = it)
        }) { padding ->
            val plan = state.plan
            val report = state.report
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when {
                    state.busy -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (plan != null && state.progress > 0) {
                            Text(stringResource(MR.strings.om22_progress, state.progress, plan.entries.size))
                        }
                    }
                    report != null -> {
                        Text(stringResource(MR.strings.om22_done, report.added, report.linked, report.failed),
                            style = MaterialTheme.typography.titleLarge)
                        if (report.linked > 0) {
                            Button(onClick = {
                                nav.pop()
                                if (nav.lastItem != OfflineScreen) nav.push(OfflineScreen)
                            }) { Text(stringResource(MR.strings.om22_offline)) }
                        }
                        if (report.failed > 0) {
                            TextButton(onClick = model::preview) { Text(stringResource(MR.strings.action_retry)) }
                        }
                        TextButton(onClick = { nav.pop() }) { Text(stringResource(MR.strings.action_close)) }
                    }
                    plan != null -> {
                        Text(stringResource(MR.strings.om22_preview), style = MaterialTheme.typography.titleLarge)
                        plan.automaticBackup?.let { Text(stringResource(MR.strings.om22_auto, it)) }
                        Text(stringResource(MR.strings.om22_summary, plan.entries.size, plan.skipped, plan.categories.size, plan.matched))
                        if (plan.folderError) Text(stringResource(MR.strings.om22_read_error), color = MaterialTheme.colorScheme.error)
                        if (state.tree != null && plan.link == null) Text(stringResource(MR.strings.om22_no_link))
                        if (state.linked && plan.link != null) Text(stringResource(MR.strings.om22_replace))
                        if (plan.entries.isEmpty() && plan.link == null) {
                            Text(stringResource(MR.strings.om22_none))
                        } else {
                            val action = when {
                                plan.link == null -> MR.strings.om22_import_only
                                plan.entries.isEmpty() -> MR.strings.om22_link_only
                                else -> MR.strings.om22_import_now
                            }
                            Button(onClick = model::applyPlan, modifier = Modifier.fillMaxWidth()) { Text(stringResource(action)) }
                        }
                        TextButton(onClick = { model.set() }) { Text(stringResource(MR.strings.om22_choose_again)) }
                    }
                    else -> {
                        Text(stringResource(MR.strings.om22_how))
                        Text(stringResource(MR.strings.om22_backup_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = {
                            runCatching { filePicker.launch(arrayOf("*/*")) }.onFailure { model.pickerError() }
                        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(MR.strings.om22_select_backup)) }
                        state.file?.let { Selection(it) { model.set(file = null) } }
                        OutlinedButton(onClick = {
                            runCatching { treePicker.launch(null) }.onFailure { model.pickerError() }
                        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(MR.strings.om22_select_folder)) }
                        state.tree?.let { Selection(it) { model.set(tree = null) } }
                        if (state.tree != null && state.file == null) {
                            Row(Modifier.fillMaxWidth().toggleable(state.discover, role = Role.Checkbox) { model.set(discover = it) },
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(state.discover, null, Modifier.size(48.dp))
                                Text(stringResource(MR.strings.om22_find_backup))
                            }
                        }
                        state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                        Button(onClick = model::preview, enabled = state.tree != null || state.file != null,
                            modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(if (state.error == null) MR.strings.om22_preview else MR.strings.action_retry))
                        }
                        if (state.linked) {
                            HorizontalDivider()
                            Text(stringResource(MR.strings.om22_linked))
                            TextButton(onClick = { confirm = true }) { Text(stringResource(MR.strings.om22_unlink)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Selection(uri: Uri, remove: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(uri.lastPathSegment?.substringAfterLast('/').orEmpty(), Modifier.weight(1f))
        TextButton(onClick = remove) { Text(stringResource(MR.strings.action_remove)) }
    }
}

private data class ImportState(
    val linked: Boolean,
    val file: Uri? = null,
    val tree: Uri? = null,
    val discover: Boolean = false,
    val busy: Boolean = false,
    val progress: Int = 0,
    val plan: ImportPlan? = null,
    val report: ImportReport? = null,
    val error: StringResource? = null,
)

private class ImportModel(context: Context) : StateScreenModel<ImportState>(
    ImportState(linked = OfflineLink(context).read() != null),
) {
    private val service = MihonImport(context)
    private val link = OfflineLink(context)

    fun set(file: Uri? = state.value.file, tree: Uri? = state.value.tree, discover: Boolean = state.value.discover) {
        if (!state.value.busy) mutableState.value = ImportState(state.value.linked, file, tree, discover)
    }

    fun pickerError() {
        mutableState.value = state.value.copy(error = MR.strings.file_picker_error)
    }

    fun detach() = runTask { old ->
        withContext(Dispatchers.IO) { link.detach() }
        old.copy(linked = false)
    }

    fun preview() = runTask { old ->
        val plan = service.preview(old.tree, old.file, old.discover)
        old.copy(plan = plan, report = null)
    }

    fun applyPlan() = runTask { old ->
        val report = service.apply(checkNotNull(old.plan)) { mutableState.value = old.copy(busy = true, progress = it) }
        old.copy(plan = null, report = report, linked = link.read() != null)
    }

    private fun runTask(block: suspend (ImportState) -> ImportState) {
        if (state.value.busy) return
        val old = state.value.copy(error = null, progress = 0)
        mutableState.value = old.copy(busy = true)
        screenModelScope.launch {
            mutableState.value = try {
                block(old)
            } catch (e: CancellationException) {
                throw e
            } catch (_: InvalidMihonBackup) {
                old.copy(plan = null, report = null, error = MR.strings.om22_backup_error)
            } catch (_: Exception) {
                old.copy(plan = null, report = null, error = MR.strings.om22_failed)
            }
        }
    }
}
