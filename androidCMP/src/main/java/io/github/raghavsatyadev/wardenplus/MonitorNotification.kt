package io.github.raghavsatyadev.wardenplus

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.raghavsatyadev.wardenplus.ui.MainActivity

/** The user-visible name of [pkg], or [pkg] itself if it can't be read. */
internal fun Context.appLabel(pkg: String): String = runCatching {
    val pm = packageManager
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        pm.getApplicationInfo(pkg, 0)
    }
    pm.getApplicationLabel(info).toString().ifBlank { pkg }
}.getOrDefault(pkg)

// --- the monitor's ongoing notification ---

/**
 * [state] is null only for the very first notification, before config has loaded. Not [pausable] while
 * the background monitor is off: there is nothing to pause after this one app.
 */
internal fun Context.buildMonitorNotification(state: MonitorState?, leaveDeadline: Long, pausable: Boolean): Notification {
    val open = PendingIntent.getActivity(
        this,
        0,
        MainActivity.openIntent(this),
        PendingIntent.FLAG_IMMUTABLE,
    )
    // While the user is away from a watched app, Android's own timer counts down to the
    // restore. Wall clock, as the notification needs, taken from the monotonic deadline.
    val restoreAt = leaveDeadline.takeIf { it != 0L && state is MonitorState.Protecting && state.leaving }
        ?.let { System.currentTimeMillis() + (it - SystemClock.elapsedRealtime()) }
    val builder = NotificationCompat.Builder(this, EngineNotifications.CHANNEL_MONITOR)
        .setContentTitle(getString(R.string.app_name))
        .setContentText(
            if (state == null) getString(R.string.engine_notif_starting)
            else EngineNotifications.describe(this, state),
        )
        .setSmallIcon(R.drawable.ic_stat_warden)
        .setColor(ContextCompat.getColor(this, R.color.warden_accent))
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        // Not ongoing: on Android 13+ the user can swipe it away while the service keeps running.
        .setDeleteIntent(serviceIntent(ForegroundMonitorService.ACTION_NOTIFICATION_DISMISSED, ForegroundMonitorService.REQUEST_DISMISSED))
        .setOnlyAlertOnce(true)
        .setShowWhen(restoreAt != null)
        .setContentIntent(open)
    restoreAt?.let { builder.setUsesChronometer(true).setChronometerCountDown(true).setWhen(it) }
    when (state) {
        null, MonitorState.Stopped -> Unit
        is MonitorState.Paused ->
            builder.addAction(actionFor(ForegroundMonitorService.ACTION_RESUME, R.string.engine_action_resume, ForegroundMonitorService.REQUEST_RESUME))
        is MonitorState.Watching, is MonitorState.Protecting ->
            if (pausable) builder.addAction(actionFor(ForegroundMonitorService.ACTION_PAUSE, R.string.engine_action_pause, ForegroundMonitorService.REQUEST_PAUSE))
    }
    hideAction()?.let(builder::addAction)
    return builder.build()
}

/**
 * "Hide": a foreground service must keep its notification, but the user can turn this channel
 * off. Opens that channel's settings; the monitor keeps running and Alerts stay on. Left out
 * if the phone has no such screen.
 */
private fun Context.hideAction(): NotificationCompat.Action? {
    val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, EngineNotifications.CHANNEL_MONITOR)
    if (intent.resolveActivity(packageManager) == null) return null
    val pi = PendingIntent.getActivity(this, ForegroundMonitorService.REQUEST_HIDE, intent, PendingIntent.FLAG_IMMUTABLE)
    return NotificationCompat.Action.Builder(R.drawable.ic_stat_warden, getString(R.string.engine_action_hide), pi)
        .build()
}

private fun Context.actionFor(action: String, titleRes: Int, requestCode: Int): NotificationCompat.Action {
    val pi = serviceIntent(action, requestCode)
    return NotificationCompat.Action.Builder(R.drawable.ic_stat_warden, getString(titleRes), pi).build()
}

private fun Context.serviceIntent(action: String, requestCode: Int): PendingIntent = PendingIntent.getService(
    this,
    requestCode,
    Intent(this, ForegroundMonitorService::class.java).setAction(action),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/**
 * After a restore: alerts for what did not come back (or clears an old alert), the activity log,
 * and the recovery notice when the snapshot came from a previous process.
 */
internal suspend fun Context.reportRestore(
    failed: Set<Protection>,
    hadRestoreFailure: Boolean,
    recovered: Boolean,
    log: ActivityLog,
) {
    if (failed.isNotEmpty()) {
        EngineNotifications.postRestoreAlert(this, failed)
    } else if (hadRestoreFailure) {
        EngineNotifications.cancelRestoreAlert(this)
    }
    EngineNotifications.cancelDisableAlert(this)
    runCatching { log.recordLeave(failed, recovered) }
    if (recovered) MonitorStatus.reportRecovery(failed)
}
