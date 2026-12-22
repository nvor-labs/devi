package org.vorkinn.devi

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import org.vorkinn.devi.notifications.Answer
import org.vorkinn.devi.notifications.Notification
import org.vorkinn.devi.notifications.SentNotification
import org.vorkinn.devi.notifications.Subject

/** A notification sent [age] before [START]. Its title is its ID too. */
fun alert(
    title: String,
    subject: Subject,
    body: String = "The body of $title",
    age: Duration = 5.minutes,
    choices: List<String> = emptyList(),
    answer: String? = null,
) = SentNotification(title, START - age, Notification(title, body, subject, choices), answer?.let { Answer(it, START) })
