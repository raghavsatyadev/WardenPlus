package io.github.raghavsatyadev.wardenplus

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.EnumSet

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

    val hasWirelessDebugging: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun hasWriteSecureSettings(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    // --- reads ---

    fun readAdbEnabled(context: Context): Int =
        Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0)

    fun readAdbWifiEnabled(context: Context): Int =
        if (hasWirelessDebugging) Settings.Global.getInt(context.contentResolver, ADB_WIFI_ENABLED, 0) else 0

    fun readDevEnabled(context: Context): Int =
        Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0)

    fun readA11yServices(context: Context): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""

    fun readA11yEnabled(context: Context): Int =
        Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)

    fun readCustomSetting(context: Context, table: SettingTable, key: String): String? = runCatching {
        val cr = context.contentResolver
        when (table) {
            SettingTable.GLOBAL -> Settings.Global.getString(cr, key)
            SettingTable.SECURE -> Settings.Secure.getString(cr, key)
        }
    }.getOrNull()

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
        val manageA11y = cfg.managesAccessibility
        val customOriginals = if (cfg.managesCustomSettings) {
            cfg.customSettings.associate { rule ->
                rule.id to readCustomSetting(context, rule.table, rule.key)
            }
        } else {
            null
        }
        return Snapshot(
            active = true,
            adbEnabled = if (cfg.manageUsbDebugging) readAdbEnabled(context) else null,
            adbWifiEnabled = if (cfg.manageWirelessDebugging && hasWirelessDebugging) readAdbWifiEnabled(context) else null,
            devEnabled = if (cfg.manageDevOptions) readDevEnabled(context) else null,
            a11yServices = if (manageA11y) readA11yServices(context) else null,
            a11yEnabled = if (manageA11y) readA11yEnabled(context) else null,
            hiddenPackages = if (cfg.managesHiddenApps) cfg.hiddenPackages else null,
            appHideMode = if (cfg.managesHiddenApps) cfg.appHideMode else null,
            customSettingsOriginals = customOriginals,
        )
    }

    // --- per-protection operations ---

    fun isDisabled(context: Context, protection: Protection, cfg: AppConfig): Boolean = try {
        when (protection) {
            Protection.USB_DEBUGGING -> readAdbEnabled(context) == 0
            Protection.WIRELESS_DEBUGGING -> readAdbWifiEnabled(context) == 0
            Protection.DEVELOPER_OPTIONS -> readDevEnabled(context) == 0
            Protection.ACCESSIBILITY -> isA11yDisabled(readA11yServices(context), cfg)
            Protection.CUSTOM_SETTINGS -> cfg.customSettings.all { r ->
                readCustomSetting(context, r.table, r.key) == r.valueOnLaunch
            }
            Protection.HIDDEN_APPS -> false
        }
    } catch (e: Exception) {
        false
    }

    fun disableSetting(context: Context, protection: Protection, cfg: AppConfig): Boolean = when (protection) {
        Protection.USB_DEBUGGING -> putGlobalInt(context, Settings.Global.ADB_ENABLED, 0)
        Protection.WIRELESS_DEBUGGING -> disableWirelessDebugging(context)
        Protection.DEVELOPER_OPTIONS -> putGlobalInt(context, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0)
        Protection.ACCESSIBILITY -> disableA11y(context, cfg)
        Protection.CUSTOM_SETTINGS -> applyCustomSettings(context, cfg.customSettings)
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
    ): Set<Protection> {
        val failures = EnumSet.noneOf(Protection::class.java)
        if (cfg.managesHiddenApps) {
            val existingPending = store.pendingHidden.first().entries
            // Don't re-hide packages that are already manually hidden; only hide new auto-session packages.
            val toHide = cfg.hiddenPackages.filterNot { it in existingPending }.toSet()
            if (toHide.isNotEmpty()) {
                val result = ShizukuPackageController.hidePackages(context, toHide, cfg.appHideMode)
                if (result.succeeded.isNotEmpty()) {
                    store.addPendingHidden(result.succeeded, cfg.appHideMode, manual = false)
                }
                if (!result.allSucceeded) failures += Protection.HIDDEN_APPS
            }
        }
        for (protection in managed(cfg)) {
            if (protection == Protection.HIDDEN_APPS) continue
            if (!disableSetting(context, protection, cfg)) failures += protection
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
    ): Set<Protection> {
        val failures = EnumSet.noneOf(Protection::class.java)
        failures += restoreSettingsOnly(context, snap)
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
        return failures
    }

    fun restoreSettingsOnly(context: Context, snap: Snapshot): Set<Protection> {
        val failures = EnumSet.noneOf(Protection::class.java)
        // Restore Developer options before USB/Wireless debugging so child toggles stick.
        snap.devEnabled?.let {
            if (!putGlobalInt(context, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, it)) {
                failures += Protection.DEVELOPER_OPTIONS
            }
        }
        snap.adbEnabled?.let {
            if (!putGlobalInt(context, Settings.Global.ADB_ENABLED, it)) failures += Protection.USB_DEBUGGING
        }
        snap.adbWifiEnabled?.let {
            if (readAdbWifiEnabled(context) != it && !putGlobalInt(context, ADB_WIFI_ENABLED, it)) {
                failures += Protection.WIRELESS_DEBUGGING
            }
        }
        if (snap.a11yServices != null && !restoreA11y(context, snap.a11yServices, snap.a11yEnabled ?: 0)) {
            failures += Protection.ACCESSIBILITY
        }
        snap.customSettingsOriginals?.let { originals ->
            if (!restoreCustomSettings(context, originals)) {
                failures += Protection.CUSTOM_SETTINGS
            }
        }
        return failures
    }

    // --- debugging ---

    private fun disableWirelessDebugging(context: Context): Boolean =
        readAdbWifiEnabled(context) == 0 || putGlobalInt(context, ADB_WIFI_ENABLED, 0)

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

    private fun applyCustomSettings(context: Context, rules: List<CustomSettingRule>): Boolean {
        if (rules.isEmpty()) return true
        var allOk = true
        for (r in rules) {
            if (!putSettingString(context, r.table, r.key, r.valueOnLaunch)) allOk = false
        }
        return allOk
    }

    private fun restoreCustomSettings(context: Context, originals: Map<String, String?>): Boolean {
        var allOk = true
        for ((id, originalValue) in originals) {
            val sep = id.indexOf(':')
            if (sep <= 0) continue
            val table = runCatching { SettingTable.valueOf(id.substring(0, sep)) }.getOrNull() ?: continue
            val key = id.substring(sep + 1)
            if (!putSettingString(context, table, key, originalValue)) allOk = false
        }
        return allOk
    }

    private fun putSettingString(context: Context, table: SettingTable, key: String, value: String?): Boolean = try {
        val cr = context.contentResolver
        val ok = when (table) {
            SettingTable.GLOBAL -> Settings.Global.putString(cr, key, value)
            SettingTable.SECURE -> Settings.Secure.putString(cr, key, value)
        }
        if (!ok) false
        else if (value == null) readCustomSetting(context, table, key) == null
        else readCustomSetting(context, table, key) == value
    } catch (e: Exception) {
        false
    }

    // --- accessibility ---

    private fun a11yTargets(cfg: AppConfig): Set<ComponentName>? =
        if (cfg.accessibilityAll) null
        else cfg.accessibilityComponents.mapNotNull(ComponentName::unflattenFromString).toSet()

    private fun isA11yDisabled(list: String, cfg: AppConfig): Boolean {
        val targets = a11yTargets(cfg) ?: return list.split(':').none { it.isNotBlank() }
        return targets.none { containsComponent(list, it) }
    }

    private fun disableA11y(context: Context, cfg: AppConfig): Boolean {
        val targets = a11yTargets(cfg)
        if (targets != null && targets.isEmpty()) return false
        val remaining = if (targets == null) {
            emptyList()
        } else {
            readA11yServices(context)
                .split(':')
                .filter { it.isNotBlank() }
                .filter { entry ->
                    val cn = ComponentName.unflattenFromString(entry)
                    cn == null || cn !in targets
                }
        }
        var ok = putSecureString(
            context,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            remaining.joinToString(":"),
        ) && isA11yDisabled(readA11yServices(context), cfg)
        if (remaining.isEmpty()) {
            ok = ok && putSecureInt(context, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        }
        return ok
    }

    private fun restoreA11y(context: Context, services: String, enabled: Int): Boolean {
        val wrote = putSecureString(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, services) &&
            putSecureInt(context, Settings.Secure.ACCESSIBILITY_ENABLED, enabled)
        return wrote && entries(readA11yServices(context)) == entries(services)
    }

    private fun entries(list: String): Set<String> = list.split(':')
        .filter { it.isNotBlank() }
        .map { ComponentName.unflattenFromString(it)?.flattenToString() ?: it }
        .toSet()

    private fun containsComponent(list: String, target: ComponentName): Boolean =
        list.split(':').any { it.isNotBlank() && ComponentName.unflattenFromString(it) == target }

    // --- verified writes ---

    private fun putGlobalInt(context: Context, key: String, value: Int): Boolean = try {
        val cr = context.contentResolver
        Settings.Global.putInt(cr, key, value) && Settings.Global.getInt(cr, key, MISSING) == value
    } catch (e: Exception) {
        false
    }

    private fun putSecureInt(context: Context, key: String, value: Int): Boolean = try {
        val cr = context.contentResolver
        Settings.Secure.putInt(cr, key, value) && Settings.Secure.getInt(cr, key, MISSING) == value
    } catch (e: Exception) {
        false
    }

    private fun putSecureString(context: Context, key: String, value: String): Boolean = try {
        Settings.Secure.putString(context.contentResolver, key, value)
    } catch (e: Exception) {
        false
    }
}
