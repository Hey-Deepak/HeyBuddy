# Testing Hey Buddy

Run one build at a time and close emulators you don't need — parallel Gradle builds have run this Mac out of memory.

## 0. Build everything once (≈10 min, in this order)

```bash
cd ~/AndroidStudioProjects/HeyBuddy
./gradlew --no-parallel :macApp:packageDmg        # Mac app (includes the heybuddy command)
./gradlew --no-parallel :phoneApp:assembleDebug   # Android APK
./gradlew --no-parallel :cli:installDist          # heybuddy for a second machine without the Mac app
scripts/ios-config.sh && (cd iosApp && xcodegen)  # iPhone: analytics config + Xcode project
```

Outputs: `macApp/build/compose/binaries/main/dmg/Hey Buddy-1.0.0.dmg`,
`phoneApp/build/outputs/apk/debug/phoneApp-debug.apk`, `cli/build/install/heybuddy/bin/heybuddy`.

## 1. Mac

1. Open the DMG, drag **Hey Buddy** to Applications.
2. The app isn't signed yet, so the first open needs: right-click → **Open** → **Open**
   (or `xattr -dr com.apple.quarantine "/Applications/Hey Buddy.app"`).
3. Click **Set up this Mac**. Tailscale, Claude Code and tmux turn teal when they're ready.
4. If you already have your own `claude` function or alias, the "Terminal link" row stays amber and leaves your
   `~/.zshrc` alone. Run the wrapper directly to try it:
   `"$HOME/Library/Application Support/HeyBuddy/bin/claude-heybuddy"`. To switch for good, remove your own
   `claude` function, then click **Set up** on that row (it backs the file up first).
5. The pairing screen shows a QR, a 12-character code and Copy.

Hey Buddy uses port 7337 (7338–7340 if that one is busy).

## 2. Android phone

1. Install: `adb install -r phoneApp/build/outputs/apk/debug/phoneApp-debug.apk`
   (or send the APK to the phone and open it).
2. Tailscale must be on (the app checks and sends you to Tailscale if not). A USB cable also works.
3. **Scan the code on your Mac** (or "No camera? Type the code").
4. "Connecting…" → Terminals. Type `claude` in any Mac terminal that uses the wrapper → it appears in the list →
   tap it → live terminal with the key rows.

## 3. iPhone (no paid Apple account needed)

1. Open `iosApp/iosApp.xcodeproj` in Xcode. Signing & Capabilities → Team → your personal Apple ID ("Personal Team").
2. Plug in the iPhone, turn on Developer Mode (Settings → Privacy & Security), pick it as the run target, ▶ Run.
3. First launch: Settings → General → VPN & Device Management → trust your developer profile.
4. A free-account build expires after 7 days; just run it again from Xcode.
5. Simulator alternative: run on "iPhone 17 Pro"; it reaches the Mac directly, no Tailscale needed.

## 4. A second laptop (yours or a teammate's)

- **Mac with Hey Buddy installed:** after setup, `heybuddy` is on the PATH (open a new terminal).
- **Any other machine (Mac/Linux/Windows):** needs Java 17 and the repo → `./gradlew :cli:installDist`, then
  `cli/build/install/heybuddy/bin/heybuddy`.
- Run `heybuddy`, type the code shown on the first Mac → it links and lists that Mac's terminals → pick one.
  Both screens show the same live session; either can type. Leave with **Enter ~ .** (Claude keeps running).
- **Two laptops both ways:** each Mac runs the Mac app; run `heybuddy` on A with B's code and on B with A's code.
- The other Mac must be on the same Tailscale network (or the same phone hotspot).

## 5. What to look at afterwards

- Firebase console → project "Hey Buddy" → Analytics (DebugView/Realtime) and Crashlytics.
- Clarity → "Hey Buddy App" recordings (the terminal and the pairing code are masked) and "Hey Buddy Website".
- Mac and CLI logs: `~/Library/Application Support/HeyBuddy/logs/`, `~/.heybuddy/logs/heybuddy.log`.

## Not tested yet

QR scanning with a real camera; the phone-hotspot route; a real iPhone; Tailscale install on a Mac without it;
the new DMG with the command + analytics inside (built after the last test run); the full QA pass of the
`heybuddy` command in a real terminal.
