package org.vorkinn.devi.github

import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer

fun MockServer.enqueueJson(body: String) = enqueue(
    MockResponse.Builder()
        .addHeader("Content-Type", "application/json")
        .body(body.trimIndent())
        .build()
)

fun MockServer.enqueueSearchResult(nodes: String) =
    enqueueJson("""{ "data": { "search": { "nodes": [$nodes] } } }""")

fun pullRequestJson(number: Int, isDraft: Boolean = false) = """
    {
      "__typename": "PullRequest",
      "number": $number,
      "title": "Add webhooks",
      "url": "https://github.com/nvor-labs/devi/pull/$number",
      "state": "OPEN",
      "isDraft": $isDraft,
      "author": { "__typename": "User", "login": "nvorkinn" },
      "baseRefName": "main",
      "headRefName": "feature/add-webhooks",
      "statusCheckRollup": { "state": "SUCCESS" },
      "mergeable": "MERGEABLE",
      "autoMergeRequest": null,
      "viewerCanEnableAutoMerge": true,
      "updatedAt": "2026-02-03T04:05:06Z"
    }
"""
