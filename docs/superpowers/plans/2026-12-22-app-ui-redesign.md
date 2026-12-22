# Devi App UI Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace Devi's unstyled, mostly-white default Compose UI and boxed Material cards with a crisp, **cardless** developer-ops interface: a cohesive Midnight Navy / Cool Slate brand theme (supporting Dark and Light modes automatically), legible status bar and distinct top/bottom chrome, full-bleed hairline-divided lists and sections, and a proper Pull Requests empty/loading state.

**Architecture:** Introduce a shared `DeviTheme` in `:app:shared` built around Devi's launcher icon palette (midnight navy `#151B35`, electric cyan, and indigo-violet). Wrap the entire UI tree in `DeviTheme` from `App.kt` (and the Android sign-in state in `MainActivity.kt`), synchronize Android's window theme and `enableEdgeToEdge()` bar styling with dark/light mode, standardize top/bottom chrome with distinct containers and `1.dp` hairline dividers, and replace every `Card(...)` wrapper with clean edge-to-edge list rows, tonal section header bands, hairline dividers, and left-edge attention accents (for unhealthy containers, device problems, conflicting PRs, etc.) while preserving all existing composable names, semantics, and test contracts.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform Material 3 (`1.13.0`), Android `androidx.activity` edge-to-edge, Robolectric Compose UI tests. **No new dependencies.**

**Mockup:** [2026-12-22-app-ui-redesign-mockup.html](./2026-12-22-app-ui-redesign-mockup.html) (self-contained interactive HTML reference for Dark & Light modes across all tabs and detail screens)

---

## Diagnosis (Why the Current App Looks Mostly White & Hard to Read)

1. **No `MaterialTheme` wrapper anywhere in the app:** `App.kt` renders directly into Compose's fallback `lightColorScheme()` (stock M3 purple on pure white `#FFFBFE`), completely ignoring system dark mode.
2. **White-on-white status bar icons:** `MainActivity.kt` calls `enableEdgeToEdge()` with default `SystemBarStyle.auto(...)`. On a phone in system dark mode, Android draws **white** status bar icons expecting a dark UI, while Compose renders a **white** `TopAppBar` — making the clock, notification icons, and Wi-Fi indicator nearly invisible.
3. **Top bar blends into content:** `TopAppBar` in `AppTabs.kt`, `AlertsScreen.kt`, `DeviceDetailScreen.kt`, and `PullRequestDetailScreen.kt` uses the default `surface` color (identical to the screen background), has no bottom divider or scroll-aware container, and is squeezed to `expandedHeight = 48.dp`.
4. **Cold-start light flash & unstyled login screen:** `AndroidManifest.xml` hardcodes `@android:style/Theme.Material.Light.NoActionBar`, and `MainActivity.kt` renders a bare `Text("Logging in…")` with no `DeviTheme`, `Surface`, or `safeDrawingPadding()`.
5. **Blank Pull Requests screen:** `App.kt` passes `prs.orEmpty()` into `PullRequestList(prs: List<PullRequest>)`, which has neither a loading state nor an empty state (unlike every other tab).
6. **Boxy card clutter & weak hierarchy:**
   - Wrapping every list item in a default `Card` (`surfaceVariant` grey-lavender box) wastes horizontal space, reduces density, and looks like a generic template rather than a focused developer tool.
   - `Badge` in `StatusBadges.kt` is plain unstyled `Text` (so `Running Healthy` and `Latest v2.100.0 · 8 h ago Production v2.100.0` float with no chip framing).
   - `ProjectCard` traps disabled-button captions (`"There's nothing new on main since v2.100.0"`) inside the narrow left `weight(1f)` button column.
   - `CircularProgressIndicator` loading states and `EmptyNote`s are pinned to the top-left corner (`Modifier.padding(16.dp)`) instead of centered.

---

## Global Constraints & Existing Test Contracts

Claude Code **must** preserve these contracts while redesigning (do not casually break or delete tests):

