# Changelog

All notable changes to WardenPlus are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added

- Protected apps group shortcut: one home screen icon that lists every watched app and opens the one you tap with protection.
- Protected apps widget: a resizable, scrolling grid of the watched apps.

### Changed

- Apps to watch is a grid of app tiles. A tile's menu can open the app with protection, pin its shortcut or remove it.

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
