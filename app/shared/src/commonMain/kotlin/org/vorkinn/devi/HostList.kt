package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.coroutines.launch
import org.vorkinn.devi.hosts.Host
import org.vorkinn.devi.hosts.HostKind

private const val NO_SSH_APP = "No app on this device opens SSH links. ConnectBot is one that does."

/**
 * The servers and Pis on the tailnet. Tapping one signs in to it over SSH, in whichever app opens SSH links.
 *
 * @param hosts null until the first list arrives
 */
@Composable
fun HostList(hosts: List<Host>?, modifier: Modifier = Modifier, clock: Clock = Clock.System) {
    val apps = LocalUriHandler.current
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Box(modifier.fillMaxSize().safeDrawingPadding()) {
        if (hosts == null) {
            CircularProgressIndicator(Modifier.padding(16.dp).semantics { contentDescription = "Loading" })
        } else {
            HostCards(
                hosts,
                clock,
                onOpen = { host ->
                    if (!apps.openSsh(host)) {
                        // In place of the last one, rather than after it, when tapping again.
                        snackbars.currentSnackbarData?.dismiss()
                        scope.launch { snackbars.showSnackbar(NO_SSH_APP) }
                    }
                },
            )
        }
        SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter))
    }
}

/** Returns whether there is an app for it. */
private fun UriHandler.openSsh(host: Host): Boolean =
    try {
        openUri("ssh://${host.user}@${host.address}")
        true
    } catch (ignored: IllegalArgumentException) {
        false
    }

@Composable
private fun HostCards(hosts: List<Host>, clock: Clock, onOpen: (Host) -> Unit, modifier: Modifier = Modifier) {
    val now by rememberNow(clock)
    val byKind = remember(hosts) { hosts.sortedWith(compareBy({ !it.online }, { it.name })).groupBy { it.kind } }
    LazyColumn(
        modifier,
        rememberLazyListState(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (hosts.isEmpty()) {
            item { EmptyNote("No hosts here yet", "Servers and Pis show up here once they join the tailnet.") }
        }
        for ((kind, title) in listOf(HostKind.SERVER to "Servers", HostKind.PI to "Pis")) {
            val shown = byKind[kind] ?: continue
            item { SectionTitle(title, if (kind == HostKind.PI) Modifier.padding(top = 8.dp) else Modifier) }
            items(shown, key = { it.name }) { host -> HostCard(host, now, onClick = { onOpen(host) }) }
        }
    }
}
