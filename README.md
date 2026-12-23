This is a Kotlin Multiplatform project targeting Android, iOS, Server.

* [/app/iosApp](./app/iosApp/iosApp) contains an iOS application. Even if you’re sharing your UI with Compose
  Multiplatform,
  you need this entry point for your iOS app. This is also where you should add SwiftUI code for your project.

* [/app/shared](./app/shared/src) is for code that will be shared across your Compose Multiplatform applications.
  It contains several subfolders:
    - [commonMain](./app/shared/src/commonMain/kotlin) is for code that’s common for all targets.
    - Other folders are for Kotlin code that will be compiled for only the platform indicated in the folder name.
      For example, if you want to use Apple’s CoreCrypto for the iOS part of your Kotlin app,
      the [iosMain](./app/shared/src/iosMain/kotlin) folder would be the right place for such calls.
      Similarly, if you want to edit the Desktop (JVM) specific part, the [jvmMain](./app/shared/src/jvmMain/kotlin)
      folder is the appropriate location.

* [/core](./core/src) is for the code that will be shared between all targets in the project.
  The most important subfolder is [commonMain](./core/src/commonMain/kotlin). If preferred, you
  can add code to the platform-specific folders here too.

* [/server](./server/src/main/kotlin) is for the Ktor server application.

### Running the apps

Use the run configurations provided by the run widget in your IDE's toolbar. You can also use these commands and
options:

- Android app: `./gradlew :app:androidApp:assembleDebug`
- Server: `./gradlew :server:run`
- iOS app: open the [/app/iosApp](./app/iosApp) directory in Xcode and run it from there.

### Running tests

Use the run button in your IDE's editor gutter, or run tests using Gradle tasks:

- Android tests: `./gradlew :app:shared:testAndroidHostTest`
- Android app tests: `./gradlew :app:androidApp:testDebugUnitTest`
- Server tests: `./gradlew :server:test`, which need Docker running, for an MQTT broker and an SSH server
- iOS tests: `./gradlew :app:shared:iosSimulatorArm64Test`
- Coverage: `./gradlew koverHtmlReport`, which writes `build/reports/kover/html`. CI puts the figures in each run's
  summary.

### Formatting and lint

- Format the Kotlin: `./gradlew spotlessApply` (`spotlessCheck` only checks)
- Static analysis: `./gradlew detekt`
- Android lint: `./gradlew :app:androidApp:lintDebug`

CI runs all three.

### Dependencies and image

`./gradlew buildHealth` lists unused and undeclared dependencies; the
[Dependency analysis](./.github/workflows/dependency-analysis.yml) workflow runs it on demand. Treat its advice with care:
it only sees the Android and JVM sides of the multiplatform modules. Deploy scans the server's image with Trivy and
reports what it finds to code scanning.

### Git hooks

The pre-commit hook scans for secrets and checks Kotlin formatting, the workflows, the compose file and JSON files. It needs Docker
running for the compose check. To install it:

```shell
brew install lefthook gitleaks actionlint zizmor && lefthook install
```

### Deployment

Every push to main builds the server's container image, pushes it to `ghcr.io/nvor-labs/devi-server` under the commit's
SHA, and runs it on `nikolai-server` with [docker-compose.yml](./docker-compose.yml). The
[Deploy](./.github/workflows/deploy.yml) workflow does this, and can also be run by hand from main.
`./gradlew :server:buildImage` builds the image locally, to `server/build/jib-image.tar`.

- **Secrets** live in OpenBao. [secrets-map.json](./secrets-map.json) says where each one is; the server's own are the
  client ID, private key and webhook secret of its GitHub App, at `secret/devi/github-app`. The workflow reads them when
  it deploys, so run it again after changing one.
- **Permissions:** the GitHub App needs read access to checks and commit statuses, and read and write access to pull
  requests and contents, which merging from the app uses. It should have read and write access to workflows too: without
  it GitHub is likely to refuse to merge a pull request which changes `.github/workflows`, going by others' reports
  rather than GitHub's docs. The Releases tab needs read and write access to actions, to show runs and start promotions.
- **Webhooks:** the GitHub App sends them to `https://devi.vorkinn.org/webhooks/github`, and the server refetches what
  changed. It needs these events: Pull request, Pull request review, Pull request review comment, Pull request review
  thread, Issue comment, Check run, Check suite, Status, Push, Workflow run, Workflow job and Release. The server also
  fetches every open pull request and project each 15 minutes, for any delivery it missed. Without Workflow job, that's
  also how late the jobs of a run are, and its wait for approval. To run the endpoint locally, set
  `GITHUB_WEBHOOK_SECRET`.
