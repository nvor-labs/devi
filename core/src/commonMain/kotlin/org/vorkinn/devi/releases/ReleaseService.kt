package org.vorkinn.devi.releases

import kotlinx.coroutines.flow.Flow
import kotlinx.rpc.annotations.Rpc

@Rpc
interface ReleaseService {
    /** The projects with release workflows, as they are now and then on each change. */
    fun projects(): Flow<List<Project>>

    /**
     * The jobs of the [Project.runs], by the [WorkflowRun.id], as they are now and then on each change. A run whose
     * jobs couldn't be read is left out. They aren't a part of the run, as apps from before there were any couldn't
     * read that.
     */
    fun jobs(): Flow<Map<Long, List<Job>>>

    /**
     * Publishes a release of [commit] on GitHub, whose tag starts the project's release workflow.
     *
     * @param repo the [Project.repo]
     * @param tag the [NextVersion.tag] the user picked. Nothing is done if it's no longer one of the project's next
     *   versions, as when there has been another release since.
     * @param commit the [ReleaseAction.Available.commit] the user was looking at, so that commits pushed since are
     *   never released unseen
     */
    suspend fun release(repo: String, tag: String, commit: String): StartResult

    /**
     * Starts the project's Promote workflow, which may then wait for someone to approve it on GitHub.
     *
     * @param repo the [Project.repo]
     * @param tag the [Release.tag] of one of the project's [Promotion.releases]
     */
    suspend fun promote(repo: String, tag: String): StartResult
}
