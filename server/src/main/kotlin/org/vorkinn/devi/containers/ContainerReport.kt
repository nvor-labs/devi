package org.vorkinn.devi.containers

import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.devices.RetainedItems

private const val HOST_LEVEL = 2
private const val NAME_LEVEL = 4

@OptIn(ExperimentalSerializationApi::class)
private val reportJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/** What Telegraf's Docker input, in its JSON format, says of a container. */
@Serializable private class Report(val metrics: List<Metric>)

@Serializable
private class Metric(
    val name: String,
    val tags: Tags,
    val fields: Fields,
    /** In seconds. */
    val timestamp: Long,
)

@Serializable
private class Tags(
    @SerialName("container_status") val status: String,
    @SerialName("com.docker.compose.project") val project: String?,
)

/** Those of `docker_container_status` or of `docker_container_health`. The times are in nanoseconds. */
@Serializable
private class Fields(
    @SerialName("exitcode") val exitCode: Int?,
    @SerialName("started_at") val startedAt: Long?,
    @SerialName("finished_at") val finishedAt: Long?,
    @SerialName("health_status") val health: String?,
)

/**
 * The [environment]'s part of [containers], which Telegraf publishes to its broker each minute.
 *
 * @param onUpdate told of each report of a container which isn't older than the last
 */
fun retainedContainers(
    environment: DeviceEnvironment,
    containers: MutableStateFlow<List<Container>>,
    onUpdate: (Container) -> Unit = {},
) =
    RetainedItems(
        topics = "v1/hosts/+/containers/+",
        items = containers,
        topicOf = { if (it.environment == environment) "v1/hosts/${it.host}/containers/${it.name}" else null },
        reportedAt = { it.reportedAt },
        parse = { levels, json -> parseContainer(levels[HOST_LEVEL], levels[NAME_LEVEL], environment, json) },
        onUpdate = onUpdate,
    )

/**
 * The container [name] on [host], from what Telegraf publishes of it.
 *
 * @throws IllegalArgumentException if [json] isn't that
 */
fun parseContainer(host: String, name: String, environment: DeviceEnvironment, json: String): Container {
    // Usually one of each, but after an outage Telegraf sends all the minutes it has saved up.
    val metrics = reportJson.decodeFromString<Report>(json).metrics.sortedBy { it.timestamp }
    val state = requireNotNull(metrics.findLast { it.name == "docker_container_status" }) { "No status of $name" }
    val health = metrics.findLast { it.name == "docker_container_health" }
    return Container(
        host = host,
        name = name,
        environment = environment,
        project = state.tags.project,
        status = state.tags.status.toContainerStatus(),
        exitCode = requireNotNull(state.fields.exitCode) { "No exit code of $name" },
        health = health?.fields?.health?.toContainerHealth(),
        startedAt = state.fields.startedAt?.let { Instant.fromEpochSeconds(0, it) },
        finishedAt = state.fields.finishedAt?.let { Instant.fromEpochSeconds(0, it) },
        reportedAt = Instant.fromEpochSeconds(state.timestamp),
    )
}

private fun String.toContainerStatus() =
    when (this) {
        "created" -> ContainerStatus.CREATED
        "running" -> ContainerStatus.RUNNING
        "paused" -> ContainerStatus.PAUSED
        "restarting" -> ContainerStatus.RESTARTING
        "removing" -> ContainerStatus.REMOVING
        "exited" -> ContainerStatus.EXITED
        "dead" -> ContainerStatus.DEAD
        else -> ContainerStatus.UNKNOWN
    }

private fun String.toContainerHealth() =
    when (this) {
        "none" -> null // The healthcheck is turned off.
        "starting" -> ContainerHealth.STARTING
        "healthy" -> ContainerHealth.HEALTHY
        "unhealthy" -> ContainerHealth.UNHEALTHY
        else -> ContainerHealth.UNKNOWN
    }
