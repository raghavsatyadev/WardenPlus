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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.launch

private const val APP_ID = "io.github.raghavsatyadev.wardenplus"

/** One adb command per installed flavor: the Play/GitHub build and the debug build. */
internal val grantCommands =
  listOf(
    "WardenPlus" to "adb shell pm grant $APP_ID android.permission.WRITE_SECURE_SETTINGS",
    "WardenPlus [D]" to "adb shell pm grant $APP_ID.debug android.permission.WRITE_SECURE_SETTINGS",
  )

/**
 * Stateful Desktop home wrapper: probes local ADB devices on launch and wires 1-tap grant into
 * [GrantHelperContent].
 */
@Composable
fun GrantHelperScreen(onCopy: (String) -> Unit, modifier: Modifier = Modifier) {
  val scope = rememberCoroutineScope()
  var adbCheck by remember { mutableStateOf<AdbDeviceCheck?>(null) }
  var busy by remember { mutableStateOf(false) }
  var statusNote by remember { mutableStateOf<String?>(null) }

  fun checkNow() {
    if (busy) return
    scope.launch {
      busy = true
      adbCheck = DesktopAdbHelper.checkDevices()
      busy = false
    }
  }

  LaunchedEffect(Unit) { checkNow() }

  GrantHelperContent(
    adbCheck = adbCheck,
    busy = busy,
    statusNote = statusNote,
    onCheckDevices = ::checkNow,
    onGrantRelease = {
      if (busy) return@GrantHelperContent
      scope.launch {
        busy = true
        val serial = adbCheck?.authorizedDevices?.firstOrNull()
        val result = DesktopAdbHelper.grantPermission(DesktopTargetBuild.RELEASE, serial)
        statusNote = result.message
        busy = false
      }
    },
    onCopy = { cmd ->
      onCopy(cmd)
      statusNote = "Copied adb command to clipboard."
    },
    modifier = modifier,
  )
}

/**
 * Focused Desktop Grant Helper home: hero ADB status card with ONE primary action ("Grant over
 * USB" when connected, or "Detect Phone"), plus copyable manual commands below.
 */
@Composable
internal fun GrantHelperContent(
  adbCheck: AdbDeviceCheck?,
  busy: Boolean,
  statusNote: String?,
  onCheckDevices: () -> Unit,
  onGrantRelease: () -> Unit,
  onCopy: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val connectedDevice = adbCheck?.authorizedDevices?.firstOrNull()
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
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor = MaterialTheme.colorScheme.primaryContainer,
              contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        ) {
          Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text =
                if (connectedDevice != null) {
                  "Phone ready ($connectedDevice)"
                } else {
                  "Connect phone for one-time grant"
                },
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text =
                adbCheck?.error
                  ?: "Grant WRITE_SECURE_SETTINGS once over USB so WardenPlus can automatically switch off Developer options, ADB, and Accessibility while watched apps are open.",
              style = MaterialTheme.typography.bodyMedium,
            )
            if (statusNote != null) {
              Text(
                text = statusNote,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              if (connectedDevice != null) {
                Button(onClick = onGrantRelease, enabled = !busy) {
                  Text(if (busy) "Working..." else "Grant WardenPlus now")
                }
                OutlinedButton(onClick = onCheckDevices, enabled = !busy) { Text("Recheck") }
              } else {
                Button(onClick = onCheckDevices, enabled = !busy) {
                  Text(if (busy) "Checking..." else "Detect connected phone")
                }
              }
            }
          }
        }

        Text("Manual adb commands", style = MaterialTheme.typography.titleMedium)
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
      GrantHelperContent(
        adbCheck = AdbDeviceCheck(adbAvailable = true, authorizedDevices = listOf("64e3f5b9")),
        busy = false,
        statusNote = null,
        onCheckDevices = {},
        onGrantRelease = {},
        onCopy = {},
      )
    }
  }
}

@Preview
@Composable
private fun GrantHelperDarkPreview() = PreviewHost(AppThemeMode.DARK)

@Preview
@Composable
private fun GrantHelperLightPreview() = PreviewHost(AppThemeMode.LIGHT)