1. **No card paradigm:** Do **not** wrap list rows or detail sections in Material `Card` / `OutlinedCard` / `ElevatedCard`. Use full-bleed rows on the screen `background` separated by `1.dp` `HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)`, grouped by tonal `SectionTitle` bands (`surfaceContainerLow`), with a subtle `3.dp` left accent strip + faint red tint wash only on rows that need attention.
2. **Keep public composable names & signatures intact:** Tests call `PullRequestCard`, `ContainerCard`, `DeviceCard`, `HostCard`, `ProjectCard`, `AlertCard`, `PullRequestList`, `ReleaseButton`, `PromoteButton`, `DeviceList`, `ContainerList`, `HostList`, `ReleaseList`, `AlertsScreen`, `DeviceDetailScreen`, and `PullRequestDetailScreen` directly. Refactor their **visual layout** to flat edge-to-edge rows/sections without renaming the public functions or breaking default parameter compatibility.
3. **Preserve merged semantics on flat rows:** Material `Card(onClick = ...)` merges descendants automatically. When replacing `Card(onClick)` with a flat `Row`/`Column` + `.clickable(onClick = onClick)`, Compose's `.clickable` also merges descendants; for non-clickable rows (`ContainerCard`, linkless `AlertCard`), keep `.semantics(mergeDescendants = true) {}` explicitly so tests like `card("caddy").assert(hasText(...)).assert(hasContentDescription("OK"))` continue to pass.
4. **Exact semantic status colors in pixel tests:** `ContainerCardTest`, `DeviceCardTest`, `ProjectCardTest`, and `PullRequestCardTest` render composables directly using `@GraphicsMode(GraphicsMode.Mode.NATIVE)` and assert exact pixel colors:
   - `GOOD_COLOR = Color(0xFF2DA44E)`
   - `WARNING_COLOR = Color(0xFFD4A72C)`
   - `BAD_COLOR = Color(0xFFCF222E)`
   - `NEUTRAL_COLOR = Color(0xFF8C959F)`
   - `DeviceCardTest` checks `badgeColor("69 °C")` is neither `AMBER` nor `RED`, and checks error text has `color.red > 0.6f && color.green < 0.3f && color.blue < 0.3f`.
   - Keep `GOOD_COLOR`, `WARNING_COLOR`, `BAD_COLOR`, `NEUTRAL_COLOR` unchanged for `StatusDot` and `AlertBadge`, and use `#CF222E` (light) / `#E5484D` (dark) for `MaterialTheme.colorScheme.error` so both pass the red channel check with >4.5:1 contrast.
5. **Unique tab labels for UI tests:** `DevicesTabTest`, `ContainersTabTest`, `HostsTabTest`, and `ReleasesTabTest` find bottom-nav items via `onNodeWithText("Devices")`, `onNodeWithText("Containers")`, etc. **Keep the `AppTabs` top bar title as `"Devi"`** — do **not** put the active tab's name in the top bar.
6. **One-line bottom tab labels at 1.3× font scale:** `AppTabsTest` tests `AppTabs` at `w360dp-h640dp-xhdpi` with `fontScale = 1.3f` and asserts every tab label has `lineCount == 1` and `!hasVisualOverflow`. Keep `TextAutoSize.StepBased` on `TabLabel`.
7. **Touch targets & semantics:** Keep `heading()` on section headers, `contentDescription = "Loading"`, `"Alerts"`, `"Back"`, and `heightIn(min = 48.dp)` on tappable workflow rows (`ProjectCardTest` asserts `assertHeightIsAtLeast(48.dp)`).
8. **Code quality gates:** Must pass `./gradlew spotlessCheck`, `./gradlew detekt`, `./gradlew :app:androidApp:lintDebug`, `./gradlew :app:shared:testAndroidHostTest`, `./gradlew :app:androidApp:testDebugUnitTest`, and `./gradlew :app:androidApp:assembleDebug`.

---

## Visual Design System Specification

