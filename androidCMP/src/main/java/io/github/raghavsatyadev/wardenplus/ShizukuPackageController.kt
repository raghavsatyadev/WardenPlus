package io.github.raghavsatyadev.wardenplus

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.RemoteException
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.util.Log
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import rikka.shizuku.Shizuku

/** Unrooted hide/freeze modes via Shizuku. */
enum class AppHideMode(val code: Int) {
    /**
     * Backs up all base+split APKs to /data/local/tmp/wardenplus_apks and runs
     * `pm uninstall -k --user 0` (invisible to banking scans like Jupiter, keeps app data),
     * restoring via `pm install-existing` or verified APK backup.
     */
    DEEP_HIDE(GrantUserService.MODE_DEEP_HIDE),

    /** `pm disable-user --user 0` + `pm enable --user 0`. Stops & disables the app. */
    DISABLE(GrantUserService.MODE_DISABLE),

    /** `pm suspend --user 0` + `pm unsuspend --user 0`. Suspends execution and grays out icon. */
    SUSPEND(GrantUserService.MODE_SUSPEND);

    companion object {
        fun fromCode(code: Int): AppHideMode = entries.firstOrNull { it.code == code } ?: DEEP_HIDE
    }
}

/** One currently hidden/frozen package tracked for restore. */
data class PendingHiddenEntry(
    val mode: AppHideMode,
    /** True if hidden via manual "Hide now" button (never auto-restored by Recovery). */
    val manual: Boolean,
)

object PendingHiddenCodec {
    fun encode(map: Map<String, PendingHiddenEntry>): String {
        val root = JSONObject()
        for ((pkg, entry) in map) {
            root.put(
                pkg,
                JSONObject()
                    .put("mode", entry.mode.code)
                    .put("manual", entry.manual),
            )
        }
        return root.toString()
    }

    fun decode(raw: String?): Map<String, PendingHiddenEntry> = decodeOrNull(raw) ?: emptyMap()

    /** Returns null when [raw] is non-blank but malformed JSON, so callers can alert the user. */
    fun decodeOrNull(raw: String?): Map<String, PendingHiddenEntry>? {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val out = linkedMapOf<String, PendingHiddenEntry>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val pkg = keys.next()
                val o = root.optJSONObject(pkg) ?: continue
                out[pkg] = PendingHiddenEntry(
                    mode = AppHideMode.fromCode(o.optInt("mode", AppHideMode.DISABLE.code)),
                    manual = o.optBoolean("manual", false),
                )
            }
            out
        }.onFailure { e ->
            Log.e("PendingHiddenCodec", "Corrupt pendingHidden JSON", e)
        }.getOrNull()
    }
}

/** Result of a batch hide or restore call through Shizuku. */
data class PackageOpResult(
    val succeeded: Set<String>,
    val failed: Map<String, String>,
    val shizukuUnavailable: Boolean = false,
) {
    val allSucceeded: Boolean get() = failed.isEmpty() && !shizukuUnavailable
}

/**
 * Unrooted app hider/freezer powered by Shizuku, run through WardenPlus's shell UserService so it
 * works reliably on Samsung One UI / Android 15+.
 */
object ShizukuPackageController {

    private const val BIND_TIMEOUT_MS = 10_000L

    val PROTECTED_PACKAGES: Set<String> = GrantUserService.PROTECTED_PACKAGES

    private val REMOTE_ACCESS_KEYWORDS = listOf(
        "teamviewer",
        "anydesk",
        "rustdesk",
        "airdroid",
        "splashtop",
        "vysor",
        "chromeremotedesktop",
        "hoptodesk",
        "parsec",
        "realvnc",
        "vnc.viewer",
        "zoho.assist",
        "logmein",
        "gotomypc",
        "remotedesktop",
        "screenconnect",
        "beyondtrust",
        "bomgar",
        "apowermirror",
        "scrcpy",
        "deskdeck",
    )

    fun isShizukuReady(context: Context): Boolean = ShizukuGrant.status(context) == ShizukuStatus.READY

