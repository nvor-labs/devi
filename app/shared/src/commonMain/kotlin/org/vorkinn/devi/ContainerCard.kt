package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerHealth
import org.vorkinn.devi.containers.ContainerStatus
import org.vorkinn.devi.containers.RestartResult

/** @param restart the last one the user asked for, if there is still something to say of it */
@Composable
fun ContainerCard(
    container: Container,
    now: Instant,
    restart: Restart?,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        // Read out as one, apart from the buttons, as a row which can be tapped is.
        Row(
            Modifier.fillMaxWidth()
                .attentionRow(container.needsALook)
                .semantics(mergeDescendants = true) {}
                .padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ContainerDetails(container, now, restart, Modifier.weight(1f))
            LogsButton(container)
            val canRestart = restart == null || restart.result is RestartResult.Refused
            RestartButton(container, enabled = canRestart, onRestart)
        }
        RowDivider()
    }
}

@Composable
private fun ContainerDetails(container: Container, now: Instant, restart: Restart?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val origin = listOfNotNull(container.project, container.since(now))
        if (origin.isNotEmpty()) {
            Text(
                origin.joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Text(
            container.name,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium,
        )
        FlowRow(
            Modifier.padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            val outdated = container.isOutdated(now)
            ContainerDot(container, outdated)
            if (outdated) Badge(container.reportedAt.lastSeen(now))
            ContainerBadges(container)
        }
        restart?.let { RestartNote(it.result) }
    }
}

@Composable
private fun RestartNote(result: RestartResult?) {
    val style = MaterialTheme.typography.bodySmall
    when (result) {
        null -> Text("Restarting…", style = style)
        RestartResult.Restarted -> Text("Restarted", style = style)
        is RestartResult.Refused -> Text(result.reason, color = MaterialTheme.colorScheme.error, style = style)
    }
}

@Composable
private fun ContainerDot(container: Container, outdated: Boolean) {
    val running = container.status == ContainerStatus.RUNNING
    when {
        outdated -> StatusDot(NEUTRAL_COLOR, "Out of date")
        container.needsALook -> StatusDot(BAD_COLOR, "Needs a look")
        running && container.health == ContainerHealth.STARTING -> StatusDot(WARNING_COLOR, "Starting")
        running -> StatusDot(GOOD_COLOR, "OK")
        else -> StatusDot(NEUTRAL_COLOR, "Not running")
    }
}

@Composable
private fun ContainerBadges(container: Container) {
    val running = container.status == ContainerStatus.RUNNING
    FlaggedBadge(container.statusInWords(), flagged = container.needsALook && !running)
    if (running) container.health?.let { FlaggedBadge(it.inWords(), flagged = container.needsALook) }
}

@Composable
private fun FlaggedBadge(text: String, flagged: Boolean) {
    if (flagged) AlertBadge(text, severe = true) else Badge(text)
}
