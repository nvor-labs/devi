package org.vorkinn.devi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import devi.app.shared.generated.resources.Res
import devi.app.shared.generated.resources.ic_check_failed
import devi.app.shared.generated.resources.ic_check_neutral
import devi.app.shared.generated.resources.ic_check_passed
import devi.app.shared.generated.resources.ic_check_pending
import org.jetbrains.compose.resources.painterResource
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestCheck
import org.vorkinn.devi.github.PullRequestCheckStatus
import org.vorkinn.devi.github.PullRequestDetail
import org.vorkinn.devi.github.PullRequestMergeStateStatus
import org.vorkinn.devi.github.PullRequestState

/**
 * One pull request.
 *
 * @param pullRequest null until anything is known about it
 * @param detail null until it has been fetched
 * @param failed whether the last fetch failed
 * @param bottomBar actions on the pull request, which has no place for them until it is known
 */
@Composable
fun PullRequestDetailScreen(
    pullRequest: PullRequest?,
    detail: PullRequestDetail?,
    failed: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            DeviTopAppBar(
                title = {
                    pullRequest?.let {
                        val type = MaterialTheme.typography
                        Text(
                            "${it.repo} #${it.number}",
                            // Smaller rather than cut off, and cut off at the start if it must be: the number,
                            // which is shown nowhere else, is at the end.
                            autoSize = TextAutoSize.StepBased(type.bodyMedium.fontSize, type.titleLarge.fontSize),
                            maxLines = 1,
                            overflow = TextOverflow.StartEllipsis,
                        )
                    }
                },
                navigationIcon = { BackButton(onBack) },
            )
        },
        // Without a pull request there is nothing to act on, and the bar would be an empty band.
        bottomBar = { if (pullRequest != null) ActionBar(bottomBar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            pullRequest?.let { Summary(it, detail) }
            when {
                detail != null -> {
                    if (failed) Note("Couldn't refresh, so this may be out of date", MaterialTheme.colorScheme.error)
                    ChecksAndDescription(detail)
                }
                failed -> LoadFailure(onRetry)
                else ->
                    // Only as high as itself, as what scrolls has no height to be in the middle of.
                    Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.semantics { contentDescription = "Loading" })
                    }
            }
        }
    }
}

/** Holds [actions] below what scrolls, on the colour of the bars and clear of the phone's own bar. */
@Composable
private fun ActionBar(actions: @Composable () -> Unit) {
    val sides = WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            RowDivider()
            Box(
                Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(sides))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                actions()
            }
        }
    }
}

@Composable
private fun ColumnScope.Summary(pullRequest: PullRequest, detail: PullRequestDetail?) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(pullRequest.title, style = MaterialTheme.typography.titleLarge)
        Text(
            pullRequest.author?.let { "by $it" } ?: "Unknown author",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Badge("${pullRequest.headRefName} → ${pullRequest.baseRefName}")
            detail?.let {
                val files = if (it.changedFiles == 1) "file" else "files"
                Badge("+${it.additions} −${it.deletions}, ${it.changedFiles} $files")
            }
        }
        Text(pullRequest.statusLine(), style = MaterialTheme.typography.titleMedium)
    }
    RowDivider()
}

private fun PullRequest.statusLine() =
    when (state) {
        PullRequestState.MERGED -> "Merged"
        PullRequestState.CLOSED -> "Closed without merging"
        PullRequestState.DRAFT -> PullRequestMergeStateStatus.DRAFT.inWords()
        PullRequestState.OPEN -> mergeStateStatus.inWords()
    }

private fun PullRequestMergeStateStatus.inWords() =
    when (this) {
        PullRequestMergeStateStatus.BEHIND -> "Behind the base branch"
        PullRequestMergeStateStatus.BLOCKED -> "Blocked from merging"
        PullRequestMergeStateStatus.CLEAN -> "Ready to merge"
        PullRequestMergeStateStatus.DIRTY -> "Has conflicts"
        PullRequestMergeStateStatus.DRAFT -> "Draft, not ready to merge"
        PullRequestMergeStateStatus.HAS_HOOKS -> "Ready to merge, with hooks to run"
        PullRequestMergeStateStatus.UNKNOWN -> "Checking whether it can be merged"
        PullRequestMergeStateStatus.UNSTABLE -> "Can be merged, but not all checks have passed"
    }

@Composable
private fun ColumnScope.ChecksAndDescription(detail: PullRequestDetail) {
    SectionTitle("Checks")
    if (detail.checks.isEmpty()) Note("No checks")
    detail.checks.forEach { CheckRow(it) }
    SectionTitle("Description")
    if (detail.body.isBlank()) {
        Note("No description")
    } else {
        PullRequestDescription(detail.body, Modifier.padding(16.dp))
    }
}

/** A row which says why none follow it, or what is wrong with those that do. */
@Composable
private fun Note(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text,
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            color = color,
            style = MaterialTheme.typography.bodyMedium,
        )
        RowDivider()
    }
}

@Composable
private fun LoadFailure(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Couldn't load the pull request")
        Button(onClick = onRetry, shape = MaterialTheme.shapes.medium) { Text("Try again") }
    }
}

@Composable
private fun CheckRow(check: PullRequestCheck, modifier: Modifier = Modifier) {
    val browser = LocalUriHandler.current
    val url = check.url
    val tap =
        if (url == null) Modifier.semantics(mergeDescendants = true) {} else Modifier.clickable { browser.openUri(url) }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().then(tap).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CheckStatusIcon(check.status)
            Text(check.name, style = MaterialTheme.typography.bodyMedium)
        }
        RowDivider()
    }
}

@Composable
private fun CheckStatusIcon(status: PullRequestCheckStatus, modifier: Modifier = Modifier) {
    val (icon, description, tint) =
        when (status) {
            PullRequestCheckStatus.PENDING -> Triple(Res.drawable.ic_check_pending, "Running", WARNING_COLOR)
            PullRequestCheckStatus.SUCCESS -> Triple(Res.drawable.ic_check_passed, "Passed", GOOD_COLOR)
            PullRequestCheckStatus.FAILURE -> Triple(Res.drawable.ic_check_failed, "Failed", BAD_COLOR)
            PullRequestCheckStatus.NEUTRAL -> Triple(Res.drawable.ic_check_neutral, "Skipped", NEUTRAL_COLOR)
        }
    Icon(painterResource(icon), description, modifier, tint)
}
