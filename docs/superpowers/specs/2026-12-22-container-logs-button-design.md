# A logs button on each container

## Why

To get from a container in Devi to what it has logged, without typing a query. (The reason is our reading of the
request, not something that was said.)

## What it does

- Each container's card gets a logs button, left of the restart button.
- It opens the browser on VictoriaLogs' own UI for the container's environment: `logs.countdown.build` for Dev and
  `logs.countdown.run` for Production.
- The UI opens on the last hour of that container's logs, with the query `{service="<container name>"}` already run.
- Decided: within an environment the filter is on `service` alone, not on the host.
- The button works whatever the container's state, and while it restarts.

## How

- The app builds the link from the container's environment and name. The server doesn't change.
- The link is
  `https://<logs host>/select/vmui/#/?query=<the query, percent-encoded>&g0.range_input=1h&g0.relative_time=last_1_hour`.
  Checked on 2026-12-22 against VictoriaLogs' public playground: the query box held the query, the range read "Last 1
  hour" and the UI ran it.
- In the query, `\` and `"` in a name are escaped, so a name can't end the quotes early.

## Limits

- Only logs which carry `service` are found. countdown-server's and countdown's containers have it, as their Compose
  files set Docker's log tag to the container's name. The others on nikolai-server (home-stack's, media-stack's and
  Devi's own) are shipped without it, so their button opens an empty result. Tagging them is not part of this change.
- VictoriaLogs asks for a sign-in with Pocket ID, in the group `admins`, as it does today. The filter is in the part of
  the link after `#`, and it hasn't been tried whether that survives the sign-in. If it doesn't, the button gives the
  filtered page once signed in.

## Not doing

- A metrics button. Decided: skipped for now. VictoriaMetrics holds nothing per container, so there would be nothing to
  filter on until something sends each container's CPU and memory there.

## Approaches

1. **The app builds the link (picked).** The app already tells the environments' domains apart, so it's one small
   change in the app, with no server release.
2. **The server sends each environment's logs address with the containers.** The addresses become settings in
   docker-compose.yml, and the shared model, the server and the app all change. Worth it only if the addresses change
   or differ by host, which they don't.
3. **Devi shows the logs itself.** The server would need access to VictoriaLogs' query API and the app a log viewer.
   The request was to be taken to VictoriaLogs.

## Left to the builder

- The button's icon, and its words for a screen reader.
- Where the link is built and how it's tested.
