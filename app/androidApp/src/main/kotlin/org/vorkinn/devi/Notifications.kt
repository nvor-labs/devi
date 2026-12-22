package org.vorkinn.devi

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri

private const val CHANNEL = "pull-requests"

/** Shows a data message from the server: its title, its text, and the pull request's page to open when tapped. */
internal fun showNotification(context: Context, data: Map<String, String>) {
    val title = data["title"]
    val body = data["body"]
    val url = data["url"]?.takeIf { it.startsWith("https://") }
    if (title == null || body == null || url == null) return

    val manager = context.getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Pull requests", NotificationManager.IMPORTANCE_HIGH)
        )
    }
    val open =
        PendingIntent.getActivity(
            context,
            url.hashCode(),
            Intent(Intent.ACTION_VIEW, url.toUri()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    val notification =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
    // Tagged with the pull request, so that newer news about it replaces the older.
    manager.notify(url, 0, notification)
}
