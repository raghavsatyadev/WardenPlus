package io.github.raghavsatyadev.wardenplus

import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.wardenplus.shell.ThemeModeStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * User choices as one JSON document, so an agent can read or set them over adb (AppKit's
 * [io.github.raghavsatyadev.appkit.settings.AgentSettingsDrop]).
 *
 * Only plain preferences travel. Never exported or imported: the settings snapshot, the pending
 * restore list, the corruption reset marker, the monitor switch and the pause. Those belong to the
 * engine, and writing them from outside could leave a device setting off with nothing to restore
 * it. Import is refused while a protection session is active for the same reason. Custom settings
 * rules are export-only.
 *
 * Import is a patch: only the fields present change; a field with the wrong type is rejected and
 * the rest still apply.
 */
class SettingsTransfer(private val store: ConfigStore, private val theme: ThemeModeStore) {

    suspend fun exportJson(): String {
        val c = store.config.first()
        val settings = JSONObject()
            .put(THEME, theme.mode.value.toStorage())
            .put(TARGETS, JSONArray(c.targetPackages.sorted()))
            .put(MANAGE_USB, c.manageUsbDebugging)
            .put(MANAGE_WIRELESS, c.manageWirelessDebugging)
            .put(MANAGE_DEV, c.manageDevOptions)
            .put(MANAGE_A11Y, c.manageAccessibility)
            .put(A11Y_ALL, c.accessibilityAll)
            .put(A11Y_COMPONENTS, JSONArray(c.accessibilityComponents.sorted()))
            .put(MANAGE_HIDDEN, c.manageHiddenApps)
            .put(HIDDEN_PACKAGES, JSONArray(c.hiddenPackages.sorted()))
            .put(APP_HIDE_MODE, c.appHideMode.name)
        val readOnly = JSONObject()
            .put("monitorEnabled", c.monitorEnabled)
            .put("customSettingsEnabled", c.manageCustomSettings)
            .put("customSettingsCount", c.customSettings.size)
        return JSONObject()
            .put("app", APP_ID)
            .put("version", 1)
            .put("settings", settings)
            .put("readOnly", readOnly)
            .toString(2)
    }

    suspend fun importJson(text: String): String {
        val root = runCatching { JSONObject(text) }.getOrElse {
            return result(applied = emptyList(), rejected = listOf("file: not valid JSON (${it.message})"))
        }
        root.optString("app").takeIf { it.isNotEmpty() && it != APP_ID }?.let {
            return result(emptyList(), listOf("app: this file is for '$it', not '$APP_ID'"))
        }
        return SettingsController.lock.withLock {
            if (store.snapshot.first().active) {
                return@withLock result(emptyList(), listOf("settings: a protection session is active; stop it first"))
            }
            val patch = root.optJSONObject("settings")
                ?: return@withLock result(emptyList(), listOf("settings: missing object"))

            val applied = mutableListOf<String>()
            val rejected = mutableListOf<String>()
            val ignored = mutableListOf<String>()
            for (key in patch.keys()) {
                val value = patch.get(key)
                val ok = runCatching { apply(key, value) }.getOrElse { false }
                when {
                    key !in KNOWN -> ignored += key
                    ok -> applied += key
                    else -> rejected += "$key: wrong type or value"
                }
            }
            result(applied, rejected, ignored)
        }
    }

    /** Applies one field; false when the value doesn't fit. */
    private suspend fun apply(key: String, value: Any): Boolean {
        when (key) {
            THEME -> {
                val raw = value as? String ?: return false
                theme.set(AppThemeMode.entries.firstOrNull { it.toStorage() == raw } ?: return false)
            }
            TARGETS -> store.setTargets(strings(value) ?: return false)
            MANAGE_USB -> store.setManageUsb(value as? Boolean ?: return false)
            MANAGE_WIRELESS -> store.setManageWireless(value as? Boolean ?: return false)
            MANAGE_DEV -> store.setManageDev(value as? Boolean ?: return false)
            MANAGE_A11Y -> store.setManageA11y(value as? Boolean ?: return false)
            A11Y_ALL -> store.setAccessibilityAll(value as? Boolean ?: return false)
            A11Y_COMPONENTS -> {
                val wanted = strings(value) ?: return false
                val current = store.config.first().accessibilityComponents
                (current - wanted).forEach { store.setAccessibilityComponent(it, selected = false) }
                (wanted - current).forEach { store.setAccessibilityComponent(it, selected = true) }
            }
            MANAGE_HIDDEN -> store.setManageHiddenApps(value as? Boolean ?: return false)
            HIDDEN_PACKAGES -> store.setHiddenPackages(strings(value) ?: return false)
            APP_HIDE_MODE -> {
                val name = value as? String ?: return false
                store.setAppHideMode(AppHideMode.entries.firstOrNull { it.name == name } ?: return false)
            }
            else -> return false
        }
        return true
    }

    private fun strings(value: Any): Set<String>? {
        val array = value as? JSONArray ?: return null
        return (0 until array.length()).map { array.opt(it) as? String ?: return null }.toSet()
    }

    private fun result(
        applied: List<String>,
        rejected: List<String>,
        ignored: List<String> = emptyList(),
    ): String = JSONObject()
        .put("ok", rejected.isEmpty())
        .put("applied", JSONArray(applied))
        .put("rejected", JSONArray(rejected))
        .put("ignored", JSONArray(ignored))
        .toString(2)

    private companion object {
        const val APP_ID = "wardenplus"
        const val THEME = "themeMode"
        const val TARGETS = "targetPackages"
        const val MANAGE_USB = "manageUsbDebugging"
        const val MANAGE_WIRELESS = "manageWirelessDebugging"
        const val MANAGE_DEV = "manageDevOptions"
        const val MANAGE_A11Y = "manageAccessibility"
        const val A11Y_ALL = "accessibilityAll"
        const val A11Y_COMPONENTS = "accessibilityComponents"
        const val MANAGE_HIDDEN = "manageHiddenApps"
        const val HIDDEN_PACKAGES = "hiddenPackages"
        const val APP_HIDE_MODE = "appHideMode"
        val KNOWN = setOf(
            THEME, TARGETS, MANAGE_USB, MANAGE_WIRELESS, MANAGE_DEV, MANAGE_A11Y, A11Y_ALL,
            A11Y_COMPONENTS, MANAGE_HIDDEN, HIDDEN_PACKAGES, APP_HIDE_MODE,
        )
    }
}
