# Clearing a merged pull request's notifications

## Why

Once a pull request is merged there is nothing left to do about it, so "Checks failed" or "Ready to merge" for it is
noise, in the app's Alerts and on the phone. (Said in the request: when a PR has been merged, clear all notifications
for it.)

## What it does

- When Devi learns that a pull request is merged, its entries leave Alerts, and its notification on the phones is
  dismissed.
- The same for one closed without merging, and one GitHub no longer shows Devi, as neither can be acted on. (Our call,
  agreed.)
- A notification that was already swiped away stays away. Nothing new is shown.

## How

- **Learning of it.** The webhook for the pull request has Devi fetch it, as today. If it's no longer open, Devi clears
  it. So that a missed webhook doesn't leave one behind, Devi also looks up, after each fetch of the whole list, every
  pull request which still has an alert and isn't in that list. That is at the start and every 15 minutes, and it
  clears what was merged before this change too. Being left out of the list is never enough: GitHub's search can miss
  one for a moment, so each is asked about by itself.
- **The list.** The notification centre removes every kept notification about that pull request and saves the list. It
  goes through the same queue as new notifications, so one sent just before the merge can't come back after it. The app
  follows the list already, so Alerts needs no change.
- **The phones.** For what it removed, the centre has a dismissal pushed: a data message with `dismissed` and what it's
  about, in the fields a notification has, without a title or a text. The app cancels the notification it shows for
  that. A version from before this change ignores it, as it shows nothing without a title.
- **Priority.** A dismissal is sent with normal priority. FCM lowers an app's priority when high priority messages show
  nothing, and a dismissal a few minutes late does no harm.
- **Any subject.** Removing and dismissing work for whatever a notification is about, though only pull requests use
  them here. Cancelling by a sender comes next and uses the same.

## Approaches

1. **Remove from the list and dismiss on the phones (picked).** Both places are left without it.
2. **Only dismiss on the phones.** Alerts would keep a history of merged pull requests' failures, which is the noise
   this is about.
3. **Only remove from the list.** No change to the app, but the notification stays on the phone, where it's seen first.

## Not included

- iOS, which gets no push yet. Its Alerts list follows the server's like Android's.
- Clearing a container's notification once it's healthy again.

## Left to the builder

The names in the code and the tests. The server's tests for this need no Docker.
