package io.github.raghavsatyadev.wardenplus.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.WardenPlusApplication
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {

    // The same instances the screen uses: viewModels() and Compose's viewModel() share this
    // activity's ViewModelStore.
    private val vm: MainViewModel by viewModels()
    private val setupVm: SetupViewModel by viewModels()
    private val targetsVm: TargetsViewModel by viewModels()

    /** System "remove animations" setting. Re-read on every resume, so changing it applies live. */
    private var reducedMotion by mutableStateOf(false)

    /** False until the state the screen opens on has loaded; see [holdFirstFrameUntilLoaded]. */
    private var showContent by mutableStateOf(false)

    private fun readReducedMotion(): Boolean =
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        // Swap the splash launch-theme for the real app theme before drawing content.
        setTheme(R.style.Theme_WardenPlus)
        super.onCreate(savedInstanceState)
        // Transparent system bars on every version, so the splash hands off to the themed UI
        // without a grey platform status bar. Scaffold/TopAppBar consume the insets.
        enableEdgeToEdge()
        reducedMotion = readReducedMotion()
        lifecycleScope.launch {
            withTimeoutOrNull(FIRST_FRAME_MAX_WAIT_MILLIS) {
                vm.firstLoadDone.first { it }
                targetsVm.targetsLoaded.first { it }
            }
            // Existing installs upgrading from a pre-onboarding version already have both
            // required grants and watched apps configured; land them straight on the Protect home.
            val onboardingStore = WardenPlusApplication.onboardingStore
            if (!onboardingStore.completed.value &&
                setupVm.state.value.requiredComplete &&
                targetsVm.targets.value.isNotEmpty()
            ) {
                onboardingStore.markCompleted()
            }
            showContent = true
            handleAddAppsIntent(intent)
        }
        setContent {
            // Wait for saved config & upgrade auto-complete check before choosing Onboarding vs Home;
            // holdFirstFrameUntilLoaded() keeps the splash up until showContent becomes true.
            if (showContent) {
                // The shared shell: Dark/Light theme, Onboarding, Settings route, update dialog and diagnostics.
                WardenPlusApp(
                    themeStore = WardenPlusApplication.themeStore,
                    updates = WardenPlusApplication.updates,
                    onboardingStore = WardenPlusApplication.onboardingStore,
                    reducedMotion = reducedMotion,
                    onboarding = { onComplete, onSkip ->
                        CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
                            WardenOnboardingScreen(
                                setupVm = setupVm,
                                targetsVm = targetsVm,
                                onComplete = onComplete,
                                onSkip = onSkip,
                            )
                        }
                    },
                    help = { onClose ->
                        CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
                            val setup by setupVm.state.collectAsStateWithLifecycle()
                            val config by vm.config.collectAsStateWithLifecycle()
                            val monitorState by vm.monitorState.collectAsStateWithLifecycle()
                            val guideSetUp = remember { setup.requiredComplete }
                            GuideScreen(
                                setUp = guideSetUp,
                                onClose = onClose,
                                onReportProblem = {
                                    openProblemReport(setup, config, monitorState, vm.lastSelfTest)
                                },
                            )
                        }
                    },
                ) {
                    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
                        // Outermost on the home route, so dialogs cover the main screen and the system bars too.
                        DialogHost {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = MaterialTheme.colorScheme.background,
                            ) {
                                MainScreen(vm = vm, setupVm = setupVm, targetsVm = targetsVm)
                            }
                        }
                    }
                }
            }
        }
        holdFirstFrameUntilLoaded()
    }

    /**
     * Keeps the launch splash up until the saved config, watched apps, activity log and live device
     * values have loaded (the coroutine in onCreate sets [showContent]). Drawn before that, a set-up
     * user saw "Finish setup", no apps and an empty log, then watched it all animate into the real
     * state, and TalkBack read the wrong status first. On recreation everything is already loaded,
     * [showContent] is set before the first frame and this does nothing.
     */
    private fun holdFirstFrameUntilLoaded() {
        if (showContent) return
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!showContent) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }

    /**
     * Re-checks everything on every resume: returning from a Settings screen, after the adb grant,
     * and - most importantly - opening the app after the monitor was killed mid-session, when
     * reconcileOnResume restores stuck settings. This lives here, not in a Compose lifecycle
     * observer: the screen composes after the activity has resumed, and an observer added from
     * that first composition was observed to receive only ON_CREATE, silently skipping the
     * cold-start restore.
     */
    override fun onResume() {
        super.onResume()
        reducedMotion = readReducedMotion()
        refreshSetupAfterEnterAnimation()
        vm.reconcileOnResume()
        vm.refreshDeviceState()
        targetsVm.refreshIfAppsChanged()
    }

    /** Set in onStop: the window was fully hidden, so this resume plays a system enter animation. */
    private var wasHidden = false
    private var setupRefreshPending = false
    private val applySetupRefresh = Runnable {
        if (setupRefreshPending) {
            setupRefreshPending = false
            setupVm.refresh()
        }
    }

    /**
     * A setup step that changed (say, Usage access granted in Settings) collapses with an animation.
     * Run during the system's own window animation back into the app, that collapse fights it for
     * the GPU and drops to ~26 fps on a low-end phone. So after a full
     * hide, apply the refresh once the enter animation completes, with a fallback for resumes the
     * system sends no callback for. Returning from a dialog-style screen, which leaves this window
     * visible, has no enter animation and refreshes at once. Monitor recovery is not deferred.
     */
    private fun refreshSetupAfterEnterAnimation() {
        val view = window.decorView
        view.removeCallbacks(applySetupRefresh)
        if (!wasHidden || reducedMotion) {
            setupRefreshPending = false
            setupVm.refresh()
            return
        }
        wasHidden = false
        setupRefreshPending = true
        view.postDelayed(applySetupRefresh, SETUP_REFRESH_FALLBACK_MILLIS)
    }

    override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        window.decorView.removeCallbacks(applySetupRefresh)
        applySetupRefresh.run()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAddAppsIntent(intent)
    }

    private fun handleAddAppsIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "wardenplus" || data.host != "add-apps") return
        val requested =
            data.getQueryParameter("packages")
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() && it != packageName }
                ?.distinct()
                .orEmpty()
        if (requested.isEmpty()) return
        val installed =
            requested.filter { pkg -> runCatching { packageManager.getPackageInfo(pkg, 0) }.isSuccess }
        if (installed.isEmpty()) return
        val existing = targetsVm.targets.value
        val toAdd = installed.filter { it !in existing }
        toAdd.forEach { targetsVm.setTarget(it, true) }
        val msg =
            if (toAdd.isEmpty()) "All ${installed.size} apps are already in Apps to watch"
            else "Added ${toAdd.size} app${if (toAdd.size == 1) "" else "s"} to Apps to watch"
        Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
    }

    override fun onStop() {
        super.onStop()
        wasHidden = true
    }

    companion object {
        /**
         * How the rest of the app opens this screen: the same intent a launcher sends for the
         * app's icon. Android brings an existing task forward only when the intent matches the one
         * that started it, so a plain `Intent(context, MainActivity::class.java)` from the
         * notification or tile stacked a second copy of this screen over one opened from the
         * launcher, and the other way round.
         */
        fun openIntent(context: Context): Intent =
            Intent.makeMainActivity(ComponentName(context, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

        /** Longer than the system's activity transition, so the fallback never lands mid-animation. */
        private const val SETUP_REFRESH_FALLBACK_MILLIS = 600L

        /** Upper bound on [holdFirstFrameUntilLoaded]: a slow read never keeps the splash up. */
        private const val FIRST_FRAME_MAX_WAIT_MILLIS = 1_000L
    }
}
