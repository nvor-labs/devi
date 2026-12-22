package org.vorkinn.devi.github

import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer

fun MockServer.enqueueJson(body: String) =
    enqueue(MockResponse.Builder().addHeader("Content-Type", "application/json").body(body.trimIndent()).build())

fun MockServer.enqueueSearchResult(nodes: String) = enqueueJson("""{ "data": { "search": { "nodes": [$nodes] } } }""")

fun MockServer.enqueuePullRequest(node: String) =
    enqueueJson("""{ "data": { "repository": { "pullRequest": $node } } }""")

fun pullRequestJson(
    number: Int,
    isDraft: Boolean = false,
    title: String = "Add webhooks",
    state: String = "OPEN",
    mergeable: String = "MERGEABLE",
    mergeStateStatus: String = "CLEAN",
) =
    """
    {
      "__typename": "PullRequest",
      "id": "PR_$number",
      "repository": { "nameWithOwner": "nvor-labs/devi" },
      "number": $number,
      "title": "$title",
      "url": "https://github.com/nvor-labs/devi/pull/$number",
      "state": "$state",
      "isDraft": $isDraft,
      "author": { "__typename": "User", "login": "nvorkinn" },
      "baseRefName": "main",
      "headRefName": "feature/add-webhooks",
      "headRefOid": "0123456789abcdef0123456789abcdef01234567",
      "statusCheckRollup": { "state": "SUCCESS" },
      "mergeable": "$mergeable",
      "mergeStateStatus": "$mergeStateStatus",
      "autoMergeRequest": null,
      "viewerCanEnableAutoMerge": true,
      "updatedAt": "2026-02-03T04:05:06Z"
    }
"""
