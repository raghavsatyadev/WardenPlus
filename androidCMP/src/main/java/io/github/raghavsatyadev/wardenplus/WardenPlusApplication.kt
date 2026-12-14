package io.github.raghavsatyadev.wardenplus

import android.app.Application
import android.app.UiModeManager
import android.os.Build
import io.github.raghavsatyadev.appkit.diagnostics.AndroidDiagnosticsPlatform
import io.github.raghavsatyadev.appkit.diagnostics.DiagnosticsConfig
import io.github.raghavsatyadev.appkit.diagnostics.DiagnosticsManager
import io.github.raghavsatyadev.appkit.settings.AgentSettingsDrop
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.appkit.updater.AppUpdates
import io.github.raghavsatyadev.wardenplus.shell.ThemeModeStore
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * Process-wide setup: opt-in local diagnostics, the update channel of this build flavor, the
 * Dark/Light theme store and the adb settings drop for agents. Nothing here touches the protection
 * engine; the monitor service and [ConfigStore] stay the only owners of protected state.
 */
class WardenPlusApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // Strictly opt-in and local: no crash handler or log file until the user agrees.
        DiagnosticsManager.initialize(
            config = DiagnosticsConfig(
                appName = "WardenPlus",
                appVersion = BuildConfig.VERSION_NAME,
                githubRepo = "raghavsatyadev/WardenPlus",
            ),
            platform = AndroidDiagnosticsPlatform(this),
            promptOnFirstRun = true,
        )
        themeStore = ThemeModeStore()
        // Dev/Git: GitHub Releases self-updater. Prod (Play): no-op. See src/{Dev,Git,Prod}.
        updates = createAppUpdates(this)

        val scope = MainScope()
        // The splash and XML-themed windows follow the in-app choice, not the system setting.
        themeStore.mode.onEach(::applyNightMode).launchIn(scope)

        val transfer = SettingsTransfer(ConfigStore(this), themeStore)
        AgentSettingsDrop(this, scope, { transfer.exportJson() }, { transfer.importJson(it) })
            .register(this)
    }

    private fun applyNightMode(mode: AppThemeMode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
            if (mode.isDark) UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO,
        )
    }

    companion object {
        /** Dark/Light choice shared by every activity. Set in [onCreate], before any activity. */
        lateinit var themeStore: ThemeModeStore
            private set

        /** This flavor's update channel. */
        lateinit var updates: AppUpdates
            private set
    }
}
