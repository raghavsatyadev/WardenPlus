package io.github.raghavsatyadev.wardenplus

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.EnumSet

/** Detailed result of a restore pass, including which individual custom keys failed. */
data class RestoreOutcome(
    val failed: Set<Protection>,
    val failedCustom: Map<String, String?> = emptyMap(),
)

/**
 * Owns all writes to secure/global/system settings and coordinates Shizuku app hiding
 * plus custom setting overrides. Every setting write is verified by reading back.
 */
object SettingsController {

    val lock = Mutex()

    private const val MISSING = Int.MIN_VALUE
    private const val ADB_WIFI_ENABLED = "adb_wifi_enabled"
    private const val ADBD_STOP_TIMEOUT_MS = 1_000L
    private const val ADBD_POLL_MS = 50L

    internal sealed interface IntRead {
        data class Value(val value: Int) : IntRead
        data object Unset : IntRead
        data object Unreadable : IntRead
    }

    internal sealed interface StringRead {
        data class Value(val value: String?) : StringRead
        data object Unreadable : StringRead
    }

    val hasWirelessDebugging: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun hasWriteSecureSettings(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    // --- reads ---

    internal fun readInt(context: Context, table: SettingTable, key: String): IntRead = try {
        val cr = context.contentResolver
        val v = when (table) {
            SettingTable.GLOBAL -> Settings.Global.getInt(cr, key, MISSING)
            SettingTable.SECURE -> Settings.Secure.getInt(cr, key, MISSING)
        }
        if (v == MISSING) IntRead.Unset else IntRead.Value(v)
    } catch (_: Exception) {
        IntRead.Unreadable
    }

    internal fun readString(context: Context, table: SettingTable, key: String): StringRead = try {
        val cr = context.contentResolver
        val value = when (table) {
            SettingTable.GLOBAL -> Settings.Global.getString(cr, key)
            SettingTable.SECURE -> Settings.Secure.getString(cr, key)
        }
        StringRead.Value(value)
    } catch (_: Exception) {
        StringRead.Unreadable
    }

    fun readAdbEnabled(context: Context): Int =
        (readInt(context, SettingTable.GLOBAL, Settings.Global.ADB_ENABLED) as? IntRead.Value)?.value ?: 0

    fun readAdbWifiEnabled(context: Context): Int =
        if (hasWirelessDebugging) {
            (readInt(context, SettingTable.GLOBAL, ADB_WIFI_ENABLED) as? IntRead.Value)?.value ?: 0
        } else {
            0
        }

    fun readDevEnabled(context: Context): Int =
        (readInt(context, SettingTable.GLOBAL, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) as? IntRead.Value)?.value ?: 0

    fun readA11yServices(context: Context): String =
        (readString(context, SettingTable.SECURE, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) as? StringRead.Value)?.value ?: ""

    fun readA11yEnabled(context: Context): Int =
        (readInt(context, SettingTable.SECURE, Settings.Secure.ACCESSIBILITY_ENABLED) as? IntRead.Value)?.value ?: 0

    fun readCustomSetting(context: Context, table: SettingTable, key: String): String? =
        (readString(context, table, key) as? StringRead.Value)?.value

    // --- config / snapshot helpers ---

    fun managed(cfg: AppConfig): Set<Protection> {
        val set = EnumSet.noneOf(Protection::class.java)
        if (cfg.manageUsbDebugging) set += Protection.USB_DEBUGGING
        if (cfg.manageWirelessDebugging && hasWirelessDebugging) set += Protection.WIRELESS_DEBUGGING
        if (cfg.manageDevOptions) set += Protection.DEVELOPER_OPTIONS
        if (cfg.managesAccessibility) set += Protection.ACCESSIBILITY
        if (cfg.managesHiddenApps) set += Protection.HIDDEN_APPS
        if (cfg.managesCustomSettings) set += Protection.CUSTOM_SETTINGS
        return set
    }

    fun managedIn(snap: Snapshot): Set<Protection> {
        val set = EnumSet.noneOf(Protection::class.java)
        if (snap.adbEnabled != null) set += Protection.USB_DEBUGGING
        if (snap.adbWifiEnabled != null) set += Protection.WIRELESS_DEBUGGING
        if (snap.devEnabled != null) set += Protection.DEVELOPER_OPTIONS
        if (snap.a11yServices != null) set += Protection.ACCESSIBILITY
        if (!snap.hiddenPackages.isNullOrEmpty()) set += Protection.HIDDEN_APPS
        if (!snap.customSettingsOriginals.isNullOrEmpty()) set += Protection.CUSTOM_SETTINGS
        return set
    }

    fun capture(context: Context, cfg: AppConfig): Snapshot {
        val a11y = if (cfg.managesAccessibility) AccessibilitySettingsController.capture(context, cfg) else null
        val customOriginals = if (cfg.managesCustomSettings) {
            buildMap {
                for (rule in cfg.customSettings) {
                    if (CustomSettingPresets.isReservedKey(rule.key)) continue
                    val read = readString(context, rule.table, rule.key)
                    if (read is StringRead.Value && read.value != rule.valueOnLaunch) {
                        put(rule.id, read.value)
                    }
                }
            }.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        return Snapshot(
            active = true,
            adbEnabled = if (cfg.manageUsbDebugging) captureDebuggingInt(context, Settings.Global.ADB_ENABLED) else null,
            adbWifiEnabled = if (cfg.manageWirelessDebugging && hasWirelessDebugging) captureDebuggingInt(context, ADB_WIFI_ENABLED) else null,
            devEnabled = if (cfg.manageDevOptions) captureDebuggingInt(context, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) else null,
            a11yServices = a11y?.first,
            a11yEnabled = a11y?.second,
            hiddenPackages = if (cfg.managesHiddenApps) cfg.hiddenPackages else null,
            appHideMode = if (cfg.managesHiddenApps) cfg.appHideMode else null,
            customSettingsOriginals = customOriginals,
        )
    }

    private fun captureDebuggingInt(context: Context, key: String): Int? =
        (readInt(context, SettingTable.GLOBAL, key) as? IntRead.Value)?.value?.takeIf { it != 0 }

    // --- per-protection operations ---

    fun isDisabled(context: Context, protection: Protection, cfg: AppConfig): Boolean = try {
        when (protection) {
            Protection.USB_DEBUGGING -> readAdbEnabled(context) == 0
            Protection.WIRELESS_DEBUGGING -> readAdbWifiEnabled(context) == 0
            Protection.DEVELOPER_OPTIONS -> readDevEnabled(context) == 0
            Protection.ACCESSIBILITY -> {
                val read = readString(context, SettingTable.SECURE, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                read is StringRead.Value && AccessibilitySettingsController.isDisabled(read.value ?: "", cfg)
            }
            Protection.CUSTOM_SETTINGS -> cfg.customSettings
                .filterNot { CustomSettingPresets.isReservedKey(it.key) }
                .all { r -> readString(context, r.table, r.key) == StringRead.Value(r.valueOnLaunch) }
            Protection.HIDDEN_APPS -> false
        }
    } catch (e: Exception) {
        false
    }

    fun disableSetting(
        context: Context,
        protection: Protection,
        cfg: AppConfig,
        snapshot: Snapshot,
    ): Boolean = when (protection) {
        Protection.USB_DEBUGGING -> disableDebuggingInt(context, Settings.Global.ADB_ENABLED, snapshot.adbEnabled)
        Protection.WIRELESS_DEBUGGING -> disableDebuggingInt(context, ADB_WIFI_ENABLED, snapshot.adbWifiEnabled)
        Protection.DEVELOPER_OPTIONS -> disableDebuggingInt(
            context,
            Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
            snapshot.devEnabled,
        )
        Protection.ACCESSIBILITY -> AccessibilitySettingsController.disable(context, cfg)
        Protection.CUSTOM_SETTINGS -> applyCustomSettings(context, cfg.customSettings, snapshot.customSettingsOriginals)
        Protection.HIDDEN_APPS -> true
    }

    /**
     * Disables all managed protections in safe order:
     * 1. Hide/freeze selected apps via Shizuku FIRST (while Shizuku is alive, before ADB/Wireless
     *    debugging is switched off).
     * 2. Disable settings (USB, Wireless, Developer Options, Accessibility, Custom Settings).
     */
    suspend fun applyDisabledAsync(
        context: Context,
        cfg: AppConfig,
        store: ConfigStore,
        snapshot: Snapshot,
    ): Set<Protection> {
        val failures = EnumSet.noneOf(Protection::class.java)
        if (cfg.managesHiddenApps) {
            val existingPending = store.pendingHidden.first().entries
            val blocked = ShizukuPackageController.protectedPackages(context)
            // Never hide watched apps (B3), essential system apps (B11), already-pending apps (B10),
            // or apps already disabled/uninstalled by the user (B9).
            val candidates = cfg.hiddenPackages - cfg.targetPackages - existingPending.keys
            val refused = candidates.filter { it in blocked }
            if (refused.isNotEmpty()) failures += Protection.HIDDEN_APPS
            val toHide = (candidates - blocked)
                .filter { ShizukuPackageController.isPackageActiveForHide(context, it, cfg.appHideMode) }
                .toSet()
            if (toHide.isNotEmpty()) {
                // Persist BEFORE hiding so a crash or mid-call error never strands an untracked app (B1).
                store.addPendingHidden(toHide, cfg.appHideMode, manual = false)
                val result = withContext(NonCancellable) {
                    ShizukuPackageController.hidePackages(context, toHide, cfg.appHideMode)
                }
                if (result.failed.isNotEmpty()) {
                    val stillVisible = result.failed.keys
                        .filter { ShizukuPackageController.isPackageStillVisible(context, it, cfg.appHideMode) }
                        .toSet()
                    if (stillVisible.isNotEmpty()) {
                        withContext(NonCancellable) { store.removePendingHidden(stillVisible) }
                    }
                }
                if (!result.allSucceeded) failures += Protection.HIDDEN_APPS
                currentCoroutineContext().ensureActive()
            }
        }
        for (protection in managed(cfg)) {
            if (protection == Protection.HIDDEN_APPS) continue
            if (!disableSetting(context, protection, cfg, snapshot)) failures += protection
        }
        return failures
    }

    /**
     * Restores all protections captured in [snap]:
     * 1. Restore Android settings first (Developer options before Wireless debugging).
     * 2. Restore only auto-session hidden packages still tracked in `pendingHidden` (leaving manual
     *    hides untouched and never posting false alerts for packages that were never hidden).
     */
    suspend fun restoreAsync(
        context: Context,
        snap: Snapshot,
        store: ConfigStore,
    ): Set<Protection> = restoreAsyncDetailed(context, snap, store).failed

    suspend fun restoreAsyncDetailed(
        context: Context,
        snap: Snapshot,
        store: ConfigStore,
    ): RestoreOutcome {
        val settingsOutcome = restoreSettingsDetailed(context, snap)
        val failures = EnumSet.noneOf(Protection::class.java)
        failures += settingsOutcome.failed
        val hidden = snap.hiddenPackages
        if (!hidden.isNullOrEmpty()) {
            val autoMap = store.pendingHidden.first().autoPackages.filterKeys { it in hidden }
            if (autoMap.isNotEmpty()) {
                val result = ShizukuPackageController.restorePackageMap(context, autoMap)
                if (result.succeeded.isNotEmpty()) {
                    store.removePendingHidden(result.succeeded)
                }
                if (!result.allSucceeded) failures += Protection.HIDDEN_APPS
            }
        }
        return RestoreOutcome(failures, settingsOutcome.failedCustom)
    }

    fun restoreSettingsOnly(context: Context, snap: Snapshot): Set<Protection> =
        restoreSettingsDetailed(context, snap).failed

    fun restoreSettingsDetailed(context: Context, snap: Snapshot): RestoreOutcome {
        val failures = EnumSet.noneOf(Protection::class.java)
        // Restore Developer options before USB/Wireless debugging so child toggles stick.
        snap.devEnabled?.let {
            if (!restoreDebuggingInt(context, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, it)) {
                failures += Protection.DEVELOPER_OPTIONS
            }
        }
        snap.adbEnabled?.let {
            if (!restoreDebuggingInt(context, Settings.Global.ADB_ENABLED, it)) {
                failures += Protection.USB_DEBUGGING
            }
        }
        snap.adbWifiEnabled?.let {
            if (!restoreDebuggingInt(context, ADB_WIFI_ENABLED, it)) {
                failures += Protection.WIRELESS_DEBUGGING
            }
        }
        if (
            snap.a11yServices != null &&
            !AccessibilitySettingsController.restore(context, snap.a11yServices, snap.a11yEnabled ?: 0)
        ) {
            failures += Protection.ACCESSIBILITY
        }
        val failedCustom = snap.customSettingsOriginals?.let { originals ->
            restoreCustomSettings(context, originals)
        }.orEmpty()
        if (failedCustom.isNotEmpty()) {
            failures += Protection.CUSTOM_SETTINGS
        }
        return RestoreOutcome(failures, failedCustom)
    }

    // --- debugging ---

    private fun disableDebuggingInt(context: Context, key: String, captured: Int?): Boolean =
        when (val cur = readInt(context, SettingTable.GLOBAL, key)) {
            IntRead.Unreadable -> false
            IntRead.Unset -> true
            is IntRead.Value -> when {
                cur.value == 0 -> true
                // Never write 0 over a value the snapshot did not capture (e.g. turned on during a slow hide).
                captured == null || captured == 0 -> false
                else -> putGlobalInt(context, key, 0)
            }
        }

    private fun restoreDebuggingInt(context: Context, key: String, original: Int): Boolean {
        // Old snapshots with 0 (e.g. from fake-0 reads on Android 17+) must never write 0 on restore.
        if (original == 0) return true
        val verifyReadBack = !mayFakeZeroReadBack(key)
        return when (val cur = readInt(context, SettingTable.GLOBAL, key)) {
            IntRead.Unreadable -> false
            is IntRead.Value -> cur.value == original || putGlobalInt(context, key, original, verifyReadBack)
            IntRead.Unset -> putGlobalInt(context, key, original, verifyReadBack)
        }
    }

    private fun mayFakeZeroReadBack(key: String): Boolean =
        Build.VERSION.SDK_INT >= 37 &&
            (key == Settings.Global.ADB_ENABLED || key == Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)

    suspend fun awaitAdbDaemonStopped(context: Context, timeoutMs: Long = ADBD_STOP_TIMEOUT_MS) {
        if (readAdbEnabled(context) != 0 || readAdbWifiEnabled(context) != 0) return
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(timeoutMs) {
                while (adbDaemonRunning()) delay(ADBD_POLL_MS)
            }
        }
    }

    private fun adbDaemonRunning(): Boolean = try {
        val process = ProcessBuilder("getprop", "init.svc.adbd").redirectErrorStream(true).start()
        val state = process.inputStream.bufferedReader().use { it.readText().trim() }
        process.waitFor()
        state == "running"
    } catch (e: Exception) {
        false
    }

    // --- custom settings ---

    private fun applyCustomSettings(
        context: Context,
        rules: List<CustomSettingRule>,
        capturedOriginals: Map<String, String?>?,
    ): Boolean {
        if (rules.isEmpty()) return true
        var allOk = true
        for (r in rules) {
            if (CustomSettingPresets.isReservedKey(r.key)) continue
            when (val cur = readString(context, r.table, r.key)) {
                StringRead.Unreadable -> allOk = false
                is StringRead.Value -> {
                    if (cur.value != r.valueOnLaunch) {
                        if (capturedOriginals == null || r.id !in capturedOriginals) {
                            allOk = false
                        } else if (!putSettingString(context, r.table, r.key, r.valueOnLaunch)) {
                            allOk = false
                        }
                    }
                }
            }
        }
        return allOk
    }

    private fun restoreCustomSettings(context: Context, originals: Map<String, String?>): Map<String, String?> {
        val failed = linkedMapOf<String, String?>()
        for ((id, originalValue) in originals) {
            val sep = id.indexOf(':')
            if (sep <= 0) continue
            val table = runCatching { SettingTable.valueOf(id.substring(0, sep)) }.getOrNull() ?: continue
            val key = id.substring(sep + 1)
            if (CustomSettingPresets.isReservedKey(key)) continue
            val ok = when (val cur = readString(context, table, key)) {
                StringRead.Unreadable -> false
                is StringRead.Value -> cur.value == originalValue || putSettingString(context, table, key, originalValue)
            }
            if (!ok) failed[id] = originalValue
        }
        return failed
    }

    private fun putSettingString(context: Context, table: SettingTable, key: String, value: String?): Boolean = try {
        val cr = context.contentResolver
        val ok = when (table) {
            SettingTable.GLOBAL -> Settings.Global.putString(cr, key, value)
            SettingTable.SECURE -> Settings.Secure.putString(cr, key, value)
        }
        ok && readString(context, table, key) == StringRead.Value(value)
    } catch (e: Exception) {
        false
    }

    // --- verified writes ---

    private fun putGlobalInt(
        context: Context,
        key: String,
        value: Int,
        verifyReadBack: Boolean = true,
    ): Boolean = try {
        val cr = context.contentResolver
        Settings.Global.putInt(cr, key, value) &&
            (!verifyReadBack || Settings.Global.getInt(cr, key, MISSING) == value)
    } catch (e: Exception) {
        false
    }

    internal fun putSecureInt(context: Context, key: String, value: Int): Boolean = try {
        val cr = context.contentResolver
        Settings.Secure.putInt(cr, key, value) && Settings.Secure.getInt(cr, key, MISSING) == value
    } catch (e: Exception) {
        false
    }

    internal fun putSecureString(context: Context, key: String, value: String): Boolean = try {
        Settings.Secure.putString(context.contentResolver, key, value)
    } catch (e: Exception) {
        false
    }
}
