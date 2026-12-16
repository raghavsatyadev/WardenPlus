package io.github.raghavsatyadev.wardenplus.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarExitDirection
import androidx.compose.material3.FloatingToolbarScrollBehavior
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.raghavsatyadev.appkit.components.FloatingTab
import io.github.raghavsatyadev.appkit.components.FloatingTabBar
import io.github.raghavsatyadev.appkit.components.LocalTabBarInset
import io.github.raghavsatyadev.appkit.components.TabBarInset
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.wardenplus.MonitorStatus
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.shell.ShellTopBarActions
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme
import kotlinx.coroutines.launch

/** The screen's snackbar host, so sections can offer Undo without threading it through every call. */
internal val LocalSnackbarHostState = staticCompositionLocalOf { SnackbarHostState() }

internal enum class MainTab(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    PROTECT(R.string.main_tab_protect, WardenTabIcons.ShieldOutline, WardenTabIcons.ShieldFilled),
    APPS(R.string.main_tab_apps, WardenTabIcons.AppsOutline, WardenTabIcons.AppsFilled),
    RULES(R.string.main_tab_rules, WardenTabIcons.RulesOutline, WardenTabIcons.RulesFilled),
    ACTIVITY(R.string.main_tab_activity, WardenTabIcons.ActivityOutline, WardenTabIcons.ActivityFilled),
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalFoundationApi::class,
)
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

    var activeTab by rememberSaveable { mutableStateOf(MainTab.PROTECT) }
    var showAppPicker by rememberSaveable { mutableStateOf(false) }
    var showServicePicker by rememberSaveable { mutableStateOf(false) }
    val setupRequester = remember { BringIntoViewRequester() }

    val onMissingStep: (MissingStep) -> Unit = { step ->
        when (step) {
            MissingStep.USAGE_ACCESS -> context.openUsageAccessSettings()
            MissingStep.ADB_PERMISSION -> {
                if (setup.requiredComplete) activeTab = MainTab.ACTIVITY
                scope.launch { setupRequester.bringIntoView() }
            }
            MissingStep.PICK_APP -> {
                activeTab = MainTab.APPS
                showAppPicker = true
            }
            MissingStep.CHOOSE_A11Y -> {
                activeTab = MainTab.RULES
                showServicePicker = true
            }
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

    val reportProblem: () -> Unit = {
        context.openProblemReport(setup, config, monitorState, vm.lastSelfTest)
    }

    // Help opens only on request; Back closes overlays before returning to the Protect hero tab.
    var showGuide by rememberSaveable { mutableStateOf(false) }
    val closeGuide: () -> Unit = { showGuide = false }
    BackHandler(enabled = showGuide, onBack = closeGuide)
    BackHandler(enabled = !showGuide && activeTab != MainTab.PROTECT) {
        activeTab = MainTab.PROTECT
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val tabBarScroll = FloatingToolbarDefaults.exitAlwaysScrollBehavior(
        FloatingToolbarExitDirection.Bottom,
    )
    // Each tab keeps its own place: a shared state opened Activity and Rules mid-page.
    val tabScrolls = MainTab.entries.map { key(it) { rememberScrollState() } }
    val tabScroll = tabScrolls[activeTab.ordinal]
    // The bar tints itself from the scrolled distance, so hand it the new tab's.
    LaunchedEffect(tabScroll) {
        scrollBehavior.state.contentOffset = -tabScroll.value.toFloat()
        tabBarScroll.state.offset = 0f
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .nestedScroll(tabBarScroll),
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
                        HelpAction(onClick = { showGuide = true })
                        ShellTopBarActions()
                    },
                )
            },
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHost,
                    modifier = Modifier.padding(bottom = TabBarInset),
                )
            },
        ) { inner ->
            CompositionLocalProvider(
                LocalSnackbarHostState provides snackbarHost,
                LocalTabBarInset provides TabBarInset,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(inner)
                        .verticalScroll(tabScroll),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = ContentMaxWidth)
                            .fillMaxWidth()
                            .padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = TabBarInset + 8.dp,
                            ),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        when (activeTab) {
                            MainTab.PROTECT -> {
                                // VPN-style centerpiece monitor orb + status + inline setup when needed.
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

                                // Show inline setup only while a required grant is missing.
                                if (!setup.requiredComplete) {
                                    SetupSection(setupVm, Modifier.bringIntoViewRequester(setupRequester))
                                }
                            }

                            MainTab.APPS -> {
                                TargetsSection(
                                    targetsVm,
                                    showPicker = showAppPicker,
                                    onShowPickerChange = { showAppPicker = it },
                                )
                            }

                            MainTab.RULES -> {
                                ProtectionsSection(
                                    vm,
                                    showServicePicker = showServicePicker,
                                    onShowServicePickerChange = { showServicePicker = it },
                                    onReportProblem = reportProblem,
                                )
                                HiddenAppsSection(vm, targetsVm)
                                CustomSettingsSection(vm)
                            }

                            MainTab.ACTIVITY -> {
                                ActivitySection(vm)
                                SetupSection(setupVm, Modifier.bringIntoViewRequester(setupRequester))
                            }
                        }
                    }
                }
            }
        }

        MainNavigationBar(
            activeTab = activeTab,
            onSelectTab = { activeTab = it },
            scrollBehavior = tabBarScroll,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        val overlayIn = modalTween<Float>()
        val overlayOut = exitTween<Float>()
        AnimatedVisibility(
            visible = showGuide,
            enter = slideInVertically(modalTween()) { it / 16 },
            exit = slideOutVertically(exitTween()) { it / 16 },
        ) {
            val alpha by transition.animateFloat(
                transitionSpec = { if (targetState == EnterExitState.Visible) overlayIn else overlayOut },
                label = "helpAlpha",
            ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
            val helpTitle = stringResource(R.string.guide_title)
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MainNavigationBar(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
    scrollBehavior: FloatingToolbarScrollBehavior? = null,
) {
    val tabs = MainTab.entries.map { tab ->
        FloatingTab(
            label = stringResource(tab.labelRes),
            icon = tab.icon,
            selectedIcon = tab.selectedIcon,
        )
    }
    FloatingTabBar(
        tabs = tabs,
        selectedIndex = activeTab.ordinal,
        onSelect = { index -> onSelectTab(MainTab.entries[index]) },
        modifier = modifier,
        scrollBehavior = scrollBehavior,
    )
}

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

private val TOOLTIP_ANCHOR_SPACING = 4.dp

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

@Preview(name = "Main navigation bar dark", showBackground = true)
@Composable
private fun MainNavigationBarDarkPreview() {
    WardenPlusTheme(AppThemeMode.DARK) {
        MainNavigationBar(activeTab = MainTab.PROTECT, onSelectTab = {})
    }
}

@Preview(name = "Main navigation bar light", showBackground = true)
@Composable
private fun MainNavigationBarLightPreview() {
    WardenPlusTheme(AppThemeMode.LIGHT) {
        MainNavigationBar(activeTab = MainTab.RULES, onSelectTab = {})
    }
}
