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
import io.github.raghavsatyadev.appkit.onboarding.OnboardingAnswers
import io.github.raghavsatyadev.appkit.onboarding.OnboardingFeature
import io.github.raghavsatyadev.appkit.onboarding.OnboardingFlowScaffold
import io.github.raghavsatyadev.appkit.onboarding.OnboardingIcons
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSetupItem
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSetupStatus
import io.github.raghavsatyadev.appkit.onboarding.OnboardingStep
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSummaryHighlight
import io.github.raghavsatyadev.appkit.onboarding.rememberOnboardingFlowState
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.appkit.theme.ui.ExpressiveThemeToggleButton
import io.github.raghavsatyadev.wardenplus.shell.ShellThemeToggleButton
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PHONE_POLL_MS = 3_000L

/** What the desktop guide shows live. [phone] is null until the first check finishes. */
internal data class DesktopOnboardingState(
  val phone: PhoneCheck? = null,
  val granting: Boolean = false,
  val grantError: String? = null,
  val copied: Boolean = false,
)

/**
 * Desktop setup guide: looks for the phone every few seconds and gives the installed WardenPlus the
 * one-time `WRITE_SECURE_SETTINGS` grant in place.
 */
@Composable
fun DesktopOnboardingScreen(
  onCopy: (String) -> Unit,
  onComplete: (OnboardingAnswers) -> Unit,
  onSkip: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val scope = rememberCoroutineScope()
  var state by remember { mutableStateOf(DesktopOnboardingState()) }

  LaunchedEffect(state.phone?.allGranted) {
    while (state.phone?.allGranted != true) {
      if (!state.granting) {
        val phone = DesktopAdbHelper.checkPhone()
        state = state.copy(phone = phone)
      }
      delay(PHONE_POLL_MS)
    }
  }

  DesktopOnboardingContent(
    state = state,
    onGrant = {
      val phone = state.phone
      if (phone != null && !state.granting) {
        scope.launch {
          state = state.copy(granting = true, grantError = null)
          val result = DesktopAdbHelper.grant(phone)
          val after = DesktopAdbHelper.checkPhone()
          state =
            state.copy(
              phone = after,
              granting = false,
              grantError = if (result.succeeded) null else result.message,
            )
        }
      }
    },
    onCopyCommand = { command ->
      onCopy(command)
      state = state.copy(copied = true)
    },
    onComplete = onComplete,
    onSkip = onSkip,
    topBarTrailing = { ShellThemeToggleButton() },
    modifier = modifier,
  )
}

/** Stateless desktop setup guide. */
@Composable
internal fun DesktopOnboardingContent(
  state: DesktopOnboardingState,
  onGrant: () -> Unit,
  onCopyCommand: (String) -> Unit,
  onComplete: (OnboardingAnswers) -> Unit,
  onSkip: () -> Unit,
  modifier: Modifier = Modifier,
  topBarTrailing: (@Composable () -> Unit)? = null,
) {
  val flowState =
    rememberOnboardingFlowState(onComplete = onComplete) {
      listOf(aboutStep(), connectStep(state, onGrant, onCopyCommand), readyStep(state))
    }
  OnboardingFlowScaffold(
    state = flowState,
    onSkip = onSkip,
    topBarTrailing = topBarTrailing,
    modifier = modifier,
  )
}

private fun aboutStep() =
  OnboardingStep.WalkthroughStep(
    id = "desktop_about",
    eyebrow = "Welcome",
    title = "Set up WardenPlus on your phone",
    subtitle =
      "WardenPlus runs on the phone. This computer is needed once, to let it switch system settings.",
    features =
      listOf(
        OnboardingFeature(
          "What the grant allows",
          "WardenPlus can turn Developer options, USB debugging and accessibility services off while " +
            "a strict app is open, and back on after.",
          OnboardingIcons.Shield,
        ),
        OnboardingFeature(
          "One time only",
          "It stays after restarts and app updates. Uninstalling WardenPlus removes it.",
          OnboardingIcons.Check,
        ),
        OnboardingFeature(
          "No computer needed later",
          "You can disconnect the phone and turn USB debugging off when this is done.",
          OnboardingIcons.Sparkle,
        ),
      ),
  )

