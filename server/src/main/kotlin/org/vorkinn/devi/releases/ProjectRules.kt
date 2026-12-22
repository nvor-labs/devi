package org.vorkinn.devi.releases

/** How many releases to choose from for a promotion. */
private const val MAX_PROMOTABLE = 5

private class Published(val version: Version, val release: Release)

/** What there is to see and do, going by the latest [runs] of the repository's release workflows. */
fun Repository.toProject(runs: List<Run>): Project {
    val takesBetas = promoteWorkflow?.takesBetas == true
    val published =
        releases
            .mapNotNull { release -> Version.parse(release.tag)?.let { Published(it, release) } }
            .sortedByDescending { it.version }
    val stable = published.filter { !it.version.isBeta }
    val unfinished = runs.filter { !it.isFinished }

    fun promotable(): List<Release> {
        val newestStable = stable.firstOrNull()?.version ?: Version.NONE
        // A beta older than that would become the latest stable release.
        val candidates = if (takesBetas) published.filter { it.version > newestStable } else stable
        val onTheirWay = unfinished.map { it.branch }
        return candidates.map { it.release }.filter { it.tag !in onTheirWay }.take(MAX_PROMOTABLE)
    }

    return Project(
        repo = repo,
        url = url,
        latest = (if (takesBetas) published else stable).firstOrNull()?.release,
        production = if (takesBetas) stable.firstOrNull()?.release?.tag else promoted(runs),
        release = releaseAction(takesBetas),
        promotion =
            promoteWorkflow?.let { workflow ->
                Promotion(
                    releases = promotable(),
                    needsApproval = workflow.file.needsApproval,
                    underWay = unfinished.of(workflow.file).maxByOrNull { it.shown.startedAt }?.shown?.title,
                )
            },
        runs = shown(runs),
    )
}

/** Null if publishing a release wouldn't start anything. */
private fun Repository.releaseAction(beta: Boolean): ReleaseAction? {
    if (workflows.none { it.startedByRelease }) return null
    // By tag and not by release: a tag is there first, and there can't be another like it.
    val latest = latestVersion(tags.keys.toList())
    return if (latest != null && tags[latest.tag] == commit) {
        ReleaseAction.Disabled("There's nothing new on $branch since ${latest.tag}")
    } else {
        ReleaseAction.Available(commit, commitTitle, nextVersions(tags.keys.toList(), beta))
    }
}

/** The version which the last promotion to pass was of, going by the title of its run. */
private fun Repository.promoted(runs: List<Run>): String? {
    val workflow = promoteWorkflow ?: return null
    val last = runs.of(workflow.file).filter { it.shown.state == RunState.PASSED }.maxByOrNull { it.shown.startedAt }
    return last?.shown?.title?.split(' ')?.firstNotNullOfOrNull(Version::parse)?.tag
}

/** Every unfinished run, and of each workflow the last which has finished, so that a failure stays to be seen. */
private fun shown(runs: List<Run>): List<WorkflowRun> {
    val (finished, unfinished) = runs.map { it.file to it.shown }.partition { (_, run) -> run.finishedAt != null }
    val last = finished.groupBy({ it.first }, { it.second }).values.map { of -> of.maxBy { it.startedAt } }
    return (unfinished.map { it.second } + last).sortedByDescending { it.startedAt }
}

private fun List<Run>.of(workflow: WorkflowFile) = filter { it.file == workflow.file }
