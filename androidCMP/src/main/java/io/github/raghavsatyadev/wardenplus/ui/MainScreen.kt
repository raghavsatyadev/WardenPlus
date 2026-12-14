package io.github.raghavsatyadev.wardenplus.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.raghavsatyadev.wardenplus.MonitorStatus
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.shell.ShellTopBarActions
import kotlinx.coroutines.launch
/** The screen's snackbar host, so sections can offer Undo without threading it through every call. */
internal val LocalSnackbarHostState = staticCompositionLocalOf { SnackbarHostState() }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun MainScreen(
    vm: MainViewModel,
    setupVm: SetupViewModel,
    targetsVm: TargetsViewModel,
) {
    val context = LocalContext.current
    val config by vm.config.collectAsStateWithLifecycle()
    val setup by setupVm.state.collectAsStateWithLifecycle()
    val monitorState by vm.monitorState.collectAsStateWithLifecycle()
    val records by vm.records.collectAsStateWithLifecycle()
    val recoveryNotice by vm.recoveryNotice.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }
    val selfTestSuggested by vm.selfTestSuggested.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // Each "Finish setup" item goes straight to its fix: a settings screen, a picker, or (for the
    // multi-step grant) the setup card scrolled into view.
    var showAppPicker by rememberSaveable { mutableStateOf(false) }
    var showServicePicker by rememberSaveable { mutableStateOf(false) }
    val setupRequester = remember { BringIntoViewRequester() }
    val onMissingStep: (MissingStep) -> Unit = { step ->
        when (step) {
            MissingStep.USAGE_ACCESS -> context.openUsageAccessSettings()
            MissingStep.ADB_PERMISSION -> scope.launch { setupRequester.bringIntoView() }
            MissingStep.PICK_APP -> showAppPicker = true
            MissingStep.CHOOSE_A11Y -> showServicePicker = true
        }
    }

    val haptics = rememberHaptics()

    // Asked in context, when the user taps Start - and never allowed to block starting.
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        haptics.confirm()
        vm.setMonitor(true)
        setupVm.refresh()
    }

    // Shown once per notice; acknowledged after the snackbar goes away. Resolved here (not in the
    // effect) because stringResource is only available while composing.
    val recoveryMessage = recoveryNotice?.let { notice ->
        if (notice.failed.isEmpty()) {
            context.getString(R.string.main_recovery_ok)
        } else {
            context.getString(R.string.main_recovery_failed, context.protectionNames(notice.failed))
        }
    }
    LaunchedEffect(recoveryNotice) {
        if (recoveryMessage != null) {
            snackbarHost.showSnackbar(recoveryMessage)
            MonitorStatus.acknowledgeRecovery()
        }
    }

    // Reads the latest state at tap time, so it never reports a stale setup.
    val reportProblem: () -> Unit = {
        context.openProblemReport(setup, config, monitorState, vm.lastSelfTest)
    }

    // A finished Setup card goes last: once set up, the apps you watch matter more. Decided when the
    // screen opens or comes back from being fully hidden (WardenPlus usually stays alive for days), so
    // finishing the last step doesn't send the card away while you look at it. ON_START runs before
    // onResume re-reads the steps, so returning from Settings with the last step done keeps the card
    // in place until the next visit. It comes back to the top at once if a step is undone.
    var setupLast by rememberSaveable { mutableStateOf(setup.allDone) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { setupLast = setup.allDone }
    LaunchedEffect(setup.allDone) { if (!setup.allDone) setupLast = false }
    val setupCard = @Composable {
        SetupSection(setupVm, Modifier.bringIntoViewRequester(setupRequester))
    }

    // Help opens only on request: the Setup card is the onboarding, so nothing pops up by itself.
    var showGuide by rememberSaveable { mutableStateOf(false) }
    val closeGuide: () -> Unit = { showGuide = false }
    // Back closes the guide rather than leaving the app: never trap the user, never surprise them.
    BackHandler(enabled = showGuide, onBack = closeGuide)

    // The bar tints once content scrolls under it, instead of cards being cut off at a hard edge.
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = ScreenInsets,
        topBar = {
            TopAppBar(
                windowInsets = TopBarInsets,
                scrollBehavior = scrollBehavior,
                title = {
                    Text(
                        stringResource(R.string.app_name),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { heading() },
                    )
                },
                actions = {
                    // An icon, like every other app bar action on Android: "?" needs no translation
                    // and leaves the title the only text up here. The label is still there for
                    // anyone who needs it: TalkBack reads it, and a long press shows it.
                    HelpAction(onClick = { showGuide = true })
                    // Shared shell actions: diagnostics, Dark/Light toggle, Settings.
                    ShellTopBarActions()
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { inner ->
    CompositionLocalProvider(LocalSnackbarHostState provides snackbarHost) {
        // Scrolls full width, but content is capped and centered so tablets and foldables don't
        // stretch cards edge to edge.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = ContentMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            StatusCard(
                state = monitorState,
                config = config,
                setup = setup,
                lastRecord = records.firstOrNull(),
                onStart = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        !setup.notificationsAllowed
                    ) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        haptics.confirm()
                        vm.setMonitor(true)
                    }
                },
                onStop = {
                    haptics.confirm()
                    vm.setMonitor(false)
                },
                onPause = { haptics.confirm(); vm.pause(it) },
                onResume = vm::resumeNow,
                onMissingStep = onMissingStep,
                showTestHint = selfTestSuggested == false,
                onTest = vm::requestSelfTest,
                onDismissTestHint = vm::markSelfTestSuggested,
            )

            if (!setupLast) setupCard()

            // Common path first: which apps to watch. What gets switched off has good defaults.
            TargetsSection(
                targetsVm,
                showPicker = showAppPicker,
                onShowPickerChange = { showAppPicker = it },
            )

            ProtectionsSection(
                vm,
                showServicePicker = showServicePicker,
                onShowServicePickerChange = { showServicePicker = it },
                onReportProblem = reportProblem,
            )

            HiddenAppsSection(vm, targetsVm)

            CustomSettingsSection(vm)

            ActivitySection(vm)

            if (setupLast) setupCard()
        }
        }
    }
    }

    // Overlay rather than navigation: keeps the main screen's scroll position, and Help slides in
    // with the same fast ease-out as everything else (snaps with animations off).
    val overlayIn = modalTween<Float>()
    val overlayOut = exitTween<Float>()
    AnimatedVisibility(
        visible = showGuide,
        enter = slideInVertically(modalTween()) { it / 16 },
        exit = slideOutVertically(exitTween()) { it / 16 },
    ) {
        // Faded here rather than with fadeIn/fadeOut, which render the whole screen through an
        // offscreen buffer that a low-end GPU must allocate and clear on every open and close
        // (7.8 ms just to clear it on a low-end phone: a dropped frame). ModulateAlpha applies the alpha
        // to each draw instead; on an opaque full-screen surface the difference isn't visible.
        val alpha by transition.animateFloat(
            transitionSpec = { if (targetState == EnterExitState.Visible) overlayIn else overlayOut },
            label = "helpAlpha",
        ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
        // Help is drawn over the main screen in the same window, so nothing tells a screen reader
        // the view changed. A pane title makes TalkBack announce "Help" as it appears.
        val helpTitle = stringResource(R.string.guide_title)
        // Card order is fixed while Help is open, so granting a step in Settings and coming back
        // doesn't reshuffle the cards around the one being followed.
        val guideSetUp = remember { setup.requiredComplete }
        Surface(
            Modifier
                .fillMaxSize()
                .semantics { paneTitle = helpTitle }
                .graphicsLayer {
                    this.alpha = alpha
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
            color = MaterialTheme.colorScheme.background,
        ) {
            GuideScreen(setUp = guideSetUp, onClose = closeGuide, onReportProblem = reportProblem)
        }
    }
    }
}

/**
 * The top bar's Help button: a "?" icon with its label as the content description, plus the
 * platform's long-press tooltip for sighted users who want the word. Native ripple and tooltip
 * motion, like every other app bar action; nothing decorative on something seen every visit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HelpAction(onClick: () -> Unit) {
    val label = stringResource(R.string.guide_open)
    val spacing = with(LocalDensity.current) { TOOLTIP_ANCHOR_SPACING.roundToPx() }
    TooltipBox(
        positionProvider = remember(spacing) { BelowAnchorPositionProvider(spacing) },
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick) {
            Icon(painterResource(R.drawable.ic_help), contentDescription = label)
        }
    }
}

/** Material's gap between a tooltip and its anchor. */
private val TOOLTIP_ANCHOR_SPACING = 4.dp

/**
 * Places a tooltip under its anchor, centered and kept on screen. Material 3's default goes above,
 * which for a top bar action lands over the status bar's clock and battery once the app draws edge
 * to edge (the status bar area counts as free space).
 */
private class BelowAnchorPositionProvider(private val spacingPx: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val x = (anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2).coerceIn(0, maxX)
        return IntOffset(x, anchorBounds.bottom + spacingPx)
    }
}
