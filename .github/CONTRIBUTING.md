# Contributing to WardenPlus

Thanks for helping. WardenPlus changes real settings on real phones, so the bar is simple: never leave a setting switched off by mistake.

## Before you start

- **Open an issue first** for anything bigger than a small fix, and for any new dependency or permission.
- How the engine works is in [docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md). Its invariants (one settings writer, snapshot saved before anything is switched off, restores that can't be cancelled) apply to every change.

## Building

Needs JDK 21 and the Android SDK.

```bash
./gradlew :androidCMP:assembleDevDebug    # debug APK (io.github.raghavsatyadev.wardenplus.debug)
./gradlew :androidCMP:installDevDebug     # install on a connected phone
./gradlew :composeApp:run                 # desktop setup helper
```

Then grant the one-time permission to the debug build:

```bash
adb shell pm grant io.github.raghavsatyadev.wardenplus.debug android.permission.WRITE_SECURE_SETTINGS
```

## Pull requests

- One change per pull request, with a title that says what it does.
- Test on a phone: run **Test on this device**, then open and leave a watched app and check every setting comes back.
- Update the README or `docs/ARCHITECTURE.md` if behavior changes, and add user-visible changes to `CHANGELOG.md` under `## [Unreleased]`.
- Keep source files under 500 lines. Code is formatted with ktfmt (Google style).

## License

By contributing, you agree that your work is released under the project's [GPL-3.0-or-later](../LICENSE) license.
