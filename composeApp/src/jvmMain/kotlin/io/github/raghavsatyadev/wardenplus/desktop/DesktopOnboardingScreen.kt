package io.github.raghavsatyadev.wardenplus.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import io.github.raghavsatyadev.appkit.onboarding.ChecklistSparkGraphic
import io.github.raghavsatyadev.appkit.onboarding.DeviceLinkGraphic
import io.github.raghavsatyadev.appkit.onboarding.OnboardingAnswers
import io.github.raghavsatyadev.appkit.onboarding.OnboardingFlowScaffold
import io.github.raghavsatyadev.appkit.onboarding.OnboardingIcons
import io.github.raghavsatyadev.appkit.onboarding.OnboardingMedia
import io.github.raghavsatyadev.appkit.onboarding.OnboardingOption
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSetupItem
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSetupStatus
import io.github.raghavsatyadev.appkit.onboarding.OnboardingStep
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSummaryHighlight
import io.github.raghavsatyadev.appkit.onboarding.OnboardingVideoSource
import io.github.raghavsatyadev.appkit.onboarding.rememberOnboardingFlowState
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.appkit.theme.ui.ExpressiveThemeToggleButton
import io.github.raghavsatyadev.wardenplus.shell.OnboardingStore
import io.github.raghavsatyadev.wardenplus.shell.ShellThemeToggleButton
import io.github.raghavsatyadev.wardenplus.shell.WardenLifecycleGraphic
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme
import io.github.raghavsatyadev.wardenplus.shell.WardenShieldRadarGraphic
import kotlinx.coroutines.launch

/**
 * Stateful Desktop ADB Helper onboarding: branches by installed WardenPlus build flavor, detects
 * connected Android devices over ADB, and runs or copies the one-time `WRITE_SECURE_SETTINGS`
 * grant right inside onboarding.
 */
@Composable
fun DesktopOnboardingScreen(
  initialGoalId: String?,
  onCopy: (String) -> Unit,
  onComplete: (OnboardingAnswers) -> Unit,
  onSkip: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val scope = rememberCoroutineScope()
  var adbCheck by remember { mutableStateOf<AdbDeviceCheck?>(null) }
  var checkingDevices by remember { mutableStateOf(false) }
  var grantResult by remember { mutableStateOf<AdbGrantResult?>(null) }
  var granting by remember { mutableStateOf(false) }
  var copiedCommand by remember { mutableStateOf(false) }

  fun probeDevices() {
    if (checkingDevices) return
    scope.launch {
      checkingDevices = true
      adbCheck = DesktopAdbHelper.checkDevices()
      checkingDevices = false
    }
  }

  LaunchedEffect(Unit) { probeDevices() }

  DesktopOnboardingContent(
    initialGoalId = initialGoalId,
    adbCheck = adbCheck,
    checkingDevices = checkingDevices,
    grantResult = grantResult,
    granting = granting,
    copiedCommand = copiedCommand,
    onCheckDevices = ::probeDevices,
    onGrant = { build ->
      if (granting) return@DesktopOnboardingContent
      scope.launch {
        granting = true
        val serial = adbCheck?.authorizedDevices?.firstOrNull()
        grantResult = DesktopAdbHelper.grantPermission(build, serial)
        granting = false
      }
    },
    onCopyCommand = { cmd ->
      onCopy(cmd)
      copiedCommand = true
    },
    onComplete = onComplete,
    onSkip = onSkip,
    topBarTrailing = { ShellThemeToggleButton() },
    modifier = modifier,
  )
}

