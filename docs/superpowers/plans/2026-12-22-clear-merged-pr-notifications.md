# Clearing a merged pull request's notifications Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** When a pull request is merged or closed, its notifications leave the app's Alerts and the phones.

**Architecture:** The pull request store tells when one it fetched is no longer open, and after each whole list looks up
those which still have an alert without being in it. The notification centre removes what it kept about that pull
request, through the queue new notifications take, and has a dismissal pushed. The Android app cancels what it shows for
a dismissal.

**Tech Stack:** Kotlin, Ktor, kotlinx.coroutines, FCM's HTTP API, Robolectric. No new dependency.

**Spec:** [2026-12-22-clear-merged-pr-notifications-design.md](../specs/2026-12-22-clear-merged-pr-notifications-design.md)

## Global Constraints

- A dismissal is a data message with `"dismissed": "true"` and the subject's fields, without `title` and `body`, sent
  with `"priority": "NORMAL"`.
- Being left out of the list of open pull requests never clears anything. Only GitHub's answer about that one pull
  request does: merged, closed, or not there.
- Removing nothing saves nothing and pushes nothing.
- No test here needs Docker.

## Review Focus

- A merge whose webhook never arrived, as while Devi restarts: cleared at the next whole list (Task 3).
- An open pull request which the search left out for a moment: its alerts stay (Task 3).
- A notification sent just before the merge and still waiting in the queue: it doesn't come back (Task 1).
- Several alerts about one pull request: all leave the list, and the phones get one dismissal (Task 1).
- GitHub failing to answer about one pull request: its alerts stay, and it's asked again after the next list (Task 3).
- An app from before this change getting a dismissal: it shows nothing (Task 4).

---

### Task 1: The centre removes and dismisses

**Files:** modify `server/src/main/kotlin/org/vorkinn/devi/notifications/NotificationCentre.kt`; test
`server/src/test/kotlin/org/vorkinn/devi/notifications/NotificationCentreTest.kt`.

**Produces:**
- `NotificationCentre(file, clock, dismiss: (SentNotification) -> Unit = {}, push: (SentNotification) -> Unit = {})`,
  with `push` still last, so that a trailing lambda stays the push
- `suspend fun remove(matches: (SentNotification) -> Boolean): List<SentNotification>`: takes those out, saves the rest,
  calls `dismiss` once for each thing the phone shows (one per subject, but one per ID for a `Subject.Sender`), and
  returns what it removed
- `fun clear(matches: (Subject) -> Boolean)`: has `run` do the same by subject, in turn with what `send` queued

- [ ] Tests, each failing first:
  - `a removed notification leaves the list and the file, and is dismissed`: add `backup` and a pull request's, remove
    by the pull request's ID; `notifications.value` and a new centre on the file have only `backup`; `dismissed` has the
    removed one; the return value is it
  - `several about one pull request are dismissed once, and a sender's each by itself`: two about
    `Subject.PullRequest("https://example.com/1")` removed together give one dismissal; two of `backup` give two
  - `removing nothing saves and dismisses nothing`: with a file which can't be written (as in
    `one which can't be saved…`) nothing is logged or thrown, the list is the same instance, `dismissed` is empty
  - `what is cleared after it was sent doesn't come back`: with `run` going, `send` a pull request's, `clear` its
    subject, `send(backup)`; once `backup` is listed, it's the only one
- [ ] Implement: the queue holds `suspend () -> Unit`, which `send` and `clear` both add to
- [ ] Run `./gradlew :server:test --tests '*NotificationCentreTest'`, commit

### Task 2: The dismissal over FCM

**Files:** modify `server/src/main/kotlin/org/vorkinn/devi/notifications/FcmSender.kt`; test
`server/src/test/kotlin/org/vorkinn/devi/notifications/FcmSenderTest.kt`.

**Produces:** `fun FcmSender.dismiss(notification: SentNotification)`, queued with what `send` queues, in order.

- [ ] Tests, each failing first:
  - `a dismissal says what to take down, with normal priority and nothing to show`: for the pull request's, the whole
    request is
    `{"message":{"fid":"phone","android":{"priority":"NORMAL"},"data":{"dismissed":"true","url":"https://example.com/1"}}}`
  - `a dismissal names a container, and a sender's by its ID`: data keys are
    `dismissed, environment, host, container` and `dismissed, id, sender`
  - `a dismissal comes after the notification it was asked after`: `send` then `dismiss` arrive in that order
- [ ] Implement: the subject's fields come from one function which a notification's data and a dismissal's share
- [ ] Run `./gradlew :server:test --tests '*FcmSenderTest'`, commit

