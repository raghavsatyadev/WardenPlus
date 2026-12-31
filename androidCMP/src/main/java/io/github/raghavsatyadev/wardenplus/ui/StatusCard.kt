package io.github.raghavsatyadev.wardenplus.ui

import android.content.Context
import android.provider.Settings
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.raghavsatyadev.appkit.energy.EnergyHue
import io.github.raghavsatyadev.appkit.energy.GlassPanel
import io.github.raghavsatyadev.wardenplus.AppConfig
import io.github.raghavsatyadev.wardenplus.MonitorState
import io.github.raghavsatyadev.wardenplus.PAUSE_UNTIL_SCREEN_OFF
import io.github.raghavsatyadev.wardenplus.PauseLength
import io.github.raghavsatyadev.wardenplus.Protection
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.SessionRecord
import java.util.Date


/** Something the user still has to do before WardenPlus can protect anything. */
internal enum class MissingStep(@StringRes val labelRes: Int) {
    USAGE_ACCESS(R.string.main_missing_usage),
    ADB_PERMISSION(R.string.main_missing_adb),
    PICK_APP(R.string.main_missing_targets),
    CHOOSE_A11Y(R.string.main_missing_a11y),
}

/** Everything still missing, in the order the user should do it. Empty means the monitor can run. */
internal fun missingSteps(setup: SetupState, config: AppConfig): List<MissingStep> = buildList {
    if (!setup.usageAccess) add(MissingStep.USAGE_ACCESS)
    if (!setup.writeSecureSettings) add(MissingStep.ADB_PERMISSION)
    if (config.targetPackages.isEmpty()) add(MissingStep.PICK_APP)
    if (config.manageAccessibility && !config.managesAccessibility) {
        add(MissingStep.CHOOSE_A11Y)
    }
}

/** Display names of [set], in a stable order. */
internal fun Context.protectionNames(set: Set<Protection>): String =
    set.sortedBy { it.ordinal }.joinToString(", ") { getString(it.labelRes) }

private enum class StatusKind { SetupIncomplete, Off, Paused, Starting, Watching, Protecting }

private data class StatusModel(
    val kind: StatusKind,
    val title: String,
    val description: String,
    val missing: List<MissingStep> = emptyList(),
)

/**
 * Live status of the monitor. Whenever WardenPlus's own UI is visible no target is in front, so the
 * Protecting state is rarely seen here; problems from the last session therefore come from
 * [lastRecord] (persisted) and not only from live state.
 */
