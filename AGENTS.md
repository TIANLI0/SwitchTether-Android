# Working on SwitchTether for Android (humans and coding agents)

The native Android client of SwitchTether. The desktop app, the Remote Core and the wire
protocol live in https://github.com/TIANLI0/SwitchTether; read its `docs/ARCHITECTURE.md`,
`docs/PROTOCOL.md` and `docs/SECURITY.md`, and here `docs/ANDROID_UI.md` and `DEV_NOTES.md`.
References like `docs/PROTOCOL.md §7` in code comments point to the desktop repository.

## Hard rules

1. The desktop repository owns the wire format. A wire change is made there first (docs,
   `protocol/fixtures`, Rust); here run `scripts/sync-protocol-fixtures.sh` and update the
   Kotlin models and tests together. Never edit `protocol/fixtures` by hand.
2. Never present a SwitchTether-managed session as the user's existing session.
3. Never log or display secrets; never mark a capability VERIFIED without real evidence;
   never fake test results.
4. Do not commit keys, keystores, tokens or certificates. The release key is a secret of the
   desktop repository only; release APKs are built and signed there (see README "Releases").
5. The self-update source stays `TIANLI0/SwitchTether` (`UPDATE_REPO` in `app/build.gradle.kts`).

## Checks before committing

```bash
./gradlew testDebugUnitTest :app:assembleDebug
./gradlew :app:lintDebug :core:ui:lintDebug :core:security:lintDebug detekt
```
