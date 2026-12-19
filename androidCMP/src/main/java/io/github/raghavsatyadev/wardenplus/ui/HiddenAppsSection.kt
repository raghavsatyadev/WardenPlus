package io.github.raghavsatyadev.wardenplus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.raghavsatyadev.wardenplus.AppHideMode
import io.github.raghavsatyadev.wardenplus.ShizukuGrant
import io.github.raghavsatyadev.wardenplus.ShizukuPackageController
import io.github.raghavsatyadev.wardenplus.ShizukuStatus

/**
 * unrooted app hider/freezer powered by Shizuku: hides TeamViewer, AnyDesk, RustDesk,
 * etc. automatically when a watched banking app opens, and restores them on exit (or manually).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HiddenAppsSection(
    vm: MainViewModel,
    targetsVm: TargetsViewModel,
    modifier: Modifier = Modifier,
) {
    val config by vm.config.collectAsStateWithLifecycle()
    val pending by vm.pendingHidden.collectAsStateWithLifecycle()
    val shizukuStatus by vm.shizukuStatus.collectAsStateWithLifecycle()
    val shizukuReady = shizukuStatus == ShizukuStatus.READY
    val busy by vm.hideOpBusy.collectAsStateWithLifecycle()
    val opMessage by vm.hideOpMessage.collectAsStateWithLifecycle()
    val installedApps by targetsVm.installedApps.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current
    val context = LocalContext.current

    var showPicker by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(opMessage) {
        val msg = opMessage ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        vm.clearHideOpMessage()
    }

    val labelByPkg = remember(installedApps) { installedApps.associate { it.packageName to it.label } }

    SectionCard("Apps to hide (Shizuku)", modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(
                    value = config.manageHiddenApps,
                    role = Role.Switch,
                    onValueChange = vm::setManageHiddenApps,
                )
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 16.dp)) {
                Text("Auto-hide while banking")
                Text(
                    when (shizukuStatus) {
                        ShizukuStatus.READY -> "Shizuku ready — hides TeamViewer, AnyDesk, etc."
                        ShizukuStatus.NEEDS_PERMISSION -> "Shizuku is running — tap Authorize Shizuku below"
                        ShizukuStatus.NOT_RUNNING -> "Shizuku is installed but stopped — open Shizuku and tap Start"
                        ShizukuStatus.NOT_INSTALLED -> "Shizuku is not installed — required to hide apps without root"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    // An optional feature that is switched off has nothing wrong with it.
                    color = if (shizukuReady || !config.manageHiddenApps) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
            Switch(checked = config.manageHiddenApps, onCheckedChange = null)
        }

        if (!shizukuReady) {
            Spacer(Modifier.height(6.dp))
            when (shizukuStatus) {
                ShizukuStatus.NEEDS_PERMISSION -> TonalButton("Authorize Shizuku") { vm.requestShizukuPermission() }
                ShizukuStatus.NOT_RUNNING -> TonalButton("Open Shizuku") { context.openShizuku() }
                ShizukuStatus.NOT_INSTALLED -> TonalButton("Get Shizuku") { context.getShizuku() }
                ShizukuStatus.READY -> Unit
            }
        }

        if (pending.packages.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${pending.packages.size} app(s) currently hidden. Tap Restore now (or reconnect Shizuku).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("Hide mode", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HideModeChip("Deep Hide (Invisible)", config.appHideMode == AppHideMode.DEEP_HIDE) {
                vm.setAppHideMode(AppHideMode.DEEP_HIDE)
            }
            HideModeChip("Disable", config.appHideMode == AppHideMode.DISABLE) {
                vm.setAppHideMode(AppHideMode.DISABLE)
            }
            HideModeChip("Suspend", config.appHideMode == AppHideMode.SUSPEND) {
                vm.setAppHideMode(AppHideMode.SUSPEND)
            }
        }
        if (config.appHideMode == AppHideMode.DEEP_HIDE) {
            Text(
                "Backs up APKs and hides apps from banking scans while keeping app data. Restores automatically. Keep Shizuku running to restore hidden apps.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (config.hiddenPackages.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                config.hiddenPackages.sorted().forEach { pkg ->
                    InputChip(
                        selected = false,
                        onClick = { vm.toggleHiddenPackage(pkg, false) },
                        label = { Text(labelByPkg[pkg] ?: pkg) },
                        trailingIcon = {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Remove $pkg",
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TonalButton("Choose apps") { showPicker = true }
            OutlinedButton(onClick = vm::autoDetectRemoteApps, enabled = !busy) {
                Text("Detect remote apps")
            }
        }

        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = vm::manualHideSelectedApps,
                enabled = !busy && shizukuReady && config.hiddenPackages.isNotEmpty(),
            ) {
                Text(if (busy) "Working..." else "Hide now")
            }
            OutlinedButton(
                onClick = vm::manualRestoreHiddenApps,
                enabled = !busy && shizukuReady && (pending.packages.isNotEmpty() || config.hiddenPackages.isNotEmpty()),
            ) {
                Text("Restore now")
            }
        }
    }

    if (showPicker) {
        HiddenAppPickerDialog(
            apps = installedApps,
            selected = config.hiddenPackages,
            onToggle = vm::toggleHiddenPackage,
            onDismiss = { showPicker = false },
        )
    }
}

@Composable
private fun HideModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

@Composable
private fun HiddenAppPickerDialog(
    apps: List<AppInfo>,
    selected: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(apps, query) {
        val q = query.trim()
        val selectable = apps.filterNot { it.packageName in ShizukuPackageController.PROTECTED_PACKAGES }
        if (q.isEmpty()) selectable
        else selectable.filter { it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
    }

    AnimatedDialog(onDismissRequest = onDismiss) { dismiss ->
        val title = "Choose apps to hide"
        Column(Modifier.padding(16.dp).semantics { paneTitle = title }) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search apps (e.g. TeamViewer)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                filtered.forEach { app ->
                    val checked = app.packageName in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(value = checked, role = Role.Checkbox) { onToggle(app.packageName, it) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(app.label)
                            Text(
                                app.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider()
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = dismiss, modifier = Modifier.align(Alignment.End)) {
                Text("Done")
            }
        }
    }
}
