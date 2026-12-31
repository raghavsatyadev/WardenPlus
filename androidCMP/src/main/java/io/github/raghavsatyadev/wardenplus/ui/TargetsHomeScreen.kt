package io.github.raghavsatyadev.wardenplus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.raghavsatyadev.appkit.energy.EnergyGhostButton
import io.github.raghavsatyadev.appkit.energy.EnergyHue
import io.github.raghavsatyadev.appkit.energy.GlassPanel
import io.github.raghavsatyadev.appkit.energy.isDarkEnergy
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.appkit.onboarding.OnboardingIcons
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme

private val HomeActionTileShape = RoundedCornerShape(16.dp)

/** Which dialog is open. An enum, so it survives rotation and fold in rememberSaveable. */
internal enum class HomeScreenDialog { None, Choose, Manual }

/**
 * Home screen entry points under the watched apps: a balanced 3-tile row for group shortcut,
 * resizable group widget and single-app shortcut, stacking full width at large text.
 */
@Composable
internal fun HomeScreenLauncher(
    onPinGroup: () -> Unit,
    onAddWidget: () -> Unit,
    onPinSingle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stacked = LocalDensity.current.fontScale >= 1.3f
    Column(modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.targets_home_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.shortcut_add_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TonalButton(stringResource(R.string.targets_pin_group), SetupButtonModifier.fillMaxWidth(), onPinGroup)
                TonalButton(
                    stringResource(R.string.targets_add_group_widget),
                    SetupButtonModifier.fillMaxWidth(),
                    onAddWidget,
                )
                TonalButton(stringResource(R.string.targets_pin_single), SetupButtonModifier.fillMaxWidth(), onPinSingle)
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HomeActionTile(
                    icon = OnboardingIcons.Shield,
                    label = stringResource(R.string.targets_pin_group_short),
                    description = stringResource(R.string.targets_pin_group),
                    onClick = onPinGroup,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                HomeActionTile(
                    icon = Icons.Filled.Home,
                    label = stringResource(R.string.targets_add_group_widget_short),
                    description = stringResource(R.string.targets_add_group_widget),
                    onClick = onAddWidget,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                HomeActionTile(
                    icon = Icons.Filled.Add,
                    label = stringResource(R.string.targets_pin_single_short),
                    description = stringResource(R.string.targets_pin_single),
                    onClick = onPinSingle,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun HomeActionTile(
    icon: ImageVector,
    label: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val iconTint = if (isDarkEnergy) EnergyHue.Emerald.darkInk else EnergyHue.Emerald.ink
    GlassPanel(
        shape = HomeActionTileShape,
        hue = EnergyHue.Emerald,
        glow = { 0.25f },
        modifier = modifier
            .pressScale(source)
            .heightIn(min = 68.dp)
            .clip(HomeActionTileShape)
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HomeScreenLauncherSample() {
    SectionCard("Apps to watch") {
        HomeScreenLauncher({}, {}, {})
    }
}

@Preview(name = "Home screen launcher dark", widthDp = 360)
@Composable
private fun HomeScreenLauncherDarkPreview() {
    WardenPlusTheme(AppThemeMode.DARK) { HomeScreenLauncherSample() }
}

@Preview(name = "Home screen launcher light", widthDp = 360)
@Composable
private fun HomeScreenLauncherLightPreview() {
    WardenPlusTheme(AppThemeMode.LIGHT) { HomeScreenLauncherSample() }
}

/**
 * Which app the shortcut is for. The pick is acted on only after this dialog has finished leaving,
 * so the launcher's dialog never stacks on top of one still on its way out.
 */
@Composable
internal fun ChooseHomeScreenAppDialog(
    apps: List<AppInfo>,
    icons: TargetsIconCache,
    onClosed: (picked: String?) -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    AnimatedDialog(onDismissRequest = { onClosed(picked) }) { dismiss ->
        val title = stringResource(R.string.shortcut_add_choose_title)
        Column(
            Modifier
                .padding(vertical = 16.dp)
                .semantics { paneTitle = title },
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .semantics { heading() },
            )
            Spacer(Modifier.height(8.dp))
            // Shrinks to fit (landscape, large text) so the title and Cancel stay on screen.
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                apps.forEach { app ->
                    val clickLabel = stringResource(R.string.shortcut_add_for_cd, app.label)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.Button, onClickLabel = clickLabel) {
                                picked = app.packageName
                                dismiss()
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(icons, app.packageName, app.label, 40.dp)
                        Spacer(Modifier.width(16.dp))
                        Text(
                            app.label,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            EnergyGhostButton(
                onClick = dismiss,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(horizontal = 8.dp),
            ) { Text(stringResource(R.string.shortcut_add_cancel)) }
        }
    }
}

/** For launchers that can't place a widget at an app's request: the same result, by hand. */
@Composable
internal fun ManualWidgetStepsDialog(onClosed: () -> Unit) {
    AnimatedDialog(onDismissRequest = onClosed) { dismiss ->
        val title = stringResource(R.string.widget_manual_title)
        // Scrolls when taller than the window (landscape, split screen, a folded or half-folded
        // phone, large text), like the self-test dialog, so Got it is always reachable.
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .semantics { paneTitle = title },
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(12.dp))
            listOf(
                R.string.widget_manual_step1,
                R.string.widget_manual_step2,
                R.string.widget_manual_step3,
            ).forEachIndexed { i, step ->
                // Merged so TalkBack reads "1. Long-press..." as one item.
                Row(
                    Modifier
                        .padding(vertical = 4.dp)
                        .semantics(mergeDescendants = true) {},
                ) {
                    Text(
                        "${i + 1}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(min = 24.dp),
                    )
                    Text(stringResource(step), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(8.dp))
            EnergyGhostButton(onClick = dismiss, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.widget_manual_done))
            }
        }
    }
}
