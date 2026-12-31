package io.github.raghavsatyadev.wardenplus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.raghavsatyadev.appkit.energy.EnergyButton
import io.github.raghavsatyadev.appkit.energy.EnergyCheckbox
import io.github.raghavsatyadev.appkit.energy.EnergyChip
import io.github.raghavsatyadev.appkit.energy.EnergyDivider
import io.github.raghavsatyadev.appkit.energy.EnergyGhostButton
import io.github.raghavsatyadev.appkit.energy.EnergyOpenRing
import io.github.raghavsatyadev.appkit.energy.EnergySecondaryButton
import io.github.raghavsatyadev.appkit.energy.EnergySwitch
import io.github.raghavsatyadev.appkit.energy.EnergyTextField
import io.github.raghavsatyadev.wardenplus.AppHideMode
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.ShizukuPackageController
import io.github.raghavsatyadev.wardenplus.ShizukuStatus

/**
 * Unrooted app hider/freezer powered by Shizuku: hides TeamViewer, AnyDesk, RustDesk,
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
    val isLoadingApps by targetsVm.isLoading.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var showPicker by rememberSaveable { mutableStateOf(false) }
    var showDeepHideConfirm by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(opMessage) {
        val msg = opMessage ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        vm.clearHideOpMessage()
    }

    val labelByPkg = remember(installedApps) { installedApps.associate { it.packageName to it.label } }
    val blockedPackages = remember(context) { ShizukuPackageController.protectedPackages(context) }

    SectionCard(stringResource(R.string.hidden_apps_title), modifier) {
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
                Text(stringResource(R.string.hidden_apps_toggle_title))
                Text(
                    stringResource(
                        when (shizukuStatus) {
                            ShizukuStatus.READY -> R.string.hidden_apps_status_ready
                            ShizukuStatus.NEEDS_PERMISSION -> R.string.hidden_apps_status_needs_perm
                            ShizukuStatus.NOT_RUNNING -> R.string.hidden_apps_status_not_running
                            ShizukuStatus.NOT_INSTALLED -> R.string.hidden_apps_status_not_installed
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (shizukuReady || !config.manageHiddenApps) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
            EnergySwitch(checked = config.manageHiddenApps, onCheckedChange = null)
        }

        if (!shizukuReady) {
            Spacer(Modifier.height(6.dp))
            when (shizukuStatus) {
                ShizukuStatus.NEEDS_PERMISSION ->
                    TonalButton(stringResource(R.string.hidden_apps_action_authorize)) { vm.requestShizukuPermission() }
                ShizukuStatus.NOT_RUNNING ->
                    TonalButton(stringResource(R.string.hidden_apps_action_open_shizuku)) { context.openShizuku() }
                ShizukuStatus.NOT_INSTALLED ->
                    TonalButton(stringResource(R.string.hidden_apps_action_get_shizuku)) { context.getShizuku() }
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
                    pluralStringResource(
                        R.plurals.hidden_apps_pending_banner,
                        pending.packages.size,
                        pending.packages.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.hidden_apps_mode_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HideModeChip(stringResource(R.string.hidden_apps_mode_deep), config.appHideMode == AppHideMode.DEEP_HIDE) {
                vm.setAppHideMode(AppHideMode.DEEP_HIDE)
            }
            HideModeChip(stringResource(R.string.hidden_apps_mode_disable), config.appHideMode == AppHideMode.DISABLE) {
                vm.setAppHideMode(AppHideMode.DISABLE)
            }
            HideModeChip(stringResource(R.string.hidden_apps_mode_suspend), config.appHideMode == AppHideMode.SUSPEND) {
                vm.setAppHideMode(AppHideMode.SUSPEND)
            }
        }
        if (config.appHideMode == AppHideMode.DEEP_HIDE) {
            Text(
                stringResource(R.string.hidden_apps_mode_deep_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (config.hiddenPackages.isNotEmpty()) {
            val undoLabel = stringResource(R.string.main_undo)
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                config.hiddenPackages.sorted().forEach { pkg ->
                    val label = labelByPkg[pkg] ?: pkg
                    val removedMsg = stringResource(R.string.hidden_apps_removed_snackbar, label)
                    EnergyChip(
                        selected = false,
                        onClick = {
                            vm.toggleHiddenPackage(pkg, false)
                            offerUndo(snackbar, scope, removedMsg, undoLabel) {
                                vm.toggleHiddenPackage(pkg, true)
                            }
                        },
                        trailingIcon = {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.hidden_apps_remove_cd, label),
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    ) { Text(label) }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TonalButton(stringResource(R.string.hidden_apps_action_choose)) { showPicker = true }
            EnergySecondaryButton(onClick = vm::autoDetectRemoteApps, enabled = !busy) {
                Text(stringResource(R.string.hidden_apps_action_detect))
            }
        }

        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EnergySecondaryButton(
                onClick = {
                    if (config.appHideMode == AppHideMode.DEEP_HIDE) {
                        showDeepHideConfirm = true
                    } else {
                        vm.manualHideSelectedApps()
                    }
                },
                enabled = !busy && shizukuReady && config.hiddenPackages.isNotEmpty(),
            ) {
                Text(
                    stringResource(
                        if (busy) R.string.hidden_apps_action_working else R.string.hidden_apps_action_hide_now,
                    ),
                )
            }
            EnergySecondaryButton(
                onClick = vm::manualRestoreHiddenApps,
                enabled = !busy && shizukuReady && pending.packages.isNotEmpty(),
            ) {
                Text(stringResource(R.string.hidden_apps_action_restore_now))
            }
        }
    }

    if (showDeepHideConfirm) {
        val eligible = (config.hiddenPackages - config.targetPackages - pending.packages - blockedPackages).sorted()
        val names = (if (eligible.isNotEmpty()) eligible else config.hiddenPackages.sorted())
            .map { labelByPkg[it] ?: it }
        DeepHideConfirmDialog(
            appNames = names,
            onConfirm = {
                showDeepHideConfirm = false
                vm.manualHideSelectedApps()
            },
            onDismiss = { showDeepHideConfirm = false },
        )
    }

    if (showPicker) {
        HiddenAppPickerDialog(
            apps = installedApps,
            isLoading = isLoadingApps,
            selected = config.hiddenPackages,
            excluded = blockedPackages + config.targetPackages,
            onToggle = vm::toggleHiddenPackage,
            onDismiss = { showPicker = false },
        )
    }
}

@Composable
private fun HideModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    EnergyChip(selected = selected, onClick = onClick) { Text(label) }
}

@Composable
private fun DeepHideConfirmDialog(
    appNames: List<String>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmed by remember { mutableStateOf(false) }
    AnimatedDialog(
        onDismissRequest = {
            if (confirmed) onConfirm() else onDismiss()
        },
    ) { dismiss ->
        val title = stringResource(R.string.hidden_apps_deep_confirm_title)
        Column(Modifier.padding(20.dp).semantics { paneTitle = title }) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    pluralStringResource(
                        R.plurals.hidden_apps_deep_confirm_body,
                        appNames.size,
                        appNames.size,
                        appNames.joinToString(", "),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                EnergyGhostButton(onClick = dismiss) {
                    Text(stringResource(R.string.hidden_apps_deep_confirm_cancel))
                }
                EnergyButton(
                    onClick = {
                        confirmed = true
                        dismiss()
                    },
                ) {
                    Text(stringResource(R.string.hidden_apps_deep_confirm_action))
                }
            }
        }
    }
}

@Composable
private fun HiddenAppPickerDialog(
    apps: List<AppInfo>,
    isLoading: Boolean,
    selected: Set<String>,
    excluded: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(apps, query, excluded) {
        val q = query.trim()
        val selectable = apps.filterNot { it.packageName in excluded }
        if (q.isEmpty()) selectable
        else selectable.filter { it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
    }

    AnimatedDialog(onDismissRequest = onDismiss) { dismiss ->
        val title = stringResource(R.string.hidden_apps_picker_title)
        Column(Modifier.padding(16.dp).semantics { paneTitle = title }) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(8.dp))
            EnergyTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.hidden_apps_picker_search),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            when {
                isLoading && apps.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            EnergyOpenRing(size = 24.dp)
                            Text(
                                stringResource(R.string.hidden_apps_picker_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                filtered.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(96.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (query.isNotBlank()) {
                                stringResource(R.string.hidden_apps_picker_empty, query.trim())
                            } else {
                                stringResource(R.string.hidden_apps_picker_none)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        Modifier
                            .weight(1f, fill = false)
                            .heightIn(max = 360.dp),
                    ) {
                        items(filtered, key = { it.packageName }) { app ->
                            val checked = app.packageName in selected
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .toggleable(value = checked, role = Role.Checkbox) { onToggle(app.packageName, it) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                EnergyCheckbox(checked = checked, onCheckedChange = null)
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
                            EnergyDivider()
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            EnergyGhostButton(onClick = dismiss, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.hidden_apps_picker_done))
            }
        }
    }
}
