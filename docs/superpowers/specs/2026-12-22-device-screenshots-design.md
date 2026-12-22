# Screenshots of the tablets

## Why

To see what a tablet shows right now from Devi, when it's acting up, without a computer or asking whoever has it.
(The reason is our reading of the request, not something that was said.)

## What it does

- A tablet's page gets a **Take screenshot** button, in Production and Dev alike.
- The picture shows on that page with the time it was taken. Tapping it opens it full screen, where it can be zoomed.
  Taking another replaces it. It's gone once the page is left.
- When it fails, the page says why in plain words, and the button can be tapped again.
- Everyone who can sign in to Devi can use it, as with restarting containers.

## How

Decided: Devi signs in as `admin`, with a pre-packaged command which runs `grim` and pipes the picture back, so that
nothing is written on the Pi.

- **The command.** The tablets have it: `/usr/local/sbin/kiosk-screenshot` (the-max-mix) runs `grim -t png -` as the
  kiosk user and writes the PNG to standard output.
- **The key.** Devi has a key pair of its own. Its line in `admin`'s `authorized_keys` starts with
  `restrict,command="…"`, so whatever the key asks for, the tablet runs that command and nothing else. The line is added
  by hand on each tablet, outside the block that `kiosk-ssh-keys` fetches from GitHub, so it outlives updates and those
  fetches. A factory reset or a new flash removes it. The key must not go on GitHub, where it would be an unrestricted
  one.
- **Which tablet.** Devi's list has device IDs and Tailscale's has machine names, with nothing in common. Devi sends the
  device ID as the SSH command. The forced command compares it with the one in the Pi's `registry.json`, and exits with a
  status of its own, without a picture, if it's another tablet's. Devi asks the machines tagged `tag:kiosk` which are
  online, at the same time, and remembers in memory which one answered, to ask that one first.
- **To the phone.** The server holds the PNG in memory and answers the app's call over `/rpc` with it, as base64 rather
  than a JSON list of numbers. It never writes it to disk or logs it. It gives up after 20 seconds or at 20 MB.
- **Host keys** aren't checked, as each Pi makes its own. Devi only connects to addresses from Tailscale's API, and
  Tailscale authenticates the machine behind each. A key pair's private half is never sent when signing in.

## When it fails

| What happened | What the page says |
|---|---|
| No tablet on Tailscale has this ID | It's offline, not on Tailscale or not set up for screenshots |
| The Pi has no `kiosk-screenshot` | Its version is too old |
| `grim` gave no picture | It couldn't take one, and its screen may be asleep |
| No answer in time | It didn't answer |
| The server has no key or no Tailscale client | Devi isn't set up for screenshots |

A sleeping HDMI screen gives a black picture, which is shown as it is.

## By hand, before it's merged

1. Make the key pair, and store the private key in OpenBao at `secret/devi/screenshot-ssh`, field `private_key_base64`.
   The deploy fails without it, so the pull request stays a draft until then.
2. Add the key's line to each tablet. The README gets the exact command.
3. Check that Tailscale's access rules let nikolai-server reach `tag:kiosk` on port 22.

## Approaches

1. **As `admin`, with a key locked to the command (picked).** Only Devi's code changes, and it works on the tablets'
   current version. Each tablet needs a line added by hand, again after a reset.
2. **As `admin`, with an ordinary key.** No forced command to write, but Devi's server would hold root on every tablet.
3. **As a user of its own, in the tablets' image.** Nothing to do by hand on each tablet, but it takes a release of
   the-max-mix and an update of each tablet.

## Not included

- A note on the tablet that a screenshot was taken. It would need a change to the tablet's app. Some tablets are in other
  people's homes, and a picture can show what they play, their stops, their parcels or a sign-in code, so they should
  be told that this exists.
- Saving or sharing the picture, a history, waking the screen, and taking screenshots by schedule.

## Left to the builder

The names in the code, the layout of the page, and tests. The server's tests use an SSH server in a container, as the
restarts' do, with the same forced command as the README gives.
