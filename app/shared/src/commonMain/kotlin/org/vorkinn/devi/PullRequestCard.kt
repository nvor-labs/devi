package org.vorkinn.devi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestCheckState
import org.vorkinn.devi.github.PullRequestMergeableState
import org.vorkinn.devi.github.PullRequestState

private val PASSED_COLOR = Color(0xFF2DA44E)
private val PENDING_COLOR = Color(0xFFD4A72C)
private val FAILED_COLOR = Color(0xFFCF222E)
private val NO_CHECKS_COLOR = Color(0xFF8C959F)

@Composable
fun PullRequestCard(pr: PullRequest, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(onClick, modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "${pr.repo} #${pr.number}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
            Text(pr.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ChecksDot(pr.statusCheckRollupState)
                if (pr.state == PullRequestState.DRAFT) Badge("Draft")
                if (pr.mergeableState == PullRequestMergeableState.CONFLICTING) Badge("Conflict")
                if (pr.autoMergeRequestEnabledAt != null) Badge("Auto-merge")
            }
        }
    }
}

@Composable
private fun ChecksDot(state: PullRequestCheckState?) {
    val (color, description) =
        when (state) {
            PullRequestCheckState.SUCCESS -> PASSED_COLOR to "Checks passed"
            PullRequestCheckState.PENDING,
            PullRequestCheckState.EXPECTED -> PENDING_COLOR to "Checks pending"
            PullRequestCheckState.FAILURE,
            PullRequestCheckState.ERROR -> FAILED_COLOR to "Checks failed"
            null -> NO_CHECKS_COLOR to "No checks"
        }
    Box(Modifier.size(10.dp).background(color, CircleShape).semantics { contentDescription = description })
}

@Composable
private fun Badge(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium)
}
