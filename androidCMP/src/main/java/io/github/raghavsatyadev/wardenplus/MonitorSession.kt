package io.github.raghavsatyadev.wardenplus

import android.os.SystemClock
import java.util.concurrent.atomic.AtomicReference

/** One protection session: the watched app in front and what was switched off for it. */
internal class Session(
    val packageName: String,
    val appLabel: String,
    val disabled: Set<Protection>,
    val failed: Set<Protection>,
) {
    fun state(leaving: Boolean = false) = MonitorState.Protecting(packageName, appLabel, disabled, failed, leaving)
}

/**
 * A target opened from a WardenPlus widget (see [ForegroundMonitorService.protectLaunch]). [since]
 * is wall-clock (compared with usage event timestamps); [untilElapsed] is monotonic, so a clock
 * change can never stretch the hold and leave settings off.
 */
internal class LaunchHold(val packageName: String, val since: Long, val untilElapsed: Long)

/**
 * The pending widget launch, if any. While set, the monitor treats that app as already in front,
 * so its settings are off before it starts. Ends when a foreground event for that app arrives,
 * after [LAUNCH_HOLD_MS], or on screen off. In memory only: a new process starts without one.
 */
internal class LaunchHolds {
    private val ref = AtomicReference<LaunchHold?>(null)

    /**
     * The app last opened through WardenPlus. Outlives the hold, so with the background monitor off
     * the service still knows which app it was started for once that app is in front, and after a
     * lock and unlock. Forgotten if the app never showed up.
     */
    val launched: String? get() = ref.get()?.packageName ?: lastLaunched

    @Volatile private var lastLaunched: String? = null

    fun get(): LaunchHold? = ref.get()

    fun start(pkg: String) {
        lastLaunched = pkg
        ref.set(LaunchHold(pkg, System.currentTimeMillis(), SystemClock.elapsedRealtime() + LAUNCH_HOLD_MS))
    }

    /**
     * Extends an existing hold for [pkg] without changing [LaunchHold.since], so a slow hide
     * cannot expire the hold before the app opens, while a later enter after the hold already
     * ended does not create a synthetic hold that can never match a foreground event.
     */
    fun renew(pkg: String) {
        val old = ref.get() ?: return
        if (old.packageName != pkg) return
        ref.compareAndSet(old, LaunchHold(pkg, old.since, SystemClock.elapsedRealtime() + LAUNCH_HOLD_MS))
    }

    fun clear() = ref.set(null)

    /** Ends [hold] only if it is still the current one. */
    fun end(hold: LaunchHold) {
        ref.compareAndSet(hold, null)
    }

    /**
     * The app to treat as in front: a widget-launched target that hasn't shown up in usage events
     * yet, otherwise [current]. Ends an expired hold.
     */
    fun resolve(current: String?): String? {
        val hold = ref.get() ?: return current
        if (SystemClock.elapsedRealtime() < hold.untilElapsed) return hold.packageName
        if (ref.compareAndSet(hold, null)) lastLaunched = null
        return current
    }

    fun expired(): Boolean = ref.get()?.let { SystemClock.elapsedRealtime() >= it.untilElapsed } == true

    private companion object {
        /** Upper bound for a cold start to show up in usage events after a widget tap. */
        const val LAUNCH_HOLD_MS = 10_000L
    }
}
