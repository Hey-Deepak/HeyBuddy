# CLAUDE.md

Hey Buddy: see and answer your Mac's Claude Code terminals from your phone.
This is the **public product**. Buddy (`../Buddy`) is the playground; ideas move here only once they work there.
Nothing here may read or depend on anyone's personal files or keys.

- Design: `docs/design.md`. Code style: `docs/code-style.md` (follow it).
- Modules: `shared` (wire models, pairing code), `base` (BaseViewModel, TaskState, theme), `server` (engine inside
  the Mac app), `macApp` (Compose Desktop), `phoneApp` (Android + iOS, CMP), `iosApp` (Xcode shell),
  `cli` (`heybuddy`), `telemetry` (GA4 Measurement Protocol + local log for the Mac app and CLI).
- Analytics/crash IDs come only from git-ignored `local.properties`, `google-services.json`, `GoogleService-Info.plist`;
  without them every app builds and runs with analytics off. See "Privacy" in `docs/design.md`.

## Build & run

```bash
./gradlew :shared:jvmTest :server:test          # unit tests
./gradlew :macApp:run                           # Mac app (server on port 7337)
./gradlew :macApp:packageDmg                    # unsigned DMG
./gradlew :phoneApp:installDebug                # Android app
./gradlew :telemetry:checkAnalytics               # GA4 events through Google's validator
scripts/ios-config.sh && cd iosApp && xcodegen && xcodebuild -project iosApp.xcodeproj -scheme iosApp \
  -destination 'platform=iOS Simulator,name=iPhone 17 Pro,OS=26.4' build   # iOS app (pin OS: "latest" may be a runtime with no such device)
```

## Branching

`dev/main` is where work happens; `main` gets merged into only when everything works.
Feature branches: `dev/<name>/feature/<desc>`, `dev/<name>/fix/<desc>`.
Never commit or push without the maintainer's OK; no AI attribution in commits.

## Security rules

- Every call except `/hello` and `/pair` needs the per-phone key; the terminal socket needs a one-time ticket.
- The server admits only loopback, the Tailscale interface and the phone hotspot gateway.
- Requests with an `Origin` header are refused (except the ticketed terminal socket).
- Never log keys, codes or tickets. Never pipe a remote script into a shell. Verify installer signatures.
