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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.raghavsatyadev.wardenplus.CustomSettingPresets
import io.github.raghavsatyadev.wardenplus.CustomSettingRule
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.SettingTable

private val VALID_SETTING_KEY = Regex("^[A-Za-z0-9_.]+$")

/**
 * Custom Settings.Global / Settings.Secure overrides: applied while a watched app is in front,
 * then restored to exact pre-session values on exit.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomSettingsSection(
    vm: MainViewModel,
    modifier: Modifier = Modifier,
) {
    val config by vm.config.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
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
                Text(stringResource(R.string.custom_settings_toggle_title))
                Text(
                    if (config.customSettings.isEmpty()) {
                        stringResource(R.string.custom_settings_empty_sub)
                    } else {
                        pluralStringResource(
                            R.plurals.custom_settings_count_sub,
                            config.customSettings.size,
                            config.customSettings.size,
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = config.manageCustomSettings, onCheckedChange = null)
        }

        if (config.customSettings.isNotEmpty()) {
            val undoLabel = stringResource(R.string.main_undo)
            Spacer(Modifier.height(8.dp))
            config.customSettings.forEach { rule ->
                val removedMsg = stringResource(R.string.custom_settings_removed_snackbar, rule.label)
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
                        if (CustomSettingPresets.isReservedKey(rule.key)) {
                            Text(
                                stringResource(R.string.custom_settings_rule_ignored),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            vm.removeCustomSetting(rule.id)
                            offerUndo(snackbar, scope, removedMsg, undoLabel) {
                                vm.restoreCustomSetting(rule)
                            }
                        },
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.custom_settings_remove_cd, rule.label),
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
            Text(
                stringResource(R.string.custom_settings_presets_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
        TonalButton(stringResource(R.string.custom_settings_add_button)) { showAddDialog = true }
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
    val trimmedKey = key.trim()
    val keyReserved = CustomSettingPresets.isReservedKey(trimmedKey)
    val keyValid = trimmedKey.isNotEmpty() && VALID_SETTING_KEY.matches(trimmedKey) && !keyReserved
    val showKeyError = trimmedKey.isNotEmpty() && !keyValid

    // Held until the exit animation ends; adding closes the dialog from the caller.
    var addedRule by remember { mutableStateOf<CustomSettingRule?>(null) }

    AnimatedDialog(
        onDismissRequest = {
            addedRule?.let(onAdd)
            onDismiss()
        },
    ) { dismiss ->
        val title = stringResource(R.string.custom_settings_dialog_title)
        Column(Modifier.padding(16.dp).semantics { paneTitle = title }) {
            // Scrolls under the keyboard or in landscape; the buttons stay put.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.custom_settings_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                    label = { Text(stringResource(R.string.custom_settings_key_label)) },
                    placeholder = { Text(stringResource(R.string.custom_settings_key_placeholder)) },
                    isError = showKeyError,
                    supportingText = when {
                        keyReserved -> {
                            { Text(stringResource(R.string.custom_settings_key_reserved)) }
                        }
                        showKeyError -> {
                            { Text(stringResource(R.string.custom_settings_key_invalid)) }
                        }
                        else -> null
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(stringResource(R.string.custom_settings_value_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.custom_settings_label_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = dismiss) { Text(stringResource(R.string.custom_settings_cancel)) }
                TextButton(
                    enabled = keyValid,
                    onClick = {
                        addedRule = CustomSettingRule(
                            table = table,
                            key = trimmedKey,
                            label = label.trim().ifEmpty { trimmedKey },
                            valueOnLaunch = value.trim(),
                        )
                        dismiss()
                    },
                ) { Text(stringResource(R.string.custom_settings_add)) }
            }
        }
    }
}
