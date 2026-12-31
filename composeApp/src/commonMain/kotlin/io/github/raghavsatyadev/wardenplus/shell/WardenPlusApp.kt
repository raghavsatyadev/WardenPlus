package io.github.raghavsatyadev.wardenplus.shell

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.NavigationBackHandler
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.scene.rememberNavigationEventState
import androidx.navigation3.scene.rememberSceneState
import androidx.navigation3.ui.NavDisplay
import io.github.raghavsatyadev.appkit.components.OverflowMenu
import io.github.raghavsatyadev.appkit.components.OverflowMenuItem
import io.github.raghavsatyadev.appkit.diagnostics.ui.DiagnosticsHost
import io.github.raghavsatyadev.appkit.energy.EnergyIconButton
import io.github.raghavsatyadev.appkit.energy.EnergyThemeToggleButton
import io.github.raghavsatyadev.appkit.motion.LocalReduceMotion
import io.github.raghavsatyadev.appkit.nav3.NavTransitions
import io.github.raghavsatyadev.appkit.onboarding.OnboardingAnswers
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.appkit.theme.SystemBarsFollow
import io.github.raghavsatyadev.appkit.theme.ThemeRevealHost
import io.github.raghavsatyadev.appkit.updater.AppUpdates
import io.github.raghavsatyadev.appkit.updater.ui.UpdateDialog
import io.github.raghavsatyadev.appkit.updater.ui.UpdateSettingsRow
import io.github.raghavsatyadev.wardenplus.resources.Res
import io.github.raghavsatyadev.wardenplus.resources.shell_settings
import io.github.raghavsatyadev.wardenplus.resources.shell_to_dark
import io.github.raghavsatyadev.wardenplus.resources.shell_to_light
import org.jetbrains.compose.resources.stringResource

/** Screens of the shell. Home and Onboarding are provided by the platform. */
sealed interface ShellRoute {
  data object Onboarding : ShellRoute

  data object Home : ShellRoute

  data object Settings : ShellRoute

  data object Help : ShellRoute
}

/** What the home screen's top bar needs from the shell: theme, Settings, Help, and Setup Guide replay. */
class ShellController(
  val mode: AppThemeMode,
  val onModeChange: (AppThemeMode) -> Unit,
  val openSettings: () -> Unit,
  val openHelp: () -> Unit = {},
  val openOnboarding: () -> Unit = {},
)

val LocalShellController =
  staticCompositionLocalOf<ShellController> { error("No ShellController: wrap in WardenPlusApp") }

private val ShellRouteBackStackSaver: Saver<SnapshotStateList<ShellRoute>, List<String>> =
  Saver(
    save = { stack ->
      stack.map { route ->
        when (route) {
          ShellRoute.Onboarding -> "onboarding"
          ShellRoute.Home -> "home"
          ShellRoute.Settings -> "settings"
          ShellRoute.Help -> "help"
        }
      }
    },
    restore = { saved ->
      val routes =
        saved.map { key ->
          when (key) {
            "onboarding" -> ShellRoute.Onboarding
            "settings" -> ShellRoute.Settings
            "help" -> ShellRoute.Help
            else -> ShellRoute.Home
          }
        }
      mutableStateListOf<ShellRoute>().apply {
        if (routes.isEmpty()) add(ShellRoute.Home) else addAll(routes)
      }
    },
  )

/**
 * Root of the app: theme, the Nav3 back stack (Home, Settings), the update dialog and AppKit's
 * diagnostics host. [home] is the platform's home screen; it puts [ShellTopBarActions] at the end
 * of its top bar.
 *
 * Back: one hoisted `navigationEventState` and the same transform for pop and predictive pop, so
 * the in-app arrow, the Back key and the edge swipe look the same.
 */
