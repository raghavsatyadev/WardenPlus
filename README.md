<div align="center">

<img src="docs/brand/logo-512.png" alt="WardenPlus app icon" width="112" />

# WardenPlus

Switches off Developer options, USB and wireless debugging, and accessibility services while a chosen app is open, then puts them back when you leave.

[![Release](https://img.shields.io/github/v/release/raghavsatyadev/WardenPlus?style=flat-square&color=1b6b46)](https://github.com/raghavsatyadev/WardenPlus/releases/latest)
![Platform](https://img.shields.io/badge/Android-8.0%2B-3b4cca?style=flat-square)
[![License](https://img.shields.io/badge/license-MIT-d97706?style=flat-square)](LICENSE)

[Download the latest APK](https://github.com/raghavsatyadev/WardenPlus/releases/latest)

</div>

<p align="center">
  <img src="docs/screenshots/protect.png" width="23%" alt="Protect tab with shield orb and status badge" />
  <img src="docs/screenshots/apps.png" width="23%" alt="Apps tab with watched app icon tile grid and home screen controls" />
  <img src="docs/screenshots/rules.png" width="23%" alt="Rules tab with protection toggles and Shizuku app hiding" />
  <img src="docs/screenshots/activity.png" width="23%" alt="Activity tab with session history and setup checklist" />
</p>

## In action

<p align="center">
  <img src="docs/media/demo.gif" width="260" alt="WardenPlus walkthrough across Protect, Apps, Rules, Activity, and Settings" />
</p>

## Install

1. Open the [latest release](https://github.com/raghavsatyadev/WardenPlus/releases/latest) and download the APK that matches your device (releases are split by ABI with no universal APK):
   - `WardenPlus-<version>-arm64-v8a.apk` for almost all modern phones
   - `WardenPlus-<version>-armeabi-v7a.apk` for older 32-bit phones
   - `WardenPlus-<version>-x86_64.apk` or `WardenPlus-<version>-x86.apk` for emulators
2. Install the APK and open WardenPlus. The setup guide walks you through choosing apps to watch, granting permissions, and the one-time grant below. You can replay it anytime under **Settings > Setup Guide > Re-run Setup Guide**.

Updates: the GitHub build checks GitHub Releases and offers new versions inside the app, or you can track updates across GitHub-released apps with [ReleaseDeck](https://github.com/raghavsatyadev/ReleaseDeck). Installing over the previous version keeps the grant and your settings.

Each release lists SHA-256 hashes for every APK in `SHA256SUMS.txt`.

> [!NOTE]
> Play Protect may warn you because WardenPlus changes system settings and lists installed apps. Tap **More details**, then **Install anyway**.

### One-time grant

Android lets an app change these settings only after a one-time permission grant from a computer. Download Google's [SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools), turn on USB debugging, connect the phone, tap **Allow**, then run:

```bash
adb shell pm grant io.github.raghavsatyadev.wardenplus android.permission.WRITE_SECURE_SETTINGS
```

No computer? On Android 11+ the app can do the same grant through [Shizuku](https://shizuku.rikka.app/): install Shizuku, start it with Wireless debugging, then tap **Grant with Shizuku** in WardenPlus. You can uninstall Shizuku afterward.

The grant survives reboots and updates and is lost only when you uninstall WardenPlus. Afterward you can turn USB debugging off again.

Then, in the app:

1. Allow **Usage access**, so WardenPlus can tell which app is in front.
2. Exempt it from battery optimization.
3. Allow notifications for status and failure alerts.
4. Pick the apps to watch on the **Apps** tab and choose what to switch off on the **Rules** tab, then run **Test on this device**.
5. Pin a group shortcut, group widget, or single-app shortcut and open your watched apps from there. To protect them from their own icons too, tap **Turn on background monitor** (not recommended, it can drain the battery).

## What It Does

Some banking, payment, ID, and trading apps refuse to run while Developer options, USB debugging, or an accessibility service is on. Open a watched app from its WardenPlus shortcut or widget and it switches the chosen settings off for real, then opens the app; nothing is spoofed. About 15 to 20 seconds after you leave, or when the screen turns off, it puts back exactly what was there: the same accessibility services in the same order, and anything already off stays off.

- **Four-tab layout.** Switch between **Protect** (shield orb, status badge, pause and background monitor controls), **Apps** (icon tile grid and home-screen launchers), **Rules** (settings toggles, Shizuku app hiding, custom overrides, and self-test), and **Activity** (session log and setup status).
- **Exact restore.** The previous state is saved before anything is switched off, so a crash or reboot mid-session is restored on the next start.
- **Protected launch and home-screen launchers.** Some apps check the instant they open. Pin a single-app shortcut, a group shortcut listing every watched app, or a resizable scrolling group widget. All three switch settings off before opening the app and work with the background monitor off.
- **Optional background monitor.** Turn it on to protect watched apps opened from their own icons too. It is not recommended: it checks more than once a second while the screen is on, which can drain the battery. With it off, WardenPlus runs only while an app you opened through it is in use, checking every 5 seconds.
- **Hide apps (Shizuku).** With Shizuku, selected apps (including detected remote-access apps) can be hidden using Deep Hide (APK backup plus `pm uninstall -k`), Disable, or Suspend while a watched app is open, then restored on exit.
- **Custom settings overrides.** Apply custom `Settings.Global` or `Settings.Secure` overrides while a watched app is open, then restore the exact pre-session value on exit. Includes four quick presets (Stay awake off, Verify ADB installs on, Animator scale 1x, Transition scale 1x) and blocks reserved debugging keys.
- **Pause and Quick Settings tile.** Pause the background monitor for 15 minutes, 1 hour (one tap on the notification), or until the screen turns off. Toggle it from Android's Quick Settings shade.
- **Self-test and Activity log.** Run **Test on this device** to verify every managed setting switches off and restores cleanly. Inspect the last 20 sessions (including failures) on the Activity tab, with Clear and Undo.
- **Settings and onboarding.** Dark and Light theme switcher with a circular reveal (no Follow System), **Re-run Setup Guide**, opt-in **Diagnostics & Logs**, in-app **Updates** (GitHub build only), and an **About** card.
- **Fast startup.** Release builds use strict R8 shrinking and include a baseline profile.

It cannot help with apps that also check for root or a modified system.

### Platform notes

- **Android 17+:** Android may hide debugging status from apps. When a value cannot be verified as on or off, Rules displays `Off, or hidden from apps by Android`.
- **Samsung One UI with Shizuku:** turning off Wireless debugging or Developer options stops Wireless-ADB Shizuku until restarted. To auto-restore hidden apps without restarting Shizuku, start Shizuku over USB or use manual Hide and Restore.

### Not working?

1. Open the app from its WardenPlus shortcut or widget. Opening it from its own icon works only while the background monitor is on.
2. Make sure the app is listed under **Apps to watch** on the **Apps** tab.
3. Still complaining? The app checks the moment it opens. Pin a single-app shortcut for it, force stop that app once, then always open it from that shortcut.
4. Run **Test on this device** again after a major Android update.
5. Xiaomi, Oppo, Realme, OnePlus, and Vivo phones need extra steps; Setup shows them for your phone.

Still stuck? **Report a problem** in **Help** opens a GitHub issue with your phone model and setup status filled in, never your apps or activity.

## Privacy & Permissions

The Play build has no internet access. The GitHub build uses the internet only to check GitHub Releases for updates and, if you opt in, to open a diagnostics report you review before sending. App data is excluded from cloud backup.

- `WRITE_SECURE_SETTINGS`: switches Developer options, debugging, accessibility services, and custom keys off and on. Granted once over adb or Shizuku.
- `PACKAGE_USAGE_STATS`: tells which app is in front without using an accessibility service.
- `QUERY_ALL_PACKAGES`: lists your installed apps in the pickers.
- `FOREGROUND_SERVICE`: keeps WardenPlus running while a watched app is open, or continuously when the background monitor is on, with a dismissible notification.
- `RECEIVE_BOOT_COMPLETED`: restores settings and restarts the background monitor (if it was on) after a reboot.
- `POST_NOTIFICATIONS`: status and failure alerts.
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`: asks not to be stopped by the battery manager.
- `INTERNET` and `REQUEST_INSTALL_PACKAGES` (GitHub build only): update checks and installing updates.
- Shizuku API: only for the optional grant and app hiding.

<details><summary>Build from source &amp; developer notes</summary>

Needs JDK 21 and the Android SDK. Release builds require signing keys in an untracked `secret.properties` and emit ABI-split APKs (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`).

```bash
git clone https://github.com/raghavsatyadev/WardenPlus.git
cd WardenPlus
./gradlew :androidCMP:assembleDevDebug
```

- `androidCMP`: Android app containing the monitor engine, Shizuku integration, widgets, shortcuts, onboarding UI, and feature screens.
- `composeApp`: shared Compose Multiplatform shell (theme, Navigation 3, onboarding contract, Settings).
- `baselineprofile`: baseline profile generator merged into release builds.
- Builds: `DevDebug` (`.debug` id, "WardenPlus [D]"), `GitRelease` (GitHub Releases, self-updating), and `ProdRelease` (Google Play, no internet).
- [Architecture](docs/ARCHITECTURE.md), [Releasing](docs/RELEASING.md), [Changelog](CHANGELOG.md), [Contributing](.github/CONTRIBUTING.md).

</details>

## Related Projects

- [AndroidWorld](https://github.com/raghavsatyadev/AndroidWorld): Desktop Android device manager and MCP server.
- [adb-menu](https://github.com/raghavsatyadev/adb-menu): One-click ADB actions inside Android Studio and IntelliJ IDEA.
- [TVFreedom](https://github.com/raghavsatyadev/TVFreedom): Debloat Android TV, Google TV, and Fire TV over Wi-Fi ADB from your phone.
- [ReleaseDeck](https://github.com/raghavsatyadev/ReleaseDeck): Tracks and updates GitHub-released apps on Android and desktop.

## License

Built with [Shizuku](https://github.com/RikkaApps/Shizuku), [AppKit](https://github.com/raghavsatyadev/AppKit), and Compose Multiplatform.

[MIT](LICENSE)
