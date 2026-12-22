package org.vorkinn.devi.releases

import com.apollographql.apollo.exception.ApolloException
import com.apollographql.apollo.exception.ApolloHttpException
import java.net.HttpURLConnection
import kotlinx.coroutines.flow.Flow
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger(ReleaseServiceImpl::class.java)

/**
 * Checks each start against the project as it is on GitHub right then, as what the user saw may be a moment old.
 *
 * @param refresh has a project read again
 */
class ReleaseServiceImpl(
    private val projects: Flow<List<Project>>,
    private val jobs: Flow<Map<Long, List<Job>>>,
    private val gitHub: ReleaseClient,
    private val refresh: (repo: String) -> Unit,
) : ReleaseService {

    override fun projects(): Flow<List<Project>> = projects

    override fun jobs(): Flow<Map<Long, List<Job>>> = jobs

    override suspend fun release(repo: String, tag: String, commit: String): StartResult =
        start(repo) { repository ->
            // The runs say nothing about whether there can be a release.
            val action = repository.toProject(runs = emptyList()).release ?: return@start refused(repo)
            when {
                action is ReleaseAction.Disabled -> StartResult.Refused(action.reason)
                action !is ReleaseAction.Available || action.commit != commit ->
                    StartResult.Refused("Commits have been pushed since you looked, so check them first")
                action.next.none { it.tag == tag } -> StartResult.Refused("$tag isn't next any more, so check what is")
                else ->
                    write(repo, permission = "Contents") {
                        gitHub.publishRelease(repo, tag, commit, beta = Version.parse(tag)?.isBeta == true)
                    }
            }
        }

    override suspend fun promote(repo: String, tag: String): StartResult =
        start(repo) { repository ->
            val workflow = repository.promoteWorkflow ?: return@start refused(repo)
            val promotable = repository.toProject(gitHub.getRuns(repository)).promotion?.releases.orEmpty()
            if (promotable.none { it.tag == tag }) {
                StartResult.Refused("$tag can't be promoted, so check what can")
            } else {
                write(repo, permission = "Actions") { gitHub.startPromotion(repository, workflow, tag) }
            }
        }

    /** Whatever comes of it, the user is shown the project as it is now. */
    private suspend fun start(repo: String, action: suspend (Repository) -> StartResult): StartResult =
        try {
            gitHub.getRepository(repo)?.let { action(it) } ?: refused(repo)
        } catch (e: ApolloException) {
            log.error("Couldn't read {} to start a workflow", repo, e)
            StartResult.Refused("Couldn't read the project from GitHub")
        } finally {
            refresh(repo)
        }

    /** @param permission which one the GitHub App needs for [send] */
    private suspend fun write(repo: String, permission: String, send: suspend () -> Unit): StartResult =
        try {
            send()
            StartResult.Started
        } catch (e: ApolloException) {
            log.error("GitHub didn't start a workflow of {}", repo, e)
            StartResult.Refused(reason(e, permission))
        }

    private fun reason(e: ApolloException, permission: String): String {
        val status = (e as? ApolloHttpException)?.statusCode
        val message = e.message.orEmpty()
        return when {
            // It may have gone through all the same.
            status == null || status >= HttpURLConnection.HTTP_INTERNAL_ERROR ->
                "GitHub didn't confirm it, so check there before trying again"
            // A rate limit is a 403 too, which GitHub's own words are clear about.
            status == HttpURLConnection.HTTP_FORBIDDEN && "not accessible by" in message ->
                "GitHub didn't allow it. Devi's GitHub App needs write access to $permission."
            else -> message
        }
    }

    private fun refused(repo: String) = StartResult.Refused("$repo has no such workflow")
}