@Composable
fun WardenPlusApp(
  themeStore: ThemeModeStore,
  updates: AppUpdates,
  onboardingStore: OnboardingStore? = null,
  reducedMotion: Boolean = false,
  onboarding: (@Composable (onComplete: (OnboardingAnswers) -> Unit, onSkip: () -> Unit) -> Unit)? =
    null,
  help: (@Composable (onClose: () -> Unit) -> Unit)? = null,
  home: @Composable () -> Unit,
) {
  val mode by themeStore.mode.collectAsState()
  val startInOnboarding =
    onboarding != null && onboardingStore != null && !onboardingStore.completed.value
  val backStack =
    rememberSaveable(saver = ShellRouteBackStackSaver) {
      mutableStateListOf<ShellRoute>(
        if (startInOnboarding) ShellRoute.Onboarding else ShellRoute.Home
      )
    }
  fun back() {
    if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
  }
  fun finishOnboarding(answers: OnboardingAnswers?) {
    val goalId = answers?.selectedOption(OnboardingStore.GOAL_STEP_ID)
    onboardingStore?.markCompleted(goalId)
    backStack.clear()
    backStack.add(ShellRoute.Home)
  }
  val openOnboarding: () -> Unit = {
    if (onboarding != null) {
      if (backStack.lastOrNull() == ShellRoute.Settings) {
        backStack.removeAt(backStack.lastIndex)
      }
      if (backStack.lastOrNull() != ShellRoute.Onboarding) {
        backStack.add(ShellRoute.Onboarding)
      }
    }
  }
  val controller =
    remember(mode, onboarding != null, help != null) {
      ShellController(
        mode = mode,
        onModeChange = themeStore::set,
        openSettings = {
          if (backStack.lastOrNull() != ShellRoute.Settings) backStack.add(ShellRoute.Settings)
        },
        openHelp = {
          if (help != null && backStack.lastOrNull() != ShellRoute.Help) {
            backStack.add(ShellRoute.Help)
          }
        },
        openOnboarding = openOnboarding,
      )
    }

  LaunchedEffect(updates) { if (updates.isEnabled) updates.check(manual = false) }

  SystemBarsFollow(mode.isDark)
  WardenPlusTheme(mode) {
    ThemeRevealHost(themeKey = mode) {
      CompositionLocalProvider(
        LocalShellController provides controller,
        LocalReduceMotion provides reducedMotion,
      ) {
        Surface {
          SharedTransitionLayout {
            val entries =
              rememberDecoratedNavEntries(
                backStack = backStack,
                entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                entryProvider =
                  entryProvider<ShellRoute> {
                    entry<ShellRoute.Onboarding> {
                      if (onboarding != null) {
                        onboarding(
                          { answers -> finishOnboarding(answers) },
                          { finishOnboarding(null) },
                        )
                      } else {
                        home()
                      }
                    }
                    entry<ShellRoute.Home> { home() }
                    entry<ShellRoute.Settings> {
                      SettingsScreen(
                        mode = mode,
                        onModeChange = themeStore::set,
                        appVersion = updates.currentVersion,
                        onBack = ::back,
                        updateRow = if (updates.isEnabled) ({ UpdateSettingsRow(updates) }) else null,
                        onReplayOnboarding = if (onboarding != null) openOnboarding else null,
                      )
                    }
                    entry<ShellRoute.Help> {
                      if (help != null) {
                        help(::back)
                      } else {
                        home()
                      }
                    }
                  },
              )
            val sceneState =
              rememberSceneState(
                entries = entries,
                sceneStrategies = listOf(SinglePaneSceneStrategy()),
                sharedTransitionScope = this@SharedTransitionLayout,
                onBack = ::back,
              )
            val backEventState = rememberNavigationEventState(sceneState)
            NavigationBackHandler(sceneState, backEventState, onBackCompleted = ::back)
            val instantTransform: () -> ContentTransform = {
              EnterTransition.None togetherWith ExitTransition.None
            }
            NavDisplay(
              sceneState = sceneState,
              navigationEventState = backEventState,
              transitionSpec =
                if (reducedMotion) ({ instantTransform() }) else NavTransitions.push(),
              popTransitionSpec =
                if (reducedMotion) ({ instantTransform() }) else NavTransitions.pop(),
              predictivePopTransitionSpec =
                if (reducedMotion) ({ _ -> instantTransform() }) else NavTransitions.predictivePop(),
            )
          }
        }
        UpdateDialog(updates)
        DiagnosticsHost()
      }
    }
  }
}

/** Standalone Dark/Light theme toggle bound to [LocalShellController], for onboarding top bars. */
@Composable
fun ShellThemeToggleButton(modifier: Modifier = Modifier) {
  val shell = LocalShellController.current
  EnergyThemeToggleButton(
    mode = shell.mode,
    onModeChange = shell.onModeChange,
    toLightLabel = stringResource(Res.string.shell_to_light),
    toDarkLabel = stringResource(Res.string.shell_to_dark),
    modifier = modifier,
  )
}

/**
 * Top-right of the home bar: the Dark/Light toggle, then Settings. With [extra] items the two share
 * a three-dot menu so the bar stays short. Diagnostics is in Settings.
 */
@Composable
fun RowScope.ShellTopBarActions(extra: List<OverflowMenuItem> = emptyList()) {
  val shell = LocalShellController.current
  val settings = stringResource(Res.string.shell_settings)
  ShellThemeToggleButton(modifier = Modifier.padding(end = 4.dp))
  if (extra.isEmpty()) {
    EnergyIconButton(onClick = shell.openSettings, modifier = Modifier.padding(end = 8.dp)) {
      Icon(Icons.Filled.Settings, contentDescription = settings)
    }
  } else {
    val icon = rememberVectorPainter(Icons.Filled.Settings)
    OverflowMenu(extra + OverflowMenuItem(settings, icon, onClick = shell.openSettings))
  }
}

@Composable
private fun TopBarActionsPreviewHost(mode: AppThemeMode) {
  WardenPlusTheme(mode) {
    CompositionLocalProvider(
      LocalShellController provides ShellController(mode, onModeChange = {}, openSettings = {})
    ) {
      Surface { Row { ShellTopBarActions() } }
    }
  }
}

@Preview
@Composable
private fun ShellTopBarActionsDarkPreview() = TopBarActionsPreviewHost(AppThemeMode.DARK)

@Preview
@Composable
private fun ShellTopBarActionsLightPreview() = TopBarActionsPreviewHost(AppThemeMode.LIGHT)
