package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import org.vorkinn.devi.notifications.SentNotification
import org.vorkinn.devi.notifications.Subject

/** @param onClick only for one which has something to open */
@Composable
fun AlertCard(alert: SentNotification, now: Instant, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val subject = alert.notification.subject
    if (subject is Subject.Sender && subject.link == null) {
        // Read out as one, as a card which can be tapped is.
        Card(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) { AlertText(alert, now) }
    } else {
        Card(onClick, modifier.fillMaxWidth()) { AlertText(alert, now) }
    }
}

@Composable
private fun AlertText(alert: SentNotification, now: Instant, modifier: Modifier = Modifier) {
    val (title, body, subject) = alert.notification
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        // An app can send a title alone.
        if (body.isNotEmpty()) Text(body, style = MaterialTheme.typography.bodyMedium)
        Text(
            "${subject.source} · ${alert.sentAt.age(now)}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private val Subject.source
    get() =
        when (this) {
            is Subject.PullRequest -> "Pull requests"
            is Subject.Container -> "Containers"
            is Subject.Sender -> name
        }
