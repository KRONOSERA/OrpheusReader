package eu.kanade.tachiyomi.ui.browse

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.CatalogueSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal fun duplicateHosts(entries: List<Pair<String?, String>>) =
    entries.filterNot { it.first.isNullOrBlank() }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys

@Composable
internal fun SiteCheck(site: SiteEntry) {
    val scope = rememberCoroutineScope()
    var open by remember(site.id) { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(-1) }
    var elapsed by remember { mutableIntStateOf(0) }
    TextButton(onClick = { open = true }, modifier = Modifier.padding(start = 8.dp)) {
        Text(stringResource(MR.strings.o2_check))
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(site.source.visualName) },
        text = {
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
            else Text(when (count) {
                -1 -> stringResource(MR.strings.o2_checkhint)
                -2 -> stringResource(MR.strings.o2_checkfail)
                -3 -> stringResource(MR.strings.o2_checktimeout)
                0 -> stringResource(MR.strings.o2_checkempty)
                else -> stringResource(MR.strings.o2_checkok, count, elapsed)
            })
        },
        confirmButton = {
            TextButton(enabled = !running, onClick = {
                running = true
                scope.launch {
                    val start = SystemClock.elapsedRealtime()
                    try {
                        count = withTimeout(15_000) {
                            withContext(Dispatchers.IO) {
                                val source = Injekt.get<SourceManager>().get(site.id) as CatalogueSource
                                source.getPopularManga(1).mangas.size
                            }
                        }
                        elapsed = (SystemClock.elapsedRealtime() - start).toInt()
                    } catch (_: TimeoutCancellationException) {
                        count = -3
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        count = -2
                    } catch (_: LinkageError) {
                        count = -2
                    } finally {
                        running = false
                    }
                }
            }) { Text(stringResource(MR.strings.o2_check)) }
        },
        dismissButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(MR.strings.action_close)) }
        },
    )
}
