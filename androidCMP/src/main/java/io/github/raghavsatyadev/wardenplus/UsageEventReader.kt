package io.github.raghavsatyadev.wardenplus

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.os.SystemClock

/**
 * Reads foreground changes from usage events, one window per poll, reusing a single event object.
 * Not thread-safe: the monitor calls [read] under its poll mutex.
 */
internal class UsageEventReader(private val usm: UsageStatsManager) {

    /**
     * Where the next query starts. The first poll after a restart (sticky, update, boot) looks back
     * to boot, since the app in front is the one with the newest foreground event however long ago
     * that was; capped so a phone that has been up for weeks is not asked for its whole history.
     * Set before any poll: a zero start would ask the system for its entire usage history.
     */
    private var lastQueryTime = System.currentTimeMillis().let { now ->
        maxOf(now - SystemClock.elapsedRealtime(), now - INITIAL_WINDOW_MS)
    }

    /** Timestamp of the newest foreground event taken so far. */
    private var lastEventTime = 0L
    private val reusableEvent = UsageEvents.Event()

    /**
     * The app now in front ([current] if no newer event arrived) and whether [hold]'s app has
     * really arrived: an event newer than the tap, not a stale one from before it, even if
     * something else came in front in this same poll.
     */
    fun read(now: Long, current: String?, hold: LaunchHold?): Pair<String?, Boolean> {
        // The wall clock went back (set by hand, or corrected). New events are stamped below the
        // newest one already taken, so the timestamp filter would drop every app switch until the
        // clock caught up. Start over from here; the app in front stays as last seen.
        if (now < lastQueryTime) {
            lastEventTime = now
            lastQueryTime = now
        }
        // Windows overlap: the system stamps an event before committing it on another thread, so
        // one stamped just before the previous query but committed after it would otherwise never
        // be returned. Events already taken are dropped by timestamp.
        val events = usm.queryEvents(lastQueryTime - QUERY_OVERLAP_MS, now)
        var holdArrived = false
        var latest = current
        while (events.hasNextEvent()) {
            events.getNextEvent(reusableEvent)
            val type = reusableEvent.eventType
            if ((type == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                    type == UsageEvents.Event.ACTIVITY_RESUMED) &&
                reusableEvent.timeStamp > lastEventTime
            ) {
                lastEventTime = reusableEvent.timeStamp
                latest = reusableEvent.packageName
                if (hold != null && latest == hold.packageName && lastEventTime >= hold.since) holdArrived = true
            }
        }
        lastQueryTime = now
        return latest to holdArrived
    }

    private companion object {
        const val QUERY_OVERLAP_MS = 2_000L
        const val INITIAL_WINDOW_MS = 6 * 60 * 60_000L
    }
}
