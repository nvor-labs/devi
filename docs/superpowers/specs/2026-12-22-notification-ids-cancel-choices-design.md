# IDs, cancelling and choices for notifications from other apps

## Why

So that what runs on nikolai-server can ask a question on the phone and wait for the answer, and take back a
notification which no longer holds. (The first is our reading of the request, agreed. The second was asked for.)
Devi doesn't pretend to know whether a notification was read: the only thing it reports is the choice that was tapped.

## What it does

Three parts, built in this order. The first two are one pull request, the third another.

### 1. The ID

Every notification taken at `/notify` is answered as today, plus `"id"`: the one Devi keeps it under. ntfy's answer has
the same field.

### 2. Cancelling

```shell
curl -X DELETE http://devi:8081/notify/backup/<id>
```

- Removes that notification from Alerts and takes it down on the phones, as for a merged pull request.
- The path is ntfy's for deleting (`DELETE /<topic>/<sequence id>`), and the answer is its
  `{"id": …, "event": "message_delete", "topic": "backup"}`.
- The name has to be the one it was sent under. Otherwise, or if there is none with that ID any more, the answer is 404.
  That isn't access control, as names are free to pick, only a guard against mistakes.
- Cancelling doesn't count towards the sender's 30 a minute.
- One with choices which was cancelled can no longer be answered. An answer already given stays on the broker.

### 3. Choices

- **Sending.** A header `Choices: Approve, Deny` (or `X-Choices`), or `"choices": ["Approve", "Deny"]` in JSON. Up to
  three, as Android shows three buttons, each up to 40 characters, none blank and no two the same. Anything else is
  refused with 400, rather than shown without its buttons to someone who waits for an answer. Without choices nothing
  changes. ntfy's own `actions` mean something else and stay ignored.
- **On the phone.** The notification shows the choices as buttons. Tapping one opens Devi, which sends the answer once
  it's signed in, as the app keeps its sign-in only while it's open.
- **In Alerts.** The card has the same buttons, then says "You chose Approve".
- **The answer.** The first one is final and is kept with the notification. Answering takes the notification down on
  the phones. One which is no longer among the latest 100, or was cancelled, can't be answered, and the app says so.
- **Over MQTT.** Devi publishes `{"id": "<id>", "choice": "Approve", "answeredAt": "2026-12-22T12:00:00Z"}` to
  `devi/notifications/<id>/response`, retained for a week, so that a sender which subscribes late still gets it. A
  sender can also subscribe to `devi/notifications/+/response` before it sends.
- **The broker.** A Mosquitto of Devi's own, next to the server, reachable where `/notify` is: `devi-mqtt:1883` on the
  `edge` network and `127.0.0.1:1884` on the host. As with sending there is no password to listen, so everything on
  the host can read every answer, and nothing but the answers. Only Devi's server can publish, with a password.
- **While the broker is down** Devi holds the answers in memory and publishes them once it's back. (Our call: they
  aren't written to disk, so a restart of the server in that moment loses the publishing, not the answer in the app.)

## Approaches

Which broker carries the answers:

1. **A broker of Devi's own (picked).** All in this repository, and no sender needs an account. One more container.
2. **countdown's broker on nikolai-server.** No new container, but Devi may not publish there and every sender would
   need a user, each a change in countdown-server, and it ties this to countdown's dev environment.
3. **Another broker already running.** None was named.

How a sender names its choices: a field of its own (picked) rather than ntfy's `actions`, which an app that knows ntfy
sends to have the phone open a link or call a URL, and which would be misread as choices.

## By hand

Before the third part can be deployed, the broker's password has to exist in OpenBao: `secret/devi/mqtt`, field
`password`, any long random string. Its pull request stays a draft until then.

## Not included

- Answering from the notification without opening Devi. It needs the sign-in kept on the phone.
- Free text as an answer, a time limit on a question, and telling the sender that a question was cancelled.
- Push on iOS, which has the buttons in its list.

## Left to the builder

The names in the code, the layout of the buttons, and tests.