- **Releases:** the Releases tab shows the workflows whose file has the comment line `# dashboard: release`, as the
  GitHub dashboard does. In a repository which marks none, those named after a release, promotion or deployment count.
  Devi makes a release by publishing one on GitHub, whose tag starts the project's workflow. It promotes one by running
  `promote.yml` with the version as its input `tag`, or `beta` where a stable release is made from a beta. Approving a
  promotion is done on GitHub. A run folds out into its jobs. GitHub's API doesn't say which of them need which, so the
  server reads that from the workflow's file, and from those it calls in the same repository, as of the run's commit.
- **To roll back**, re-run the `deploy` job of an earlier Deploy run, which starts that run's image again. GitHub allows
  this for 30 days. The next push to main deploys main again, so revert the bad commit too. A failed deploy doesn't
  bring the previous container back by itself.
- **To reach the server**, use `wss://devi.vorkinn.org/rpc`, which Traefik serves, on the host's k3s
  cluster (its route is in [cluster](https://github.com/nvor-labs/cluster)'s `home/ingress.yaml`). An SSH tunnel, `ssh -L 8090:127.0.0.1:8090 <user>@nikolai-server`, also works, with the server on `localhost:8090`.
- **Notifications:** apps register their Firebase installation ID over `/rpc`, and the server keeps them on the `data`
  volume. It tells them through Firebase Cloud Messaging when a pull request's checks fail, it gets a merge conflict or
  it's ready to merge, and when a running container's healthcheck starts to fail. That uses the service account key at
  `secret/devi/firebase`, field `service_account_base64`. A container's comes up to a minute late, as its host reports
  each minute, and not at all while Devi is down. Once a pull request is merged or closed, what was said about it
  leaves the app's list and the phone, within 15 minutes if GitHub's webhook didn't arrive.
- **Notifications from other apps:** any container on nikolai-server can send one. It comes to the phone, and the server
  keeps the latest 100, of every kind, on the `data` volume for the app to list behind its bell. The endpoint takes
  [ntfy's format](https://docs.ntfy.sh/publish/), of which it uses the title, the message and the link:

  ```shell
  curl -H "Title: Backup failed" -H "Click: https://backup.vorkinn.org" -d "Disk full" http://devi:8081/notify/backup
  ```

  - **Where:** port 8081, which nothing else uses. Containers on the `edge` network find it at `http://devi:8081`, and
    those on the host's network, or the host itself, at `http://127.0.0.1:8091`.
  - **Access:** it asks for no token, so everything that can reach the port can send, under any name. Never publish it
    beyond the loopback or add a route in Traefik for it. `https://devi.vorkinn.org/notify` doesn't exist.
  - **Senders:** the last part of the URL is the sender's name, with letters, digits, `-` and `_`. It needs no setup. An
    app which knows ntfy takes `http://devi:8081/notify` as its server and the name as the topic.
  - **Limits:** a link has to be `https://`, or it's left out. The title and the message can be 4 KB together, and each
    sender can send 30 a minute.
  - **Asking:** a `Choices: Approve, Deny` header, or `"choices": [...]` in JSON, puts up to three buttons of up to 40
    characters each on the notification and on its card in the app. The first one tapped is the answer, and it's final.
    Devi publishes it as `{"id": "<id>", "choice": "Approve", "answeredAt": "<time>"}` to
    `devi/notifications/<id>/response` on an MQTT broker of its own, where it's retained for a week:

    ```shell
    id=$(curl -s -H "Choices: Approve, Deny" -d "Deploy to production?" http://devi:8081/notify/ci | jq -r .id)
    mosquitto_sub -h devi-mqtt -t "devi/notifications/$id/response" -C 1
    ```

    The broker is at `devi-mqtt:1883` on the `edge` network and `127.0.0.1:1884` on the host. Like the endpoint it asks
    for no password, so everything that can reach it reads every answer, and nothing else. Only the server publishes
    there, with the password at `secret/devi/mqtt`, field `password`. Tapping a button on the phone opens Devi, which
    sends the answer once it's signed in. While the broker is down the server holds the answers in memory.
  - **Taking one back:** the answer has the `id` Devi keeps the notification under. The sender removes it from the
    app's list and the phone with `curl -X DELETE http://devi:8081/notify/backup/<id>`, as ntfy deletes one. It's 404
    under another name, or once the notification is no longer among the latest 100.
- **Tablets:** the server follows them on the MQTT brokers which countdown-server publishes their reports to in dev and
  in production, as the user `devi`. The passwords are the ones countdown-server uses, at
  `secret/countdown/dev/mqtt-devi` and `secret/countdown/prod/mqtt-devi`. The server reaches the brokers over the
  tailnet, by the hosts' names in docker-compose.yml. An environment without a host there is off. To follow tablets when
  running locally, set `COUNTDOWN_DEV_MQTT_HOST` and `COUNTDOWN_DEV_MQTT_PASSWORD`.
- **Containers:** on each of those hosts Telegraf publishes every container's state to the same broker each minute, and
  the server follows them over the same connection. A message lapses after five minutes, which is how a removed
  container leaves the list. The broker doesn't tell of that, so the server keeps the time itself while it's connected.
- **Restarting a container:** the app's button has the server sign in to the container's host over SSH, as the user
  `devi-restart`, with the key at `secret/devi/restart-ssh`, field `private_key_base64`. The host runs the same script
  whatever that key asks for, which takes the name of one container and restarts it. server-config sets the user up on
  nikolai-server; countdown-prod isn't in there, so on it that was done by hand. Everyone who can sign in to the app can
  restart every container it lists, in production too, and Devi's own, which leaves the app without an answer. Each
  host's address and public key are in docker-compose.yml. To restart containers when running locally, set
  `COUNTDOWN_DEV_SSH_HOST`, `COUNTDOWN_DEV_SSH_HOST_KEY` and `RESTART_SSH_PRIVATE_KEY_BASE64`.
- **A container's logs:** the button beside the one for restarting opens VictoriaLogs' own UI in the browser, at
  `logs.countdown.build` for dev and `logs.countdown.run` for production, on what the container logged in the last
  hour. It asks for `{service="<the container's name>"}`, on whichever host. That finds the containers whose Compose
  file sets Docker's log tag to their name, as countdown-server's and countdown's do. The others on nikolai-server,
  Devi's own among them, are shipped without a `service`, so their button opens an empty result. The server has no part
  in it: the app builds the link.
- **Screenshots of tablets:** the button on a tablet's page has the server sign in to its Pi over
  [Tailscale SSH](https://tailscale.com/kb/1193/tailscale-ssh), as `nikolai`, and run the `kiosk-screenshot` which every
  tablet has. The picture is piped to the app: neither the Pi nor the server keeps it. The app only does when someone
  saves it to the phone's gallery, which takes Android 10. There is no key, as Tailscale lets
  the server in for running on nikolai-server. Everyone who can sign in to the app can take one, and it can show what
  someone plays, their stops or a sign-in code, so tell whoever has the tablet. The server finds the right Pi by asking
  all those with `tag:kiosk` which are online. This has to be set up by hand, in this order:

  1. In [Tailscale's access rules](https://login.tailscale.com/admin/acls), let nikolai-server and your own devices reach
     port 22 of `tag:kiosk`, unless a rule does already, and sign in there. The source is the account which
     nikolai-server is signed in to Tailscale with, or its tag if it has one. Yours has to be there too, or you can no
     longer reach the tablets over the tailnet with SSH after the next step. The action can't be `check`, as nobody is
     there to answer it:

     ```json
     "ssh": [{ "action": "accept", "src": ["<account or tag>"], "dst": ["tag:kiosk"], "users": ["nikolai"] }]
     ```

  2. Turn Tailscale SSH on with `sudo tailscale set --ssh`, once on each tablet which joined the tailnet before the-max-mix
     did so by itself. A tablet which joins now has it on. The command cuts off SSH connections which are open over the
     tailnet. From then on Tailscale answers SSH there by the rules above, whatever keys the tablet has. SSH over the
     local network stays as it is.

  The rules can't limit a login to one command, so whatever runs on nikolai-server can then do everything as root on the
  tablets, as can every other device the source covers.
- **Updating a tablet:** the button under the one for a screenshot has the server sign in to the tablet the same way and
  start its `kiosk-update.service`, as Check for updates on its own screen does. The tablet installs what is new on its
  channel in the background and then restarts into it after a countdown of 20 seconds, unless someone there taps Not
  now. The app says what the channel has, not whether the installation succeeds: once it has, the tablet reports its new
  version. Everyone who can sign in to the app can start one.
- **Hosts:** the app's Hosts tab lists the Pis and servers on the tailnet, and tapping one opens an `ssh://` link in the
  phone's SSH app, such as ConnectBot. That app needs a key which the host lets in, unless it has Tailscale SSH. A Pi
  also has a screen button, which opens `vnc://<the Pi's name on the tailnet>:5900` in the phone's VNC app: the Pi
  serves its screen there to the tailnet, with no password, so the tailnet's access rules decide who can open it. If the
  phone isn't on the tailnet, Devi first has the Tailscale app connect, on Android only, and waits up to 10 seconds for
  it. The server reads the list from Tailscale's API every 30 seconds while someone looks at it, as an OAuth client with
  only the scope `devices:core:read`, at `secret/devi/tailscale`. Machines tagged `tag:kiosk` are Pis and other Linux
  machines servers; `TailscaleHosts.kt` says which are left out, and which account each is signed in to. To list them
  when running locally, set `TAILSCALE_CLIENT_ID` and `TAILSCALE_CLIENT_SECRET`.
- **Sign-in:** the RPC endpoint takes a token from [Pocket ID](https://id.vorkinn.org) as a bearer token. The server
  needs `OIDC_ISSUER` and `OIDC_CLIENT_ID`, which docker-compose.yml sets, and doesn't start without them.

---

Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html)…
