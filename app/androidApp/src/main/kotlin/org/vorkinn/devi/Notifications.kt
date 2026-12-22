package org.vorkinn.devi

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri

/**
 * What a notification is about.
 *
 * @param channel the ID and the name of the channel it's on
 * @param tag of its own, so that newer news about the same replaces the older
 * @param open what tapping it starts
 */
private class Subject(val channel: Pair<String, String>, val tag: String, val open: Intent)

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
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
    manager.notify(subject.tag, 0, notification)
}

/** A pull request, which opens its page, or a container, which opens the app. Null if it's something else. */
private fun subject(context: Context, data: Map<String, String>): Subject? {
    val url = data["url"]?.takeIf { it.startsWith("https://") }
    val environment = data["environment"]
    val host = data["host"]
    val container = data["container"]
    return when {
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
