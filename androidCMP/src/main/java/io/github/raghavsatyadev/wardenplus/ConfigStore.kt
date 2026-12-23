package io.github.raghavsatyadev.wardenplus

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Present only in a file that replaced a corrupt one; see [ConfigStore.consumeResetMarker]. */
private val RESET_MARKER = booleanPreferencesKey("reset_after_corruption")

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "config",
    corruptionHandler = ReplaceFileCorruptionHandler { mutablePreferencesOf(RESET_MARKER to true) },
)

/** User-controlled configuration. */
data class AppConfig(
    val targetPackages: Set<String> = emptySet(),
    /** True: switch off every enabled accessibility service. False: only [accessibilityComponents]. */
    val accessibilityAll: Boolean = true,
    /** Flattened ComponentNames to switch off when [accessibilityAll] is false. */
    val accessibilityComponents: Set<String> = emptySet(),
    val manageUsbDebugging: Boolean = true,
    /**
     * Separate from [manageUsbDebugging] so unrooted Samsung users who start Shizuku over
     * Wireless Debugging can keep Wireless Debugging on while hiding apps via Shizuku.
     */
    val manageWirelessDebugging: Boolean = true,
    val manageDevOptions: Boolean = true,
    val manageAccessibility: Boolean = true,
    /** unrooted app hiding/freezing (e.g. TeamViewer, AnyDesk) via Shizuku. */
    val manageHiddenApps: Boolean = false,
    val hiddenPackages: Set<String> = emptySet(),
    val appHideMode: AppHideMode = AppHideMode.DEEP_HIDE,
    /** custom Settings.Global / Secure / System overrides. */
    val manageCustomSettings: Boolean = false,
    val customSettings: List<CustomSettingRule> = emptyList(),
    /** The optional background monitor. Off, only apps opened through WardenPlus are protected. */
    val monitorEnabled: Boolean = false,
    /**
     * Wall-clock millis until which the monitor is paused. 0 (or any past time) = not paused.
     * [PAUSE_UNTIL_SCREEN_OFF] = paused until the screen next turns off.
     */
    val pausedUntil: Long = 0L,
) {
    val pausedUntilScreenOff: Boolean get() = pausedUntil == PAUSE_UNTIL_SCREEN_OFF

    /** A pause is a pause of the background monitor; one left over from before it was turned off is void. */
    fun isPaused(now: Long): Boolean = monitorEnabled && now < pausedUntil

    /** Accessibility is managed only when its toggle is on and there is something to switch off. */
    val managesAccessibility: Boolean
        get() = manageAccessibility && (accessibilityAll || accessibilityComponents.isNotEmpty())

    /** App hiding is managed only when enabled and at least one package is selected. */
    val managesHiddenApps: Boolean
        get() = manageHiddenApps && hiddenPackages.isNotEmpty()

    /** Custom settings are managed only when enabled and at least one rule exists. */
    val managesCustomSettings: Boolean
        get() = manageCustomSettings && customSettings.any { !CustomSettingPresets.isReservedKey(it.key) }
}

/** Sentinel for [AppConfig.pausedUntil]: compares as "far future", so it reads as paused everywhere. */
const val PAUSE_UNTIL_SCREEN_OFF = Long.MAX_VALUE

/** How long a pause lasts, as offered in the app. The notification uses [HOUR]. */
enum class PauseLength {
    MINUTES_15, HOUR, UNTIL_SCREEN_OFF;

    fun pausedUntil(now: Long): Long = when (this) {
        MINUTES_15 -> now + 15 * 60_000L
        HOUR -> now + 60 * 60_000L
        UNTIL_SCREEN_OFF -> PAUSE_UNTIL_SCREEN_OFF
    }
}

/**
 * The pre-session state captured before disabling settings / hiding apps, used to restore them.
 * A null field means that protection is not being managed and must not be touched on restore.
 */
