# Hey Buddy — build 1: your Mac's terminals on your phone

Nothing here may depend on anyone's personal files or keys.

## What the user does

1. Downloads the Mac app (DMG), opens it, clicks **Set up this Mac**. The app checks Tailscale, Claude Code,
   tmux and the terminal link, and fixes what it can. macOS asks for a password or an Allow when needed.
2. The Mac then shows one screen: a QR code, a typed code (`K7QM-2XAB-CD9F`) with Copy, and status rows.
3. Installs the phone app (Android or iPhone), scans the QR (or types the code). "Connecting…" checklist.
4. Types `claude` in any terminal on the Mac: VS Code, Android Studio, RustRover/IntelliJ, Terminal, iTerm.
   It appears in the phone's **Terminals** list. Tapping it opens the live terminal with a key row.
5. Later launches: the Mac opens straight on the QR/status screen; the phone opens on its linked Mac's terminals.

## Scope

In: Mac app (Compose Desktop, server inside), Android app, iOS app, pairing with a per-phone key,
terminal list + live terminal, three ways to reach the Mac (Tailscale, phone hotspot, USB cable on Android).
Out (later builds): Allow/Deny cards from Claude hooks, notifications, team/Buddy-to-Buddy linking,
Windows (no tmux), auto-update, signed/notarised DMG (needs the paid Apple account), a web pairing link domain.

## Modules

| Module | Targets | What |
|---|---|---|
| `shared` | android, iosArm64, iosSimulatorArm64, jvm | Wire models, pairing code, constants. No platform code. |
| `designsystem` | android, ios, jvm (CMP) | Theme (Terminal Warmth), shared components. |
| `phoneApp` | android, ios (CMP) | Phone screens, view models, platform pieces. Android application module. |
| `server` | jvm | The engine inside the Mac app: HTTP/WS server, devices, pairing, tmux, setup checks. |
| `macApp` | jvm (CMP desktop) | Mac window + tray, setup and pairing screens. Starts `server`. |
| `iosApp` | Xcode | SwiftUI shell around `phoneApp`'s `MainViewController`, plus the Swift QR scanner. |

## Reaching the Mac

Port `7337` (falls back to 7338–7340 if busy; the port index is in the code).
The phone keeps a list of addresses and tries them all at once with `GET /hello` (1.5 s timeout), using the first
that answers, last good one first:

1. Tailscale IPv4 (`100.x.y.z`) and MagicDNS name — works anywhere.
2. The Mac's address on the phone's **hotspot** — works with no internet and no Tailscale.
3. `127.0.0.1` — **USB cable** (Android only): the Mac runs `adb reverse tcp:7337 tcp:7337` for every
   authorised device it sees (adb from `ANDROID_HOME`, `~/Library/Android/sdk/platform-tools`, or PATH).
   The Android emulator also lands here via `10.0.2.2`, which reaches the Mac as loopback.

