package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import org.vorkinn.devi.notifications.SentNotification
import org.vorkinn.devi.notifications.Subject

/**
 * @param onClick only for one which has something to open
 * @param answering what the user has answered it with here, if they have
 * @param onAnswer told which of its choices was tapped
 */
@Composable
fun AlertCard(
    alert: SentNotification,
    now: Instant,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    answering: Answering? = null,
    onAnswer: (choice: String) -> Unit = {},
) {
    val subject = alert.notification.subject
    val content =
        @Composable {
            AlertText(alert, now)
            Choices(alert, answering, onAnswer)
        }
    if (subject is Subject.Sender && subject.link == null) {
        // Read out as one, as a card which can be tapped is.
        Card(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) { content() }
    } else {
        Card(onClick, modifier.fillMaxWidth()) { content() }
    }
}

/** A button for each choice until one is the answer, which it then says instead. Nothing for one which asks nothing. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(alert: SentNotification, answering: Answering?, onAnswer: (String) -> Unit) {
    val choices = alert.notification.choices
    if (choices.isEmpty()) return
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(4.dp)) {
        val answer = alert.answer
        if (answer != null) {
            Text("You chose ${answer.choice}", style = MaterialTheme.typography.labelLarge)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { choice ->
                    // Off while one is on its way, and on again if it didn't arrive.
                    OutlinedButton(
                        onClick = { onAnswer(choice) },
                        enabled = answering == null || answering.failure != null,
                    ) {
                        Text(choice)
                    }
                }
            }
            answering?.failure?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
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
