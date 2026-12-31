package io.github.raghavsatyadev.wardenplus.ui

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.raghavsatyadev.wardenplus.LaunchShortcuts
import io.github.raghavsatyadev.wardenplus.LaunchWidgets
import io.github.raghavsatyadev.wardenplus.ProtectedGroupWidgetProvider
import io.github.raghavsatyadev.wardenplus.ProtectedLaunchActivity
import io.github.raghavsatyadev.wardenplus.R
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

/**
 * CONTRACT: `TargetsSection(vm, showPicker, onShowPickerChange, modifier)` is called by the main
 * screen, which owns [showPicker] so a "Finish setup" item can open the picker directly.
 */
@Composable
fun TargetsSection(
    vm: TargetsViewModel,
    showPicker: Boolean,
    onShowPickerChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val targets by vm.targets.collectAsStateWithLifecycle()
    val targetLabels by vm.targetLabels.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val removedMessage = stringResource(R.string.targets_removed)
    val undoLabel = stringResource(R.string.main_undo)
    val shortcutAddedMessage = stringResource(R.string.shortcut_add_done)
    val widgetAddedMessage = stringResource(R.string.widget_add_done)
    val appInfoLabel = stringResource(R.string.shortcut_add_app_info)
    val context = LocalContext.current
    // Watched apps that are installed, for the home screen action.
    val homeScreenApps = remember(targetLabels) {
        targetLabels.orEmpty()
            .mapNotNull { (pkg, label) -> label?.let { AppInfo(pkg, it) } }
            .sortedBy { it.label.lowercase() }
    }

    val groupAddedMessage = stringResource(R.string.shortcut_group_added)
    val groupShortcutUnsupported = stringResource(R.string.shortcut_group_unsupported)
    val groupWidgetUnsupported = stringResource(R.string.widget_group_unsupported)

    // The launcher placed a shortcut or widget asked for below: confirm it here, where the request
    // started. App info is where Force stop is, so the one-time step is one tap away.
    LaunchedEffect(snackbar) {
        merge(
            LaunchShortcuts.added.map { it to shortcutAddedMessage.format(it.label) },
            LaunchWidgets.added.map { it to widgetAddedMessage.format(it.label) },
        ).collect { (placed, message) ->
            snackbar.currentSnackbarData?.dismiss()
            // Long: it carries the one-time force stop step, too much to read in 4 s.
            launch {
                val result = snackbar.showSnackbar(
                    message,
                    actionLabel = appInfoLabel,
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    context.openAppDetailsSettings(placed.packageName)
                }
            }
        }
    }
    // The group shortcut names no single app, so there is nothing to force stop from here.
    LaunchedEffect(snackbar) {
        LaunchShortcuts.groupAdded.collect {
            snackbar.currentSnackbarData?.dismiss()
            launch { snackbar.showSnackbar(groupAddedMessage, duration = SnackbarDuration.Long) }
        }
    }

    fun tell(message: String) {
        snackbar.currentSnackbarData?.dismiss()
        scope.launch { snackbar.showSnackbar(message, duration = SnackbarDuration.Long) }
    }

    // Shared by each tile's menu and the Pin single app button below. A launcher that can place
    // neither a shortcut nor a widget gets the manual steps.
    var homeDialog by rememberSaveable { mutableStateOf(HomeScreenDialog.None) }
    val pinShortcut: (String) -> Unit = { pkg ->
        if (!LaunchShortcuts.requestPin(context, pkg) && !LaunchWidgets.requestPin(context, pkg)) {
            homeDialog = HomeScreenDialog.Manual
        }
    }

    SectionCard(stringResource(R.string.targets_title), modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .animateContentSize(morphTween<IntSize>()),
        ) {
            val labels = targetLabels
            when {
                targets.isEmpty() -> Text(
                    stringResource(R.string.targets_empty_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Labels resolve just after the watch list is read; avoid flashing raw package names.
                labels == null -> CircularProgressIndicator(Modifier.size(24.dp))

                else -> {
                    val tiles = labels.toList()
                        .sortedBy { (pkg, label) -> (label ?: pkg).lowercase() }
                    AppTileGrid(tiles, { it.first }) { (pkg, label), tileModifier ->
                        TargetAppTile(
                            vm = vm,
                            packageName = pkg,
                            label = label,
                            // Neither for an app that isn't installed.
                            onOpen = label?.let { { openProtected(context, pkg) } },
                            onAddShortcut = label?.let { { pinShortcut(pkg) } },
                            onRemove = {
                                // Undo, not a confirmation: removing is easy to reverse.
                                vm.setTarget(pkg, false)
                                offerUndo(
                                    snackbar,
                                    scope,
                                    removedMessage.format(label ?: pkg),
                                    undoLabel,
                                ) { vm.setTarget(pkg, true) }
                            },
                            modifier = tileModifier,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            val chooseSource = remember { MutableInteractionSource() }
            Button(
                onClick = { onShowPickerChange(true) },
                interactionSource = chooseSource,
                modifier = SetupButtonModifier
                    .fillMaxWidth()
                    .pressScale(chooseSource),
            ) {
                Text(
                    stringResource(
                        if (targets.isEmpty()) R.string.targets_choose_apps else R.string.targets_add_or_remove,
                    ),
                )
            }
            // Fade only: the column's animateContentSize already animates the height. An expanding
            // reveal inside it nested two size animations, so the card grew late and clipped this.
            AnimatedVisibility(
                visible = homeScreenApps.isNotEmpty(),
                enter = fadeIn(motionTween()),
                exit = ExitTransition.None,
            ) {
                Column {
                    Spacer(Modifier.height(16.dp))
                    HomeScreenLauncher(
                        onPinGroup = {
                            if (!LaunchShortcuts.pinGroupShortcut(context)) tell(groupShortcutUnsupported)
                        },
                        onAddWidget = {
                            if (!ProtectedGroupWidgetProvider.requestPin(context)) tell(groupWidgetUnsupported)
                        },
                        onPinSingle = {
                            when {
                                !LaunchShortcuts.canRequestPin(context) && !LaunchWidgets.canRequestPin(context) ->
                                    homeDialog = HomeScreenDialog.Manual
                                homeScreenApps.size == 1 -> pinShortcut(homeScreenApps.single().packageName)
                                else -> homeDialog = HomeScreenDialog.Choose
                            }
                        },
                    )
                }
            }
        }
    }

    when (homeDialog) {
        HomeScreenDialog.Choose -> ChooseHomeScreenAppDialog(homeScreenApps, vm.icons) { picked ->
            homeDialog = HomeScreenDialog.None
            picked?.let(pinShortcut)
        }
        HomeScreenDialog.Manual -> ManualWidgetStepsDialog { homeDialog = HomeScreenDialog.None }
        HomeScreenDialog.None -> Unit
    }

    if (showPicker) {
        AppPickerSheet(vm, onDismiss = { onShowPickerChange(false) })
    }
}

/** Opens a watched app the same way its shortcut does; settings are switched off first. */
private fun openProtected(context: Context, packageName: String) {
    context.startActivity(
        ProtectedLaunchActivity.shortcutIntent(context, packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

/**
 * A watched app. Tapping it opens the app in protected mode (or opens options if not installed);
 * long-pressing or tapping the corner menu button opens options: Open protected, Pin single app
 * shortcut and Remove (which still offers Undo).
 */
@Composable
private fun TargetAppTile(
    vm: TargetsViewModel,
    packageName: String,
    label: String?,
    onOpen: (() -> Unit)?,
    onAddShortcut: (() -> Unit)?,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shownLabel = label ?: stringResource(R.string.targets_chip_not_installed, packageName)
    val removeCd = if (label != null) {
        stringResource(R.string.targets_chip_remove_cd, label)
    } else {
        stringResource(R.string.targets_chip_remove_not_installed_cd, packageName)
    }
    val openCd = label?.let { stringResource(R.string.widget_open_cd, it) }
    val shortcutCd = label?.let { stringResource(R.string.shortcut_add_for_cd, it) }
    val optionsLabel = stringResource(R.string.targets_chip_options)
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val primaryAction: () -> Unit = onOpen ?: { menuOpen = true }
    Box(modifier, propagateMinConstraints = true) {
        AppTile(
            packageName = packageName,
            label = shownLabel,
            icons = vm.icons,
            onClick = primaryAction,
            onLongClick = { menuOpen = true },
            cornerAction = {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(width = 32.dp, height = 36.dp)
                        .clip(RoundedCornerShape(topEnd = TileCornerRadius, bottomStart = 12.dp))
                        .clickable { menuOpen = true }
                        .clearAndSetSemantics {},
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier
                            .padding(top = 8.dp, end = 2.dp)
                            .size(16.dp),
                    )
                }
            },
            // One node for a screen reader, with every action reachable without opening the menu.
            modifier = Modifier.clearAndSetSemantics {
                contentDescription = shownLabel
                role = Role.Button
                onClick(label = openCd ?: optionsLabel) {
                    primaryAction()
                    true
                }
                onLongClick(label = optionsLabel) {
                    menuOpen = true
                    true
                }
                customActions = listOfNotNull(
                    openCd?.let { cd -> onOpen?.let { open -> CustomAccessibilityAction(cd) { open(); true } } },
                    shortcutCd?.let { cd ->
                        onAddShortcut?.let { add -> CustomAccessibilityAction(cd) { add(); true } }
                    },
                    CustomAccessibilityAction(removeCd) { onRemove(); true },
                )
            },
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            if (onOpen != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.targets_open_protected)) },
                    leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onOpen()
                    },
                )
            }
            if (onAddShortcut != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.targets_pin_single_shortcut)) },
                    leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onAddShortcut()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.targets_chip_remove)) },
                leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                onClick = {
                    menuOpen = false
                    onRemove()
                },
            )
        }
    }
}
