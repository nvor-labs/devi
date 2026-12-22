package org.vorkinn.devi

import kotlin.time.Instant
import org.vorkinn.devi.releases.RunState
import org.vorkinn.devi.releases.WorkflowRun

/** The workflow, with what the run is of unless that begins with the workflow's name anyway. */
internal val WorkflowRun.name: String
    get() {
        val beyondWorkflow = title.removePrefix(workflow)
        return when {
            title.isBlank() -> workflow
            beyondWorkflow != title && beyondWorkflow.firstOrNull()?.isLetterOrDigit() != true -> title
            // A version follows on from the workflow's name, and a sentence doesn't.
            ' ' in title -> "$workflow: $title"
            else -> "$workflow $title"
        }
    }

/** When it finished, or when it started if it hasn't. */
internal fun WorkflowRun.age(now: Instant) = (finishedAt ?: startedAt).age(now)

internal fun RunState.inWords() =
    when (this) {
        RunState.QUEUED -> "Queued"
        RunState.RUNNING -> "Running"
        RunState.WAITING_FOR_APPROVAL -> "Waiting for approval"
        RunState.PASSED -> "Passed"
        RunState.FAILED -> "Failed"
        RunState.CANCELLED -> "Cancelled"
        RunState.SKIPPED -> "Skipped"
    }