    /**
     * Resolves essential system and default-role packages (launcher, keyboard, dialer, SMS,
     * package installer, permission controller, WebView, Play services) that must never be hidden.
     */
    fun protectedPackages(context: Context): Set<String> {
        val out = linkedSetOf<String>()
        out += PROTECTED_PACKAGES
        out += context.packageName
        val pm = context.packageManager

        // Default launcher (home app); if no default is set (null or ResolverActivity "android"),
        // protect all installed launchers so none can be hidden.
        runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(homeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            val defaultHome = resolved?.activityInfo?.packageName?.takeIf { it != "android" }
            if (defaultHome != null) {
                out += defaultHome
            } else {
                val homes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(homeIntent, PackageManager.ResolveInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(homeIntent, 0)
                }
                homes.mapNotNull { it.activityInfo?.packageName }
                    .filter { it != "android" }
                    .forEach { out += it }
            }
        }

        // Default and enabled input methods (keyboards)
        runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.let(ComponentName::unflattenFromString)
                ?.packageName
                ?.let { out += it }
        }
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.forEach { out += it.packageName }
        }

        // Default dialer
        runCatching {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            tm?.defaultDialerPackage?.takeIf { it.isNotBlank() }?.let { out += it }
        }

        // Default SMS app
        runCatching {
            Telephony.Sms.getDefaultSmsPackage(context)?.takeIf { it.isNotBlank() }?.let { out += it }
        }

        // Package installer
        runCatching {
            val installIntent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse("content://"), "application/vnd.android.package-archive")
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(installIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(installIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            resolved?.activityInfo?.packageName?.let { out += it }
        }

        // Permission controller (resolve the runtime permission prompt handler)
        runCatching {
            val permIntent = Intent("android.content.pm.action.REQUEST_PERMISSIONS")
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(permIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(permIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            resolved?.activityInfo?.packageName?.takeIf { it != "android" }?.let { out += it }
        }

        // Active WebView provider (minSdk 26)
        runCatching {
            WebView.getCurrentWebViewPackage()?.packageName?.let { out += it }
        }

        return out
    }

    /** True if [pkg] is currently installed, enabled, and not already suspended (for SUSPEND mode). */
    fun isPackageActiveForHide(context: Context, pkg: String, mode: AppHideMode): Boolean =
        isPackageStillVisible(context, pkg, mode)

    /** True if [pkg] is confirmed still visible/active under [mode] (i.e. NOT hidden). */
    fun isPackageStillVisible(context: Context, pkg: String, mode: AppHideMode): Boolean {
        val pm = context.packageManager
        val info = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            return false
        } catch (_: Exception) {
            return false
        }
        if (!info.enabled) return false
        if (mode == AppHideMode.SUSPEND && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (info.flags and ApplicationInfo.FLAG_SUSPENDED != 0) return false
        }
        return true
    }

    fun detectRemoteAccessApps(context: Context): Set<String> {
        val pm = context.packageManager
        val blocked = protectedPackages(context)
        val pkgs = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        }.getOrDefault(emptyList())
        return pkgs.asSequence()
            .map { it.packageName }
            .filter { it !in blocked }
            .filter { pkg ->
                val lower = pkg.lowercase()
                REMOTE_ACCESS_KEYWORDS.any { kw -> lower.contains(kw) }
            }
            .toSet()
    }

    suspend fun hidePackages(
        context: Context,
        packages: Set<String>,
        mode: AppHideMode,
    ): PackageOpResult {
        if (packages.isEmpty()) return PackageOpResult(emptySet(), emptyMap())
        val blocked = protectedPackages(context)
        val refused = packages.filter { it in blocked }
        val allowed = packages - blocked
        if (allowed.isEmpty()) {
            return PackageOpResult(
                succeeded = emptySet(),
                failed = refused.associateWith { "Essential system app cannot be hidden" },
            )
        }
        val res = runBatch(context, allowed, mode, hide = true)
        if (refused.isEmpty()) return res
        val combinedFailed = linkedMapOf<String, String>()
        combinedFailed.putAll(res.failed)
        for (pkg in refused) {
            combinedFailed[pkg] = "Essential system app cannot be hidden"
        }
        return res.copy(failed = combinedFailed)
    }

    suspend fun restorePackages(
        context: Context,
        packages: Set<String>,
        mode: AppHideMode,
    ): PackageOpResult = runBatch(context, packages, mode, hide = false)

    /** Restores a map of `packageName -> mode`, grouping by mode so each app restores with the exact mode used to hide it. */
    suspend fun restorePackageMap(
        context: Context,
        entries: Map<String, AppHideMode>,
    ): PackageOpResult {
        if (entries.isEmpty()) return PackageOpResult(emptySet(), emptyMap())
        val succeeded = linkedSetOf<String>()
        val failed = linkedMapOf<String, String>()
        var unavailable = false
        for ((mode, pkgs) in entries.entries.groupBy({ it.value }, { it.key })) {
            val res = restorePackages(context, pkgs.toSet(), mode)
            succeeded += res.succeeded
            failed += res.failed
            if (res.shizukuUnavailable) unavailable = true
        }
        return PackageOpResult(succeeded, failed, unavailable)
    }

    private suspend fun runBatch(
        context: Context,
        packages: Set<String>,
        mode: AppHideMode,
        hide: Boolean,
    ): PackageOpResult {
        if (packages.isEmpty()) return PackageOpResult(emptySet(), emptyMap())
        if (!isShizukuReady(context)) {
            return PackageOpResult(
                succeeded = emptySet(),
                failed = packages.associateWith { "Shizuku not running or not permitted" },
                shizukuUnavailable = true,
            )
        }
        val app = context.applicationContext
        val args = Shizuku.UserServiceArgs(
            ComponentName(app.packageName, GrantUserService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("pkg")
            .debuggable(app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
            .version(versionCode(app))

        val connected = CompletableDeferred<IGrantService?>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                connected.complete(
                    binder?.takeIf { it.pingBinder() }?.let(IGrantService.Stub::asInterface),
                )
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                connected.complete(null)
            }
        }
        var bound = false
        return try {
            withContext(Dispatchers.Main.immediate) {
                Shizuku.bindUserService(args, connection)
                bound = true
            }
            val service = withTimeoutOrNull(BIND_TIMEOUT_MS) { connected.await() }
                ?: return PackageOpResult(
                    succeeded = emptySet(),
                    failed = packages.associateWith { "Shizuku service timed out" },
                    shizukuUnavailable = true,
                )
            val pkgArray = packages.toTypedArray()
            val rawError = withContext(Dispatchers.IO) {
                if (hide) service.hidePackages(pkgArray, mode.code)
                else service.restorePackages(pkgArray, mode.code)
            }
            parseResult(packages, rawError)
        } catch (e: RemoteException) {
            PackageOpResult(emptySet(), packages.associateWith { e.message ?: "Shizuku IPC failed" }, shizukuUnavailable = true)
        } catch (e: RuntimeException) {
            PackageOpResult(emptySet(), packages.associateWith { e.message ?: "Shizuku unavailable" }, shizukuUnavailable = true)
        } finally {
            if (bound) {
                runCatching {
                    withContext(NonCancellable + Dispatchers.Main.immediate) {
                        Shizuku.unbindUserService(args, connection, true)
                    }
                }
            }
        }
    }

    private fun parseResult(requested: Set<String>, rawError: String?): PackageOpResult {
        if (rawError.isNullOrBlank()) return PackageOpResult(requested, emptyMap())
        val failed = linkedMapOf<String, String>()
        var lastPkg: String? = null
        for (line in rawError.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val sep = trimmed.indexOf(':')
            val pkg = if (sep > 0) trimmed.substring(0, sep).trim() else ""
            if (pkg in requested) {
                failed[pkg] = trimmed.substring(sep + 1).trim()
                lastPkg = pkg
            } else if (lastPkg != null) {
                val prev = failed[lastPkg].orEmpty()
                failed[lastPkg] = if (prev.isEmpty()) trimmed else "$prev $trimmed"
            }
        }
        if (failed.isEmpty()) {
            val fallbackMsg = rawError.trim()
            return PackageOpResult(emptySet(), requested.associateWith { fallbackMsg })
        }
        return PackageOpResult(requested - failed.keys, failed)
    }

    private fun versionCode(context: Context): Int =
        PackageInfoCompat.getLongVersionCode(
            context.packageManager.getPackageInfo(context.packageName, 0),
        ).toInt()
}