Derived from Devi's launcher icon (`app/androidApp/src/main/ic_launcher-playstore.png` and `ic_launcher_background.xml` `#151B35`), applied to a flat, edge-to-edge list aesthetic (similar to Linear / GitHub Mobile / Tailscale).

### Color Tokens (`Theme.kt`)

| Role | Dark Theme (Midnight Navy) | Light Theme (Cool Slate) | Usage |
|---|---|---|---|
| `background` / `surface` | `#0F1426` | `#F5F7FB` | Edge-to-edge list & detail canvas (not flat pure white) |
| `surfaceContainerLow` | `#151C34` | `#EBF0F8` | Tonal section header bands & project separator bands |
| `surfaceContainer` | `#18203B` | `#E4EBF6` | TopAppBar, NavigationBar, and anchored bottom bars |
| `surfaceContainerHigh` | `#222C4E` | `#DCE4F2` | Pill badges, tonal action buttons, segmented track |
| `primary` | `#56D4F5` | `#2558B8` | Primary buttons (`Promote`, `Merge`), active highlights |
| `onPrimary` | `#052636` | `#FFFFFF` | Text/icons on primary buttons |
| `primaryContainer` | `#153A59` | `#D4E3FF` | Selected nav pill, active Prod/Dev segment, prod version tag |
| `onPrimaryContainer` | `#C7EDFF` | `#0D2554` | Text/icons inside `primaryContainer` |
| `secondary` | `#9E94FF` | `#0F6D85` | Secondary accents |
| `secondaryContainer` | `#282659` | `#D1F0F8` | Secondary tonal action buttons (`Release`) |
| `onSecondaryContainer` | `#E2DFFF` | `#073442` | Text/icons inside `secondaryContainer` |
| `onSurface` | `#ECF1FA` | `#111827` | Primary row titles & field values |
| `onSurfaceVariant` | `#94A2C0` | `#4B5873` | Metadata, timestamps, section band labels, field labels |
| `outline` | `#3A476E` | `#8C9AB5` | Outlined button borders |
| `outlineVariant` | `#212B4A` | `#D7E0EE` | `1.dp` hairline row dividers & bar borders |
| `error` | `#E5484D` | `#CF222E` | Error text & alert accents |

### Typography & Shapes (`Theme.kt`)

- **Typography (`DeviTypography`):**
  - `titleLarge`: `20.sp`, `FontWeight.SemiBold` (app bar & PR detail titles)
  - `titleMedium`: `15.sp`, `FontWeight.SemiBold` (list row titles)
  - `titleSmall`: `12.sp`, `FontWeight.SemiBold`, `letterSpacing = 0.6.sp` (section band headers)
  - `labelMedium`: `12.sp`, `FontWeight.Medium`, `fontFeatureSettings = "tnum"` (badges, versions, uptimes)
  - `labelSmall`: `11.sp`, `FontWeight.Medium`, `fontFeatureSettings = "tnum"` (metadata lines, nav labels)
- **Shapes (`DeviShapes`):** Crisp, slightly tighter radii matching the flat developer-tool aesthetic (`small = RoundedCornerShape(6.dp)`, `medium = RoundedCornerShape(8.dp)`, `large = RoundedCornerShape(14.dp)`).

---

## Tasks

### Task 1: Create `DeviTheme` and wire system-bar & cold-start theming

**Files:**
- Create `app/shared/src/commonMain/kotlin/org/vorkinn/devi/Theme.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/App.kt`
- Modify `app/androidApp/src/main/kotlin/org/vorkinn/devi/MainActivity.kt`
- Modify `app/androidApp/src/main/AndroidManifest.xml`
- Create `app/androidApp/src/main/res/values/themes.xml`
- Create `app/androidApp/src/main/res/values-night/themes.xml`
- Create `app/shared/src/androidHostTest/kotlin/org/vorkinn/devi/ThemeTest.kt`

