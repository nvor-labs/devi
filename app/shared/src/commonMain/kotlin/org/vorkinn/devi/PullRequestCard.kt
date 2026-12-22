package org.vorkinn.devi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestCheckState
import org.vorkinn.devi.github.PullRequestMergeableState
import org.vorkinn.devi.github.PullRequestState

@Composable
fun PullRequestCard(pr: PullRequest, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth()
                .attentionRow(pr.needsALook)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                "${pr.repo} #${pr.number}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
            Text(pr.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            FlowRow(
                Modifier.padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                ChecksDot(pr.statusCheckRollupState)
                if (pr.state == PullRequestState.DRAFT) Badge("Draft")
                if (pr.mergeableState == PullRequestMergeableState.CONFLICTING) AlertBadge("Conflict", severe = true)
                if (pr.autoMergeRequestEnabledAt != null) Badge("Auto-merge")
            }
        }
        RowDivider()
    }
}

/** Whether something stands in its way: a conflict, or checks which failed. */
private val PullRequest.needsALook
    get() =
        mergeableState == PullRequestMergeableState.CONFLICTING ||
            statusCheckRollupState == PullRequestCheckState.FAILURE ||
            statusCheckRollupState == PullRequestCheckState.ERROR

@Composable
private fun ChecksDot(state: PullRequestCheckState?) {
    val (color, description) =
        when (state) {
            PullRequestCheckState.SUCCESS -> GOOD_COLOR to "Checks passed"
            PullRequestCheckState.PENDING,
            PullRequestCheckState.EXPECTED -> WARNING_COLOR to "Checks pending"
            PullRequestCheckState.FAILURE,
            PullRequestCheckState.ERROR -> BAD_COLOR to "Checks failed"
            null -> NEUTRAL_COLOR to "No checks"
        }
    StatusDot(color, description)
}