data class Snapshot(
    val active: Boolean = false,
    val adbEnabled: Int? = null,
    val adbWifiEnabled: Int? = null,
    val devEnabled: Int? = null,
    val a11yServices: String? = null,
    val a11yEnabled: Int? = null,
    val hiddenPackages: Set<String>? = null,
    val appHideMode: AppHideMode? = null,
    val customSettingsOriginals: Map<String, String?>? = null,
) {
    /**
     * Returns a snapshot holding only the settings that failed to restore, or null if all
     * settings restored cleanly. Hidden apps stay tracked in `pendingHidden`.
     */
    fun retainFailed(
        failed: Set<Protection>,
        failedCustom: Map<String, String?>? = null,
    ): Snapshot? {
        val keepAdb = Protection.USB_DEBUGGING in failed && adbEnabled != null
        val keepWifi = Protection.WIRELESS_DEBUGGING in failed && adbWifiEnabled != null
        val keepDev = Protection.DEVELOPER_OPTIONS in failed && devEnabled != null
        val keepA11y = Protection.ACCESSIBILITY in failed && a11yServices != null
        val keepCustom = if (Protection.CUSTOM_SETTINGS in failed) {
            (failedCustom ?: customSettingsOriginals)?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        if (!keepAdb && !keepWifi && !keepDev && !keepA11y && keepCustom == null) return null
        return Snapshot(
            active = true,
            adbEnabled = if (keepAdb) adbEnabled else null,
            adbWifiEnabled = if (keepWifi) adbWifiEnabled else null,
            devEnabled = if (keepDev) devEnabled else null,
            a11yServices = if (keepA11y) a11yServices else null,
            a11yEnabled = if (keepA11y) a11yEnabled else null,
            hiddenPackages = null,
            appHideMode = null,
            customSettingsOriginals = keepCustom,
        )
    }

    /**
     * Preserves any original values from an earlier failed restore ([older]) so starting a new
     * session never overwrites true originals with already-disabled values.
     */
    fun mergeOriginalsFrom(older: Snapshot): Snapshot {
        val mergedCustom = when {
            customSettingsOriginals == null -> older.customSettingsOriginals
            older.customSettingsOriginals == null -> customSettingsOriginals
            else -> customSettingsOriginals + older.customSettingsOriginals
        }
        return copy(
            adbEnabled = older.adbEnabled ?: adbEnabled,
            adbWifiEnabled = older.adbWifiEnabled ?: adbWifiEnabled,
            devEnabled = older.devEnabled ?: devEnabled,
            a11yServices = older.a11yServices ?: a11yServices,
            a11yEnabled = if (older.a11yServices != null) older.a11yEnabled else a11yEnabled,
            customSettingsOriginals = mergedCustom,
        )
    }
}

/** Packages currently hidden/frozen, each with its exact mode and whether it was manual. */
data class PendingHiddenState(
    val entries: Map<String, PendingHiddenEntry> = emptyMap(),
) {
    val packages: Set<String> get() = entries.keys
    val autoPackages: Map<String, AppHideMode>
        get() = entries.filterValues { !it.manual }.mapValues { it.value.mode }
}

class ConfigStore(private val context: Context) {

    private object Keys {
        val TARGETS = stringSetPreferencesKey("target_packages")
        val A11Y_COMPONENT = stringPreferencesKey("a11y_component")
        val A11Y_ALL = booleanPreferencesKey("a11y_all")
        val A11Y_COMPONENTS = stringSetPreferencesKey("a11y_components")
        val MANAGE_USB = booleanPreferencesKey("manage_usb")
        val MANAGE_WIRELESS = booleanPreferencesKey("manage_wireless")
        val MANAGE_DEV = booleanPreferencesKey("manage_dev")
        val MANAGE_A11Y = booleanPreferencesKey("manage_a11y")
        val MANAGE_HIDDEN_APPS = booleanPreferencesKey("manage_hidden_apps")
        val HIDDEN_PACKAGES = stringSetPreferencesKey("hidden_packages")
        val APP_HIDE_MODE = intPreferencesKey("app_hide_mode")
        val MANAGE_CUSTOM_SETTINGS = booleanPreferencesKey("manage_custom_settings")
        val CUSTOM_SETTINGS_JSON = stringPreferencesKey("custom_settings_json")
        val MONITOR_ENABLED = booleanPreferencesKey("monitor_enabled")
        val PAUSED_UNTIL = longPreferencesKey("paused_until")
        val SELF_TEST_SUGGESTED = booleanPreferencesKey("self_test_suggested")

        val PENDING_HIDDEN_JSON = stringPreferencesKey("pending_hidden_json")

        val SNAP_ACTIVE = booleanPreferencesKey("snap_active")
        val SNAP_ADB = intPreferencesKey("snap_adb")
        val SNAP_ADB_WIFI = intPreferencesKey("snap_adb_wifi")
        val SNAP_DEV = intPreferencesKey("snap_dev")
        val SNAP_A11Y_SERVICES = stringPreferencesKey("snap_a11y_services")
        val SNAP_A11Y_ENABLED = intPreferencesKey("snap_a11y_enabled")
        val SNAP_HIDDEN_PACKAGES = stringSetPreferencesKey("snap_hidden_packages")
        val SNAP_APP_HIDE_MODE = intPreferencesKey("snap_app_hide_mode")
        val SNAP_CUSTOM_ORIGINALS = stringPreferencesKey("snap_custom_originals")
        val SNAP_HAS_ADB = booleanPreferencesKey("snap_has_adb")
        val SNAP_HAS_ADB_WIFI = booleanPreferencesKey("snap_has_adb_wifi")
        val SNAP_HAS_DEV = booleanPreferencesKey("snap_has_dev")
        val SNAP_HAS_A11Y = booleanPreferencesKey("snap_has_a11y")
        val SNAP_HAS_HIDDEN = booleanPreferencesKey("snap_has_hidden")
        val SNAP_HAS_CUSTOM = booleanPreferencesKey("snap_has_custom")
    }

    val config: Flow<AppConfig> = context.dataStore.data.map { p ->
        val manageUsb = p[Keys.MANAGE_USB] ?: true
        AppConfig(
            targetPackages = p[Keys.TARGETS] ?: emptySet(),
            accessibilityAll = p[Keys.A11Y_ALL] ?: true,
            accessibilityComponents = p[Keys.A11Y_COMPONENTS] ?: setOfNotNull(p[Keys.A11Y_COMPONENT]),
            manageUsbDebugging = manageUsb,
            manageWirelessDebugging = p[Keys.MANAGE_WIRELESS] ?: manageUsb,
            manageDevOptions = p[Keys.MANAGE_DEV] ?: true,
            manageAccessibility = p[Keys.MANAGE_A11Y] ?: true,
            manageHiddenApps = p[Keys.MANAGE_HIDDEN_APPS] ?: false,
            hiddenPackages = p[Keys.HIDDEN_PACKAGES] ?: emptySet(),
            appHideMode = AppHideMode.fromCode(p[Keys.APP_HIDE_MODE] ?: AppHideMode.DEEP_HIDE.code),
            manageCustomSettings = p[Keys.MANAGE_CUSTOM_SETTINGS] ?: false,
            customSettings = CustomSettingPresets.decodeRules(p[Keys.CUSTOM_SETTINGS_JSON]),
            monitorEnabled = p[Keys.MONITOR_ENABLED] ?: false,
            pausedUntil = p[Keys.PAUSED_UNTIL] ?: 0L,
        )
    }

    val snapshot: Flow<Snapshot> = context.dataStore.data.map { p ->
        val hasA11y = p[Keys.SNAP_HAS_A11Y] == true
        val hasHidden = p[Keys.SNAP_HAS_HIDDEN] == true
        val hasCustom = p[Keys.SNAP_HAS_CUSTOM] == true
        Snapshot(
            active = p[Keys.SNAP_ACTIVE] ?: false,
            adbEnabled = if (p[Keys.SNAP_HAS_ADB] == true) p[Keys.SNAP_ADB] else null,
            adbWifiEnabled = if (p[Keys.SNAP_HAS_ADB_WIFI] == true) p[Keys.SNAP_ADB_WIFI] else null,
            devEnabled = if (p[Keys.SNAP_HAS_DEV] == true) p[Keys.SNAP_DEV] else null,
            a11yServices = if (hasA11y) p[Keys.SNAP_A11Y_SERVICES] else null,
            a11yEnabled = if (hasA11y) p[Keys.SNAP_A11Y_ENABLED] else null,
            hiddenPackages = if (hasHidden) p[Keys.SNAP_HIDDEN_PACKAGES] ?: emptySet() else null,
            appHideMode = if (hasHidden) AppHideMode.fromCode(p[Keys.SNAP_APP_HIDE_MODE] ?: AppHideMode.DEEP_HIDE.code) else null,
            customSettingsOriginals = if (hasCustom) {
                CustomSettingPresets.decodeOriginals(p[Keys.SNAP_CUSTOM_ORIGINALS])
            } else {
                null
            },
        )
    }

    /** Packages currently hidden/frozen that still need to be restored via Shizuku. */
    val pendingHidden: Flow<PendingHiddenState> = context.dataStore.data.map { p ->
        PendingHiddenState(PendingHiddenCodec.decode(p[Keys.PENDING_HIDDEN_JSON]))
    }

    val selfTestSuggested: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.SELF_TEST_SUGGESTED] ?: false }

    suspend fun setSelfTestSuggested() = edit { it[Keys.SELF_TEST_SUGGESTED] = true }

    suspend fun consumeResetMarker(): Boolean {
        var wasReset = false
        edit { p ->
            if (p[RESET_MARKER] == true) {
                wasReset = true
                p.remove(RESET_MARKER)
            }
        }
        return wasReset
    }

    suspend fun setTargets(v: Set<String>) = edit { it[Keys.TARGETS] = v }

    suspend fun setAccessibilityAll(v: Boolean) = edit { it[Keys.A11Y_ALL] = v }

    suspend fun setAccessibilityComponent(component: String, selected: Boolean) = edit { p ->
        val current = p[Keys.A11Y_COMPONENTS] ?: setOfNotNull(p[Keys.A11Y_COMPONENT])
        p[Keys.A11Y_COMPONENTS] = if (selected) current + component else current - component
        p.remove(Keys.A11Y_COMPONENT)
    }

    suspend fun setManageUsb(v: Boolean) = edit { it[Keys.MANAGE_USB] = v }
    suspend fun setManageWireless(v: Boolean) = edit { it[Keys.MANAGE_WIRELESS] = v }
    suspend fun setManageDev(v: Boolean) = edit { it[Keys.MANAGE_DEV] = v }
    suspend fun setManageA11y(v: Boolean) = edit { it[Keys.MANAGE_A11Y] = v }

    suspend fun setManageHiddenApps(v: Boolean) = edit { it[Keys.MANAGE_HIDDEN_APPS] = v }
    suspend fun setHiddenPackages(v: Set<String>) = edit { it[Keys.HIDDEN_PACKAGES] = v }
    suspend fun toggleHiddenPackage(pkg: String, selected: Boolean) = edit { p ->
        val cur = p[Keys.HIDDEN_PACKAGES] ?: emptySet()
        p[Keys.HIDDEN_PACKAGES] = if (selected) cur + pkg else cur - pkg
    }
    suspend fun setAppHideMode(mode: AppHideMode) = edit { it[Keys.APP_HIDE_MODE] = mode.code }

    /** Returns true if any persisted JSON blob (pendingHidden or custom originals) is malformed. */
    suspend fun hasCorruptState(): Boolean {
        val p = context.dataStore.data.first()
        val rawPending = p[Keys.PENDING_HIDDEN_JSON]
        if (!rawPending.isNullOrBlank() && PendingHiddenCodec.decodeOrNull(rawPending) == null) {
            return true
        }
        val hasCustom = p[Keys.SNAP_HAS_CUSTOM] == true
        val rawCustom = p[Keys.SNAP_CUSTOM_ORIGINALS]
        if (hasCustom && !rawCustom.isNullOrBlank() && CustomSettingPresets.decodeOriginals(rawCustom) == null) {
            return true
        }
        return false
    }

    /** Merges newly hidden packages into the persisted map without clobbering existing entries. */
    suspend fun addPendingHidden(packages: Set<String>, mode: AppHideMode, manual: Boolean) = edit { p ->
        if (packages.isEmpty()) return@edit
        val current = PendingHiddenCodec.decode(p[Keys.PENDING_HIDDEN_JSON]).toMutableMap()
        for (pkg in packages) {
            current.putIfAbsent(pkg, PendingHiddenEntry(mode = mode, manual = manual))
        }
        p[Keys.PENDING_HIDDEN_JSON] = PendingHiddenCodec.encode(current)
    }

    /** Removes only packages that were successfully restored. */
    suspend fun removePendingHidden(restored: Set<String>) = edit { p ->
        if (restored.isEmpty()) return@edit
        val current = PendingHiddenCodec.decode(p[Keys.PENDING_HIDDEN_JSON]).toMutableMap()
        restored.forEach { current.remove(it) }
        if (current.isEmpty()) p.remove(Keys.PENDING_HIDDEN_JSON)
        else p[Keys.PENDING_HIDDEN_JSON] = PendingHiddenCodec.encode(current)
    }

    suspend fun setManageCustomSettings(v: Boolean) = edit { it[Keys.MANAGE_CUSTOM_SETTINGS] = v }
    suspend fun setCustomSettings(rules: List<CustomSettingRule>) = edit { p ->
        p[Keys.CUSTOM_SETTINGS_JSON] = CustomSettingPresets.encodeRules(rules)
    }

    suspend fun setMonitorEnabled(v: Boolean) = edit { it[Keys.MONITOR_ENABLED] = v }
    suspend fun setPausedUntil(v: Long) = edit { it[Keys.PAUSED_UNTIL] = v }

    suspend fun endScreenOffPause() = edit { p ->
        if (p[Keys.PAUSED_UNTIL] == PAUSE_UNTIL_SCREEN_OFF) p[Keys.PAUSED_UNTIL] = 0L
    }

    suspend fun saveSnapshot(s: Snapshot) = edit { p ->
        p[Keys.SNAP_ACTIVE] = s.active
        p[Keys.SNAP_HAS_ADB] = s.adbEnabled != null
        s.adbEnabled?.let { p[Keys.SNAP_ADB] = it }
        p[Keys.SNAP_HAS_ADB_WIFI] = s.adbWifiEnabled != null
        s.adbWifiEnabled?.let { p[Keys.SNAP_ADB_WIFI] = it }
        p[Keys.SNAP_HAS_DEV] = s.devEnabled != null
        s.devEnabled?.let { p[Keys.SNAP_DEV] = it }
        p[Keys.SNAP_HAS_A11Y] = s.a11yServices != null
        if (s.a11yServices != null) {
            p[Keys.SNAP_A11Y_SERVICES] = s.a11yServices
            p[Keys.SNAP_A11Y_ENABLED] = s.a11yEnabled ?: 0
        }
        p[Keys.SNAP_HAS_HIDDEN] = s.hiddenPackages != null
        if (s.hiddenPackages != null) {
            p[Keys.SNAP_HIDDEN_PACKAGES] = s.hiddenPackages
            p[Keys.SNAP_APP_HIDE_MODE] = (s.appHideMode ?: AppHideMode.DEEP_HIDE).code
        }
        p[Keys.SNAP_HAS_CUSTOM] = s.customSettingsOriginals != null
        if (s.customSettingsOriginals != null) {
            p[Keys.SNAP_CUSTOM_ORIGINALS] = CustomSettingPresets.encodeOriginals(s.customSettingsOriginals)
        }
    }

    suspend fun clearSnapshot() = edit { p -> p[Keys.SNAP_ACTIVE] = false }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        context.dataStore.edit(block)
    }
}
