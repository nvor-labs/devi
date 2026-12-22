package org.vorkinn.devi.containers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant
import org.vorkinn.devi.devices.DeviceEnvironment

class ContainerReportTest {

    private fun parse(json: String, name: String = CADDY) = parseContainer(HOST, name, DeviceEnvironment.DEV, json)

    @Test fun `reads a running container`() = assertEquals(container(), parse(containerJson()))

    @Test
    fun `reads a container which failed, without a healthcheck or Compose`() {
        val failed =
            Container(
                host = HOST,
                name = SONARR,
                environment = DeviceEnvironment.DEV,
                project = null,
                status = ContainerStatus.EXITED,
                exitCode = 3,
                health = null,
                startedAt = Instant.fromEpochSeconds(1_797_929_541, 525_898_638),
                finishedAt = Instant.fromEpochSeconds(1_797_929_541, 650_974_156),
                reportedAt = Instant.fromEpochSeconds(1_797_929_560),
            )

        assertEquals(failed, parse(FAILED_CONTAINER_JSON, name = SONARR))
    }

    @Test
    fun `reads the latest of the minutes Telegraf sends together after an outage`() {
        val older = "${statusMetric("exited", exitCode = 1, timestamp = 60)},${healthMetric("unhealthy", 60)}"
        val newer = "${statusMetric(timestamp = 120)},${healthMetric(timestamp = 120)}"

        for (metrics in listOf("$older,$newer", "$newer,$older")) {
            val container = parse("""{"metrics":[$metrics]}""")

            assertEquals(container().copy(reportedAt = Instant.fromEpochSeconds(120)), container)
        }
    }

    @Test
    fun `knows every status, and has one for the rest`() {
        val statuses =
            mapOf(
                "created" to ContainerStatus.CREATED,
                "running" to ContainerStatus.RUNNING,
                "paused" to ContainerStatus.PAUSED,
                "restarting" to ContainerStatus.RESTARTING,
                "removing" to ContainerStatus.REMOVING,
                "exited" to ContainerStatus.EXITED,
                "dead" to ContainerStatus.DEAD,
                "hibernating" to ContainerStatus.UNKNOWN,
            )

        assertEquals(ContainerStatus.entries.toSet(), statuses.values.toSet())
        assertEquals(statuses, statuses.mapValues { (word, _) -> parse(containerJson(status = word)).status })
    }

    @Test
    fun `knows every health, and has one for the rest`() {
        val healths =
            mapOf(
                "starting" to ContainerHealth.STARTING,
                "healthy" to ContainerHealth.HEALTHY,
                "unhealthy" to ContainerHealth.UNHEALTHY,
                "feverish" to ContainerHealth.UNKNOWN,
                // Docker's word for a healthcheck which is turned off.
                "none" to null,
            )

        assertEquals(healths, healths.mapValues { (word, _) -> parse(containerJson(health = word)).health })
    }

    @Test
    fun `refuses what isn't a container's state`() {
        assertFailsWith<IllegalArgumentException> { parse("not JSON") }
        assertFailsWith<IllegalArgumentException> { parse("{}") }
        assertFailsWith<IllegalArgumentException> { parse("""{"metrics":[]}""") }
        assertFailsWith<IllegalArgumentException> { parse("""{"metrics":[${healthMetric()}]}""") }
    }
}
