package eu.kanade.presentation.more.settings.screen.about

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.mikepenz.aboutlibraries.ui.compose.android.produceLibraries
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import com.mikepenz.aboutlibraries.ui.compose.util.htmlReadyLicenseContent
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

class OpenSourceLicensesScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(MR.strings.or7_credits),
                    navigateUp = navigator::pop,
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { contentPadding ->
            val libraries by produceLibraries(R.raw.aboutlibraries)
            Column(Modifier.fillMaxSize().padding(contentPadding)) {
                TextButton(
                    onClick = { navigator.push(OrpheusCredits) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    Text(stringResource(MR.strings.orpheus_attribution), style = MaterialTheme.typography.titleMedium)
                }
                LibrariesContainer(
                libraries = libraries,
                modifier = Modifier
                    .fillMaxSize(),
                contentPadding = PaddingValues(0.dp),
                onLibraryClick = {
                    navigator.push(
                        OpenSourceLibraryLicenseScreen(
                            name = it.name,
                            website = it.website,
                            license = it.licenses.firstOrNull()?.htmlReadyLicenseContent.orEmpty(),
                        ),
                    )
                },
                )
            }
        }
    }
}

private object OrpheusCredits : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = androidx.compose.ui.platform.LocalContext.current
        val license = androidx.compose.runtime.remember {
            context.resources.openRawResource(R.raw.orpheus_license).bufferedReader().use { it.readText() }
        }
        Scaffold(topBar = { behavior ->
            AppBar(
                title = stringResource(MR.strings.or7_credits),
                navigateUp = navigator::pop,
                scrollBehavior = behavior,
            )
        }) { padding ->
            androidx.compose.foundation.lazy.LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(20.dp),
            ) {
                item { Text(stringResource(MR.strings.or7_attribution), style = MaterialTheme.typography.titleMedium) }
                item { Text(license, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
