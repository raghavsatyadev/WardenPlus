# Releasing WardenPlus

There are three Android builds:

| Build | Gradle task | App id | Where it goes |
|---|---|---|---|
| DevDebug | `:androidCMP:assembleDevDebug` | `io.github.raghavsatyadev.wardenplus.debug` ("WardenPlus [D]") | Testing. Checks GitHub Releases for updates. |
| GitRelease | `:androidCMP:assembleGitRelease` | `io.github.raghavsatyadev.wardenplus` | GitHub Releases. Updates itself from there. |
| ProdRelease | `:androidCMP:bundleProdRelease` | `io.github.raghavsatyadev.wardenplus` | Google Play. No `INTERNET`, no self-update. |

## Signing

Release builds sign from `secret.properties` at the repo root (untracked). It defines
`WARDEN_RELEASE_KEYSTORE`, `WARDEN_RELEASE_STORE_PASSWORD`, `WARDEN_RELEASE_KEY_ALIAS` and
`WARDEN_RELEASE_KEY_PASSWORD`. Without them a release build fails on purpose instead of producing
an unsigned APK. Never commit the keystore or `secret.properties`.

CI uses two repository secrets: `ANDROID_KEYSTORE_BASE64` (the keystore, base64) and
`ANDROID_SECRET_PROPERTIES` (the passwords and alias, without the keystore path).

## Versioning

`VERSION_NAME` in `gradle.properties` is the only place the version is set (semver, each part
0-99). `versionCode` is derived from it: `1.4.3` becomes `10403`, so it always goes up.

## Cutting a release

1. Move the notes from `## [Unreleased]` in `CHANGELOG.md` into a new `## [x.y.z] - YYYY-MM-DD` section.
2. Set `VERSION_NAME=x.y.z` in `gradle.properties`, commit and push `master`.
3. Build `DevDebug` and `ProdRelease` locally and smoke-test the first screen of both. R8 only runs on release builds.
4. Tag and push: `git tag vx.y.z && git push origin vx.y.z`.

The `Release` workflow builds signed ABI-split GitRelease APKs and publishes `WardenPlus-x.y.z-<abi>.apk` (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) with
`SHA256SUMS.txt`. Upload the Play bundle from step 3 to Play Console by hand.

Never reuse a version number: installed copies have already seen it. If a release is wrong, ship a
new patch version.
