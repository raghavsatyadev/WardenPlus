package io.github.raghavsatyadev.wardenplus

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.RemoteException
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

    fun decode(raw: String?): Map<String, PendingHiddenEntry> {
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
        }.getOrDefault(emptyMap())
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

    fun detectRemoteAccessApps(context: Context): Set<String> {
        val pm = context.packageManager
        val own = context.packageName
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
            .filter { it != own && it !in PROTECTED_PACKAGES }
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
    ): PackageOpResult = runBatch(context, packages, mode, hide = true)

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
        var hasUnparsedError = false
        for (line in rawError.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val sep = trimmed.indexOf(':')
            val pkg = if (sep > 0) trimmed.substring(0, sep).trim() else ""
            if (pkg in requested) {
                failed[pkg] = trimmed.substring(sep + 1).trim()
            } else {
                hasUnparsedError = true
            }
        }
        if (failed.isEmpty() || hasUnparsedError) {
            val fallbackMsg = rawError.trim()
            return PackageOpResult(emptySet(), requested.associateWith { failed[it] ?: fallbackMsg })
        }
        return PackageOpResult(requested - failed.keys, failed)
    }

    private fun versionCode(context: Context): Int =
        PackageInfoCompat.getLongVersionCode(
            context.packageManager.getPackageInfo(context.packageName, 0),
        ).toInt()
}
