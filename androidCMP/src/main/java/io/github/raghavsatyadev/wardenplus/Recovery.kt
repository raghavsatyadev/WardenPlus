package io.github.raghavsatyadev.wardenplus

import android.content.Context
import java.util.concurrent.atomic.AtomicBoolean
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
    private val corruptAlerted = AtomicBoolean(false)

    suspend fun reportConfigReset(context: Context, store: ConfigStore) {
        if (!EngineNotifications.canAlert(context)) return
        if (runCatching { store.consumeResetMarker() }.getOrDefault(false)) {
            EngineNotifications.postConfigResetAlert(context.applicationContext)
        }
        if (runCatching { store.hasCorruptState() }.getOrDefault(false) && corruptAlerted.compareAndSet(false, true)) {
            EngineNotifications.postCorruptDataAlert(context.applicationContext)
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
                val snap = store.snapshot.first()
                if (snap.active && !snap.hiddenPackages.isNullOrEmpty()) return@withLock false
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
                    val outcome = runCatching { SettingsController.restoreAsyncDetailed(app, snapshot, store) }
                        .getOrElse { RestoreOutcome(SettingsController.managedIn(snapshot)) }
                    val remaining = snapshot.retainFailed(outcome.failed, outcome.failedCustom)
                    if (remaining != null) {
                        store.saveSnapshot(remaining)
                    } else {
                        store.clearSnapshot()
                    }
                    runCatching { ActivityLog(app).recordLeave(outcome.failed, recovered = true) }
                    MonitorStatus.reportRecovery(outcome.failed)
                    if (outcome.failed.isNotEmpty()) {
                        EngineNotifications.postRestoreAlert(app, outcome.failed)
                    } else {
                        EngineNotifications.cancelRestoreAlert(app)
                        Protection.entries.forEach { MonitorStatus.clearRestoreFailure(it) }
                    }
                }
                true
            }
        }
}
