# Changelog

All notable changes to WardenPlus are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/).

## [Unreleased]

## [1.4.7] - 2026-12-23

### Added

- Protected apps group shortcut: one home screen icon that lists every watched app and opens the one you tap with protection.
- Protected apps widget: a resizable, scrolling grid of the watched apps.
- Shortcuts and widgets work with the background monitor off. WardenPlus starts for that app, restores your settings after you leave, then stops.

### Changed

- Apps to watch is a grid of app tiles. A tile's menu can open the app with protection, pin its shortcut or remove it.
- The background monitor is optional, and the app warns that it can drain the battery and recommends shortcuts or widgets instead. It is needed only to protect apps opened from their own icons.
- While a watched app is protected, WardenPlus checks every 5 seconds whether it is still in use, instead of every 750 ms. Settings come back about 15 to 20 seconds after you leave.
- Releases include a baseline profile, so the app starts faster after an install or update.

### Fixed

- The predictive back animation plays again on every screen.
- Smaller fixes to layouts, wording and large font sizes across the app.

### Removed

- Desktop helper. Give the one-time permission with the adb command or with Shizuku on the phone.

## [1.4.3] - 2026-12-15

First WardenPlus release.

### Added

- Settings screen with the theme, the app version, diagnostics and updates.
- Dark and Light theme with a switch in the top bar. Dark is the default.
- The GitHub build checks GitHub Releases for new versions and installs them over the old one, so the grant and settings stay.
- Diagnostics: an opt-in crash and log report you can review and send as a GitHub issue.
- Desktop helper, run from source with `./gradlew :composeApp:run`, that shows the one-time adb grant command with a copy button.
- Separate debug build, "WardenPlus [D]", that installs next to the release build.

### Changed

- New app id, `io.github.raghavsatyadev.wardenplus`. It installs as a new app: redo the one-time grant.
- Built with Compose Multiplatform and Navigation 3.
