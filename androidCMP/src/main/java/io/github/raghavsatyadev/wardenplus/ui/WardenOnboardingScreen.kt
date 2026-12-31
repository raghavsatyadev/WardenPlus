package io.github.raghavsatyadev.wardenplus.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.raghavsatyadev.appkit.energy.EnergySecondaryButton
import io.github.raghavsatyadev.appkit.energy.EnergyThemeToggleButton
import io.github.raghavsatyadev.appkit.onboarding.OnboardingAnswers
import io.github.raghavsatyadev.appkit.onboarding.OnboardingFlowScaffold
import io.github.raghavsatyadev.appkit.onboarding.rememberOnboardingFlowState
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.ShizukuStatus
import io.github.raghavsatyadev.wardenplus.shell.ShellThemeToggleButton
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme
import kotlinx.coroutines.delay

private const val ONBOARDING_GRANT_POLL_MS = 1000L
private const val COPIED_RESET_MS = 2000L

/**
 * Stateful setup guide: wires each step to its live permission, polls for the one-time grant while
 * resumed, and opens [AppPickerSheet] in place.
 */
@Composable
internal fun WardenOnboardingScreen(
    setupVm: SetupViewModel,
    targetsVm: TargetsViewModel,
    onComplete: (OnboardingAnswers) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val setup by setupVm.state.collectAsStateWithLifecycle()
    val shizukuGrant by setupVm.shizukuGrant.collectAsStateWithLifecycle()
    val targets by targetsVm.targets.collectAsStateWithLifecycle()

    var showAppPicker by rememberSaveable { mutableStateOf(false) }
    var usageOpened by rememberSaveable { mutableStateOf(false) }
    var notificationsRefused by rememberSaveable { mutableStateOf(false) }
    var adbCopied by remember { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsRefused = !granted
        setupVm.refresh()
    }

    LaunchedEffect(adbCopied) {
        if (adbCopied) {
            delay(COPIED_RESET_MS)
            adbCopied = false
        }
    }

    // Poll once per second only while this screen is RESUMED and WRITE_SECURE_SETTINGS is missing.
    LaunchedEffect(setup.writeSecureSettings, lifecycleOwner) {
        if (!setup.writeSecureSettings) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(ONBOARDING_GRANT_POLL_MS)
                    setupVm.refreshIfGrantChanged()
                }
            }
        }
    }

    val adbCommand = stringResource(R.string.setup_grant_command, context.packageName)

    WardenOnboardingContent(
        state = WardenOnboardingState(
            setup = setup,
            shizukuGrant = shizukuGrant,
            watchedAppCount = targets.size,
            adbCommand = adbCommand,
            adbCopied = adbCopied,
            showRestrictedHelp = usageOpened && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM,
            notificationsRefused = notificationsRefused,
        ),
        actions = WardenOnboardingActions(
            openUsageAccess = {
                usageOpened = true
                context.openUsageAccessSettings()
            },
            openAppSettings = { context.openAppDetailsSettings() },
            grantWithShizuku = {
                when (setup.shizuku) {
                    ShizukuStatus.NOT_INSTALLED -> context.getShizuku()
                    ShizukuStatus.NOT_RUNNING -> context.openShizuku()
                    ShizukuStatus.NEEDS_PERMISSION, ShizukuStatus.READY -> setupVm.grantWithShizuku()
                }
            },
            copyAdbCommand = {
                clipboard.setText(AnnotatedString(adbCommand))
                adbCopied = true
            },
            requestBattery = { context.requestBatteryExemption() },
            requestNotifications = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    context.openNotificationSettings()
                }
            },
            openNotificationSettings = { context.openNotificationSettings() },
            chooseApps = { showAppPicker = true },
        ),
        onComplete = onComplete,
        onSkip = onSkip,
        topBarTrailing = { ShellThemeToggleButton() },
        modifier = modifier,
    )

    if (showAppPicker) {
        AppPickerSheet(vm = targetsVm, onDismiss = { showAppPicker = false })
    }
}

/** Stateless setup guide driven by AppKit's [OnboardingFlowScaffold]. */
@Composable
internal fun WardenOnboardingContent(
    state: WardenOnboardingState,
    actions: WardenOnboardingActions,
    onComplete: (OnboardingAnswers) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    topBarTrailing: (@Composable () -> Unit)? = null,
) {
    val res = LocalResources.current
    val flowState = rememberOnboardingFlowState(onComplete = onComplete) {
        wardenOnboardingSteps(
            res = res,
            state = state,
            actions = actions,
            appPicker = {
                InlineAppPickerCard(watchedAppCount = state.watchedAppCount, onChooseApps = actions.chooseApps)
            },
        )
    }

    OnboardingFlowScaffold(
        state = flowState,
        onSkip = onSkip,
        topBarTrailing = topBarTrailing,
        modifier = modifier,
    )
}

@Composable
private fun InlineAppPickerCard(
    watchedAppCount: Int,
    onChooseApps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.onboarding_picker_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (watchedAppCount > 0) {
                    pluralStringResource(R.plurals.onboarding_picker_selected, watchedAppCount, watchedAppCount)
                } else {
                    stringResource(R.string.onboarding_picker_empty)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        EnergySecondaryButton(onClick = onChooseApps) {
            Text(stringResource(R.string.onboarding_picker_action))
        }
    }
}

@Preview(name = "Warden onboarding dark", showBackground = true)
@Composable
private fun WardenOnboardingDarkPreview() {
    WardenPlusTheme(AppThemeMode.DARK) {
        WardenOnboardingContent(
            state = WardenOnboardingState(setup = SetupState(shizuku = ShizukuStatus.READY)),
            actions = WardenOnboardingActions(),
            onComplete = {},
            onSkip = {},
            topBarTrailing = {
                EnergyThemeToggleButton(
                    mode = AppThemeMode.DARK,
                    onModeChange = {},
                    toLightLabel = "Switch to light theme",
                    toDarkLabel = "Switch to dark theme",
                )
            },
        )
    }
}

@Preview(name = "Warden onboarding light", showBackground = true)
@Composable
private fun WardenOnboardingLightPreview() {
    WardenPlusTheme(AppThemeMode.LIGHT) {
        WardenOnboardingContent(
            state = WardenOnboardingState(watchedAppCount = 3),
            actions = WardenOnboardingActions(),
            onComplete = {},
            onSkip = {},
            topBarTrailing = {
                EnergyThemeToggleButton(
                    mode = AppThemeMode.LIGHT,
                    onModeChange = {},
                    toLightLabel = "Switch to light theme",
                    toDarkLabel = "Switch to dark theme",
                )
            },
        )
    }
}

@Preview(name = "App picker card", showBackground = true)
@Composable
private fun InlineAppPickerCardPreview() {
    WardenPlusTheme(AppThemeMode.LIGHT) {
        InlineAppPickerCard(watchedAppCount = 2, onChooseApps = {})
    }
}