@Composable
internal fun StatusCard(
    state: MonitorState,
    config: AppConfig,
    setup: SetupState,
    lastRecord: SessionRecord?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPause: (PauseLength) -> Unit,
    onResume: () -> Unit,
    /** A tapped "Finish setup" item: take the user to where it's fixed. */
    onMissingStep: (MissingStep) -> Unit,
    /** Show the one-time "test it on this phone" hint (once setup is done). */
    showTestHint: Boolean,
    onTest: () -> Unit,
    onDismissTestHint: () -> Unit,
    onOpenRules: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val missing = missingSteps(setup, config)

    val kind = when {
        missing.isNotEmpty() -> StatusKind.SetupIncomplete
        state is MonitorState.Protecting -> StatusKind.Protecting
        !config.monitorEnabled -> StatusKind.Off
        else -> when (state) {
            MonitorState.Stopped -> StatusKind.Starting
            is MonitorState.Watching -> StatusKind.Watching
            is MonitorState.Paused -> StatusKind.Paused
            is MonitorState.Protecting -> StatusKind.Protecting
        }
    }

    val appCount = config.targetPackages.size
    val model = when (kind) {
        StatusKind.SetupIncomplete -> StatusModel(
            kind,
            stringResource(R.string.main_status_finish_setup),
            stringResource(R.string.main_status_setup_hint),
            missing,
        )
        StatusKind.Off -> StatusModel(
            kind,
            stringResource(R.string.main_status_off_title),
            pluralStringResource(R.plurals.main_status_ready, appCount, appCount),
        )
        StatusKind.Paused -> {
            val until = (state as? MonitorState.Paused)?.untilMillis ?: 0L
            StatusModel(
                kind,
                if (until == PAUSE_UNTIL_SCREEN_OFF) {
                    stringResource(R.string.main_status_paused_screen_off_title)
                } else {
                    stringResource(
                        R.string.main_status_paused_title,
                        DateFormat.getTimeFormat(context).format(Date(until)),
                    )
                },
                stringResource(R.string.main_status_paused_desc),
            )
        }
        StatusKind.Starting -> StatusModel(
            kind,
            stringResource(R.string.main_status_starting_title),
            stringResource(R.string.main_status_starting_desc),
        )
        StatusKind.Watching -> StatusModel(
            kind,
            pluralStringResource(R.plurals.main_status_watching_title, appCount, appCount),
            stringResource(R.string.main_status_watching_desc),
        )
        StatusKind.Protecting -> {
            val protecting = state as? MonitorState.Protecting
            StatusModel(
                kind,
                stringResource(
                    R.string.main_status_protecting_title,
                    protecting?.appLabel.orEmpty(),
                ),
                stringResource(
                    if (protecting?.leaving == true) {
                        R.string.main_status_protecting_leaving_desc
                    } else {
                        R.string.main_status_protecting_desc
                    },
                ),
            )
        }
    }

    val scheme = MaterialTheme.colorScheme
    val orbState = when (kind) {
        StatusKind.SetupIncomplete -> OrbVisualState.SetupIncomplete
        StatusKind.Off -> OrbVisualState.Off
        StatusKind.Paused -> OrbVisualState.Paused
        StatusKind.Starting -> OrbVisualState.Starting
        StatusKind.Watching, StatusKind.Protecting -> OrbVisualState.Active
    }
    val badgeLabel = when (kind) {
        StatusKind.SetupIncomplete -> stringResource(R.string.main_orb_badge_setup)
        StatusKind.Off -> stringResource(R.string.main_orb_badge_ready)
        StatusKind.Paused -> stringResource(R.string.main_orb_badge_paused)
        StatusKind.Starting -> stringResource(R.string.main_orb_badge_starting)
        StatusKind.Watching -> stringResource(R.string.main_orb_badge_watching)
        StatusKind.Protecting -> stringResource(R.string.main_orb_badge_active)
    }
    val orbActionDescription = when (kind) {
        StatusKind.SetupIncomplete -> missing.firstOrNull()?.let { stringResource(it.labelRes) }
            ?: stringResource(R.string.main_status_finish_setup)
        StatusKind.Off -> stringResource(R.string.main_orb_tap_to_start)
        StatusKind.Paused -> stringResource(R.string.main_orb_tap_to_resume)
        StatusKind.Protecting ->
            if (config.monitorEnabled) stringResource(R.string.main_orb_tap_to_stop) else model.title
        StatusKind.Starting, StatusKind.Watching ->
            stringResource(R.string.main_orb_tap_to_stop)
    }
    val orbEnabled = when (kind) {
        StatusKind.SetupIncomplete -> missing.isNotEmpty()
        StatusKind.Protecting -> config.monitorEnabled
        else -> true
    }
    val onOrbClick: () -> Unit = when (kind) {
        StatusKind.SetupIncomplete -> { { missing.firstOrNull()?.let(onMissingStep) } }
        StatusKind.Off -> onStart
        StatusKind.Paused -> onResume
        StatusKind.Protecting -> if (config.monitorEnabled) onStop else ({})
        StatusKind.Starting, StatusKind.Watching -> onStop
    }

    // Problems, drawn on top of whatever state is showing.
    val restoreFailed = (state as? MonitorState.Watching)?.restoreFailed.orEmpty()
    val failedToDisable = lastRecord?.failedToDisable.orEmpty()

    val enter = motionTween<Float>()
    val exit = exitTween<Float>()
    val sizeSpec = morphTween<IntSize>()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MonitorHeroOrb(
            visualState = orbState,
            // Close the shield only when a protecting session actually disabled protections with no failures.
            sessionActive = kind == StatusKind.Protecting &&
                (state as? MonitorState.Protecting)?.let { it.disabled.isNotEmpty() && it.failed.isEmpty() } == true,
            openGlyph = if (kind == StatusKind.Watching || kind == StatusKind.Protecting) {
                WardenTabIcons.ShieldFilled
            } else {
                WardenTabIcons.ShieldOutline
            },
            badgeLabel = badgeLabel,
            actionDescription = orbActionDescription,
            enabled = orbEnabled,
            onClick = onOrbClick,
        )

        Spacer(Modifier.height(16.dp))

        AnimatedContent(
            targetState = model,
            transitionSpec = {
                (fadeIn(enter) togetherWith fadeOut(exit))
                    .using(SizeTransform(clip = false) { _, _ -> sizeSpec })
            },
            label = "statusText",
            // The live region sits on this stable container, not on the title: each state is
            // a new title node, and a screen reader only announces changes to a live region
            // that already exists. The outgoing state is hidden so only the new one is read.
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) { m ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .hiddenWhileExiting(this),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    m.title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = scheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    m.description,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                if (m.missing.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    GlassPanel(
                        shape = RoundedCornerShape(20.dp),
                        hue = EnergyHue.Gold,
                        glow = { 0.35f },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            m.missing.forEach { step ->
                                MissingRow(stringResource(step.labelRes)) { onMissingStep(step) }
                            }
                        }
                    }
                }
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .animateContentSize(sizeSpec),
        ) {
            if (restoreFailed.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                if (restoreFailed == setOf(Protection.HIDDEN_APPS)) {
                    ProblemCallout(
                        text = stringResource(R.string.main_problem_restore_hidden),
                        actionLabel = stringResource(R.string.main_problem_open_rules),
                        onAction = onOpenRules,
                    )
                } else {
                    val openAction = if (restoreFailed.any { it != Protection.ACCESSIBILITY && it != Protection.HIDDEN_APPS }) {
                        Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
                    } else {
                        Settings.ACTION_ACCESSIBILITY_SETTINGS
                    }
                    ProblemCallout(
                        text = stringResource(
                            R.string.main_problem_restore,
                            context.protectionNames(restoreFailed),
                        ),
                        actionLabel = stringResource(R.string.main_problem_open_settings),
                        onAction = { openSettings(context, openAction) },
                    )
                }
            }
            if (failedToDisable.isNotEmpty() && lastRecord != null) {
                Spacer(Modifier.height(16.dp))
                ProblemCallout(
                    text = stringResource(
                        R.string.main_problem_last_session,
                        context.protectionNames(failedToDisable),
                        lastRecord.appLabel,
                    ),
                )
            }
            if (showTestHint && (kind == StatusKind.Off || kind == StatusKind.Watching)) {
                Spacer(Modifier.height(16.dp))
                TestHint(onTest = onTest, onDismiss = onDismissTestHint)
            }
        }

        Spacer(Modifier.height(20.dp))
        StatusActions(
            kind = kind,
            monitorEnabled = config.monitorEnabled,
            onStart = onStart,
            onStop = onStop,
            onPause = onPause,
            onResume = onResume,
        )
    }
}

