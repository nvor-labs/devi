# Devi

Kotlin Multiplatform: a Ktor server that follows GitHub pull requests and releases, countdown's tablets, the containers
on its hosts and the machines on the tailnet, and a Compose app that lists them, merges and releases.

## Modules

- `:core`: models and RPC contracts shared by the server and the app.
- `:app:shared`: the Compose UI and the client logic.
- `:app:androidApp`: the Android entry point, sign-in with AppAuth and the manifest.
- `app/iosApp`: the Xcode entry point. CI only builds iOS on manual runs for now.
- `:server`: Ktor, the Apollo GitHub client and the container image (Jib).

## Commands

- `./gradlew :app:androidApp:assembleDebug`: build the Android app.
- `./gradlew :server:run`: run the server.
- `./gradlew :server:test`: server tests. They need Docker, for an MQTT broker and an SSH server.
- `./gradlew :app:shared:testAndroidHostTest`: shared app tests.
- `./gradlew :app:androidApp:testDebugUnitTest`: Android app tests.
- `./gradlew :app:shared:iosSimulatorArm64Test`: iOS tests.
- `./gradlew spotlessApply`: format the Kotlin with ktfmt. `spotlessCheck` only checks it.
- `./gradlew detekt`: static analysis, configured in config/detekt/detekt.yml. Fix findings rather than baselining them.
- `./gradlew :app:androidApp:lintDebug`: Android lint of the app and the libraries it uses.
- `./gradlew koverHtmlReport`: test coverage of all four modules, in build/reports/kover.
- `./gradlew buildHealth`: unused and undeclared dependencies. Check its advice before taking it, as it only sees the
  Android and JVM sides of the multiplatform modules.
- `lefthook run pre-commit --all-files --no-auto-install`: the pre-commit checks.

## Build

- Hold the Android Gradle plugin below 9.5.0, which IntelliJ can't sync yet (see renovate.json).
- The configuration cache and build cache are on. At configuration time, read the environment with `providers.*`, never
  `System.getenv()`.

## CI

This repository is public.

- Never use self-hosted runners, and never print container logs in deploy output.
- Pin third-party actions to a commit SHA, with a `# vX.Y.Z` comment.
- Never use `secrets: inherit`. Give each job only the permissions it needs, and guard `checks: write` and
  `security-events: write` against pull requests from forks.
- No `${{ }}` inside `run:`; pass values through `env`.
- zizmor and actionlint must pass.
- all-checks.yml gates pull requests on the workflows in `on.workflow_run.workflows`, so add PR jobs to ci.yml, or add
  the new workflow's name there.