**Produces:**
- `DeviTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit)` with `DeviDarkColorScheme`, `DeviLightColorScheme`, `DeviTypography`, `DeviShapes`.
- `App(...)` wraps its entire root in `DeviTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { ... } }`.
- Android `values/themes.xml` (`Theme.Devi` extending `@android:style/Theme.Material.Light.NoActionBar`, `android:windowBackground = #F5F7FB`) and `values-night/themes.xml` (`Theme.Devi` extending `@android:style/Theme.Material.NoActionBar`, `android:windowBackground = #0F1426`), referenced in `AndroidManifest.xml`.
- In `MainActivity.kt`:
  - Keep `enableEdgeToEdge()` using `SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)` so Android draws light status-bar icons on our dark `#18203B` top bar and dark status-bar icons on our light `#E4EBF6` top bar.
  - Wrap `setContent` in `DeviTheme` and replace raw `Text("Logging in…")` with a centered themed `Surface(Modifier.fillMaxSize())` containing `safeDrawingPadding()`, a `CircularProgressIndicator`, and `"Logging in…"`.
  - Update `AppAndroidPreview` to render inside `DeviTheme`.

- [ ] Write `ThemeTest.kt` verifying `DeviTheme(darkTheme = true)` and `DeviTheme(darkTheme = false)` provide distinct dark/light surfaces, non-pure-white light background (`#F5F7FB`), and `error` satisfying `red > 0.6f && green < 0.3f && blue < 0.3f` in both modes.
- [ ] Implement `Theme.kt`, wrap `App.kt`, update `MainActivity.kt`, add `values/themes.xml` and `values-night/themes.xml`, and update `AndroidManifest.xml`.
- [ ] Run `./gradlew :app:shared:testAndroidHostTest --tests org.vorkinn.devi.ThemeTest` and `./gradlew :app:androidApp:assembleDebug`, commit.

---

### Task 2: Redesign Top App Bar, Bottom Navigation Bar, and flat list primitives

