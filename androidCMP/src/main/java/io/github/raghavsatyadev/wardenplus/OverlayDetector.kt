package io.github.raghavsatyadev.wardenplus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/**
 * Tells the monitor whether the app in front is a screen a watched app opened over itself (so the
 * session carries on) or the user leaving (so settings come back). Lookups run once, lazily.
 */
internal class OverlayDetector(private val context: Context) {

    /**
     * System screens a watched app sends you to and expects you back from: the runtime permission
     * prompt, the app chooser, the Settings app (for location, permissions, date and time), and
     * Google Play services sheets.
     * While one is in front, a session carries on. Restoring there let the app catch the settings
     * on as you came back: one banking app opens Location settings as it starts and re-checks on
     * return, before the next poll could switch them off again. Resolved rather than
     * hard-coded, because the packages differ by Android version and maker; never WardenPlus or the
     * home screen, since leaving to home must always restore.
     */
    private val overlayPackages: Set<String> by lazy {
        val home = resolvePackage(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        listOf(
            Intent(ACTION_REQUEST_PERMISSIONS),
            Intent(Intent.ACTION_CHOOSER),
            Intent(Settings.ACTION_SETTINGS),
            // Some makers keep these screens outside the main Settings app.
            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
            Intent(Settings.ACTION_DATE_SETTINGS),
        )
            .mapNotNull(::resolvePackage)
            // Google Play services draws the sheets apps ask for mid-flow: the phone number
            // picker on a mobile number field, account sign-in, the SMS code prompt. It has no
            // launcher screen, so it only comes in front on top of the app that asked.
            .plus(GMS_PACKAGE)
            .filter { it != context.packageName && it != home }
            .toSet()
    }

    /** Every installed home screen, not only the default: none may ever carry a session on. */
    private val homePackages: Set<String> by lazy {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.queryIntentActivities(intent, 0)
            }.mapTo(HashSet()) { it.activityInfo.packageName }
        }.getOrDefault(emptySet())
    }

    /**
     * Whether [pkg] in front means the watched app put a screen over itself rather than the user
     * leaving: one of [overlayPackages], or any app with no launcher icon. Nobody opens those on
     * their own, they only come up for the app that asked: the file and photo pickers, the
     * passkey sheet. Home screens have no icon either and are ruled out first. If the lookup
     * fails the answer is no, which restores.
     */
    fun isOverlay(pkg: String): Boolean {
        if (pkg in overlayPackages) return true
        if (pkg == context.packageName || pkg in homePackages) return false
        return runCatching { context.packageManager.getLaunchIntentForPackage(pkg) == null }.getOrDefault(false)
    }

    private fun resolvePackage(intent: Intent): String? = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.resolveActivity(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        info?.activityInfo?.packageName
    }.getOrNull()

    private companion object {
        /** What Activity.requestPermissions sends; PackageManager's constant for it is hidden. */
        const val ACTION_REQUEST_PERMISSIONS = "android.content.pm.action.REQUEST_PERMISSIONS"
        const val GMS_PACKAGE = "com.google.android.gms"
    }
}
