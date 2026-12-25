package io.github.raghavsatyadev.wardenplus.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.raghavsatyadev.wardenplus.PauseLength
import io.github.raghavsatyadev.wardenplus.R

/** Text scale at which side-by-side buttons stop fitting on a narrow phone. */
internal const val LARGE_FONT_SCALE = 1.3f

/** "Pause" opens a short menu of lengths, anchored to the button. */
@Composable
internal fun PauseButton(modifier: Modifier, onPause: (PauseLength) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        StatusButton(stringResource(R.string.main_action_pause), Modifier.fillMaxWidth()) {
            open = true
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf(
                PauseLength.MINUTES_15 to R.string.main_pause_15_min,
                PauseLength.HOUR to R.string.main_pause_1_hour,
                PauseLength.UNTIL_SCREEN_OFF to R.string.main_pause_screen_off,
            ).forEach { (length, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = {
                        open = false
                        onPause(length)
                    },
                )
            }
        }
    }
}

/** One-time nudge to run the self-test, so the user sees it work before they need it. */
@Composable
internal fun TestHint(onTest: () -> Unit, onDismiss: () -> Unit) {
    // A tonal container, not a faint tint of the content colour: it reads the same in light and dark.
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 8.dp, bottom = 8.dp)) {
            Text(stringResource(R.string.main_test_hint), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.align(Alignment.End)) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.main_test_hint_dismiss)) }
                TextButton(onClick = onTest) { Text(stringResource(R.string.main_test_hint_run)) }
            }
        }
    }
}

@Composable
internal fun StatusButton(
    label: String,
    modifier: Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = source,
        modifier = modifier.pressScale(source),
    ) { Text(label) }
}

@Composable
internal fun StatusOutlinedButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        interactionSource = source,
        modifier = modifier.pressScale(source),
    ) { Text(label) }
}

/** A tappable "still to do" line that takes the user to the fix. */
@Composable
internal fun MissingRow(text: String, onClick: () -> Unit) {
    // Pressed like the card's buttons: everything tappable here answers the same way.
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(source, pressedScale = 0.98f)
            .clip(RoundedCornerShape(8.dp))
            .clickable(interactionSource = source, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(LocalContentColor.current),
        )
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        // Decorative: the row is a button, and its text says where it goes.
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
internal fun ProblemCallout(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val onError = MaterialTheme.colorScheme.onErrorContainer
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = onError,
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                // Decorative: the text beside it says everything.
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    modifier = Modifier.align(Alignment.End),
                    colors = ButtonDefaults.textButtonColors(contentColor = onError),
                ) { Text(actionLabel) }
            }
        }
    }
}

internal fun openSettings(context: Context, action: String) {
    try {
        context.startActivity(Intent(action))
    } catch (_: ActivityNotFoundException) {
        // Some OEM builds hide this screen; nothing useful to do.
    } catch (_: SecurityException) {
    }
}

/**
 * The card and its color fade. Kept out of [StatusCard]: animated colors read there re-ran all of
 * it (state, strings, the model) on every frame of the fade, about a dozen times per change.
 */
@Composable
internal fun StatusSurface(
    containerTarget: Color,
    contentTarget: Color,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val container by animateColorAsState(containerTarget, colorSpec(), label = "statusContainer")
    val contentColor by animateColorAsState(contentTarget, colorSpec(), label = "statusContent")
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = contentColor),
        content = content,
    )
}
