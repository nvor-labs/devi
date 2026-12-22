package org.vorkinn.devi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import devi.app.shared.generated.resources.Res
import devi.app.shared.generated.resources.ic_arrow_back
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

// The colours of the checks dot on the list's cards.
private val PASSED = Color(0xFF2DA44E)
private val FAILED = Color(0xFFCF222E)
private val RUNNING = Color(0xFFD4A72C)
private val SKIPPED = Color(0xFF8C959F)

/**
 * One pull request.
 *
 * @param pullRequest null until anything is known about it
 * @param detail null until it has been fetched
 * @param failed whether the last fetch failed
 * @param bottomBar actions on the pull request
 */
@OptIn(ExperimentalMaterial3Api::class)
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
            TopAppBar(
                title = { pullRequest?.let { Text("${it.repo} #${it.number}") } },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(painterResource(Res.drawable.ic_arrow_back), "Back") }
                },
            )
        },
        bottomBar = {
            val sides = WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
            Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(sides))) { bottomBar() }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            pullRequest?.let { Summary(it, detail) }
            when {
                detail != null -> {
                    if (failed) {
                        Text("Couldn't refresh, so this may be out of date", color = MaterialTheme.colorScheme.error)
                    }
                    ChecksAndDescription(detail)
                }
                failed -> {
                    Text("Couldn't load the pull request")
                    Button(onClick = onRetry) { Text("Try again") }
                }
                else -> CircularProgressIndicator(Modifier.semantics { contentDescription = "Loading" })
            }
        }
    }
}

@Composable
private fun ColumnScope.Summary(pullRequest: PullRequest, detail: PullRequestDetail?) {
    Text(pullRequest.title, style = MaterialTheme.typography.titleLarge)
    Text(pullRequest.author?.let { "by $it" } ?: "Unknown author")
    Text("${pullRequest.headRefName} → ${pullRequest.baseRefName}")
    detail?.let {
        val files = if (it.changedFiles == 1) "file" else "files"
        Text("+${it.additions} −${it.deletions}, ${it.changedFiles} $files")
    }
    Text(pullRequest.statusLine(), style = MaterialTheme.typography.titleMedium)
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
    HorizontalDivider()
    if (detail.checks.isEmpty()) Text("No checks")
    detail.checks.forEach { CheckRow(it) }
    HorizontalDivider()
    Text(detail.body.ifBlank { "No description" })
}

@Composable
private fun CheckRow(check: PullRequestCheck, modifier: Modifier = Modifier) {
    val browser = LocalUriHandler.current
    val url = check.url
    val tap =
        if (url == null) Modifier.semantics(mergeDescendants = true) {} else Modifier.clickable { browser.openUri(url) }
    Row(
        modifier.fillMaxWidth().then(tap).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckStatusIcon(check.status)
        Text(check.name)
    }
}

@Composable
private fun CheckStatusIcon(status: PullRequestCheckStatus, modifier: Modifier = Modifier) {
    val (icon, description, tint) =
        when (status) {
            PullRequestCheckStatus.PENDING -> Triple(Res.drawable.ic_check_pending, "Running", RUNNING)
            PullRequestCheckStatus.SUCCESS -> Triple(Res.drawable.ic_check_passed, "Passed", PASSED)
            PullRequestCheckStatus.FAILURE -> Triple(Res.drawable.ic_check_failed, "Failed", FAILED)
            PullRequestCheckStatus.NEUTRAL -> Triple(Res.drawable.ic_check_neutral, "Skipped", SKIPPED)
        }
    Icon(painterResource(icon), description, modifier, tint)
}