**Files:**
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/AppTab.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/ListParts.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/StatusBadges.kt`

**Changes:**
1. **High-contrast Top Bar (`DeviTopAppBar` in `ListParts.kt`):**
   - Wrap Material 3 `TopAppBar` with a `1.dp` bottom `HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)`.
   - Set `TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer, titleContentColor = MaterialTheme.colorScheme.onSurface, navigationIconContentColor = MaterialTheme.colorScheme.onSurface, actionIconContentColor = MaterialTheme.colorScheme.onSurface)`.
   - Use comfortable `56.dp` height (removing the cramped `expandedHeight = 48.dp` in `AppTabs.kt`).
   - In `AppTabs.kt`:
     - Title remains `"Devi"` (required by tab tests) styled with `MaterialTheme.typography.titleLarge` plus a subtle cyan-indigo accent dot beside it.
     - Style the Alerts bell button with a rounded-square tonal container (`surfaceContainerHigh`, `RoundedCornerShape(8.dp)`) keeping `contentDescription = "Alerts"`.
2. **Crisp Bottom Navigation Bar (`AppTabs.kt`):**
   - Place a `1.dp` `HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)` above `NavigationBar`.
   - Set `containerColor = MaterialTheme.colorScheme.surfaceContainer` and `tonalElevation = 0.dp`.
   - Style `NavigationBarItemDefaults.colors(...)` with `indicatorColor = MaterialTheme.colorScheme.primaryContainer`, `selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer`, `selectedTextColor = MaterialTheme.colorScheme.onSurface`, `unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant`, `unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant`.
   - Add `padding(horizontal = 2.dp)` to `TabLabel` so `"Pull requests"` isn't flush with the left edge while passing `AppTabsTest` (`w360dp`, `fontScale = 1.3f`).
3. **Flat list primitives (`ListParts.kt`):**
   - `RowDivider()`: full-width `HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)`.
   - `Modifier.attentionRow(flagged: Boolean)`: when `flagged` is true, applies a faint red background wash (`BAD_COLOR.copy(alpha = 0.08f)`) and a `3.dp` left accent strip drawn via `drawBehind` (using `BAD_COLOR`) so unhealthy containers, conflicting PRs, or devices with problems stand out immediately without putting boxes around healthy rows.
   - `SectionTitle`: full-width tonal header band (`fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 16.dp, vertical = 8.dp)`) followed by a `1.dp` `RowDivider()`, with `onSurfaceVariant` `titleSmall` text and `semantics { heading() }`.
   - `EnvironmentSwitch`: sleek flat segmented bar (`surfaceContainerLow` track, `RoundedCornerShape(8.dp)` inner segments, `primaryContainer`/`onPrimaryContainer` active state) tucked neatly inside a `padding(horizontal = 16.dp, vertical = 10.dp)` header row with a bottom `RowDivider()`.
   - `EmptyNote`: centered iconless/subtle-accent layout (`fillMaxWidth().padding(horizontal = 24.dp, vertical = 56.dp)`, centered text) — clean and open, no outer card.
   - `CenteredLoading`: `Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.semantics { contentDescription = "Loading" }) }`.
4. **Upgraded `Badge` (`StatusBadges.kt`):**
   - Turn `Badge(text)` from plain unstyled `Text` into a crisp compact chip:
     - `Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp)`
     - `color = MaterialTheme.colorScheme.onSurfaceVariant`, `style = MaterialTheme.typography.labelMedium`.
   - Add an optional `accent: Boolean = false` parameter on `Badge` (default `false`) for highlighting production versions with `primaryContainer` / `onPrimaryContainer`.
   - Keep `AlertBadge` using exact `BAD_COLOR` / `WARNING_COLOR` backgrounds with `RoundedCornerShape(6.dp)` and `StatusDot` with exact `GOOD_COLOR` / `WARNING_COLOR` / `BAD_COLOR` / `NEUTRAL_COLOR` so all existing pixel tests pass.

- [ ] Implement `DeviTopAppBar`, `RowDivider`, `attentionRow`, upgraded `SectionTitle`, `EnvironmentSwitch`, `EmptyNote`, `CenteredLoading`, `Badge`, and `AppTabs` chrome.
- [ ] Run `./gradlew :app:shared:testAndroidHostTest --tests org.vorkinn.devi.AppTabsTest --tests org.vorkinn.devi.ContainerCardTest --tests org.vorkinn.devi.DeviceCardTest --tests org.vorkinn.devi.ProjectCardTest --tests org.vorkinn.devi.PullRequestCardTest`, commit.

---

### Task 3: Convert all 5 list tabs to cardless edge-to-edge lists & fix blank Pull Requests tab

**Files:**
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/App.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/PullRequestList.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/PullRequestCard.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/ContainerList.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/ContainerCard.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/RestartButton.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/DeviceList.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/DeviceCard.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/HostList.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/HostCard.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/ReleaseList.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/ProjectCard.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/StartButton.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/ReleaseButton.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/PromoteButton.kt`
- Update `app/shared/src/androidHostTest/kotlin/org/vorkinn/devi/PullRequestCardTest.kt`

**Changes:**
1. **Pull Requests tab (`App.kt`, `PullRequestList.kt`, `PullRequestCard.kt`):**
   - Change `PullRequestList(prs: List<PullRequest>?, ...)` to accept nullable `prs` and pass `prs` directly from `App.kt` instead of `prs.orEmpty()`.
   - When `prs == null`: show `CenteredLoading()`.
   - When `prs.isEmpty()`: show `EmptyNote("No open pull requests", "Open pull requests across your repositories show up here.")`.
   - Remove `Card` from `PullRequestCard`: render a full-width clickable `Column` (`Modifier.fillMaxWidth().attentionRow(pr.mergeableState == PullRequestMergeableState.CONFLICTING || pr.statusCheckRollupState == PullRequestCheckState.FAILURE || pr.statusCheckRollupState == PullRequestCheckState.ERROR).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)`) followed by `RowDivider()`. Remove outer `PaddingValues(16.dp)` and `Arrangement.spacedBy(8.dp)` from `LazyColumn` (keep bottom padding `16.dp` for scroll breathing room).
