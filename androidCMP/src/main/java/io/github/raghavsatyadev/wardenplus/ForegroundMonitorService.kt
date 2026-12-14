package io.github.raghavsatyadev.wardenplus

import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Watches the foreground app (via UsageStatsManager, not an accessibility service) and genuinely
 * disables the managed settings while a target app is in front, restoring them [LEAVE_GRACE_MS]
 * after it stops being the active, visible app, or at once on screen off, pause or opening WardenPlus.
 *
 * Memory/battery: one reused event object, change-detection so transitions run only on an actual
 * foreground change, the active snapshot kept in memory (DataStore is touched only at transitions as
 * a crash-durable copy), and polling that stops while the screen is off.
 *
 * Fail-safe: the snapshot is persisted BEFORE anything is disabled, every settings call is guarded,
 * any unexpected error during disable immediately restores, and onDestroy restores on the way out.
 * The hard-kill case (no onDestroy) is covered by [Recovery] at the next service or app start, and
 * by this service adopting a leftover persisted snapshot on start.
 *
 * Every state transition runs under [SettingsController.lock]; the in-memory snapshot is the source
 * of truth and the persisted copy is only the crash-durable duplicate.
 */
class ForegroundMonitorService : Service() {

    /**
     * If the config can't be read (an I/O error; a corrupt file is handled in ConfigStore) or the
     * monitor loop dies, stop rather than run on with the notification claiming protection while
     * nothing is watched. The status card then shows the monitor as not running.
     */
    private val failureHandler = CoroutineExceptionHandler { _, e ->
        Log.e(TAG, "Monitor stopped after an unexpected error", e)
        stopSelf()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + failureHandler)
    private lateinit var store: ConfigStore
    private lateinit var log: ActivityLog

    /** Serializes polling (the loop and the screen-on receiver) around the shared event reader. */
    private val pollMutex = Mutex()
    private lateinit var events: UsageEventReader

    @Volatile private var config: AppConfig = AppConfig()
    @Volatile private var activeSnapshot: Snapshot? = null

    /** True when [activeSnapshot] was persisted by a previous process rather than made by this one. */
    @Volatile private var adopted = false
    @Volatile private var session: Session? = null
    @Volatile private var lastRestoreFailed: Set<Protection> = emptySet()
    @Volatile private var currentForeground: String? = null

    /** Set from the real display state in onCreate; a restart while locked must not poll. */
    @Volatile private var screenOn = true

    /** System screens that keep a session going. */
    private val overlays by lazy { OverlayDetector(this) }

    /**
     * Set by a widget launch before the target is on screen, so [evaluate] switches its settings
     * off before it starts: some apps check Developer options sooner than the next poll.
     */
    private val launchHold = LaunchHolds()

    /**
     * When the session of an app the user has left gets restored (monotonic), 0 while it is in
     * front. Until then the settings stay off, so a short trip to the camera, a browser tab or
     * Recents and back never shows the app its settings on: restoring at once and disabling again
     * on return loses that race to an app that checks as it resumes. Written under
     * [SettingsController.lock].
     */
    @Volatile private var leaveDeadline = 0L

    /** Completed once config is loaded and any leftover snapshot adopted. */
    private val ready = CompletableDeferred<Unit>()

    /** Forces the next evaluation even when no foreground change was observed. */
    @Volatile private var needsEvaluation = true
    @Volatile private var stopping = false

    /** The last restore could not clear the saved snapshot; the next evaluate retries. Under the lock. */
    private var clearPending = false

    private var lastNotified: MonitorState? = null

    /**
     * The user swiped the status notification away (possible on Android 13+). Respect that for the
     * rest of this service run: state changes stop re-posting it. Failures still alert on their own
     * channel, and the app and tile keep showing live status.
     */
    @Volatile private var notificationDismissed = false

