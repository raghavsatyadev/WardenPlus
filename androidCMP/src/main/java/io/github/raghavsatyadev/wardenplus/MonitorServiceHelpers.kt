package io.github.raghavsatyadev.wardenplus

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

internal data class LeaveRestoreResult(
    val alreadyRecovered: Boolean,
    val failed: Set<Protection>,
    val clearPending: Boolean,
)

/**
 * Restores [snapshot] on session leave (re-reading an adopted snapshot from disk first so a
 * concurrent [Recovery.restorePending] is never overwritten) and updates or clears the persisted
 * snapshot. Must be called under [SettingsController.lock] inside `NonCancellable`.
 */
internal suspend fun restoreSessionSnapshot(
    context: Context,
    store: ConfigStore,
    snapshot: Snapshot,
    recovered: Boolean,
): LeaveRestoreResult {
    val diskSnap = if (recovered) runCatching { store.snapshot.first() }.getOrNull() else null
    val alreadyRecovered = recovered && diskSnap != null && !diskSnap.active
    if (alreadyRecovered) {
        return LeaveRestoreResult(alreadyRecovered = true, failed = emptySet(), clearPending = false)
    }
    val toRestore = if (recovered && diskSnap != null && diskSnap.active) diskSnap else snapshot
    val outcome = runCatching { SettingsController.restoreAsyncDetailed(context, toRestore, store) }
        .getOrElse { RestoreOutcome(SettingsController.managedIn(toRestore)) }
    val remaining = toRestore.retainFailed(outcome.failed, outcome.failedCustom)
    val clearPending = if (remaining != null) {
        runCatching { store.saveSnapshot(remaining) }
        false
    } else {
        runCatching { store.clearSnapshot() }.isFailure
    }
    return LeaveRestoreResult(alreadyRecovered = false, failed = outcome.failed, clearPending = clearPending)
}

/**
 * Synchronous main-thread-safe teardown for [ForegroundMonitorService.onDestroy]:
 * restores fast ContentResolver settings if [SettingsController.lock] is immediately available,
 * then updates or clears the persisted snapshot off the main thread on [WardenPlusApplication.appScope].
 * If the lock is busy, returns false and leaves the snapshot on disk for [Recovery].
 */
internal fun destroyRestoreSnapshot(
    context: Context,
    store: ConfigStore,
    snapshot: Snapshot,
): Boolean {
    if (!SettingsController.lock.tryLock()) return false
    val remaining = try {
        val outcome = runCatching { SettingsController.restoreSettingsDetailed(context, snapshot) }
            .getOrElse { RestoreOutcome(SettingsController.managedIn(snapshot)) }
        snapshot.retainFailed(outcome.failed, outcome.failedCustom)
    } finally {
        SettingsController.lock.unlock()
    }
    WardenPlusApplication.appScope.launch(NonCancellable + Dispatchers.IO) {
        SettingsController.lock.withLock {
            if (MonitorStatus.state.value !is MonitorState.Protecting) {
                if (remaining != null) runCatching { store.saveSnapshot(remaining) }
                else runCatching { store.clearSnapshot() }
            }
        }
    }
    return true
}