2. **Containers tab (`ContainerList.kt`, `ContainerCard.kt`, `RestartButton.kt`):**
   - Use `CenteredLoading()` while `hosts == null`, edge-to-edge `LazyColumn` (no horizontal content padding or card gaps).
   - Remove `Card` from `ContainerCard`: render a full-width `Row` (`Modifier.fillMaxWidth().attentionRow(container.needsALook).semantics(mergeDescendants = true) {}.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp)`) followed by `RowDivider()`.
   - Upgrade `RestartButton` to a `FilledTonalIconButton` with `RoundedCornerShape(8.dp)` and `surfaceContainerHigh` fill (`contentDescription = "Restart ${container.name}"`).
3. **Devices tab (`DeviceList.kt`, `DeviceCard.kt`):**
   - Use `CenteredLoading()` while `shown == null`, edge-to-edge `LazyColumn`.
   - Remove `Card` from `DeviceCard`: render a full-width clickable `Column` with `.attentionRow(device.status?.problem != null)`, `padding(horizontal = 16.dp, vertical = 14.dp)`, pill `Badge`s, and trailing `RowDivider()`.
4. **Hosts tab (`HostList.kt`, `HostCard.kt`):**
   - Use `CenteredLoading()` while `hosts == null`, edge-to-edge `LazyColumn` with tonal `SectionTitle` bands (`"Servers"`, `"Pis"`).
   - Remove `Card` from `HostCard`: render a full-width clickable `Row` (`padding(horizontal = 16.dp, vertical = 14.dp)`), monospace `user@host` subtitle, subtle trailing terminal icon (`ic_tab_hosts`, `contentDescription = null`), and `RowDivider()`.
5. **Releases tab (`ReleaseList.kt`, `ProjectCard.kt`, `StartButton.kt`, `ReleaseButton.kt`, `PromoteButton.kt`):**
   - Use `CenteredLoading()` while `shown == null`, edge-to-edge `LazyColumn` separating projects with a recessed `10.dp` `surfaceContainerLow` band (`border-bottom` `RowDivider()`) instead of card boxes.
   - Remove `Card` from `ProjectCard`: render a full-width `Column` with:
     - Project header (`project.name` + `Versions` pill badges, with `Production` using `Badge(..., accent = true)`).
     - Hairline-divided `RunRow`s (`heightIn(min = 48.dp)`).
     - Clean action footer with rounded-rectangle (`RoundedCornerShape(8.dp)`) aligned buttons (`Release` as `FilledTonalButton` when `Promote` is present, `Promote` as primary `Button`) and **full-width** disabled/started/refusal notes below the button row (while keeping standalone `ReleaseButton(...)` / `PromoteButton(...)` rendering their own notes by default so `ReleaseButtonTest` and `PromoteButtonTest` pass untouched).

- [ ] Add tests in `PullRequestCardTest` covering the `null` loading state (`contentDescription = "Loading"`) and empty list note (`"No open pull requests"`).
- [ ] Apply the cardless flat list updates across all 5 tabs.
- [ ] Run `./gradlew :app:shared:testAndroidHostTest`, verify all list/card/button tests pass, commit.

---

### Task 4: Upgrade Detail Screens & Alerts Screen (Cardless Sections)

