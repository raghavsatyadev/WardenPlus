package io.github.raghavsatyadev.wardenplus.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.raghavsatyadev.appkit.motion.AppMotion
import io.github.raghavsatyadev.appkit.motion.animationsEnabled
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

private const val RESUME_SNAP_WINDOW_MS = 500L

/**
 * Shield lock progress: 0 = open (debugging on), 1 = closed (a protected session has switched
 * debugging off). Spatial spring so the lock catches with a little give. Snaps when the device or
 * the app has motion reduced, and snaps to the first state after resume so returning from a
 * protected app does not replay a stale lock transition.
 */
@Composable
internal fun rememberShieldLock(sessionActive: Boolean): State<Float> {
    val motionOn = animationsEnabled()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val animatable = remember { Animatable(if (sessionActive) 1f else 0f) }
    var snapNext by remember { mutableStateOf(false) }
    var resumeCount by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> snapNext = true
                Lifecycle.Event.ON_RESUME -> {
                    snapNext = true
                    resumeCount++
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(resumeCount) {
        if (resumeCount > 0) {
            delay(RESUME_SNAP_WINDOW_MS)
            snapNext = false
        }
    }

    LaunchedEffect(sessionActive, motionOn) {
        val target = if (sessionActive) 1f else 0f
        if (!motionOn || snapNext) {
            animatable.snapTo(target)
            snapNext = false
        } else {
            animatable.animateTo(target, AppMotion.spatial())
        }
    }

    return animatable.asState()
}

/**
 * Core squeeze while the lock turns: the core dips to 94% at the midpoint and settles at 100% on
 * both close and open, so the shield reads as tightening rather than as a plain icon swap.
 */
internal fun shieldSqueeze(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return 1f - 0.06f * sin(PI.toFloat() * p)
}

/**
 * Open outline cross-fades into the filled check shield. The open outline shrinks away as the
 * filled one settles in. Both read [lock] inside the draw phase, so nothing recomposes per frame.
 */
@Composable
internal fun ShieldLockGlyph(
    lock: State<Float>,
    tint: Color,
    modifier: Modifier = Modifier,
    openGlyph: ImageVector = WardenTabIcons.ShieldOutline,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Icon(
            imageVector = openGlyph,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(54.dp)
                .graphicsLayer {
                    val p = lock.value.coerceIn(0f, 1f)
                    alpha = 1f - p
                    scaleX = 1f - 0.12f * p
                    scaleY = 1f - 0.12f * p
                },
        )
        Icon(
            imageVector = WardenTabIcons.ShieldCheckFilled,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(54.dp)
                .graphicsLayer {
                    val p = lock.value.coerceIn(0f, 1f)
                    alpha = p
                    scaleX = 0.88f + 0.12f * p
                    scaleY = 0.88f + 0.12f * p
                },
        )
    }
}

@Preview(name = "Shield lock closed dark", showBackground = true)
@Composable
private fun ShieldLockClosedDarkPreview() {
    WardenPlusTheme(AppThemeMode.DARK) {
        val lock = remember { mutableFloatStateOf(1f) }
        Box(
            modifier = Modifier
                .padding(24.dp)
                .size(136.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            ShieldLockGlyph(lock = lock, tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

@Preview(name = "Shield lock open light", showBackground = true)
@Composable
private fun ShieldLockOpenLightPreview() {
    WardenPlusTheme(AppThemeMode.LIGHT) {
        val lock = remember { mutableFloatStateOf(0f) }
        Box(
            modifier = Modifier
                .padding(24.dp)
                .size(136.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            ShieldLockGlyph(lock = lock, tint = MaterialTheme.colorScheme.primary)
        }
    }
}
