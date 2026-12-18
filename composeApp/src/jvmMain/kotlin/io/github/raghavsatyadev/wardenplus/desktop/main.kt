package io.github.raghavsatyadev.wardenplus.desktop

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.raghavsatyadev.appkit.diagnostics.DesktopDiagnosticsPlatform
import io.github.raghavsatyadev.appkit.diagnostics.DiagnosticsConfig
import io.github.raghavsatyadev.appkit.diagnostics.DiagnosticsManager
import io.github.raghavsatyadev.appkit.updater.NoOpAppUpdates
import io.github.raghavsatyadev.wardenplus.shell.OnboardingStore
import io.github.raghavsatyadev.wardenplus.shell.ThemeModeStore
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusApp
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/**
 * Desktop companion: WardenPlus runs on the phone, but its one-time setup needs a computer with
 * adb. This window shows the grant command with a copy button, plus the shared Settings
 * (Dark/Light, diagnostics, about).
 */
fun main() {
  val version = System.getProperty("jpackage.app-version") ?: "dev"
  DiagnosticsManager.initialize(
    config =
      DiagnosticsConfig(
        appName = "WardenPlus",
        appVersion = version,
        githubRepo = "raghavsatyadev/WardenPlus",
      ),
    platform = DesktopDiagnosticsPlatform(appId = "WardenPlus"),
    promptOnFirstRun = true,
  )
  val themeStore = ThemeModeStore()
  val onboardingStore = OnboardingStore()
  val updates = NoOpAppUpdates(version)
  val icon = appIcon()
  application {
    Window(
      onCloseRequest = ::exitApplication,
      title = "WardenPlus",
      icon = icon,
      state = rememberWindowState(width = 720.dp, height = 640.dp),
    ) {
      WardenPlusApp(
        themeStore = themeStore,
        updates = updates,
        onboardingStore = onboardingStore,
        onboarding = { onComplete, onSkip ->
          DesktopOnboardingScreen(
            onCopy = ::copyToClipboard,
            onComplete = onComplete,
            onSkip = onSkip,
          )
        },
      ) {
        GrantHelperScreen(onCopy = ::copyToClipboard)
      }
    }
  }
}

private fun appIcon(): Painter? =
  Thread.currentThread().contextClassLoader.getResourceAsStream("app_icon.png")?.use {
    BitmapPainter(loadImageBitmap(it))
  }

private fun copyToClipboard(text: String) {
  runCatching {
    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
  }
}
