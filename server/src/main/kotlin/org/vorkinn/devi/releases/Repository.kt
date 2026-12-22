package org.vorkinn.devi.releases

/** A repository with release workflows, as GitHub has it. */
class Repository(
    /** Its owner and name, such as `nvor-labs/devi`. */
    val repo: String,
    val url: String,
    /** The default branch. */
    val branch: String,
    /** The commit at its head. */
    val commit: String,
    val commitTitle: String,
    /** Only those whose runs are releases. */
    val workflows: List<WorkflowFile>,
    /** The latest tags, versions or not, and the commit of each. */
    val tags: Map<String, String>,
    /** The latest which are published, versions or not. */
    val releases: List<Release>,
) {
    val promoteWorkflow = workflows.promoteWorkflow()
}

/** A run of the workflow in [file]. */
class Run(
    val file: String,
    /** The tag which started it, or null if something else did. */
    val tag: String?,
    /** What it runs on, and whose workflow file it goes by. */
    val commit: String,
    val shown: WorkflowRun,
) {
    val isFinished
        get() = shown.finishedAt != null
}