private fun connectStep(
  state: DesktopOnboardingState,
  onGrant: () -> Unit,
  onCopyCommand: (String) -> Unit,
): OnboardingStep.SetupStep {
  val phone = state.phone
  val command = DesktopAdbHelper.commandFor(phone?.commandBuild ?: WardenBuild.RELEASE)
  val problem = phone?.problem
  val granted = phone?.allGranted == true
  val canGrant = phone != null && problem == null
  return OnboardingStep.SetupStep(
    id = "desktop_connect",
    eyebrow = "One-time grant",
    title = "Connect the phone",
    subtitle =
      "On the phone, open Settings, About phone, and tap Build number seven times. Then turn on " +
        "USB debugging in Developer options and connect the cable.",
    items =
      listOf(
        OnboardingSetupItem(
          id = "phone",
          title = "Phone with WardenPlus",
          subtitle =
            if (canGrant) {
              "${phone.installed.joinToString(" and ") { it.label }} found on ${phone.serial}."
            } else {
              "This page looks for the phone every few seconds."
            },
          actionLabel = "Looking",
          status =
            when {
              canGrant -> OnboardingSetupStatus.Completed
              problem != null -> OnboardingSetupStatus.NeedsAttention(problem)
              else -> OnboardingSetupStatus.InProgress
            },
          icon = OnboardingIcons.Shield,
          onAction = {},
        ),
        OnboardingSetupItem(
          id = "grant",
          title = "Permission to change settings",
          subtitle =
            when {
              granted -> "Granted. Continue the setup on the phone."
              canGrant -> "Runs the command below on the connected phone."
              else -> "Connect the phone, or run this command yourself."
            },
          actionLabel =
            when {
              canGrant -> "Grant permission"
              state.copied -> "Copied"
              else -> "Copy command"
            },
          status =
            when {
              granted -> OnboardingSetupStatus.Completed
              state.granting -> OnboardingSetupStatus.InProgress
              state.grantError != null -> OnboardingSetupStatus.NeedsAttention(state.grantError)
              else -> OnboardingSetupStatus.Pending
            },
          helperHint = if (granted) null else command,
          icon = OnboardingIcons.Check,
          onAction = { if (canGrant) onGrant() else onCopyCommand(command) },
        ),
      ),
  )
}

private fun readyStep(state: DesktopOnboardingState): OnboardingStep.ReadyStep {
  val phone = state.phone
  val granted = phone?.allGranted == true
  return OnboardingStep.ReadyStep(
    id = "desktop_ready",
    eyebrow = "Setup",
    title = if (granted) "The phone is ready" else "The grant is not done yet",
    subtitle =
      if (granted) {
        "Open WardenPlus on the phone to finish there. You can disconnect the cable."
      } else {
        "The next screen has the same button and command, for whenever the phone is at hand."
      },
    summaryItems =
      listOf(
        OnboardingSummaryHighlight(
          "Phone",
          phone?.serial ?: "Not connected",
          if (phone?.serial != null) OnboardingIcons.Check else OnboardingIcons.Warning,
        ),
        OnboardingSummaryHighlight(
          "Permission",
          if (granted) "Granted" else "Not granted yet",
          if (granted) OnboardingIcons.Check else OnboardingIcons.Warning,
        ),
      ),
    primaryActionLabel = "Open WardenPlus",
  )
}

@Composable
private fun PreviewHost(mode: AppThemeMode, state: DesktopOnboardingState) {
  WardenPlusTheme(mode) {
    DesktopOnboardingContent(
      state = state,
      onGrant = {},
      onCopyCommand = {},
      onComplete = {},
      onSkip = {},
      topBarTrailing = { ExpressiveThemeToggleButton(mode = mode, onModeChange = {}) },
    )
  }
}

@Preview
@Composable
private fun DesktopOnboardingDarkPreview() =
  PreviewHost(
    AppThemeMode.DARK,
    DesktopOnboardingState(PhoneCheck(serial = "emulator-5554", installed = WardenBuild.entries)),
  )

@Preview
@Composable
private fun DesktopOnboardingLightPreview() =
  PreviewHost(AppThemeMode.LIGHT, DesktopOnboardingState(PhoneCheck(adbAvailable = false)))
