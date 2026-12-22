package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import devi.app.shared.generated.resources.Res
import devi.app.shared.generated.resources.ic_arrow_back
import kotlin.time.Clock
import org.jetbrains.compose.resources.painterResource
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.notifications.SentNotification
import org.vorkinn.devi.notifications.Subject

/**
 * The latest notifications, whatever they're about.
 *
 * @param alerts newest first, or null until the first list arrives
 * @param onOpen told what the one that was tapped is about
 * @param answering what the user has answered the alert with this ID, if they have here
 * @param onAnswer told which choice of an alert was tapped
 * @param notice what to say above the alerts: why an answer to one which isn't among them wasn't taken
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsScreen(
    alerts: List<SentNotification>?,
    onOpen: (Subject) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.System,
    answering: (id: String) -> Answering? = { null },
    onAnswer: (SentNotification, choice: String) -> Unit = { _, _ -> },
    notice: String? = null,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Alerts") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(painterResource(Res.drawable.ic_arrow_back), "Back") }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (alerts == null) {
                CircularProgressIndicator(Modifier.padding(16.dp).semantics { contentDescription = "Loading" })
            } else {
                AlertCards(alerts, onOpen, clock, answering, onAnswer, notice)
            }
        }
    }
}

@Composable
private fun AlertCards(
    alerts: List<SentNotification>,
    onOpen: (Subject) -> Unit,
    clock: Clock,
    answering: (id: String) -> Answering?,
    onAnswer: (SentNotification, choice: String) -> Unit,
    notice: String?,
    modifier: Modifier = Modifier,
) {
    val now by rememberNow(clock)
    LazyColumn(
        modifier.fillMaxSize(),
        rememberListStateAtTop(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (notice != null) {
            item(key = "notice") { Text(notice, color = MaterialTheme.colorScheme.error) }
        }
        if (alerts.isEmpty()) {
            item { EmptyNote("No alerts yet", "What Devi and other apps notify you of shows up here.") }
        }
        items(alerts, key = { it.id }) { alert ->
            AlertCard(
                alert,
                now,
                onClick = { onOpen(alert.notification.subject) },
                answering = answering(alert.id),
                onAnswer = { onAnswer(alert, it) },
            )
        }
    }
}

/**
 * The [AlertsScreen] at [place]. Tapping an alert opens its pull request here if it's still open, and otherwise in the
 * browser, where a link opens too. A container's opens the Containers tab.
 */
@Composable
internal fun OpenAlerts(alerts: List<SentNotification>?, prs: List<PullRequest>?, place: Place, answers: Answers) {
    val browser = LocalUriHandler.current
    AlertsScreen(
        alerts,
        onOpen = { subject ->
            when (subject) {
                is Subject.PullRequest -> {
                    val listed = prs?.find { it.url == subject.url }
                    if (listed != null) place.openPrId = listed.id else browser.openUri(subject.url)
                }
                is Subject.Container -> place.show(Destination.Containers(subject.environment))
                is Subject.Sender -> subject.link?.let { browser.openUri(it) }
            }
        },
        onBack = place::back,
        answering = { answers[it] },
        onAnswer = { alert, choice -> answers.give(alert.id, choice) },
        // Only once the list is here, as until then every answer is to one without a card.
        notice = alerts?.let { shown -> answers.failureApartFrom(shown.mapTo(mutableSetOf()) { it.id }) },
    )
}