@Composable
private fun StatusActions(
    kind: StatusKind,
    monitorEnabled: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPause: (PauseLength) -> Unit,
    onResume: () -> Unit,
) {
    val full = Modifier.fillMaxWidth()
    when (kind) {
        StatusKind.SetupIncomplete ->
            // Normally Start is just disabled. If the monitor is already on (a permission was
            // revoked, or the last target removed) the user still needs a way to stop it.
            if (monitorEnabled) {
                StatusOutlinedButton(stringResource(R.string.main_action_stop), full, onClick = onStop)
            } else {
                StatusButton(
                    stringResource(R.string.main_action_start),
                    full,
                    enabled = false,
                    onClick = onStart,
                )
            }
        StatusKind.Off ->
            Column(full, horizontalAlignment = Alignment.CenterHorizontally) {
                StatusButton(stringResource(R.string.main_action_start), full, onClick = onStart)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.main_monitor_battery_note),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        StatusKind.Paused ->
            StatusButton(stringResource(R.string.main_action_resume), full, onClick = onResume)
        StatusKind.Starting ->
            StatusOutlinedButton(stringResource(R.string.main_action_stop), full, onClick = onStop)
        StatusKind.Protecting ->
            if (monitorEnabled) {
                StatusOutlinedButton(stringResource(R.string.main_action_stop), full, onClick = onStop)
            }
        StatusKind.Watching ->
            // Side by side normally; stacked with large text so labels never wrap or clip.
            if (LocalDensity.current.fontScale >= LARGE_FONT_SCALE) {
                Column(full, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PauseButton(full, onPause)
                    StatusOutlinedButton(stringResource(R.string.main_action_stop), full, onClick = onStop)
                }
            } else {
                Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusOutlinedButton(
                        stringResource(R.string.main_action_stop),
                        Modifier.weight(1f),
                        onClick = onStop,
                    )
                    PauseButton(Modifier.weight(1f), onPause)
                }
            }
    }
}
