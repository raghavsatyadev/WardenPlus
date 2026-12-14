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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.raghavsatyadev.wardenplus.CustomSettingPresets
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.CustomSettingRule
import io.github.raghavsatyadev.wardenplus.SettingTable

/**
 * custom Settings.Global / Settings.Secure / Settings.System overrides: applied while
 * a watched banking app is in front, then restored to exact pre-session values on exit.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomSettingsSection(
    vm: MainViewModel,
    modifier: Modifier = Modifier,
) {
    val config by vm.config.collectAsStateWithLifecycle()
    var showAddDialog by rememberSaveable { mutableStateOf(false) }

    SectionCard(stringResource(R.string.protection_custom_settings), modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(
                    value = config.manageCustomSettings,
                    role = Role.Switch,
                    onValueChange = vm::setManageCustomSettings,
                )
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 16.dp)) {
                Text("Apply custom setting overrides")
                Text(
                    if (config.customSettings.isEmpty()) "Add presets or custom Global/Secure keys"
                    else "${config.customSettings.size} override(s) active during banking sessions",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = config.manageCustomSettings, onCheckedChange = null)
        }

        if (config.customSettings.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            config.customSettings.forEach { rule ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(rule.label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${rule.table.name} / ${rule.key} = ${rule.valueOnLaunch}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { vm.removeCustomSetting(rule.id) }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Remove ${rule.key}",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                HorizontalDivider()
            }
        }

        val activeIds = config.customSettings.map { it.id }.toSet()
        val availablePresets = CustomSettingPresets.all.filterNot { it.id in activeIds }
        if (availablePresets.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Quick presets", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                availablePresets.forEach { preset ->
                    SuggestionChip(
                        onClick = { vm.addCustomSetting(preset) },
                        label = { Text("+ ${preset.label}") },
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        TonalButton("Add custom setting") { showAddDialog = true }
    }

    if (showAddDialog) {
        AddCustomSettingDialog(
            onAdd = {
                vm.addCustomSetting(it)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddCustomSettingDialog(
    onAdd: (CustomSettingRule) -> Unit,
    onDismiss: () -> Unit,
) {
    var table by rememberSaveable { mutableStateOf(SettingTable.GLOBAL) }
    var key by rememberSaveable { mutableStateOf("") }
    var value by rememberSaveable { mutableStateOf("0") }
    var label by rememberSaveable { mutableStateOf("") }

    AnimatedDialog(onDismissRequest = onDismiss) { dismiss ->
        val title = "Add custom setting"
        Column(Modifier.padding(16.dp).semantics { paneTitle = title }) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingTable.entries.forEach { t ->
                    FilterChip(selected = table == t, onClick = { table = t }, label = { Text(t.name) })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text("Setting key") },
                placeholder = { Text("e.g. stay_on_while_plugged_in") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text("Value while banking") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Label (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = dismiss) { Text("Cancel") }
                TextButton(
                    enabled = key.trim().isNotEmpty(),
                    onClick = {
                        val k = key.trim()
                        onAdd(
                            CustomSettingRule(
                                table = table,
                                key = k,
                                label = label.trim().ifEmpty { k },
                                valueOnLaunch = value.trim(),
                            ),
                        )
                    },
                ) { Text("Add") }
            }
        }
    }
}
