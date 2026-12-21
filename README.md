# SwitchTether for Android

Native Android client for [SwitchTether](https://github.com/TIANLI0/SwitchTether): pair a phone
with the SwitchTether desktop app and follow or drive Claude Code / Codex sessions, terminals,
files and providers from it (Kotlin, Jetpack Compose, [COUI17](https://github.com/TIANLI0/COUI17)).

**Download:** the APK is published on the desktop repository's
[releases](https://github.com/TIANLI0/SwitchTether/releases/latest) (`SwitchTether-<version>-android.apk`),
next to the desktop installers. The in-app updater reads the same releases.

[♥ Support development on Fourthwall](https://tianli-shop.fourthwall.com/)

## Repositories

| Repository | Contents |
|---|---|
| [TIANLI0/SwitchTether](https://github.com/TIANLI0/SwitchTether) | Desktop app (CC Switch fork + Remote Core), wire protocol (`docs/PROTOCOL.md`, `docs/RELAY.md`, `protocol/fixtures`), releases |
| **TIANLI0/SwitchTether-Android** (this one) | The Android app |
| [TIANLI0/SwitchTether-Relay](https://github.com/TIANLI0/SwitchTether-Relay) | Optional self-hosted relay |

## Build

```bash
git clone --recurse-submodules https://github.com/TIANLI0/SwitchTether-Android
cd SwitchTether-Android
./gradlew testDebugUnitTest :app:assembleDebug
./gradlew :app:lintDebug :core:ui:lintDebug :core:security:lintDebug detekt
```

JDK 21, Android SDK platform 37.2 / build-tools 37.0.0. Details: [DEV_NOTES.md](DEV_NOTES.md);
architecture and UI: [docs/ANDROID_UI.md](docs/ANDROID_UI.md).

## Protocol fixtures

`protocol/fixtures` is a copy of the desktop repository's fixtures, which the Rust tests parse
too. After a protocol change on the desktop side run `scripts/sync-protocol-fixtures.sh` and
update the Kotlin models in the same commit. CI warns when the copy drifts.

## Releases

1. Bump `versionName` and `versionCode` in `app/build.gradle.kts`, commit, wait for green CI.
2. Tag `v<versionName>` here and push the tag.
3. `release.yml` dispatches the release workflow of TIANLI0/SwitchTether, which checks out this
   repository at the tag, builds and signs the APK and attaches it (with `SHA256SUMS.txt`) to the
   draft release `v<versionName>` there. Without the `SWITCHTETHER_RELEASE_TOKEN` secret, run
   `gh workflow run release.yml --repo TIANLI0/SwitchTether -f release_tag=v<version> -f dry_run=false`.

For a release of desktop and app together, bump the desktop version too and push the tag here:
the dispatched run builds both (the desktop when its `package.json` carries the version). Without
the token, push the tag here first, then the same tag in the desktop repository.

## License

MIT, see [LICENSE](LICENSE). Third-party notices: [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
