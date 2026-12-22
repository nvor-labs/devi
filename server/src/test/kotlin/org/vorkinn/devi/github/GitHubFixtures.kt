package org.vorkinn.devi.github

import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer

fun MockServer.enqueueJson(body: String) =
    enqueue(MockResponse.Builder().addHeader("Content-Type", "application/json").body(body.trimIndent()).build())

fun MockServer.enqueueSearchResult(nodes: String) = enqueueJson("""{ "data": { "search": { "nodes": [$nodes] } } }""")

fun MockServer.enqueuePullRequest(node: String) =
    enqueueJson("""{ "data": { "repository": { "pullRequest": $node } } }""")

/** The answer to asking for one pull request by its node ID, before merging it. */
fun MockServer.enqueueMergeTarget(node: String?) = enqueueJson("""{ "data": { "node": $node } }""")

fun MockServer.enqueueMutationError(mutation: String, message: String) =
    enqueueJson(
        """
        {
          "data": { "$mutation": null },
          "errors": [{ "type": "UNPROCESSABLE", "path": ["$mutation"], "message": "$message" }]
        }
    """
    )

fun MockServer.enqueueMutationSuccess(mutation: String) =
    enqueueJson("""{ "data": { "$mutation": { "pullRequest": { "__typename": "PullRequest", "id": "PR_1" } } } }""")

fun pullRequestJson(
    number: Int,
    isDraft: Boolean = false,
    title: String = "Add webhooks",
    state: String = "OPEN",
    mergeable: String = "MERGEABLE",
    mergeStateStatus: String = "CLEAN",
    checks: String? = "SUCCESS",
    autoMergeEnabled: Boolean = false,
    viewerCanEnableAutoMerge: Boolean = true,
    mergeMethods: Set<String> = setOf("SQUASH", "MERGE", "REBASE"),
) =
    """
    {
      "__typename": "PullRequest",
      "id": "PR_$number",
      "repository": {
        "nameWithOwner": "nvor-labs/devi",
        "squashMergeAllowed": ${"SQUASH" in mergeMethods},
        "mergeCommitAllowed": ${"MERGE" in mergeMethods},
        "rebaseMergeAllowed": ${"REBASE" in mergeMethods}
      },
      "number": $number,
      "title": "$title",
      "url": "https://github.com/nvor-labs/devi/pull/$number",
      "state": "$state",
      "isDraft": $isDraft,
      "author": { "__typename": "User", "login": "nvorkinn" },
      "baseRefName": "main",
      "headRefName": "feature/add-webhooks",
      "headRefOid": "0123456789abcdef0123456789abcdef01234567",
      "statusCheckRollup": ${checks?.let { """{ "state": "$it" }""" }},
      "mergeable": "$mergeable",
      "mergeStateStatus": "$mergeStateStatus",
      "autoMergeRequest": ${if (autoMergeEnabled) """{ "enabledAt": "2026-01-02T03:04:05Z" }""" else "null"},
      "viewerCanEnableAutoMerge": $viewerCanEnableAutoMerge,
      "updatedAt": "2026-02-03T04:05:06Z"
    }
"""