### Task 3: The store tells of a pull request which is no longer open

**Files:** modify `server/src/main/kotlin/org/vorkinn/devi/github/PullRequestStore.kt`,
`server/src/main/kotlin/org/vorkinn/devi/github/GitHubWebhook.kt` (where `Change` is),
`server/src/main/kotlin/org/vorkinn/devi/Application.kt`, `README.md`; tests
`server/src/test/kotlin/org/vorkinn/devi/github/PullRequestStoreTest.kt`,
`server/src/test/kotlin/org/vorkinn/devi/ApplicationTest.kt`.

**Consumes:** `NotificationCentre.clear`, `NotificationCentre(dismiss = …)`, `FcmSender.dismiss`.

**Produces:**
- `PullRequestStore(…, notify, alerted: () -> Collection<String> = { emptyList() }, closed: (Change.One) -> Unit = {})`:
  `alerted` gives the URLs of the pull requests which have a notification; `closed` is told of each single pull request
  fetched which is merged, closed or not there
- `fun Change.One.Companion.of(url: String): Change.One?`, null unless it's `https://github.com/<owner>/<repo>/pull/<n>`
- `fun Change.One.isAt(url: String): Boolean`, by the end of the URL without regard to case, as `update` finds one

- [ ] Tests in `PullRequestStoreTest`, each failing first:
  - `merged, closed and missing pull requests are told of`: extend the existing removal test's setup with a `closed`
    channel; `one(1)`, `one(2)`, `one(3)` arrive in turn
  - `an open one is not`: a refresh of an open pull request tells nothing
  - `one with an alert which the list leaves out is looked up, and told of if it's merged`: `alerted` gives
    `https://github.com/nvor-labs/devi/pull/7`; the search returns `list(1)`; the next request is answered with
    number 7 `MERGED`; `one(7)` is told
  - `one with an alert which the search missed stays, and is listed again`: the same with 7 `OPEN`; nothing is told and
    the list becomes 7, 1
  - `one with an alert which is in the list isn't asked about`: `alerted` gives number 1's URL; after the search there
    is no second request
  - `a failed lookup tells nothing`: the lookup is answered with a 500; nothing is told
  - `Change.One.of` and `isAt`: the URL above gives `One("nvor-labs", "devi", 7)`; `https://example.com/1` and
    `https://github.com/nvor-labs/devi/issues/7` give null; `isAt` is true for `…/NVOR-Labs/devi/pull/7` and false for
    `…/pull/71`
- [ ] Implement, and in `Application.module` pass `alerted` from `centre.notifications`, `closed` as
  `centre.clear { subject -> subject is Subject.PullRequest && change.isAt(subject.url) }`, and
  `dismiss = { sender?.dismiss(it) }`
- [ ] Test in `ApplicationTest`, `a merged pull request's notifications leave the list`: as
  `a pull request's notification reaches clients over RPC…`, then answer the lookup which follows with the pull request
  `MERGED`, and collect `notifications()` until it's empty
- [ ] README, under **Notifications**: once a pull request is merged or closed, what was said about it leaves the app's
  list and the phone
- [ ] Run `./gradlew :server:test --tests '*PullRequestStoreTest' --tests '*ApplicationTest'`, commit

### Task 4: The app takes it down

**Files:** modify `app/androidApp/src/main/kotlin/org/vorkinn/devi/Notifications.kt`,
`app/androidApp/src/main/kotlin/org/vorkinn/devi/DeviMessagingService.kt`; test
`app/androidApp/src/test/kotlin/org/vorkinn/devi/NotificationTest.kt`.

**Produces:** `internal fun onMessage(context: Context, data: Map<String, String>)`, which cancels the notification with
the subject's tag if `data` has `dismissed`, and otherwise calls `showNotification`. The service calls it.

- [ ] Tests, each failing first:
  - `a dismissal takes down the pull request's notification, and no other`: show pull requests 1 and 2, then
    `onMessage` with `dismissed` and 1's `url`; only 2's is shown
  - `a dismissal takes down a container's, and one of a sender's`: likewise by `environment`, `host`, `container`, and
    by `id` and `sender`
  - `a dismissal of what isn't shown, or of nothing this version knows, does nothing`
  - `a version from before dismissals shows nothing for one`: `showNotification` with a dismissal's data shows nothing
  - the existing `Firebase hands messages…` still passes through the service
- [ ] Implement, run `./gradlew :app:androidApp:testDebugUnitTest --tests '*NotificationTest'`, commit
