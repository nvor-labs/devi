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

Decided: Devi's server takes the picture over the access it already has to the tailnet, with no key of its own. It signs
in as `admin` and runs `grim`, whose picture is piped back, so that nothing is written on the Pi.

- **The command.** The tablets have it: `/usr/local/sbin/kiosk-screenshot` (the-max-mix) runs `grim -t png -` as the
  kiosk user and writes the PNG to standard output.
- **Signing in.** The tablets run Tailscale SSH, which lets Devi in for being nikolai-server on the tailnet. There is no
  key or password, so nothing new in OpenBao.
- **Which tablet.** Devi's list has device IDs and Tailscale's has machine names, with nothing in common. Devi's command
  first looks for the device ID in the Pi's `registry.json`, which has the one in production, and `setup-done.json`,
  which has the one a beta tablet was set up with in dev, as a tablet has another in each. It exits with a status of its own, without a picture, if
  it's another tablet's. Devi asks the machines tagged `tag:kiosk` which are online, at the same time, and remembers in
  memory which one answered, to ask that one first. An ID goes into the command only if it's twelve hex digits.
- **To the phone.** The server holds the PNG in memory and answers the app's call over `/rpc` with it, as base64 rather
  than a JSON list of numbers. It never writes it to disk or logs it. It gives up after 20 seconds or at 20 MB.
- **Host keys** aren't checked, as each Pi makes its own. Devi only connects to addresses from Tailscale's API, and
  Tailscale authenticates the machine behind each. Devi has no secret to give away when it signs in.

## When it fails

| What happened | What the page says |
|---|---|
| No tablet on Tailscale has this ID | It's offline, not on Tailscale or not set up for screenshots |
| The Pi has no `kiosk-screenshot` | Its version is too old |
| `grim` gave no picture | It couldn't take one, and its screen may be asleep |
| No answer in time | It didn't answer |
| The server has no Tailscale client | Devi isn't set up for screenshots |

A sleeping HDMI screen gives a black picture, which is shown as it is.

## By hand

Until these are done the button says that the tablet can't be reached. Nothing else depends on them.

1. In Tailscale's access rules, let nikolai-server, and the devices the owner signs in from, reach `tag:kiosk` on port 22
   and sign in there as `admin` over SSH, with the action `accept`.
2. Then run `sudo tailscale set --ssh` once on each tablet. It has to be done again after a factory reset or a new flash.
   From then on Tailscale answers port 22 on the tablet's Tailscale address, by those rules rather than by SSH keys. SSH
   over the local network stays as it is.

## Approaches

1. **Devi's server, over Tailscale SSH (picked).** No key anywhere, and only Devi's code changes. Tailscale's rules can't
   limit a login to one command, so whatever runs on nikolai-server can become root on the tablets.
2. **Devi's server, with a key locked to the command.** The narrowest access, but Devi was not to get a key.
3. **The app on the phone, over Tailscale SSH or with the user's own key.** Leaves the server out, but it's Android only,
   the phone has to be on the tailnet, and the app needs an SSH client.

## Not included

- A note on the tablet that a screenshot was taken. It would need a change to the tablet's app. Some tablets are in other
  people's homes, and a picture can show what they play, their stops, their parcels or a sign-in code, so they should
  be told that this exists.
- Saving or sharing the picture, a history, waking the screen, and taking screenshots by schedule.

## Left to the builder

The names in the code, the layout of the page, and tests. The server's tests use an SSH server in a container, as the
restarts' do, which lets `admin` in without a key.