    /** Auto-restores any auto-hidden apps the instant Shizuku reconnects outside a session. */
    private val shizukuListener = Shizuku.OnBinderReceivedListener {
        scope.launch {
            ready.await()
            if (activeSnapshot == null) {
                runCatching { Recovery.restorePendingHidden(applicationContext, store) }
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    // Screen off = the target is no longer active: restore, and force a fresh
                    // foreground evaluation when the screen comes back. A pending widget launch
                    // is over too: nothing opens behind a locked screen.
                    currentForeground = null
                    launchHold.clear()
                    scope.launch {
                        // Not before start-up has loaded config and any saved snapshot: an
                        // evaluate on defaults would clear needsEvaluation, and the snapshot it
                        // was about to adopt would then wait for the next app switch.
                        ready.await()
                        runCatching { store.endScreenOffPause() }
                        runCatching { evaluate() }
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    // A poll racing SCREEN_OFF can write the old foreground app back over the null
                    // above. Change detection alone would then skip the target still in front, so
                    // force the evaluation; it is idempotent.
                    needsEvaluation = true
                    scope.launch {
                        ready.await() // as for SCREEN_OFF
                        runCatching { pollForeground() }
                    }
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = ConfigStore(applicationContext)
        log = ActivityLog(applicationContext)
        screenOn = getSystemService(PowerManager::class.java).isInteractive
        // Set before the receiver is registered: a SCREEN_ON polls at once, and a zero start
        // would ask the system for its entire usage history.
        events = UsageEventReader(getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager)
        EngineNotifications.ensureChannels(this)
        startForeground(EngineNotifications.ID_ONGOING, buildMonitorNotification(null, leaveDeadline))

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        runCatching { Shizuku.addBinderReceivedListenerSticky(shizukuListener) }

        scope.launch {
            Recovery.reportConfigReset(applicationContext, store)
            // A fresh process can't know whether the screen went off since that pause began
            // (reboot, kill), so end it: protecting again too early is the safe side.
            runCatching { store.endScreenOffPause() }
            config = store.config.first()
            // Adopt any snapshot a previous (possibly killed) session persisted, so we can restore
            // it even if we never re-enter a target this session. Under the lock so a running
            // self-test finishes (and clears its snapshot) before we look.
            SettingsController.lock.withLock {
                store.snapshot.first().takeIf { it.active }?.let {
                    activeSnapshot = it
                    adopted = true
                }
            }
            ready.complete(Unit)
            launch { store.config.collect { onConfigChanged(it) } }
            monitorLoop()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Config is the single source of truth for pausing: the notification just writes it.
        when (intent?.action) {
            ACTION_PAUSE -> scope.launch {
                runCatching { store.setPausedUntil(PauseLength.HOUR.pausedUntil(System.currentTimeMillis())) }
            }
            ACTION_RESUME -> scope.launch { runCatching { store.setPausedUntil(0L) } }
            ACTION_NOTIFICATION_DISMISSED -> notificationDismissed = true
            // Never while the screen is off: SCREEN_OFF has already ended any hold, and nothing
            // would end this one before the screen came back on, maybe on the lock screen.
            ACTION_PROTECT_LAUNCH -> intent.getStringExtra(EXTRA_PACKAGE)?.takeIf { screenOn }?.let { pkg ->
                launchHold.start(pkg)
                scope.launch {
                    ready.await()
                    runCatching { evaluate() }
                }
            }
        }
        return START_STICKY
    }

    private suspend fun onConfigChanged(new: AppConfig) {
        val old = config
        config = new
        if (old.pausedUntil != new.pausedUntil || old.targetPackages != new.targetPackages) {
            // Poll first: while paused or with nothing to watch the loop idles, so the app it
            // last saw in front may be out of date. With the screen off there is nothing to poll.
            needsEvaluation = true
            runCatching { if (screenOn) pollForeground() else evaluate() }
        }
    }

    private suspend fun monitorLoop() {
        while (scope.isActive) {
            val now = System.currentTimeMillis()
            if (screenOn && watchingNow(now)) {
                runCatching { pollForeground() }
                delay(POLL_INTERVAL_MS)
            } else {
                // Idle heartbeat: screen off, paused, or nothing to watch. SCREEN_ON and config
                // changes wake us at once. It still notices a pause ending (on time, see
                // idleDelay) or a pending first evaluation; with the screen on it polls first,
                // because the app in front may have changed while nothing was polling.
                if (needsEvaluation || pauseExpired(now)) {
                    runCatching { if (screenOn) pollForeground() else evaluate() }
                }
                delay(idleDelay(now))
            }
        }
    }

    /**
     * Whether the screen-on loop has anything to track: apps chosen and no pause, or a widget
     * launch in progress. Otherwise every 750 ms poll would be wasted (an hour's pause is ~4,800).
     */
    private fun watchingNow(now: Long): Boolean =
        launchHold.get() != null || (config.targetPackages.isNotEmpty() && now >= config.pausedUntil)

    /** The idle interval, shortened so a timed pause ends on time rather than up to 5 s late. */
    private fun idleDelay(now: Long): Long {
        val untilPauseEnds = config.pausedUntil - now
        return if (untilPauseEnds in 1 until IDLE_INTERVAL_MS) untilPauseEnds else IDLE_INTERVAL_MS
    }

    private suspend fun pollForeground() = pollMutex.withLock {
        if (!screenOn) return@withLock
        val now = System.currentTimeMillis()
        val hold = launchHold.get()
        val (latest, holdArrived) = events.read(now, currentForeground, hold)
        val changed = latest != currentForeground
        if (changed) currentForeground = latest
        // Hand over to normal tracking only once currentForeground is current, so an evaluate on
        // another thread sees either the hold or the app, never a gap between them. Evaluate even
        // when the app in front looks unchanged: the target may have come and gone within one poll.
        if (holdArrived && hold != null) launchHold.end(hold)
        if (changed || holdArrived || needsEvaluation || pauseExpired(now) || launchHold.expired() || graceExpired()) {
            evaluate()
        }
    }

    private fun graceExpired(): Boolean =
        leaveDeadline.let { it != 0L && SystemClock.elapsedRealtime() >= it }

    private fun pauseExpired(now: Long): Boolean {
        val state = MonitorStatus.state.value
        return state is MonitorState.Paused && now >= state.untilMillis
    }

    /**
     * Reconciles the device with the current foreground app, config and pause state. Idempotent;
     * writes happen only on an actual transition.
     */
    private suspend fun evaluate() = SettingsController.lock.withLock {
        if (stopping) return@withLock
        needsEvaluation = false
        // Left active on disk, a stale snapshot would be adopted after a restart and put back
        // values from before that session, undoing anything the user changed since.
        if (clearPending && activeSnapshot == null) clearPending = runCatching { store.clearSnapshot() }.isFailure
        val cfg = config
        val now = System.currentTimeMillis()
        val paused = now < cfg.pausedUntil
        val foreground = if (screenOn) launchHold.resolve(currentForeground) else null
        val target = foreground?.takeIf { !paused }?.let { fg ->
            when {
                fg in cfg.targetPackages -> fg
                // A permission prompt, picker or chooser the watched app opened sits on top of it:
                // the user hasn't left. Restoring here and disabling again on the way back would
                // hand the app a fresh race when it re-checks on resume.
                // Only straight from the watched app: once the user has left it, a picker some
                // other app opens must not bring the session back.
                overlays.isOverlay(fg) -> session?.packageName?.takeIf { it in cfg.targetPackages && leaveDeadline == 0L }
                else -> null
            }
        }

        if (target == null) {
            val current = session
            // The grace period is for trips to another app, home or Recents. Screen off, pause,
            // a removed app, WardenPlus itself in front (its status must show the real state) and a
            // snapshot from a previous process all restore at once.
            val linger = current != null && !adopted && !paused && foreground != null &&
                foreground != packageName && current.packageName in cfg.targetPackages
            when {
                activeSnapshot == null -> Unit
                !linger -> leave()
                graceExpired() -> {
                    // The one restore that happens out of sight, seconds after the user left. Say
                    // so, or going back to the app feels like it works only some of the time.
                    val failed = leave()
                    if (failed.isEmpty() && current!!.disabled.isNotEmpty()) {
                        EngineNotifications.showRestoredToast(this, current.appLabel)
                    }
                }
                leaveDeadline == 0L -> {
                    leaveDeadline = SystemClock.elapsedRealtime() + LEAVE_GRACE_MS
                    publish(current!!.state(leaving = true))
                }
            }
        } else {
            val current = session
            val returning = leaveDeadline != 0L
            leaveDeadline = 0L
            when {
                // Back within the grace period: the same session carries on, nothing to write.
                returning && current != null && !adopted && current.packageName == target ->
                    publish(current.state())
                activeSnapshot == null -> enter(target, cfg)
                // A snapshot from a previous process while a target is in front: put things back
                // and start a clean session, so the snapshot we hold is the real "before" state.
                adopted || current == null -> {
                    leave()
                    enter(target, cfg)
                }
                current.packageName != target -> switchSession(current, target)
            }
        }
        if (activeSnapshot == null) {
            publish(
                if (paused) MonitorState.Paused(cfg.pausedUntil)
                else MonitorState.Watching(cfg.targetPackages.size, lastRestoreFailed),
            )
        }
    }

    private suspend fun enter(pkg: String, cfg: AppConfig) {
        try {
            val snapshot = SettingsController.capture(applicationContext, cfg)
            activeSnapshot = snapshot
            adopted = false
            store.saveSnapshot(snapshot) // persist BEFORE disabling, so a crash can still restore
            clearPending = false // the saved snapshot is this session's now
            val failed = SettingsController.applyDisabledAsync(applicationContext, cfg, store)
            val disabled = SettingsController.managed(cfg) - failed
            val label = appLabel(pkg)
            session = Session(pkg, label, disabled, failed).also { publish(it.state()) }
            if (failed.isNotEmpty()) EngineNotifications.postDisableAlert(this, label, failed)
            runCatching { log.recordEnter(pkg, label, System.currentTimeMillis(), disabled, failed) }
        } catch (e: Exception) {
            // Any unexpected failure must not leave settings half-disabled.
            leave()
            if (e is CancellationException) throw e
            EngineNotifications.postDisableAlert(this, appLabel(pkg), SettingsController.managed(cfg))
        }
    }

    /** Moves straight from one target to another without a restore/disable round trip. */
    private suspend fun switchSession(previous: Session, pkg: String) {
        val label = appLabel(pkg)
        session = Session(pkg, label, previous.disabled, previous.failed).also { publish(it.state()) }
        runCatching {
            log.recordLeave(emptySet(), recovered = false)
            log.recordEnter(pkg, label, System.currentTimeMillis(), previous.disabled, previous.failed)
        }
    }

    /**
     * Restores the active snapshot and returns the protections that did not come back (none if
     * there was nothing to restore). Must be called with [SettingsController.lock] held.
     */
    private suspend fun leave(): Set<Protection> {
        val snapshot = activeSnapshot ?: return emptySet()
        val recovered = adopted
        // Restore must finish even if the service scope is being cancelled.
        return withContext(NonCancellable) {
            val alreadyRecovered = recovered && !runCatching { store.snapshot.first().active }.getOrDefault(true)
            val failed = if (alreadyRecovered) {
                emptySet() // Recovery.restorePending got here first and already reported.
            } else {
                runCatching { SettingsController.restoreAsync(applicationContext, snapshot, store) }
                    .getOrElse { SettingsController.managedIn(snapshot) }
            }
            if (!alreadyRecovered) clearPending = runCatching { store.clearSnapshot() }.isFailure
            activeSnapshot = null
            adopted = false
            session = null
            leaveDeadline = 0L
            if (!alreadyRecovered) {
                val hadRestoreFailure = lastRestoreFailed.isNotEmpty()
                lastRestoreFailed = failed
                this@ForegroundMonitorService.reportRestore(failed, hadRestoreFailure, recovered, log)
            }
            failed
        }
    }

    override fun onDestroy() {
        // Graceful teardown: NEVER block the Main Looper waiting for Shizuku IPC (which delivers
        // onServiceConnected on Main Looper -> ANR/deadlock). Restore fast ContentResolver settings
        // synchronously if the lock is immediately available, and leave any Shizuku-hidden apps in
        // pendingHidden for Recovery on next resume / Shizuku reconnect.
        stopping = true
        val snap = activeSnapshot
        if (snap != null) {
            runCatching { SettingsController.restoreSettingsOnly(applicationContext, snap) }
            activeSnapshot = null
            session = null
            leaveDeadline = 0L
        }
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { Shizuku.removeBinderReceivedListener(shizukuListener) }
        scope.cancel()
        MonitorStatus.update(MonitorState.Stopped)
        super.onDestroy()
    }

    private fun publish(state: MonitorState) {
        MonitorStatus.update(state)
        if (state == lastNotified) return
        lastNotified = state
        if (notificationDismissed) return
        runCatching {
            getSystemService(NotificationManager::class.java)
                .notify(EngineNotifications.ID_ONGOING, buildMonitorNotification(state, leaveDeadline))
        }
    }

    companion object {
        /** Service intent actions behind the notification buttons. They just write [AppConfig.pausedUntil]. */
        const val ACTION_PAUSE = "io.github.raghavsatyadev.wardenplus.action.PAUSE"
        const val ACTION_RESUME = "io.github.raghavsatyadev.wardenplus.action.RESUME"
        internal const val ACTION_NOTIFICATION_DISMISSED = "io.github.raghavsatyadev.wardenplus.action.NOTIFICATION_DISMISSED"

        /** Protect [EXTRA_PACKAGE] now, before it opens. Sent only by [ProtectedLaunchActivity]. */
        private const val ACTION_PROTECT_LAUNCH = "io.github.raghavsatyadev.wardenplus.action.PROTECT_LAUNCH"
        private const val EXTRA_PACKAGE = "io.github.raghavsatyadev.wardenplus.extra.PACKAGE"

        internal const val REQUEST_PAUSE = 1
        internal const val REQUEST_RESUME = 2
        internal const val REQUEST_HIDE = 3
        internal const val REQUEST_DISMISSED = 4
        private const val TAG = "WardenPlusMonitor"

        /** How long settings stay off after the user leaves a watched app, in case they come back. */
        private const val LEAVE_GRACE_MS = 15_000L
        private const val POLL_INTERVAL_MS = 750L
        private const val IDLE_INTERVAL_MS = 5_000L

        fun start(context: Context) {
            context.startForegroundService(Intent(context, ForegroundMonitorService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ForegroundMonitorService::class.java))
        }

        /**
         * Asks the monitor to switch [packageName]'s settings off before it opens. The service
         * applies it only if that app is watched and the monitor isn't paused; watch
         * [MonitorStatus] for the resulting [MonitorState.Protecting].
         */
        fun protectLaunch(context: Context, packageName: String) {
            context.startForegroundService(
                Intent(context, ForegroundMonitorService::class.java)
                    .setAction(ACTION_PROTECT_LAUNCH)
                    .putExtra(EXTRA_PACKAGE, packageName),
            )
        }
    }
}