**Files:**
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/AlertsScreen.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/AlertCard.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/DeviceDetailScreen.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/ScreenshotSection.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/UpdateSection.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/PullRequestDetailScreen.kt`
- Modify `app/shared/src/commonMain/kotlin/org/vorkinn/devi/MergeButton.kt`

**Changes:**
1. **Alerts Screen (`AlertsScreen.kt`, `AlertCard.kt`):**
   - Replace bare `TopAppBar` with `DeviTopAppBar` and use `CenteredLoading()` when `alerts == null`.
   - Remove `Card` from `AlertCard`: render edge-to-edge rows (`padding(horizontal = 16.dp, vertical = 14.dp)`, clickable or `semantics(mergeDescendants = true)`) separated by `RowDivider()`.
2. **Device Detail Screen (`DeviceDetailScreen.kt`, `ScreenshotSection.kt`, `UpdateSection.kt`):**
   - Replace bare `TopAppBar` with `DeviTopAppBar` and use `CenteredLoading()` when `device == null`.
   - Replace raw `padding(16.dp)` + plain dividers with full-bleed tonal `SectionTitle` bands (`"Actions"`, `"Status"`, `"Vitals"`) and crisp hairline-divided `Field` rows (`padding(horizontal = 16.dp, vertical = 10.dp)`) with tabular-numeral (`tnum`) `FontWeight.Medium` values.
   - Style action buttons (`Take screenshot`, `Check for update`) with `RoundedCornerShape(8.dp)` and give screenshot previews crisp `RoundedCornerShape(6.dp)` clipping + `1.dp` `outlineVariant` border.
3. **Pull Request Detail Screen (`PullRequestDetailScreen.kt`, `MergeButton.kt`):**
   - Replace bare `TopAppBar` with `DeviTopAppBar`.
   - Use full-bleed sections: top summary block (title, author, branch & diff-stat pill badges, status line), tonal `SectionTitle("Checks")` band + hairline-divided `CheckRow`s, tonal `SectionTitle("Description")` band + padded Markdown body.
   - Inside the scrollable `Column`, center the loading spinner horizontally (`Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center)`) when `detail == null && !failed` (avoid `fillMaxSize()` inside `verticalScroll`), keeping `Summary` visible above it as tested by `PullRequestDetailScreenTest`.
   - Anchor the `bottomBar` (`MergeButton`) inside a `Surface(color = MaterialTheme.colorScheme.surfaceContainer)` with a top `1.dp` `RowDivider()`, `padding(horizontal = 16.dp, vertical = 12.dp)` above `safeDrawing` insets, and `RoundedCornerShape(8.dp)` on the Merge button.

- [ ] Apply detail screen and alerts screen updates.
- [ ] Run `./gradlew :app:shared:testAndroidHostTest --tests org.vorkinn.devi.AlertsScreenTest --tests org.vorkinn.devi.AlertsTest --tests org.vorkinn.devi.DeviceDetailScreenTest --tests org.vorkinn.devi.DeviceScreenshotTest --tests org.vorkinn.devi.DeviceUpdateTest --tests org.vorkinn.devi.PullRequestDetailScreenTest --tests org.vorkinn.devi.MergeButtonTest --tests org.vorkinn.devi.NavigationTest`, commit.

---

### Task 5: Full Verification & Polish Check

**Files:** Any formatting or detekt cleanups from Tasks 1–4.

- [ ] Run formatting and all quality & test checks:
  ```bash
  ./gradlew spotlessApply
  ./gradlew spotlessCheck detekt :app:androidApp:lintDebug :app:shared:testAndroidHostTest :app:androidApp:testDebugUnitTest :app:androidApp:assembleDebug
  lefthook run pre-commit --all-files --no-auto-install
  ```
- [ ] Manually inspect (or verify via Compose Preview / emulator) both **Dark mode** and **Light mode** on:
  - Status bar icon contrast (clock, Wi-Fi, battery clearly readable in both modes)
  - Top bar & bottom nav bar separation from edge-to-edge lists
  - Pull Requests empty state and populated rows
  - Containers tab (segmented switch, tonal host band, flat rows with hairline dividers, tonal restart button, red left-edge accent on unhealthy containers)
  - Releases tab (version pills, divided run rows, recessed bands between projects, full-width disabled reason below buttons)
  - Devices, Hosts, Alerts, Device Detail, PR Detail, and Login loading screen.
- [ ] Commit any final fixes.
