# Tablet screenshots Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A button on a tablet's page which shows what is on its screen now.

**Architecture:** The app asks the server over `/rpc`. The server signs in to the online Pis on the tailnet over SSH as
`admin`, which Tailscale SSH allows without a key, and runs a command which names the tablet's ID. Only the Pi with that ID
answers, with a PNG on standard output, which goes to the app from memory.

**Tech Stack:** Kotlin Multiplatform, kotlinx.rpc, JSch, Compose Multiplatform, Testcontainers. No new dependency.

**Spec:** [2026-12-22-device-screenshots-design.md](../specs/2026-12-22-device-screenshots-design.md)

## Global Constraints

- The picture is never written to disk or logged, on the Pi or on the server.
- The server gives up after 20 seconds or at 20 MB; the app after 30 seconds.
- No key or other secret is added. Without a Tailscale client, every request is refused with a reason.
- Only an ID of twelve hex digits goes into the command. Exit status 90 means another tablet, 91 no `kiosk-screenshot`.

## Review Focus

- A Pi which accepts the connection and then hangs: the right tablet's picture still comes (Task 2).
- A Pi which answers with something other than a PNG: refused, not shown (Task 2).
- A second tap while a picture is being taken: the button is off (Task 3).
- A picture the phone can't decode: the page says so and doesn't crash (Task 3).
- A failed second attempt: the reason shows, without an old picture which could pass for the new one (Task 3).

### Task 1: The contract

**Files:** create `core/.../devices/ScreenshotResult.kt`; modify `DeviceService.kt`; test
`core/src/commonTest/.../devices/ScreenshotResultTest.kt`.

**Produces:**
- `sealed interface ScreenshotResult { class Taken(val png: ByteArray); data class Refused(val reason: String) }`,
  with `png` as base64 in JSON
- `suspend fun DeviceService.screenshot(id: String): ScreenshotResult`

- [ ] Test: `Taken` survives a round trip, and its JSON is `{"type":…,"png":"iVBORw=="}` for bytes 89 50 4E 47
- [ ] Implement, run `./gradlew :core:jvmTest`, commit

### Task 2: The server

**Files:** create `server/.../devices/TabletSsh.kt`, `server/.../devices/Screenshots.kt`; modify `DeviceServiceImpl.kt`,
`Application.kt`; tests `TabletSshTest.kt` with `TestTablet.kt`, `ScreenshotsTest.kt`, `DeviceServiceImplTest.kt`.

**Produces:**
- `sealed interface TabletAnswer { class Picture(val png: ByteArray); data class Failed(val reason: String); data object OtherTablet; data object Silent }`
- `class TabletSsh(port: Int = 22, timeout: Duration = 20.seconds, maxBytes: Int)` with
  `suspend fun screenshot(address: String, id: String): TabletAnswer`
- `class Screenshots(hosts: suspend () -> List<Host>, ask: suspend (address: String, id: String) -> TabletAnswer)` with
  `suspend fun take(id: String): ScreenshotResult`
- `class DeviceServiceImpl(devices, screenshot: (suspend (id: String) -> ScreenshotResult)? = null)`

- [ ] `TabletSshTest`, against a container which lets `admin` in without a key: the picture of the tablet with the ID; `OtherTablet` for another ID; `Failed` for a missing command, a failing one and one whose output
  isn't a PNG or is too long; `Silent` for a refused login, a closed port and a hanging
  command; an ID which isn't twelve hex digits is never sent
- [ ] `ScreenshotsTest`: asks only Pis which are online; the one which answers wins while another hangs; it's asked first,
  and alone, the next time; the others are asked if it no longer has the tablet; nobody has it; Tailscale fails
- [ ] `DeviceServiceImplTest`: refuses an ID which isn't listed, and when not set up
- [ ] Implement, run the three test classes and `ApplicationTest`, commit

### Task 3: The app

**Files:** create `app/shared/.../ScreenshotSection.kt`, `app/shared/.../ScreenshotViewer.kt`; modify `DeviClient.kt`,
`DeviceDetailScreen.kt`, `App.kt`, `TestServer.kt`; test `DeviceScreenshotTest.kt`, `DeviClientTest.kt`.

**Produces:** `suspend fun DeviClient.screenshot(id: String): ScreenshotResult`;
`DeviceDetailScreen(…, onScreenshot: suspend (id: String) -> ScreenshotResult)`

- [ ] `DeviceScreenshotTest`: the button asks for this tablet, and is off meanwhile; the picture shows with "Taken 15:04";
  a tap opens it full screen and "Close" closes it; a reason shows and it can be tried again; a failure takes the old
  picture away; bytes which aren't a picture say "The picture couldn't be read"
- [ ] `DeviClientTest`: the picture comes through whole over a real connection, at 3 MB
- [ ] Implement, run both classes and `DeviceDetailScreenTest`, commit

### Task 4: Documentation

**Files:** `README.md`

- [ ] Document the feature, the access rules and the command to run on each tablet
- [ ] Run spotless, detekt, Android lint and the pre-commit checks; commit, push, open a pull request, subscribe
