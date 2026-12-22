package org.vorkinn.devi.containers

import kotlin.time.Instant
import org.vorkinn.devi.devices.DeviceEnvironment

const val HOST = "nikolai-server"
const val CADDY = "caddy"
const val SONARR = "sonarr"

/** What Telegraf publishes of a running container with a healthcheck, as `telegraf:1.36-alpine` wrote it. */
fun containerJson(status: String = "running", health: String = "healthy") =
    """{"metrics":[${statusMetric(status)},${healthMetric(health)}]}""" + "\n"

fun statusMetric(status: String = "running", exitCode: Int = 0, timestamp: Long = 1_797_929_562) =
    """{"fields":{"container_id":"0d369e9dfe15","exitcode":$exitCode,"oomkilled":false,"pid":1490,""" +
        """"restart_count":0,"started_at":1797929540685746555,"uptime_ns":21399201891},""" +
        """"name":"docker_container_status",${tags(status)},"timestamp":$timestamp}"""

fun healthMetric(health: String = "healthy", timestamp: Long = 1_797_929_562) =
    """{"fields":{"failing_streak":0,"health_status":"$health"},"name":"docker_container_health",""" +
        """${tags("running")},"timestamp":$timestamp}"""

private fun tags(status: String) =
    """"tags":{"com.docker.compose.project":"home-stack","com.docker.compose.service":"caddy",""" +
        """"container_image":"caddy","container_name":"caddy","container_status":"$status",""" +
        """"container_version":"2.10","engine_host":"nikolai-server","server_version":"29.10.1"}"""

/** What Telegraf publishes of a container which failed, has no healthcheck and wasn't started by Compose. */
const val FAILED_CONTAINER_JSON =
    """{"metrics":[{"fields":{"container_id":"3f330e6230b0","exitcode":3,"finished_at":1797929541650974156,""" +
        """"oomkilled":false,"pid":0,"restart_count":0,"started_at":1797929541525898638,"uptime_ns":125075518},""" +
        """"name":"docker_container_status","tags":{"container_image":"alpine","container_name":"sonarr",""" +
        """"container_status":"exited","container_version":"3.22","engine_host":"nikolai-server",""" +
        """"server_version":"29.10.1"},"timestamp":1797929560}]}"""

/** The container [containerJson] describes. */
fun container(name: String = CADDY, environment: DeviceEnvironment = DeviceEnvironment.DEV) =
    Container(
        host = HOST,
        name = name,
        environment = environment,
        project = "home-stack",
        status = ContainerStatus.RUNNING,
        exitCode = 0,
        health = ContainerHealth.HEALTHY,
        startedAt = Instant.fromEpochSeconds(1_797_929_540, 685_746_555),
        finishedAt = null,
        reportedAt = Instant.fromEpochSeconds(1_797_929_562),
    )