/** Stateless Desktop onboarding content with inline light and dark previews. */
@Composable
internal fun DesktopOnboardingContent(
  initialGoalId: String?,
  adbCheck: AdbDeviceCheck?,
  checkingDevices: Boolean,
  grantResult: AdbGrantResult?,
  granting: Boolean,
  copiedCommand: Boolean,
  onCheckDevices: () -> Unit,
  onGrant: (DesktopTargetBuild) -> Unit,
  onCopyCommand: (String) -> Unit,
  onComplete: (OnboardingAnswers) -> Unit,
  onSkip: () -> Unit,
  modifier: Modifier = Modifier,
  topBarTrailing: (@Composable () -> Unit)? = null,
) {
  val initialAnswers =
    remember(initialGoalId) {
      val goal = initialGoalId ?: DesktopTargetBuild.RELEASE.optionId
      OnboardingAnswers().withOption(OnboardingStore.GOAL_STEP_ID, goal)
    }

  val flowState =
    rememberOnboardingFlowState(
      initialAnswers = initialAnswers,
      onComplete = onComplete,
    ) { answers ->
      val build = DesktopTargetBuild.fromOptionId(answers.selectedOption(OnboardingStore.GOAL_STEP_ID))
      val primaryCommand = DesktopAdbHelper.commandFor(build.packageIds.first())
      val deviceCount = adbCheck?.authorizedDevices?.size ?: 0

      val deviceStatus =
        when {
          checkingDevices -> OnboardingSetupStatus.InProgress
          deviceCount > 0 -> OnboardingSetupStatus.Completed
          adbCheck?.error != null -> OnboardingSetupStatus.NeedsAttention(adbCheck.error)
          else -> OnboardingSetupStatus.Pending
        }

      val grantStatus =
        when {
          granting -> OnboardingSetupStatus.InProgress
          grantResult?.succeeded == true -> OnboardingSetupStatus.Completed
          copiedCommand && adbCheck?.adbAvailable == false -> OnboardingSetupStatus.Completed
          grantResult != null && !grantResult.succeeded ->
            OnboardingSetupStatus.NeedsAttention(grantResult.message)
          else -> OnboardingSetupStatus.Pending
        }

      listOf(
        OnboardingStep.ChoiceStep(
          id = OnboardingStore.GOAL_STEP_ID,
          eyebrow = "Desktop ADB Helper",
          title = "Which WardenPlus build is on your phone?",
          subtitle = "We will tailor the one-time WRITE_SECURE_SETTINGS grant for your installed app.",
          media = OnboardingMedia.Graphic { WardenShieldRadarGraphic(it) },
          options =
            listOf(
              OnboardingOption(
                id = DesktopTargetBuild.RELEASE.optionId,
                title = "WardenPlus (Release)",
                subtitle = "Installed from Google Play or GitHub Releases.",
                icon = OnboardingIcons.Shield,
                badge = "Recommended",
              ),
              OnboardingOption(
                id = DesktopTargetBuild.DEBUG.optionId,
                title = "WardenPlus [D] (Debug)",
                subtitle = "Side-by-side debug build with .debug package ID.",
                icon = OnboardingIcons.Sparkle,
              ),
              OnboardingOption(
                id = DesktopTargetBuild.BOTH.optionId,
                title = "Both Release & Debug",
                subtitle = "Grant permission to both builds on the connected phone.",
                icon = OnboardingIcons.Shield,
              ),
            ),
        ),
        OnboardingStep.SetupStep(
          id = "desktop_adb_setup",
          eyebrow = "Live ADB setup",
          title = "Connect phone & grant permission",
          subtitle = "Enable USB debugging on your phone, connect over USB, and grant directly or copy the command.",
          media = OnboardingMedia.Graphic { DeviceLinkGraphic(it) },
          items =
            listOf(
              OnboardingSetupItem(
                id = "adb_detect",
                title = "Detect Android phone over USB",
                subtitle =
                  if (deviceCount > 0) {
                    "Connected: ${adbCheck?.authorizedDevices?.joinToString(", ")}"
                  } else {
                    "Checks `adb devices` for an authorized phone."
                  },
                actionLabel = if (checkingDevices) "Checking..." else "Detect device",
                status = deviceStatus,
                required = false,
                icon = OnboardingIcons.Shield,
                onAction = onCheckDevices,
              ),
              OnboardingSetupItem(
                id = "adb_grant",
                title = "Grant WRITE_SECURE_SETTINGS",
                subtitle =
                  if (deviceCount > 0) {
                    "Run the one-time grant directly on your connected phone."
                  } else {
                    "Copy the adb command to run in your terminal."
                  },
                actionLabel = if (deviceCount > 0) "Grant now" else "Copy command",
                status = grantStatus,
                required = false,
                helperHint = primaryCommand,
                icon = OnboardingIcons.Sparkle,
                onAction = {
                  if (deviceCount > 0) onGrant(build) else onCopyCommand(primaryCommand)
                },
              ),
            ),
        ),
        OnboardingStep.WalkthroughStep(
          id = "desktop_how_it_works",
          eyebrow = "How it works",
          title = "Real protection, zero spoofing",
          subtitle = "Once granted, your computer is no longer needed. WardenPlus runs on-device.",
          media =
            OnboardingMedia.Video(
              source =
                OnboardingVideoSource(
                  uri = "",
                  title = "Automatic Hardening Lifecycle",
                  subtitle = "Locks Dev options, USB/Wireless ADB & Accessibility when a watched app opens.",
                  durationLabel = "Preview",
                ),
              fallbackGraphic = { WardenLifecycleGraphic(it) },
            ),
          highlights =
            listOf(
              "The grant survives reboots and app updates until WardenPlus is uninstalled.",
              "WardenPlus snapshots your settings before turning them off and restores them on exit.",
              "Disconnect your USB cable once the phone confirms setup is complete.",
            ),
        ),
        OnboardingStep.ReadyStep(
          id = "desktop_ready",
          eyebrow = "All set",
          title = "Desktop Helper ready",
          subtitle = "You can re-run grants or copy commands anytime from the Grant Helper.",
          media = OnboardingMedia.Graphic { ChecklistSparkGraphic(it) },
          summaryItems =
            listOf(
              OnboardingSummaryHighlight("Target build", build.label, OnboardingIcons.Shield),
              OnboardingSummaryHighlight(
                "USB device",
                if (deviceCount > 0) "${adbCheck?.authorizedDevices?.first()}" else "Manual command ready",
                OnboardingIcons.Sparkle,
              ),
              OnboardingSummaryHighlight(
                "Grant status",
                if (grantResult?.succeeded == true) "Granted via ADB" else "Ready on Home",
                OnboardingIcons.Check,
              ),
            ),
          primaryActionLabel = "Open Grant Helper",
        ),
      )
    }

  OnboardingFlowScaffold(
    state = flowState,
    onSkip = onSkip,
    topBarTrailing = topBarTrailing,
    modifier = modifier,
  )
}

