package org.vorkinn.devi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import devi.app.shared.generated.resources.Res
import devi.app.shared.generated.resources.ic_screen
import devi.app.shared.generated.resources.ic_tab_hosts
import kotlin.time.Instant
import org.jetbrains.compose.resources.painterResource
import org.vorkinn.devi.hosts.Host
import org.vorkinn.devi.hosts.HostKind

/**
 * A host, which a tap signs in to.
 *
 * @param onScreen opens the screen of a Pi, which is the only kind of host with a button for it
 */
@Composable
fun HostCard(host: Host, now: Instant, onClick: () -> Unit, onScreen: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OnlineDot(host.online)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(host.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull("${host.user}@${host.name}", host.lastSeen?.lastSeen(now)).joinToString(" · "),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (host.kind == HostKind.PI) {
                // No taller than the text beside it, so a Pi's row is as high as a server's.
                IconButton(onClick = onScreen, Modifier.size(40.dp)) {
                    Icon(painterResource(Res.drawable.ic_screen), contentDescription = "Screen of ${host.name}")
                }
            }
            // A terminal, as that is what a tap on the rest of the row opens.
            Icon(
                painterResource(Res.drawable.ic_tab_hosts),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RowDivider()
    }
}
