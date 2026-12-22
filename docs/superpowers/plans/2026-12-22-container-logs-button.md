# Container logs button Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A button on each container's card which opens VictoriaLogs on that container's logs.

**Architecture:** The app builds a link to VictoriaLogs' own UI from the container's environment and name, and hands it
to the browser as the other links in the app are. The server and the shared model don't change.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, Robolectric. No new dependency.

**Spec:** [2026-12-22-container-logs-button-design.md](../specs/2026-12-22-container-logs-button-design.md)

## Global Constraints

- The logs hosts are `logs.countdown.build` for `DeviceEnvironment.DEV` and `logs.countdown.run` for `PRODUCTION`.
- The link is `https://<logs host>/select/vmui/#/?query=<percent-encoded>&g0.range_input=1h&g0.relative_time=last_1_hour`.
- The query is `{service="<name>"}`, with the name's `\` and `"` escaped by a `\`. The host is never in it.
- No metrics button.

## Review Focus

- A name with `"` or `\`: stays inside the filter's quotes (Task 1).
- A name with a space, `&`, `#`, `+` or a letter outside ASCII: percent-encoded, so the link isn't cut short (Task 1).
- A tap while the container restarts: the logs button still works (Task 2).
- A tap on the logs button: never restarts, nor asks to (Task 2).
- A container in dev: goes to dev's VictoriaLogs, not production's (Task 2).

### Task 1: The link

**Files:** create `app/shared/src/commonMain/kotlin/org/vorkinn/devi/ContainerLogs.kt`; test
`app/shared/src/androidHostTest/kotlin/org/vorkinn/devi/ContainerLogsTest.kt`.

**Produces:** `internal fun Container.logsUrl(): String`

- [ ] Test, with the `container()` of DeviceFixtures.kt:
  - `container("redis").logsUrl()` is
    `https://logs.countdown.run/select/vmui/#/?query=%7Bservice%3D%22redis%22%7D&g0.range_input=1h&g0.relative_time=last_1_hour`
  - with `environment = DeviceEnvironment.DEV` it starts with `https://logs.countdown.build/select/vmui/#/?`
  - `container("""a"b\c d&e#f+é""").logsUrl()` has the query
    `%7Bservice%3D%22a%5C%22b%5C%5Cc%20d%26e%23f%2B%C3%A9%22%7D`
- [ ] Run `./gradlew :app:shared:testAndroidHostTest --tests '*ContainerLogsTest'`: fails, as `logsUrl` isn't there
- [ ] Implement. Percent-encode every UTF-8 byte but those of `A-Z a-z 0-9 - . _ ~`, with a few lines of our own:
  the app declares no library which does it.
- [ ] Run the same: passes. Commit.

### Task 2: The button

**Files:** create `app/shared/src/commonMain/kotlin/org/vorkinn/devi/LogsButton.kt` and
`app/shared/src/commonMain/composeResources/drawable/ic_logs.xml`; modify `ContainerCard.kt` and `README.md`; test
`app/shared/src/androidHostTest/kotlin/org/vorkinn/devi/ContainerLogsButtonTest.kt`.

**Consumes:** `Container.logsUrl()`

**Produces:** `@Composable fun LogsButton(container: Container, modifier: Modifier = Modifier)`: an `IconButton` with the
content description `Logs of <name>`, which opens `container.logsUrl()` with `LocalUriHandler`.

- [ ] Test, in a `ContainerList` with a `UriHandler` which records what it's asked to open, as ProjectCardTest's does:
  - a tap on `Logs of redis` in production opens exactly `container("redis").logsUrl()`, with `NO_RESTARTS`, which
    fails the test if anything restarts, and no dialog shows
  - a tap on `Logs of sonarr` in dev opens a link which starts with `https://logs.countdown.build/`
  - with a restart which hasn't answered yet, `Restart redis` is off and `Logs of redis` still opens the link
  - the logs button is left of the restart button
- [ ] Run `./gradlew :app:shared:testAndroidHostTest --tests '*ContainerLogsButtonTest'`: fails, as there is no such
  button
- [ ] Implement: `ic_logs.xml` is Material's `subject`, 24 dp, as `ic_restart.xml` is `replay`. In `ContainerCard`,
  `LogsButton(container)` goes just before `RestartButton`.
- [ ] Run the same, and `--tests '*Container*'` for the card's other tests: pass
- [ ] README: after "Restarting a container", say what the logs button opens and which containers' logs it finds.
- [ ] `./gradlew spotlessApply detekt`. Commit.
