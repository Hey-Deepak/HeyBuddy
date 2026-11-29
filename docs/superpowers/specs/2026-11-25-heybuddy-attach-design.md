# `heybuddy` command: open a Mac's live terminal from another machine

Approved on 25 Nov 2026 ("someone will just type a command, and they can use it").

## Why
Every Hey Buddy machine wraps `claude` in tmux, so every session can be opened from elsewhere. The goal: a
teammate (or your own second machine) opens a Mac's Claude session from their own terminal and use it, with the
same live session on both screens, the way the phone does.

## What the user does
```
$ heybuddy                         # first run: "Code from the Mac:" → links, then lists
  1  deepaks-mac   my-project      claude · 4 min
  2  deepaks-mac   heydeepak.dev   claude · 1 h
  Open which? 1                    # only one session → opens straight away
  (live session fills this terminal; both screens stay in sync)
  Enter ~ .                        # detach, like ssh; Claude keeps running on the Mac
```
Also: `heybuddy link <code|link>`, `heybuddy ls`, `heybuddy attach <part of folder name>`, `heybuddy unlink <mac>`,
`heybuddy --help`.

## Decisions
- **Approach A** (picked over a terminal window inside the Mac app, and over ssh + tmux attach): a CLI in the user's
  own terminal, so it works in VS Code, Android Studio, iTerm, Windows Terminal, and on machines without tmux.
- **Full control**: a linked machine can type, like a phone. No watch-only mode in this build.
- Linking uses the existing pairing code, per-device key and Mac proof unchanged. The server sees it as a new
  `DevicePlatform` (`Mac`, `Linux`, `Windows`); the Mac app lists it as "Mac: <name>" with Remove.
- One machine may link to several Macs. Credentials live in `~/.heybuddy/credentials.json` (dir 0700, file 0600).
- Reaching the Mac: the link's hosts in parallel with the Mac proof before the key is sent; never 127.0.0.1
  (no USB route between computers).
- Attach reuses the phone's path: authenticated `POST /terminal/ticket/{id}`, then
  `WS /terminal/{id}?ticket=&cols=&rows=` with binary frames and `{"resize":...}` text frames. The CLI sends no
  `Origin` header.
- Raw terminal and resize via JLine 3 (Mac, Linux, Windows). Detach = Enter ~ . (ssh style).
- Close reasons from `TerminalCloseReasons` print a plain line ("Terminal ended on deepaks-mac").
- Install: on a Mac, setup puts `heybuddy` on PATH as a small script using the Java runtime inside the app
  (`~/Library/Application Support/HeyBuddy/bin/heybuddy`, same rc block). Elsewhere: `./gradlew :cli:installDist`
  with Java 17.

## Not in this build
Watch-only links, a "who is watching" line, Keychain/DPAPI key storage, a native (non-JVM) binary.
