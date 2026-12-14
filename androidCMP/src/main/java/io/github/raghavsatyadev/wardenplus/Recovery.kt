package io.github.raghavsatyadev.wardenplus

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Restores any settings or auto-hidden apps a previous session left disabled. Idempotent and safe
 * to call repeatedly. Never touches manually hidden apps (`manual = true`).
 */
object Recovery {
    suspend fun reportConfigReset(context: Context, store: ConfigStore) {
        if (!EngineNotifications.canAlert(context)) return
        if (runCatching { store.consumeResetMarker() }.getOrDefault(false)) {
            EngineNotifications.postConfigResetAlert(context.applicationContext)
        }
    }

    suspend fun restorePending(context: Context, store: ConfigStore): Boolean {
        reportConfigReset(context, store)
        val restoredSnap = restoreSnapshot(context, store)
        val restoredHidden = restorePendingHidden(context, store)
        return restoredSnap || restoredHidden
    }

    /**
     * Restores any auto-session packages left in `pendingHidden` (skipping manual hides and
     * skipping while an active session or active snapshot owns them).
     */
    suspend fun restorePendingHidden(context: Context, store: ConfigStore): Boolean =
        withContext(Dispatchers.Default) {
            SettingsController.lock.withLock {
                if (MonitorStatus.state.value is MonitorState.Protecting) return@withLock false
                if (store.snapshot.first().active) return@withLock false
                val autoMap = store.pendingHidden.first().autoPackages
                if (autoMap.isEmpty()) return@withLock false
                val app = context.applicationContext
                if (!ShizukuPackageController.isShizukuReady(app)) return@withLock false
                withContext(NonCancellable + Dispatchers.IO) {
                    val result = ShizukuPackageController.restorePackageMap(app, autoMap)
                    if (result.succeeded.isNotEmpty()) {
                        store.removePendingHidden(result.succeeded)
                    }
                    if (result.allSucceeded) {
                        EngineNotifications.cancelRestoreAlert(app)
                        MonitorStatus.clearRestoreFailure(Protection.HIDDEN_APPS)
                    }
                    result.succeeded.isNotEmpty()
                }
            }
        }

    private suspend fun restoreSnapshot(context: Context, store: ConfigStore): Boolean =
        withContext(Dispatchers.Default) {
            SettingsController.lock.withLock {
                if (MonitorStatus.state.value is MonitorState.Protecting) return@withLock false
                val snapshot = store.snapshot.first()
                if (!snapshot.active) return@withLock false
                val app = context.applicationContext
                withContext(NonCancellable + Dispatchers.IO) {
                    val failed = runCatching { SettingsController.restoreAsync(app, snapshot, store) }
                        .getOrElse { SettingsController.managedIn(snapshot) }
                    store.clearSnapshot()
                    runCatching { ActivityLog(app).recordLeave(failed, recovered = true) }
                    MonitorStatus.reportRecovery(failed)
                    if (failed.isNotEmpty()) EngineNotifications.postRestoreAlert(app, failed)
                }
                true
            }
        }
}
