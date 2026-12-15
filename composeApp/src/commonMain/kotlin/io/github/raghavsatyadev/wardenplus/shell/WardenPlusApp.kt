package io.github.raghavsatyadev.wardenplus.shell

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.NavigationBackHandler
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.scene.rememberNavigationEventState
import androidx.navigation3.scene.rememberSceneState
import androidx.navigation3.ui.NavDisplay
import io.github.raghavsatyadev.appkit.diagnostics.ui.DiagnosticsButton
import io.github.raghavsatyadev.appkit.diagnostics.ui.DiagnosticsHost
import io.github.raghavsatyadev.appkit.nav3.NavTransitions
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.appkit.theme.SystemBarsFollow
import io.github.raghavsatyadev.appkit.theme.ThemeRevealHost
import io.github.raghavsatyadev.appkit.theme.ui.ExpressiveThemeToggleButton
import io.github.raghavsatyadev.appkit.updater.AppUpdates
import io.github.raghavsatyadev.appkit.updater.ui.UpdateDialog
import io.github.raghavsatyadev.appkit.updater.ui.UpdateSettingsRow
import io.github.raghavsatyadev.wardenplus.resources.Res
import io.github.raghavsatyadev.wardenplus.resources.shell_close
import io.github.raghavsatyadev.wardenplus.resources.shell_diagnostics
import io.github.raghavsatyadev.wardenplus.resources.shell_settings
import io.github.raghavsatyadev.wardenplus.resources.shell_to_dark
import io.github.raghavsatyadev.wardenplus.resources.shell_to_light
import org.jetbrains.compose.resources.stringResource

/** Screens of the shell. Home is whatever the platform passes in. */
sealed interface ShellRoute {
  data object Home : ShellRoute

  data object Settings : ShellRoute
}

/** What the home screen's top bar needs from the shell: the theme and a way to open Settings. */
class ShellController(
  val mode: AppThemeMode,
  val onModeChange: (AppThemeMode) -> Unit,
  val openSettings: () -> Unit,
)

val LocalShellController =
  staticCompositionLocalOf<ShellController> { error("No ShellController: wrap in WardenPlusApp") }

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
  home: @Composable () -> Unit,
) {
  val mode by themeStore.mode.collectAsState()
  val backStack = remember { mutableStateListOf<ShellRoute>(ShellRoute.Home) }
  fun back() {
    if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
  }
  val controller =
    remember(mode) {
      ShellController(
        mode = mode,
        onModeChange = themeStore::set,
        openSettings = {
          if (backStack.lastOrNull() != ShellRoute.Settings) backStack.add(ShellRoute.Settings)
        },
      )
    }

  LaunchedEffect(updates) { if (updates.isEnabled) updates.check(manual = false) }

  SystemBarsFollow(mode.isDark)
  WardenPlusTheme(mode) {
    ThemeRevealHost(themeKey = mode) {
      CompositionLocalProvider(LocalShellController provides controller) {
        Surface {
          SharedTransitionLayout {
            val entries =
              rememberDecoratedNavEntries(
                backStack = backStack,
                entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                entryProvider =
                  entryProvider<ShellRoute> {
                    entry<ShellRoute.Home> { home() }
                    entry<ShellRoute.Settings> {
                      SettingsScreen(
                        mode = mode,
                        onModeChange = themeStore::set,
                        appVersion = updates.currentVersion,
                        onBack = ::back,
                        updateRow = if (updates.isEnabled) ({ UpdateSettingsRow(updates) }) else null,
                      )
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
            NavDisplay(
              sceneState = sceneState,
              navigationEventState = backEventState,
              transitionSpec = NavTransitions.push(),
              popTransitionSpec = NavTransitions.pop(),
              predictivePopTransitionSpec = NavTransitions.predictivePop(),
            )
          }
        }
        UpdateDialog(updates)
        DiagnosticsHost()
      }
    }
  }
}

/** Top-right of the home bar: diagnostics, the Dark/Light toggle and Settings. */
@Composable
fun RowScope.ShellTopBarActions() {
  val shell = LocalShellController.current
  DiagnosticsButton(
    label = stringResource(Res.string.shell_diagnostics),
    closeLabel = stringResource(Res.string.shell_close),
  )
  ExpressiveThemeToggleButton(
    mode = shell.mode,
    onModeChange = shell.onModeChange,
    toLightLabel = stringResource(Res.string.shell_to_light),
    toDarkLabel = stringResource(Res.string.shell_to_dark),
  )
  IconButton(onClick = shell.openSettings) {
    Icon(Icons.Filled.Settings, contentDescription = stringResource(Res.string.shell_settings))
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
