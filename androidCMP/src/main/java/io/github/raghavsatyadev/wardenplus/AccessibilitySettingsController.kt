package io.github.raghavsatyadev.wardenplus

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

/**
 * Accessibility service settings read/disable/restore helpers used by [SettingsController].
 */
internal object AccessibilitySettingsController {

    fun capture(context: Context, cfg: AppConfig): Pair<String, Int>? {
        val servicesRead = SettingsController.readString(
            context,
            SettingTable.SECURE,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
        if (servicesRead !is SettingsController.StringRead.Value) return null
        val services = servicesRead.value ?: ""
        if (isDisabled(services, cfg)) return null
        val enabled = when (
            val r = SettingsController.readInt(context, SettingTable.SECURE, Settings.Secure.ACCESSIBILITY_ENABLED)
        ) {
            is SettingsController.IntRead.Value -> r.value
            SettingsController.IntRead.Unset -> 0
            SettingsController.IntRead.Unreadable -> return null
        }
        return services to enabled
    }

    fun isDisabled(list: String, cfg: AppConfig): Boolean {
        val targets = targets(cfg) ?: return list.split(':').none { it.isNotBlank() }
        return targets.none { containsComponent(list, it) }
    }

    fun disable(context: Context, cfg: AppConfig): Boolean {
        val targets = targets(cfg)
        if (targets != null && targets.isEmpty()) return false
        val currentRead = SettingsController.readString(
            context,
            SettingTable.SECURE,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
        if (currentRead !is SettingsController.StringRead.Value) return false
        val current = currentRead.value ?: ""
        if (isDisabled(current, cfg)) return true
        val remaining = if (targets == null) {
            emptyList()
        } else {
            current
                .split(':')
                .filter { it.isNotBlank() }
                .filter { entry ->
                    val cn = ComponentName.unflattenFromString(entry)
                    cn == null || cn !in targets
                }
        }
        var ok = SettingsController.putSecureString(
            context,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            remaining.joinToString(":"),
        ) && isDisabled(SettingsController.readA11yServices(context), cfg)
        if (remaining.isEmpty()) {
            ok = ok && SettingsController.putSecureInt(context, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        }
        return ok
    }

    fun restore(context: Context, services: String, enabled: Int): Boolean {
        val curServices = SettingsController.readString(
            context,
            SettingTable.SECURE,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
        val curEnabled = SettingsController.readInt(
            context,
            SettingTable.SECURE,
            Settings.Secure.ACCESSIBILITY_ENABLED,
        )
        if (curServices is SettingsController.StringRead.Value) {
            val curEnabledInt = when (curEnabled) {
                is SettingsController.IntRead.Value -> curEnabled.value
                SettingsController.IntRead.Unset -> 0
                SettingsController.IntRead.Unreadable -> null
            }
            if (curEnabledInt == enabled && entries(curServices.value ?: "") == entries(services)) {
                return true
            }
        }
        val wrote = SettingsController.putSecureString(
            context,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            services,
        ) && SettingsController.putSecureInt(context, Settings.Secure.ACCESSIBILITY_ENABLED, enabled)
        if (!wrote) return false
        val verified = SettingsController.readString(
            context,
            SettingTable.SECURE,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
        return verified is SettingsController.StringRead.Value && entries(verified.value ?: "") == entries(services)
    }

    private fun targets(cfg: AppConfig): Set<ComponentName>? =
        if (cfg.accessibilityAll) null
        else cfg.accessibilityComponents.mapNotNull(ComponentName::unflattenFromString).toSet()

    private fun entries(list: String): Set<String> = list.split(':')
        .filter { it.isNotBlank() }
        .map { ComponentName.unflattenFromString(it)?.flattenToString() ?: it }
        .toSet()

    private fun containsComponent(list: String, target: ComponentName): Boolean =
        list.split(':').any { it.isNotBlank() && ComponentName.unflattenFromString(it) == target }
}
