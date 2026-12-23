package io.github.raghavsatyadev.wardenplus

import android.app.Application
import io.github.raghavsatyadev.appkit.diagnostics.AndroidDiagnosticsPlatform
import io.github.raghavsatyadev.appkit.diagnostics.DiagnosticsConfig
import io.github.raghavsatyadev.appkit.diagnostics.DiagnosticsManager
import io.github.raghavsatyadev.appkit.settings.AgentSettingsDrop
import io.github.raghavsatyadev.appkit.updater.AppUpdates
import io.github.raghavsatyadev.wardenplus.shell.OnboardingStore
import io.github.raghavsatyadev.wardenplus.shell.ThemeModeStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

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
        onboardingStore = OnboardingStore()
        // Dev/Git: GitHub Releases self-updater. Prod (Play): no-op. See src/{Dev,Git,Prod}.
        updates = createAppUpdates(this)

        val scope = MainScope()
        appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val store = ConfigStore(this)
        val transfer = SettingsTransfer(this, store, themeStore)
        AgentSettingsDrop(this, scope, { transfer.exportJson() }, { transfer.importJson(it) })
            .register(this)

        // The group widget shows the watch list in the app's theme. Watching the stored values
        // covers every writer: the picker, settings imports and a corruption reset.
        scope.launch(Dispatchers.Default) {
            combine(store.config.map { it.targetPackages }.distinctUntilChanged(), themeStore.mode) { _, _ -> }
                .catch { }
                .collect { ProtectedGroupWidgetProvider.updateAll(this@WardenPlusApplication) }
        }
    }

    companion object {
        /** Process-wide background scope for operations that must not cancel when a screen closes. */
        lateinit var appScope: CoroutineScope
            private set

        /** Dark/Light choice shared by every activity. Set in [onCreate], before any activity. */
        lateinit var themeStore: ThemeModeStore
            private set

        /** Onboarding completion & chosen path, stored outside [ConfigStore]. */
        lateinit var onboardingStore: OnboardingStore
            private set

        /** This flavor's update channel. */
        lateinit var updates: AppUpdates
            private set
    }
}