The server admits a connection only when it is loopback, arrives on the Tailscale interface
(`100.64.0.0/10`, `fd7a:115c:a1e0::/48`), or comes from the Mac's current default gateway when that gateway
is a private IPv4 (the phone's hotspot). Everything else is refused before routing. Ported from Buddy's
`NetworkAccessPolicy` + `HotspotGateway`.

## Pairing and keys

- **Pairing code**: 12 Crockford base32 characters shown as `XXXX-XXXX-XXXX` = 60 bits:
  Mac IPv4 (32) | port index (2) | secret (26). The IPv4 is the Tailscale one if up, else the hotspot one.
  Typing it is enough: no server, no name lookup. Input is forgiving (case, dashes, spaces, `O→0`, `I/L→1`).
- The code lives 10 minutes, is replaced after each successful pairing, and is burned after 5 wrong tries.
  Comparison is constant time.
- **QR** = `heybuddy://pair?code=XXXX-XXXX-XXXX&mac=<name>&hosts=<comma list>` (the code carries the port).
  `hosts` adds the MagicDNS name and other addresses as fallbacks. The same link opens the app when tapped
  (Android intent filter, iOS URL scheme).
- `POST /pair` returns a **per-phone key** (32 random bytes, base64url). The Mac stores only its SHA-256.
  The phone keeps it in the Android Keystore / iOS Keychain and sends `Authorization: Bearer <deviceId>.<key>`
  on every call. No key, no access, even on the same tailnet. **Remove** on the Mac deletes that phone's key.

## HTTP API (port 7337, JSON)

| Call | Auth | Answer |
|---|---|---|
| `GET /hello[?device=&nonce=]` | none | `{"app":"hey-buddy","protocol":1,"proof"?}` — `proof` = HMAC-SHA256(SHA-256(key), nonce) for a known device. The phone sends its key to an address only after checking this, so a fake server on the phone's 127.0.0.1 gets nothing. Pairing tries 127.0.0.1 last. |
| `POST /pair` `{code, deviceName, platform}` | code | `{deviceId, deviceKey, macName}`; 401 `{error:"wrong_code", attemptsLeft}`; 410 `{error:"code_expired"}` |
| `GET /mac` | key | `{macName, deviceName}`; 401 when this phone was removed |
| `GET /terminals` | key | `[{id, folder, command, startedAtEpochMs, attachedClients}]` |
| `POST /terminal/ticket/{id}` | key | `{ticket}` — single use, 30 s, bound to that terminal |
| `WS /terminal/{id}?ticket=&cols=&rows=` | ticket | binary frames = terminal bytes both ways; text `{"resize":{"cols","rows"}}`, `{"scroll":N}` |
| `POST /unpair` | key | 204; the Mac forgets this phone |

Any request carrying an `Origin` header is refused, except the terminal WebSocket (the web view sends
`Origin: null`), which needs a ticket. This blocks web pages in the Mac's own browser.

## Terminals

- Setup installs `~/Library/Application Support/HeyBuddy/bin/claude-heybuddy` (port of Buddy's
  `scripts/claude-buddy` without the channel) and a marked block in `~/.zshrc` (or the bash login file):
  `# >>> hey buddy >>>` … `# <<< hey buddy <<<` defining `claude`, with a timestamped backup first.
  A user's own `claude` function is left alone (amber row). A plain path alias is replaced and its path becomes
  the real binary. Every IDE terminal starts the user's shell, so VS Code, Android Studio, RustRover and
  IntelliJ all get it; terminals opened before setup need reopening once.
- The wrapper runs Claude in `tmux new-session -s heybuddy-<folder>-<pid>` with status off, mouse on,
  destroy-unattached on (closing the Mac tab ends it), and hands the environment over through a 0600 file.
- The server lists `heybuddy-*` tmux sessions and attaches with `tmux -u attach-session -t =<id>` in a pty
  (pty4j), relaying bytes. Every tmux call passes `-u`: opened from Finder the app has no LANG, and tmux would
  otherwise turn the tabs in `list-sessions -F` into `_`. Scroll types SGR wheel events (`ESC[<64;1;1M` up,
  `ESC[<65;1;1M` down, one per 3 lines) into the attached pane; with mouse on, tmux passes them to a fullscreen
  mouse app (Claude Code's `"tui": "fullscreen"`) or scrolls a normal pane in copy-mode, which typing leaves.
  Ported from Buddy's `terminal/` package.

## Mac setup checks (in this order)

| Check | Pass | Fix the app runs |
|---|---|---|
| Tailscale | CLI found and `status --json` says Running | Not installed: download `pkgs.tailscale.com/stable/Tailscale-latest-macos.pkg`, verify with `spctl --assess --type install` that the origin is `Developer ID Installer: Tailscale Inc. (W5364U7YZB)`, then `installer` via the macOS password dialog. Then open Tailscale so macOS shows its own Allow dialogs. Signed out: `tailscale login`, open the URL it prints. Already running (any variant, incl. Homebrew `tailscaled`): skipped. "Continue without Tailscale" is allowed (hotspot/USB only). |
| Claude Code | `claude` found (login-shell PATH, `~/.claude/local`, `~/.local/bin`, Homebrew, npm global) | Amber row with a link to the official install page. Never pipes a remote script. |
| tmux | found | `brew install tmux` if Homebrew exists, else a row explaining how. |
| Terminal link | wrapper + rc block in place | Installs them (backup first). |

## Phone screens

Tailscale check (Android: app installed + VPN up; iOS can't see other apps, so it skips and explains on
failure) → Link (Scan button; "No camera? Type the code") → Connecting checklist → Terminals list
(folder name, command, age; empty state says "type claude in any terminal on your Mac"; refresh every 3 s)
→ Terminal (top bar with folder name and "Reconnecting…", xterm.js web view, key rows
Esc Tab ⇧Tab Ctrl ^C / ← ↓ ↑ → ⏎, ended banner with Reconnect). 401 anywhere → "This phone was removed".
Scanner: Google code scanner on Android (no camera permission); AVFoundation scanner in Swift on iOS.

## Storage

Mac: `~/Library/Application Support/HeyBuddy/` (0700): `devices.json` (0600), `bin/`, `logs/`.
Phone: linked Mac (name, addresses, port, deviceId) in settings; the key in Keystore/Keychain.

## Privacy

Shown where each app is first met (Mac setup footer, phone Link screen, `heybuddy --help`): "Hey Buddy sends
anonymous usage and crash reports to improve the app. Your terminal and code never leave your devices."

- What is sent: event names with kinds and counts only (`pair_error` kind, `terminals_list` count bucket, platform).
  Never codes, keys, tickets, addresses, Mac or phone names, folder names, terminal text or error messages
  (errors go as their type and where they happened).
- Phone: Firebase Analytics + Crashlytics (breadcrumbs per step, handled errors as non-fatals) and Clarity
  session replay on the setup screens only (Tailscale check, Link; paused while the code field shows). Every
  later screen shows a Mac or folder name, so replay pauses there (`Screen.REPLAY_ROUTES`); Clarity masks views,
  not single Compose elements, and the terminal web view is masked as well.
- Mac app and `heybuddy`: GA4 Measurement Protocol, batched on a background thread, with a random install id
  (`analytics-id` in the data dir / `~/.heybuddy`). `HEYBUDDY_NO_ANALYTICS=1` turns it off.
- Local logs a user can send us: Mac `~/Library/Application Support/HeyBuddy/logs/heybuddy.log`,
  CLI `~/.heybuddy/logs/heybuddy.log` (both size-capped).
- Open source: IDs live only in git-ignored `local.properties`, `google-services.json` and
  `GoogleService-Info.plist`; a build without them has analytics off and still runs. `scripts/secret-guard.sh`
  (pre-commit and CI) blocks keys and those files.

## Known limits of build 1

- Transport is plain http/ws. Tailscale encrypts and authenticates it (WireGuard), but the hotspot and USB routes
  don't. The Mac proof stops a fake server from collecting the key, but a relay that forwards `/hello` to the real
  Mac would still pass it. So the phone tries 127.0.0.1 only when it is likely real (Android: adb on and USB power;
  iOS: simulator only). Next build: TLS with a self-signed Mac certificate pinned at pairing.
- On home Wi-Fi the router is the default gateway, so the hotspot rule admits it to `/hello` and `/pair`
  (everything else still needs a key).
- iOS needs `NSAllowsArbitraryLoads` (ATS can't name the Tailscale range); App Store review will ask why.

## Decided

- Package / bundle ids: `com.heybuddy.*` (25 Nov).
- Apple developer account: not needed for now; the team builds from source.

## Open decisions

- A web link domain so a pairing link opens the store when the app isn't installed.
