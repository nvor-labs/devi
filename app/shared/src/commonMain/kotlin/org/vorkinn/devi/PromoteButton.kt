package org.vorkinn.devi

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlin.time.Instant
import org.vorkinn.devi.releases.Project
import org.vorkinn.devi.releases.Promotion

/**
 * Offers to promote one of the releases in [promotion], and asks the user which one before doing so.
 *
 * @param showNotes false where the [promotionNotes] are shown elsewhere
 */
@Composable
fun PromoteButton(
    project: Project,
    promotion: Promotion,
    now: Instant,
    starts: Starts,
    modifier: Modifier = Modifier,
    showNotes: Boolean = true,
) {
    // What there was to promote when the button was pressed, which the list may have moved on from since.
    var asked by remember(project.repo) { mutableStateOf<Promotion?>(null) }

    StartButton(
        "Promote",
        sending = starts.lastPromotion(project)?.sending == true,
        notes = promotionNotes(project, promotion, starts),
        onClick = { asked = promotion },
        modifier,
        showNotes = showNotes,
    )

    asked?.let { confirming ->
        ConfirmPromotionDialog(
            project,
            confirming,
            now,
            onConfirm = { tag ->
                asked = null
                starts.promote(project, tag)
            },
            onDismiss = { asked = null },
        )
    }
}

/** What there is to say about promoting [project], which [PromoteButton] shows unless it's told not to. */
internal fun promotionNotes(project: Project, promotion: Promotion, starts: Starts): StartNotes {
    val last = starts.lastPromotion(project)
    return startNotes(
        last,
        started = last?.takeIf { it.awaitsRun(project.runs) }?.let { "Started promoting ${it.tag}" },
        disabledReason = if (promotion.releases.isEmpty()) "There's nothing to promote yet" else null,
    )
}

@Composable
private fun ConfirmPromotionDialog(
    project: Project,
    promotion: Promotion,
    now: Instant,
    onConfirm: (tag: String) -> Unit,
    onDismiss: () -> Unit,
) {
    StartDialog(
        "Promote",
        options =
            promotion.releases.map {
                val inProduction = "In production".takeIf { _ -> it.tag == project.production }
                VersionOption(it.tag, listOfNotNull(it.publishedAt.age(now), inProduction).joinToString(" · "))
            },
        preselected = promotion.releases.first().tag,
        onConfirm,
        onDismiss,
    ) {
        Text(project.repo)
        promotion.underWay?.let {
            Text("$it hasn't finished yet. This one waits until it has.", color = MaterialTheme.colorScheme.error)
        }
        Text(
            if (promotion.needsApproval) {
                "GitHub asks for approval before it deploys to production."
            } else {
                "It goes straight to production, and nothing asks again after this."
            }
        )
    }
}
