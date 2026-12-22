package org.vorkinn.devi

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import org.json.JSONArray
import org.json.JSONException

/**
 * What a notification is about.
 *
 * @param channel the ID and the name of the channel it's on
 * @param tag of its own, so that newer news about the same replaces the older
 * @param open what tapping it starts
 */
private class Subject(val channel: Pair<String, String>, val tag: String, val open: Intent)

/** Takes a data message from the server: a notification to show, or what one to take down is about. */
internal fun onMessage(context: Context, data: Map<String, String>) {
    if (data["dismissed"] == null) return showNotification(context, data)
    val subject = subject(context, data) ?: return
    context.getSystemService(NotificationManager::class.java).cancel(subject.tag, 0)
}

/** Shows a data message from the server: its title, its text, and what it's about to open when tapped. */
internal fun showNotification(context: Context, data: Map<String, String>) {
    val title = data["title"]
    val body = data["body"]
    val subject = subject(context, data)
    if (title == null || body == null || subject == null) return

    val (channel, channelName) = subject.channel
    val manager = context.getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        manager.createNotificationChannel(
            NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_HIGH)
        )
    }
    val open =
        PendingIntent.getActivity(
            context,
            subject.tag.hashCode(),
            subject.open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    val notification =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            // Shows all of a longer one when it's expanded.
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
    val id = data["id"]
    if (id != null) {
        choices(data["choices"]).forEachIndexed { index, choice ->
            // The app sends the answer, as it has the user's sign-in. The server then takes the notification down.
            val answer =
                PendingIntent.getActivity(
                    context,
                    "${subject.tag}/$index".hashCode(),
                    answerIntent(context, id, choice),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            notification.addAction(0, choice, answer)
        }
    }
    manager.notify(subject.tag, 0, notification.build())
}

/** What a question can be answered with: a JSON list of texts. None for anything else. */
private fun choices(json: String?): List<String> {
    if (json == null) return emptyList()
    return try {
        val list = JSONArray(json)
        val choices = (0 until list.length()).map { list.get(it) }
        if (choices.all { it is String }) choices.map { "$it" } else emptyList()
    } catch (_: JSONException) {
        emptyList()
    }
}

/**
 * A pull request, which opens its page, a container, which opens the app, or whatever another app sent. Null if it's
 * something else.
 */
private fun subject(context: Context, data: Map<String, String>): Subject? {
    val url = data["url"]?.takeIf { it.startsWith("https://") }
    val sender = data["sender"]
    val id = data["id"]
    val environment = data["environment"]
    val host = data["host"]
    val container = data["container"]
    return when {
        sender != null && id != null -> senderSubject(context, sender, id, data["link"])
        url != null -> Subject("pull-requests" to "Pull requests", url, Intent(Intent.ACTION_VIEW, url.toUri()))
        environment != null && host != null && container != null ->
            Subject(
                "containers" to "Containers",
                "$environment/$host/$container",
                containersIntent(context, environment),
            )
        else -> null
    }
}

/** On a channel of the sender's own, so that it can be silenced in Android's settings, and never replacing another. */
private fun senderSubject(context: Context, sender: String, id: String, link: String?): Subject {
    val page = link?.takeIf { it.startsWith("https://") }
    return Subject(
        "sender/$sender" to sender,
        "sender/$id",
        if (page != null) Intent(Intent.ACTION_VIEW, page.toUri()) else alertsIntent(context),
    )
}
