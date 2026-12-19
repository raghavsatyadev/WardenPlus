<div align="center">

<img src="docs/brand/logo-512.png" alt="WardenPlus app icon" width="112" />

# WardenPlus

Switches off Developer options, USB debugging and accessibility services while a chosen app is open, then puts them back when you leave.

[![Release](https://img.shields.io/github/v/release/raghavsatyadev/WardenPlus?style=flat-square&color=1b6b46)](https://github.com/raghavsatyadev/WardenPlus/releases/latest)
![Platform](https://img.shields.io/badge/Android-8.0%2B-3b4cca?style=flat-square)
[![License](https://img.shields.io/badge/license-GPL--3.0-d97706?style=flat-square)](LICENSE)

[Download the latest APK](https://github.com/raghavsatyadev/WardenPlus/releases/latest)

</div>

<p align="center">
  <img src="docs/screenshots/protect.png" width="28%" alt="Protect tab with setup checklist" />
  <img src="docs/screenshots/rules.png" width="28%" alt="Rules tab with toggles and Shizuku app hiding" />
  <img src="docs/screenshots/activity.png" width="28%" alt="Activity log and setup guide" />
</p>

## In action

<p align="center">
  <img src="docs/media/demo.gif" width="260" alt="WardenPlus Protect, Rules, and Activity demo" />
</p>

## Install

1. Download `WardenPlus-<version>.apk` from the [latest release](https://github.com/raghavsatyadev/WardenPlus/releases/latest) and open it on your phone.
2. Open it. The setup guide lets you choose the apps to watch, then goes through each permission and the one-time grant below.

Updates: the GitHub build checks GitHub Releases and offers new versions in the app. Installing over the old version keeps the grant and your settings.

Each release lists the APK's SHA-256 in `SHA256SUMS.txt`.

> [!NOTE]
> Play Protect may warn you, because WardenPlus changes system settings and lists your installed apps. Tap **More details**, then **Install anyway**.

### One-time grant

Android lets an app change these settings only after a one-time permission grant from a computer. Get Google's [SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools), turn on USB debugging, connect the phone, tap **Allow**, then run:

```bash
adb shell pm grant io.github.raghavsatyadev.wardenplus android.permission.WRITE_SECURE_SETTINGS
```

From source, `./gradlew :composeApp:run` opens a small desktop helper that finds the connected phone and runs the grant for you, or lets you copy the command.

No computer? On Android 11+ the app can do the same grant through [Shizuku](https://shizuku.rikka.app/): install Shizuku, start it with Wireless debugging, then tap **Grant with Shizuku** in WardenPlus. You can uninstall Shizuku afterward.

The grant survives reboots and updates and is lost only when you uninstall WardenPlus. Afterward you can turn USB debugging off again.

Then, in the app:

1. Allow **Usage access**, so WardenPlus can tell which app is in front.
2. Exempt it from battery optimization.
3. Allow notifications for status and failure alerts.
4. Pick the apps to watch and what to switch off, then run **Test on this device**.
5. Pin a shortcut or widget for those apps and open them from there. To protect them from their own icons too, tap **Turn on background monitor** (not recommended, it can drain the battery).

## What It Does

Some banking, payment, ID and trading apps refuse to run while Developer options, USB debugging or an accessibility app is on. Open a watched app from its WardenPlus shortcut or widget and it switches the chosen settings off for real, then opens the app; nothing is spoofed. About 15 to 20 seconds after you leave, or when the screen turns off, it puts back exactly what was there: the same accessibility services in the same order, and anything already off stays off.

- **Exact restore.** The previous state is saved before anything is switched off, so a crash or reboot mid-session is restored on the next start.
- **Protected launch.** Some apps check the instant they open. A home screen shortcut or widget from WardenPlus switches the settings off first, then opens the app. Pin one app, or all of them as a group shortcut or a resizable, scrolling widget.
- **Optional background monitor.** Turn it on to protect watched apps opened from their own icons too. We don't recommend it: it checks more than once a second while the screen is on, which can drain the battery. Shortcuts and widgets avoid that. With it off, WardenPlus runs only while an app you opened through it is in use, and checks every 5 seconds whether it still is.
- **Hide apps.** With Shizuku, chosen apps can be hidden while a watched app is open.
- **Pause** the background monitor for 15 minutes, an hour, or until the screen turns off. Pause 1 hour is one tap on the notification.
- **Quick Settings tile** to turn the background monitor on or off.
- **Self-test** that switches each setting off, checks it, and puts it back, so you know your phone cooperates.
- **Activity log** of the last 20 sessions, including anything that failed.
- **Dark and Light themes**, with a switch in the top bar.

It can't help with apps that also look for root or a modified system.

### Not working?

1. Open the app from its WardenPlus shortcut or widget. Opening it from its own icon works only while the background monitor is on.
2. The app must be listed under **Apps to watch**.
3. Still complaining? The app checks the moment it opens. Add a Protected launch shortcut for it, force stop the app once, then always open it from that shortcut.
4. Run **Test on this device** again after a big Android update.
5. Xiaomi, Oppo, Realme, OnePlus and Vivo phones need extra steps; Setup shows them for your phone.

Still stuck? **Report a problem** in Help opens a GitHub issue with your phone and setup filled in, never your apps or activity.

## Privacy & Permissions

The Play build has no internet access. The GitHub build uses the internet only to check GitHub Releases for updates and, if you opt in, to send a diagnostics report you have reviewed. App data is excluded from cloud backup.

- `WRITE_SECURE_SETTINGS`: switches Developer options, debugging and accessibility services off and on. Granted once over adb or Shizuku.
- `PACKAGE_USAGE_STATS`: tells which app is in front, without an accessibility service.
- `QUERY_ALL_PACKAGES`: lists your apps in the picker.
- `FOREGROUND_SERVICE`: keeps WardenPlus running while a watched app is open, or all the time with the background monitor on, with a notification you can hide.
- `RECEIVE_BOOT_COMPLETED`: restores settings and restarts the background monitor, if it was on, after a reboot.
- `POST_NOTIFICATIONS`: status and failure alerts.
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`: asks not to be stopped by the battery manager.
- `INTERNET` and `REQUEST_INSTALL_PACKAGES` (GitHub build only): update checks and installing updates.
- Shizuku API: only for the optional grant and app hiding.

<details><summary>Build from source &amp; developer notes</summary>

Needs JDK 21 and the Android SDK.

```bash
git clone https://github.com/raghavsatyadev/WardenPlus.git
cd WardenPlus
./gradlew :androidCMP:assembleDevDebug
```

- `androidCMP`: the Android app, with the monitor engine and its screens.
- `composeApp`: shared Compose Multiplatform shell (theme, Navigation 3, Settings) and the desktop helper (`./gradlew :composeApp:run`).
- Builds: `DevDebug` (`.debug` id, "WardenPlus [D]"), `GitRelease` (GitHub Releases, self-updating) and `ProdRelease` (Google Play, no internet).
- [Architecture](docs/ARCHITECTURE.md), [Releasing](docs/RELEASING.md), [Changelog](CHANGELOG.md), [Contributing](.github/CONTRIBUTING.md).

</details>

## License

Built with [Shizuku](https://github.com/RikkaApps/Shizuku), [AppKit](https://github.com/raghavsatyadev/AppKit), and Compose Multiplatform.

[GPL-3.0-or-later](LICENSE).
