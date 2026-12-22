package org.vorkinn.devi.releases

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkflowFileTest {

    @Test
    fun `a comment line marks a release workflow`() {
        assertTrue(parseWorkflowFile("release.yml", TAG_RELEASE).marked)
        assertTrue(parseWorkflowFile("release.yml", "name: Release\n  #dashboard:release  \non: push").marked)
        assertFalse(parseWorkflowFile("release.yml", "name: Release\non: push").marked)
        assertFalse(parseWorkflowFile("release.yml", "name: Release # dashboard: release\non: push").marked)
        assertFalse(parseWorkflowFile("release.yml", "# Not a dashboard: release\non: push").marked)
    }

    @Test
    fun `a workflow is called by its name, or else its file's`() {
        assertEquals("Promote", parseWorkflowFile("promote.yml", PROMOTE).name)
        assertEquals("promote.yml", parseWorkflowFile("promote.yml", "on: push").name)
    }

    @Test
    fun `a pushed tag or a published release starts a release workflow`() {
        assertTrue(parseWorkflowFile("release.yml", TAG_RELEASE).startedByRelease)
        assertTrue(parseWorkflowFile("release.yml", BUMP_RELEASE).startedByRelease)
        assertTrue(parseWorkflowFile("release.yml", "on:\n  release:\n    types: [ published ]").startedByRelease)
        assertTrue(parseWorkflowFile("release.yml", "on:\n  release:").startedByRelease)
        assertTrue(parseWorkflowFile("release.yml", "on: [ release, workflow_dispatch ]").startedByRelease)
        assertTrue(parseWorkflowFile("release.yml", "on: release").startedByRelease)
    }

    @Test
    fun `a push to a branch doesn't`() {
        assertFalse(parseWorkflowFile("deploy.yml", DEPLOY).startedByRelease)
        assertFalse(parseWorkflowFile("deploy.yml", "on: push").startedByRelease)
        assertFalse(parseWorkflowFile("promote.yml", PROMOTE).startedByRelease)
    }

    @Test
    fun `reads the inputs of a run by hand`() {
        assertEquals(setOf("tag"), parseWorkflowFile("promote.yml", PROMOTE).inputs)
        assertEquals(setOf("beta"), parseWorkflowFile("promote.yml", BETA_PROMOTE).inputs)
        assertEquals(setOf("bump"), parseWorkflowFile("release.yml", BUMP_RELEASE).inputs)
        assertEquals(emptySet(), parseWorkflowFile("deploy.yml", DEPLOY).inputs)
        assertEquals(emptySet(), parseWorkflowFile("release.yml", TAG_RELEASE).inputs)
    }

    @Test
    fun `an environment named approve asks for approval`() {
        assertTrue(parseWorkflowFile("promote.yml", PROMOTE).needsApproval)
        val named = PROMOTE.replace("environment: approve-prod", "environment: { name: approve-prod }")
        assertTrue(parseWorkflowFile("promote.yml", named).needsApproval)
        assertFalse(parseWorkflowFile("promote.yml", BETA_PROMOTE).needsApproval)
        assertFalse(parseWorkflowFile("deploy.yml", DEPLOY).needsApproval)
    }

    @Test
    fun `a file which isn't a workflow says nothing but its mark`() {
        listOf("# dashboard: release\non: [", "# dashboard: release\njust text", "# dashboard: release\n- a").forEach {
            val file = parseWorkflowFile("broken.yml", it)

            assertTrue(file.marked)
            assertEquals("broken.yml", file.name)
            assertEquals(emptySet(), file.inputs)
            assertFalse(file.startedByRelease)
        }
    }

    @Test
    fun `once a file is marked, only marked ones count`() =
        assertReleases(listOf("Release"), "Release" to TAG_RELEASE, "Deploy docs" to "name: Deploy docs\non: push")

    @Test
    fun `without marks, the names tell`() =
        assertReleases(
            listOf("Release", "promote it", "Deploy"),
            "a" to "name: Release\non: push",
            "b" to "name: promote it\non: push",
            "c" to "name: CI\non: push",
            "d" to "name: Deploy\non: push",
        )

    @Test
    fun `the promotion is the one in promote_yml, by the input it takes`() {
        assertEquals("tag", promotion(PROMOTE)?.input)
        assertFalse(promotion(PROMOTE)!!.takesBetas)
        assertEquals("beta", promotion(BETA_PROMOTE)?.input)
        assertTrue(promotion(BETA_PROMOTE)!!.takesBetas)
    }

    @Test
    fun `without an input for the version there's no promotion`() {
        assertNull(promotion("# dashboard: release\non: workflow_dispatch"))
        assertNull(listOf(parseWorkflowFile("release.yml", PROMOTE)).promoteWorkflow())
    }

    private fun promotion(text: String) = listOf(parseWorkflowFile("promote.yml", text)).promoteWorkflow()

    private fun assertReleases(expected: List<String>, vararg files: Pair<String, String>) =
        assertEquals(
            expected,
            files.map { (path, text) -> parseWorkflowFile(path, text) }.releaseWorkflows().map { it.name },
        )
}
