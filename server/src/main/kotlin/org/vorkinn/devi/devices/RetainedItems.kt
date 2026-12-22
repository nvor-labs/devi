package org.vorkinn.devi.devices

import com.hivemq.client.mqtt.datatypes.MqttTopic
import com.hivemq.client.mqtt.datatypes.MqttTopicFilter
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * One environment's part of [items]. Its broker retains a message for each of them, on a topic of the item's own. The
 * other environments' items in there are left alone.
 *
 * @param topics those topics, with wildcards
 * @param topicOf the topic of an item, or null if it's another environment's
 * @param reportedAt how old what is known of an item is
 * @param parse the item in a message on the topic with these levels. It throws an [IllegalArgumentException] if it
 *   can't read the message.
 * @param onUpdate told of each item which [update] takes in
 */
class RetainedItems<T : Any>(
    topics: String,
    private val items: MutableStateFlow<List<T>>,
    private val topicOf: (T) -> String?,
    private val reportedAt: (T) -> Instant,
    private val parse: (levels: List<String>, message: String) -> T,
    private val onUpdate: (T) -> Unit = {},
) {
    val topics: MqttTopicFilter = MqttTopicFilter.of(topics)

    /**
     * Takes in what the broker now has on [topic], unless it's older than what is known.
     *
     * @throws IllegalArgumentException if [message] can't be read, in which case whatever is known of the item stays
     */
    fun update(topic: MqttTopic, message: String) {
        val item = parse(topic.levels, message)
        var outdated = false
        items.update { all ->
            val known = all.find { topicOf(it) == topic.toString() }
            outdated = known != null && reportedAt(item) < reportedAt(known)
            when {
                known == null -> all + item
                outdated -> all
                else -> all.map { if (it === known) item else it }
            }
        }
        if (!outdated) onUpdate(item)
    }

    fun remove(topic: MqttTopic) = items.update { all -> all.filter { topicOf(it) != topic.toString() } }

    /** Drops the environment's items which aren't on any of [topics]. */
    fun keepOnly(topics: Set<MqttTopic>) {
        val names = topics.map { it.toString() }.toSet()
        items.update { all -> all.filter { item -> topicOf(item).let { it == null || it in names } } }
    }
}
