# Hey Buddy

**Your Mac's Claude Code terminals, live on your phone.**

Start `claude` in any terminal on your Mac: VS Code, Android Studio, IntelliJ or RustRover, Terminal, iTerm.
Then pick up your phone and keep going. You see the same session, live, and you can type into it. When you get
back to your desk, it's all still there.

> **Early beta (v0.1.0).** It works end to end, but expect rough edges. The Mac app is not signed by Apple yet,
> and the iPhone app is not on the App Store yet. See [Install](#install) for what that means.

---

## How it works

```
 Your Mac                                    Your phone
┌──────────────────────────────┐            ┌──────────────────┐
│ VS Code / Android Studio /   │            │  Hey Buddy app   │
│ Terminal  ──  claude         │            │                  │
│        │                     │  Tailscale │  Terminals       │
│        ▼                     │  hotspot   │   ▸ my-app       │
│   tmux session  ◄────────────┼────────────┼─► live terminal  │
│        ▲                     │  USB cable │                  │
│   Hey Buddy Mac app          │            │                  │
└──────────────────────────────┘            └──────────────────┘
```

1. The **Hey Buddy Mac app** runs a small server on your Mac. It sets up a `claude` wrapper so every Claude Code
   session you start runs inside tmux, which lets more than one screen watch it at once.
2. The **phone app** pairs with your Mac once, by scanning a QR code. After that it lists your live Claude
   sessions. Tap one to open it.
3. Closing the terminal tab on your Mac ends that session. Closing the phone app never does.

Your phone reaches your Mac in one of three ways, and Hey Buddy picks whichever works:

- **Tailscale**: works from anywhere (free for personal use).
- **Your phone's hotspot**: no internet or Tailscale needed when the Mac is on your hotspot.
- **USB cable**: Android only.

## What you need

- A Mac with Apple silicon (M1 or newer)
- [Claude Code](https://docs.anthropic.com/en/docs/claude-code) installed and signed in
- [Homebrew](https://brew.sh). The Mac app uses it to install tmux if you don't have it.
- An Android phone or an iPhone
- [Tailscale](https://tailscale.com) on both, for use away from your desk. The Mac app helps you set it up.

## Install

Download everything from the **[latest release](../../releases/latest)**.

### 1. Mac

1. Open `HeyBuddy-<version>-mac.dmg` and drag **Hey Buddy** into Applications.
2. The app isn't signed by Apple yet, so macOS blocks the first open. Right-click the app → **Open** → **Open**.
   You only need to do this once.
3. Click **Set up this Mac**. The app checks Tailscale, Claude Code, tmux and the `claude` terminal link, and
   fixes what it can. macOS asks for your password or an **Allow** when it needs one.
4. You'll see a QR code and a 12-character code. Leave this screen open.

### 2. Android

1. On your phone, download `HeyBuddy-<version>-android.apk` and open it.
   Android asks you to allow installs from your browser or file manager once.
2. Open Hey Buddy → **Scan the code on your Mac**. No camera? Tap **Type the code** instead.

### 3. iPhone

There's no App Store build yet. You can build it yourself for free with Xcode and an Apple ID:
open `iosApp/iosApp.xcodeproj`, pick your Apple ID as the team, plug in your iPhone and press Run.
A free Apple ID build lasts 7 days. Then run it again.

### 4. Use it

Open a **new** terminal on your Mac and type `claude`. Within a few seconds it shows up in the phone's
**Terminals** list. Tap it.

## Use it from another computer too

The `heybuddy` command opens your Mac's live sessions from another laptop: yours, or a teammate's you trust.

```bash
heybuddy            # type the code from the Mac app, then pick a session
```

- On a Mac that has Hey Buddy, `heybuddy` is ready in any new terminal.
- On any other machine, download `heybuddy-cli-<version>.zip` from the release. You need Java 17.
- Both screens show the same session and both can type. Press **Enter, then `~`, then `.`** to leave.
  Claude keeps running.
- The other computer needs to be on the same Tailscale network as your Mac.

## Security

Hey Buddy gives a device full control of your terminal, so it's strict about who gets in:

- **Pairing:** a one-time code. It expires after 10 minutes and stops working after 5 wrong tries.
- **Your own key for each device:** every phone or computer gets its own key. It lives in the phone's secure
  storage (Android Keystore / iOS Keychain). The Mac keeps only a fingerprint of it.
- **Being on your Tailscale network is not enough.** A device without its key gets nothing.
- **Remove a device:** click **Remove** on the Mac and that key stops working at once.
- **The Mac checks who's asking:** it answers only itself, your Tailscale network and your phone's hotspot.
  Everything else is refused, and web pages in your browser can't talk to it.
- The phone checks it's really your Mac before it sends its key.

Found a security problem? Please don't open a public issue. Email the maintainer instead (see the GitHub profile).

## Privacy

Your terminal, your code and what you type **never leave your devices**. They go straight from your Mac to
your phone and are never sent to us.

To find bugs and see which steps confuse people, the apps send **anonymous** usage and crash reports:

- **What's sent:** which step happened ("pairing worked", "terminal opened", "setup check failed: Tailscale"),
  the type of error, and the device model and OS.
- **Never sent:** codes, keys, addresses, Mac or phone names, folder names, terminal content.
- **Tools:** Firebase Analytics and Crashlytics, plus Microsoft Clarity screen recordings in the phone app.
  Recordings cover only the setup screens. They stop before any screen that shows your Mac's name, folders or
  terminal, and pause while you type the pairing code.
- **Turn it off:** on the Mac and for `heybuddy`, set `HEYBUDDY_NO_ANALYTICS=1`.
- If you build from source without our config files, analytics is off.

## Parts

Small plugins for Claude Code. They work without the Mac app and the phone, and each says in its own README what it does and what it can't.

- [Buddy](parts/buddy): an assistant that begins empty, learns from how you work after your yes, speaks first, and waits before it sends or deletes.
- [notes-keeper](parts/notes-keeper): keeps a history of the notes Claude Code reads, and says so when one is gone or cut short.

## Build from source

You need JDK 17, Android SDK and Xcode 26 (for the iPhone app).

```bash
./gradlew :macApp:packageDmg        # Mac app (DMG)
./gradlew :phoneApp:assembleDebug   # Android APK
./gradlew :cli:installDist          # heybuddy command
./gradlew :server:test :cli:test    # tests
```

Copy `local.properties.example` to `local.properties` for the SDK path. Analytics keys are optional.

## Not there yet

- Windows (tmux doesn't run there)
- A signed, notarised Mac app and auto-updates
- App Store and Play Store builds
- Allow/Deny prompts and notifications on the phone

## License

[Apache License 2.0](LICENSE)
