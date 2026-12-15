package io.github.raghavsatyadev.wardenplus.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilledTonalButton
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
import io.github.raghavsatyadev.appkit.onboarding.OnboardingAnswers
import io.github.raghavsatyadev.appkit.onboarding.OnboardingFlowScaffold
import io.github.raghavsatyadev.appkit.onboarding.rememberOnboardingFlowState
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.appkit.theme.ui.ExpressiveThemeToggleButton
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.ShizukuStatus
import io.github.raghavsatyadev.wardenplus.shell.OnboardingStore
import io.github.raghavsatyadev.wardenplus.shell.ShellThemeToggleButton
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme
import kotlinx.coroutines.delay

private const val ONBOARDING_GRANT_POLL_MS = 1000L
private const val COPIED_RESET_MS = 2000L

/**
 * Stateful Android onboarding journey: adapts setup steps to the user's chosen grant path
 * (Shizuku, Desktop ADB Helper, or Full Lock + Hide), polls live grant completion while resumed,
 * and lets users pick watched apps inline via [AppPickerSheet].
 */
@Composable
internal fun WardenOnboardingScreen(
    setupVm: SetupViewModel,
    targetsVm: TargetsViewModel,
    initialGoalId: String?,
    onComplete: (OnboardingAnswers) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val setup by setupVm.state.collectAsStateWithLifecycle()
    val shizukuGrant by setupVm.shizukuGrant.collectAsStateWithLifecycle()
    val targets by targetsVm.targets.collectAsStateWithLifecycle()

    var showAppPicker by rememberSaveable { mutableStateOf(false) }
    var adbCopied by remember { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { setupVm.refresh() }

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
        initialGoalId = initialGoalId,
        setup = setup,
        shizukuGrant = shizukuGrant,
        watchedAppCount = targets.size,
        adbCommand = adbCommand,
        adbCopied = adbCopied,
        onOpenUsageAccess = { context.openUsageAccessSettings() },
        onShizukuAction = {
            when (setup.shizuku) {
                ShizukuStatus.NOT_INSTALLED -> context.getShizuku()
                ShizukuStatus.NOT_RUNNING -> context.openShizuku()
                ShizukuStatus.NEEDS_PERMISSION, ShizukuStatus.READY -> setupVm.grantWithShizuku()
            }
        },
        onCopyAdbCommand = {
            clipboard.setText(AnnotatedString(adbCommand))
            adbCopied = true
        },
        onRequestBattery = { context.requestBatteryExemption() },
        onRequestNotifications = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                context.openNotificationSettings()
            }
        },
        onOpenAppPicker = { showAppPicker = true },
        onComplete = onComplete,
        onSkip = onSkip,
        topBarTrailing = { ShellThemeToggleButton() },
        modifier = modifier,
    )

    if (showAppPicker) {
        AppPickerSheet(vm = targetsVm, onDismiss = { showAppPicker = false })
    }
}

/** Stateless onboarding UI driven by AppKit's [OnboardingFlowScaffold]. */
@Composable
internal fun WardenOnboardingContent(
    initialGoalId: String?,
    setup: SetupState,
    shizukuGrant: ShizukuGrantState,
    watchedAppCount: Int,
    adbCommand: String,
    adbCopied: Boolean,
    onOpenUsageAccess: () -> Unit,
    onShizukuAction: () -> Unit,
    onCopyAdbCommand: () -> Unit,
    onRequestBattery: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenAppPicker: () -> Unit,
    onComplete: (OnboardingAnswers) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    topBarTrailing: (@Composable () -> Unit)? = null,
) {
    val defaultGoal = remember(initialGoalId) {
        initialGoalId ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WardenOnboardingPaths.SHIZUKU
        } else {
            WardenOnboardingPaths.ADB_DESKTOP
        }
    }
    val initialAnswers = remember(defaultGoal) {
        OnboardingAnswers().withOption(OnboardingStore.GOAL_STEP_ID, defaultGoal)
    }
    val copy = rememberWardenOnboardingCopy(
        setup = setup,
        shizukuGrant = shizukuGrant,
        watchedAppCount = watchedAppCount,
        adbCopied = adbCopied,
    )

    val flowState = rememberOnboardingFlowState(
        initialAnswers = initialAnswers,
        onComplete = onComplete,
    ) { answers ->
        resolveWardenOnboardingSteps(
            answers = answers,
            defaultGoal = defaultGoal,
            copy = copy,
            setup = setup,
            shizukuGrant = shizukuGrant,
            adbCommand = adbCommand,
            onOpenUsageAccess = onOpenUsageAccess,
            onShizukuAction = onShizukuAction,
            onCopyAdbCommand = onCopyAdbCommand,
            onRequestBattery = onRequestBattery,
            onRequestNotifications = onRequestNotifications,
            interactivePicker = { demoMod ->
                InlineAppPickerCard(
                    watchedAppCount = watchedAppCount,
                    onChooseApps = onOpenAppPicker,
                    modifier = demoMod,
                )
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
        FilledTonalButton(onClick = onChooseApps) {
            Text(stringResource(R.string.onboarding_picker_action))
        }
    }
}

@Preview(name = "Warden onboarding dark", showBackground = true)
@Composable
private fun WardenOnboardingDarkPreview() {
    WardenPlusTheme(AppThemeMode.DARK) {
        WardenOnboardingContent(
            initialGoalId = WardenOnboardingPaths.SHIZUKU,
            setup = SetupState(usageAccess = true, writeSecureSettings = false, shizuku = ShizukuStatus.READY),
            shizukuGrant = ShizukuGrantState(),
            watchedAppCount = 2,
            adbCommand = "adb shell pm grant io.github.raghavsatyadev.wardenplus android.permission.WRITE_SECURE_SETTINGS",
            adbCopied = false,
            onOpenUsageAccess = {},
            onShizukuAction = {},
            onCopyAdbCommand = {},
            onRequestBattery = {},
            onRequestNotifications = {},
            onOpenAppPicker = {},
            onComplete = {},
            onSkip = {},
            topBarTrailing = { ExpressiveThemeToggleButton(mode = AppThemeMode.DARK, onModeChange = {}) },
        )
    }
}

@Preview(name = "Warden onboarding light", showBackground = true)
@Composable
private fun WardenOnboardingLightPreview() {
    WardenPlusTheme(AppThemeMode.LIGHT) {
        WardenOnboardingContent(
            initialGoalId = WardenOnboardingPaths.ADB_DESKTOP,
            setup = SetupState(usageAccess = true, writeSecureSettings = true),
            shizukuGrant = ShizukuGrantState(),
            watchedAppCount = 3,
            adbCommand = "adb shell pm grant io.github.raghavsatyadev.wardenplus android.permission.WRITE_SECURE_SETTINGS",
            adbCopied = false,
            onOpenUsageAccess = {},
            onShizukuAction = {},
            onCopyAdbCommand = {},
            onRequestBattery = {},
            onRequestNotifications = {},
            onOpenAppPicker = {},
            onComplete = {},
            onSkip = {},
            topBarTrailing = { ExpressiveThemeToggleButton(mode = AppThemeMode.LIGHT, onModeChange = {}) },
        )
    }
}
