package io.github.raghavsatyadev.wardenplus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter

/** How long settings stay off after the user leaves a watched app, in case they come back. */
internal const val LEAVE_GRACE_MS = 15_000L

/** Looking for an app to protect: every moment counts before it runs its first check. */
private const val SEARCH_INTERVAL_MS = 750L

/** Settings are already off (is that app still in use?), or there is nothing to look for. */
private const val RELAXED_INTERVAL_MS = 5_000L

/**
 * Whether [pkg] may be protected. The background monitor covers every watched app however it is
 * opened. With it off only the app WardenPlus itself opened ([launched]) or is already protecting
 * ([current]) counts, or the monitor would in effect be back on while a launch is being tracked.
 */
internal fun AppConfig.mayProtect(pkg: String, launched: String?, current: String?): Boolean =
    pkg in targetPackages && (monitorEnabled || pkg == launched || pkg == current)

/** Whether the screen-on loop has anything to track. If not, every poll would be wasted. */
internal fun AppConfig.hasWork(now: Long, holding: Boolean, protecting: Boolean, launched: String?): Boolean =
    holding || protecting ||
        if (monitorEnabled) targetPackages.isNotEmpty() && !isPaused(now) else launched != null

/**
 * The wait until the next poll. Fast while looking for an app or waiting for a launched one to show
 * up; relaxed once its settings are off, but never past [graceLeft], the end of the leave grace
 * period (null when the user hasn't left).
 */
internal fun pollDelay(holding: Boolean, protecting: Boolean, graceLeft: Long?): Long = when {
    holding || !protecting -> SEARCH_INTERVAL_MS
    graceLeft != null -> graceLeft.coerceIn(1L, RELAXED_INTERVAL_MS)
    else -> RELAXED_INTERVAL_MS
}

/** The idle interval, shortened so a timed pause ends on time rather than up to 5 s late. */
internal fun AppConfig.idleDelay(now: Long): Long {
    val untilPauseEnds = pausedUntil - now
    return if (untilPauseEnds in 1 until RELAXED_INTERVAL_MS) untilPauseEnds else RELAXED_INTERVAL_MS
}

/** Screen on and off, which Android delivers only to a receiver registered at run time. */
internal class ScreenReceiver(private val onOff: () -> Unit, private val onOn: () -> Unit) : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SCREEN_OFF -> onOff()
            Intent.ACTION_SCREEN_ON -> onOn()
        }
    }

    companion object {
        val filter: IntentFilter
            get() = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
    }
}