@Preview
@Composable
private fun DesktopOnboardingDarkPreview() {
  WardenPlusTheme(AppThemeMode.DARK) {
    DesktopOnboardingContent(
      initialGoalId = DesktopTargetBuild.RELEASE.optionId,
      adbCheck = AdbDeviceCheck(adbAvailable = true, authorizedDevices = listOf("emulator-5554")),
      checkingDevices = false,
      grantResult = null,
      granting = false,
      copiedCommand = false,
      onCheckDevices = {},
      onGrant = {},
      onCopyCommand = {},
      onComplete = {},
      onSkip = {},
      topBarTrailing = { ExpressiveThemeToggleButton(mode = AppThemeMode.DARK, onModeChange = {}) },
    )
  }
}

@Preview
@Composable
private fun DesktopOnboardingLightPreview() {
  WardenPlusTheme(AppThemeMode.LIGHT) {
    DesktopOnboardingContent(
      initialGoalId = DesktopTargetBuild.DEBUG.optionId,
      adbCheck = AdbDeviceCheck(adbAvailable = false, error = "adb not found"),
      checkingDevices = false,
      grantResult = null,
      granting = false,
      copiedCommand = false,
      onCheckDevices = {},
      onGrant = {},
      onCopyCommand = {},
      onComplete = {},
      onSkip = {},
      topBarTrailing = { ExpressiveThemeToggleButton(mode = AppThemeMode.LIGHT, onModeChange = {}) },
    )
  }
}
