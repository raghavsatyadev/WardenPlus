package io.github.raghavsatyadev.wardenplus.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.wardenplus.shell.LocalShellController
import io.github.raghavsatyadev.wardenplus.shell.ShellController
import io.github.raghavsatyadev.wardenplus.shell.ShellTopBarActions
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme

private const val APP_ID = "io.github.raghavsatyadev.wardenplus"

/** One adb command per installed flavor: the Play/GitHub build and the debug build. */
internal val grantCommands =
  listOf(
    "WardenPlus" to "adb shell pm grant $APP_ID android.permission.WRITE_SECURE_SETTINGS",
    "WardenPlus [D]" to "adb shell pm grant $APP_ID.debug android.permission.WRITE_SECURE_SETTINGS",
  )

/**
 * The desktop home: how to give WardenPlus the one permission Android only grants over adb, with a
 * copy button per command. Stateless; the window passes the clipboard writer.
 */
@Composable
fun GrantHelperScreen(onCopy: (String) -> Unit, modifier: Modifier = Modifier) {
  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        title = { Text("WardenPlus", fontWeight = FontWeight.SemiBold) },
        actions = { ShellTopBarActions() },
      )
    },
  ) { inner ->
    Column(
      Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text("One-time setup from this computer", style = MaterialTheme.typography.headlineSmall)
        Text(
          "WardenPlus switches Developer options, USB debugging and accessibility services off " +
            "while a chosen app is open. Android lets it change those settings only after this " +
            "permission is granted once over adb. Turn on USB debugging, connect the phone, then " +
            "run the command for the build you installed.",
          style = MaterialTheme.typography.bodyLarge,
        )
        grantCommands.forEach { (label, command) -> CommandCard(label, command, onCopy) }
        Text(
          "The permission survives restarts and app updates. Uninstalling WardenPlus removes it.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun CommandCard(label: String, command: String, onCopy: (String) -> Unit) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
  ) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(label, style = MaterialTheme.typography.titleMedium)
      SelectionContainer {
        Text(command, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
      }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        FilledTonalButton(onClick = { onCopy(command) }) { Text("Copy") }
      }
    }
  }
}

@Composable
private fun PreviewHost(mode: AppThemeMode) {
  WardenPlusTheme(mode) {
    CompositionLocalProvider(
      LocalShellController provides ShellController(mode, onModeChange = {}, openSettings = {})
    ) {
      GrantHelperScreen(onCopy = {})
    }
  }
}

@Preview
@Composable
private fun GrantHelperDarkPreview() = PreviewHost(AppThemeMode.DARK)

@Preview
@Composable
private fun GrantHelperLightPreview() = PreviewHost(AppThemeMode.LIGHT)
