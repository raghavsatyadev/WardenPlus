package io.github.raghavsatyadev.wardenplus.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.raghavsatyadev.appkit.energy.EnergyBadge
import io.github.raghavsatyadev.appkit.energy.EnergyHue
import io.github.raghavsatyadev.appkit.energy.OnEnergy
import io.github.raghavsatyadev.appkit.energy.fill
import io.github.raghavsatyadev.appkit.energy.isDarkEnergy
import io.github.raghavsatyadev.appkit.motion.AppMotion
import io.github.raghavsatyadev.appkit.motion.animationsEnabled
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme

internal enum class OrbVisualState { SetupIncomplete, Off, Paused, Starting, Active }

/**
 * VPN-style centerpiece monitor orb with layered Canvas sonar ripples, rotating orbital sweep arc,
 * subtle inner specular highlight, and spring press physics.
 */
@Composable
internal fun MonitorHeroOrb(
    visualState: OrbVisualState,
    badgeLabel: String,
    actionDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** True only while a protected session has debugging switched off; drives the shield lock. */
    sessionActive: Boolean = false,
    openGlyph: ImageVector = WardenTabIcons.ShieldOutline,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkEnergy
    val isActive = visualState == OrbVisualState.Active || visualState == OrbVisualState.Starting
    val isPaused = visualState == OrbVisualState.Paused
    val orbHue = when (visualState) {
        OrbVisualState.Active, OrbVisualState.Starting -> EnergyHue.Emerald
        OrbVisualState.Paused -> EnergyHue.Gold
        OrbVisualState.Off -> EnergyHue.Emerald
        OrbVisualState.SetupIncomplete -> EnergyHue.Cobalt
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motionOn = animationsEnabled()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled && motionOn) 0.93f else 1f,
        animationSpec = AppMotion.spatial(fast = true),
        label = "orbPressScale",
    )
    val lock = rememberShieldLock(sessionActive)

    val coreBg by animateColorAsState(
        targetValue = when (visualState) {
            OrbVisualState.Active, OrbVisualState.Starting -> EnergyHue.Emerald.core
            OrbVisualState.Paused -> EnergyHue.Gold.core
            OrbVisualState.Off -> scheme.surfaceContainerHigh
            OrbVisualState.SetupIncomplete -> scheme.surfaceContainerLow
        },
        animationSpec = AppMotion.effects(),
        label = "orbCoreBg",
    )
    val coreFg by animateColorAsState(
        targetValue = when (visualState) {
            OrbVisualState.Active, OrbVisualState.Starting -> OnEnergy
            OrbVisualState.Paused -> OnEnergy
            OrbVisualState.Off -> if (dark) EnergyHue.Emerald.darkInk else EnergyHue.Emerald.ink
            OrbVisualState.SetupIncomplete -> scheme.onSurfaceVariant
        },
        animationSpec = AppMotion.effects(),
        label = "orbCoreFg",
    )
    val accentRing by animateColorAsState(
        targetValue = when (visualState) {
            OrbVisualState.Active, OrbVisualState.Starting -> EnergyHue.Emerald.high
            OrbVisualState.Paused -> EnergyHue.Gold.high
            OrbVisualState.Off -> EnergyHue.Emerald.core.copy(alpha = 0.55f)
            OrbVisualState.SetupIncomplete -> EnergyHue.Cobalt.core.copy(alpha = 0.45f)
        },
        animationSpec = AppMotion.effects(),
        label = "orbAccentRing",
    )

    // Idle states draw still rings, so nothing ticks for them.
    val infinite =
        if (motionOn && (isActive || isPaused)) rememberInfiniteTransition(label = "orbAmbient") else null
    val wave1 by if (infinite != null && isActive) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "orbWave1",
        )
    } else {
        remember { mutableFloatStateOf(0.35f) }
    }
    val sweepAngle by if (infinite != null && isActive) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "orbSweep",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }
    val breath by if (infinite != null) {
        infinite.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "orbBreath",
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(228.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val coreRadius = 68.dp.toPx()
                val maxRadius = size.minDimension / 2f - 4.dp.toPx()

                if (isActive) {
                    // Soft ambient radial glow behind the active orb.
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentRing.copy(alpha = 0.28f),
                                accentRing.copy(alpha = 0.08f),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = maxRadius * breath,
                        ),
                        radius = maxRadius * breath,
                        center = center,
                    )

                    // Two staggered sonar waves expanding from the orb edge.
                    val wave2 = (wave1 + 0.5f) % 1f
                    listOf(wave1, wave2).forEach { t ->
                        val eased = 1f - (1f - t) * (1f - t)
                        val r = coreRadius + (maxRadius - coreRadius) * eased
                        val alpha = (1f - t) * (1f - t) * 0.42f
                        drawCircle(
                            color = accentRing.copy(alpha = alpha),
                            radius = r,
                            center = center,
                            style = Stroke(width = (2.2.dp.toPx() * (1f - 0.5f * t))),
                        )
                    }

                    // Precision orbital sweep arc hugging the orb perimeter.
                    val orbitRadius = coreRadius + 10.dp.toPx()
                    val arcSize = Size(orbitRadius * 2f, orbitRadius * 2f)
                    val topLeft = Offset(center.x - orbitRadius, center.y - orbitRadius)
                    drawCircle(
                        color = accentRing.copy(alpha = 0.16f),
                        radius = orbitRadius,
                        center = center,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                    rotate(degrees = sweepAngle, pivot = center) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                0.0f to Color.Transparent,
                                0.55f to accentRing.copy(alpha = 0.22f),
                                0.92f to accentRing.copy(alpha = 0.95f),
                                1.0f to Color.Transparent,
                                center = center,
                            ),
                            startAngle = 0f,
                            sweepAngle = 320f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                } else if (isPaused) {
                    val ringRadius = (coreRadius + 14.dp.toPx()) * breath
                    drawCircle(
                        color = accentRing.copy(alpha = 0.26f),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = 2.5.dp.toPx()),
                    )
                    drawCircle(
                        color = accentRing.copy(alpha = 0.10f),
                        radius = coreRadius + 28.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                } else {
                    // Calm concentric guide rings inviting a tap.
                    drawCircle(
                        color = accentRing.copy(alpha = 0.22f),
                        radius = coreRadius + 12.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                    drawCircle(
                        color = accentRing.copy(alpha = 0.10f),
                        radius = coreRadius + 28.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }

                // Lock ring: hugs the core as the shield closes, loosens and fades as it opens.
                val lockP = lock.value
                if (lockP > 0.01f) {
                    drawCircle(
                        color = accentRing.copy(alpha = 0.9f * lockP),
                        radius = coreRadius + (10.dp.toPx() - 7.dp.toPx() * lockP),
                        center = center,
                        style = Stroke(width = 1.dp.toPx() + 2.5.dp.toPx() * lockP),
                    )
                }
            }

            // Interactive volumetric Borealis orb core with specular rim and spring press.
            val orbShape = CircleShape
            val coreBrush = when {
                isActive -> Brush.linearGradient(EnergyHue.Emerald.fill())
                isPaused -> Brush.linearGradient(EnergyHue.Gold.fill())
                else -> Brush.verticalGradient(
                    listOf(
                        coreBg,
                        if (dark) Color(0xFF0E1216) else Color(0xFFF0F4F8),
                    ),
                )
            }
            Box(
                modifier = Modifier
                    .size(136.dp)
                    .graphicsLayer {
                        val squeeze = shieldSqueeze(lock.value)
                        scaleX = pressScale * squeeze
                        scaleY = pressScale * squeeze
                    }
                    .shadow(
                        elevation = if (isActive) 18.dp else 6.dp,
                        shape = orbShape,
                        ambientColor = accentRing,
                        spotColor = accentRing,
                    )
                    .clip(orbShape)
                    .background(coreBrush)
                    .border(
                        width = 1.5.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isActive) 0.44f else 0.24f),
                                accentRing.copy(alpha = if (isActive) 0.20f else 0.32f),
                            ),
                        ),
                        shape = orbShape,
                    )
                    .semantics { contentDescription = actionDescription }
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        interactionSource = interaction,
                        indication = ripple(bounded = true),
                        onClick = onClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                ShieldLockGlyph(lock = lock, tint = coreFg, openGlyph = openGlyph)
            }
        }

        Spacer(Modifier.height(6.dp))

        // Compact Borealis pill status badge beneath the orb.
        EnergyBadge(
            hue = orbHue,
            filled = isActive,
            shape = CircleShape,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusDot(active = isActive, description = null)
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.8.sp),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Preview(name = "Monitor orb active dark", showBackground = true)
@Composable
private fun MonitorHeroOrbActiveDarkPreview() {
    WardenPlusTheme(AppThemeMode.DARK) {
        Surface {
            MonitorHeroOrb(
                visualState = OrbVisualState.Active,
                sessionActive = true,
                badgeLabel = "PROTECTION ACTIVE",
                actionDescription = "Tap shield to stop protection",
                enabled = true,
                onClick = {},
                modifier = Modifier.padding(24.dp),
            )
        }
    }
}

@Preview(name = "Monitor orb ready light", showBackground = true)
@Composable
private fun MonitorHeroOrbReadyLightPreview() {
    WardenPlusTheme(AppThemeMode.LIGHT) {
        Surface {
            MonitorHeroOrb(
                visualState = OrbVisualState.Off,
                badgeLabel = "READY",
                actionDescription = "Tap shield to start protection",
                enabled = true,
                onClick = {},
                modifier = Modifier.padding(24.dp),
            )
        }
    }
}
