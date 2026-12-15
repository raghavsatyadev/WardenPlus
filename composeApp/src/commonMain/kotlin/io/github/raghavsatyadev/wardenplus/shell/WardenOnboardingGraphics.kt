package io.github.raghavsatyadev.wardenplus.shell

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.raghavsatyadev.appkit.motion.animationsEnabled
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Custom animated Canvas visual for WardenPlus onboarding: a layered protection shield surrounded
 * by pulsing radar rings and orbiting guard nodes representing Developer options, USB/Wireless ADB,
 * and Accessibility protection. Respects reduced-motion settings.
 */
@Composable
fun WardenShieldRadarGraphic(
  modifier: Modifier = Modifier,
  primaryColor: Color = MaterialTheme.colorScheme.primary,
  tertiaryColor: Color = MaterialTheme.colorScheme.tertiary,
  surfaceTone: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
  val animate = animationsEnabled()
  val phase =
    if (animate) {
      val transition = rememberInfiniteTransition(label = "wardenRadar")
      val v by
        transition.animateFloat(
          initialValue = 0f,
          targetValue = 1f,
          animationSpec =
            infiniteRepeatable(
              animation = tween(durationMillis = 3600, easing = LinearEasing),
              repeatMode = RepeatMode.Restart,
            ),
          label = "radarPhase",
        )
      v
    } else {
      0.35f
    }

  Canvas(modifier = modifier) {
    val minDim = min(size.width, size.height)
    val cx = size.width / 2f
    val cy = size.height / 2f
    val maxR = minDim * 0.44f

    // Expanding radar rings
    for (i in 0..2) {
      val ringPhase = (phase + i / 3f) % 1f
      val r = minDim * 0.18f + (maxR - minDim * 0.14f) * ringPhase
      val alpha = (1f - ringPhase) * 0.34f
      drawCircle(
        color = primaryColor.copy(alpha = alpha),
        radius = r,
        center = Offset(cx, cy),
        style = Stroke(width = 2.dp.toPx()),
      )
    }

    // Soft radial aura behind the shield
    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(primaryColor.copy(alpha = 0.24f), Color.Transparent),
          center = Offset(cx, cy),
          radius = maxR,
        ),
      radius = maxR,
      center = Offset(cx, cy),
    )

    // Orbiting protection nodes (Dev options, USB/Wireless ADB, Accessibility)
    val orbitR = minDim * 0.36f
    for (n in 0..2) {
      val angle = (phase * 2.0 * PI) + (n * 2.0 * PI / 3.0)
      val nx = cx + (orbitR * cos(angle)).toFloat()
      val ny = cy + (orbitR * sin(angle)).toFloat()
      val nodeColor = if (n == 1) tertiaryColor else primaryColor
      drawCircle(color = surfaceTone, radius = 9.dp.toPx(), center = Offset(nx, ny))
      drawCircle(
        color = nodeColor,
        radius = 5.dp.toPx(),
        center = Offset(nx, ny),
      )
    }

    // Center shield silhouette
    val sw = minDim * 0.38f
    val sh = minDim * 0.45f
    val shield =
      Path().apply {
        moveTo(cx, cy - sh * 0.50f)
        lineTo(cx + sw * 0.48f, cy - sh * 0.26f)
        lineTo(cx + sw * 0.42f, cy + sh * 0.14f)
        quadraticTo(cx + sw * 0.26f, cy + sh * 0.40f, cx, cy + sh * 0.52f)
        quadraticTo(cx - sw * 0.26f, cy + sh * 0.40f, cx - sw * 0.42f, cy + sh * 0.14f)
        lineTo(cx - sw * 0.48f, cy - sh * 0.26f)
        close()
      }
    drawPath(
      path = shield,
      brush =
        Brush.verticalGradient(
          colors = listOf(primaryColor.copy(alpha = 0.28f), tertiaryColor.copy(alpha = 0.18f)),
          startY = cy - sh * 0.5f,
          endY = cy + sh * 0.5f,
        ),
    )
    drawPath(
      path = shield,
      color = primaryColor,
      style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )

    // Checkmark inside the shield
    val check =
      Path().apply {
        moveTo(cx - sw * 0.16f, cy + sh * 0.01f)
        lineTo(cx - sw * 0.03f, cy + sh * 0.14f)
        lineTo(cx + sw * 0.20f, cy - sh * 0.11f)
      }
    drawPath(
      path = check,
      color = tertiaryColor,
      style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
  }
}

/**
 * Animated lifecycle storyboard visual showing how WardenPlus reacts to a protected app opening:
 * left node (watched app opens) -> traveling pulse -> center shield locks sensitive settings ->
 * right node (settings automatically restored when leaving).
 */
@Composable
fun WardenLifecycleGraphic(
  modifier: Modifier = Modifier,
  primaryColor: Color = MaterialTheme.colorScheme.primary,
  tertiaryColor: Color = MaterialTheme.colorScheme.tertiary,
  outlineColor: Color = MaterialTheme.colorScheme.outlineVariant,
) {
  val animate = animationsEnabled()
  val phase =
    if (animate) {
      val transition = rememberInfiniteTransition(label = "wardenLifecycle")
      val v by
        transition.animateFloat(
          initialValue = 0f,
          targetValue = 1f,
          animationSpec =
            infiniteRepeatable(
              animation = tween(durationMillis = 3200, easing = LinearEasing),
              repeatMode = RepeatMode.Restart,
            ),
          label = "lifecyclePhase",
        )
      v
    } else {
      0.5f
    }

  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val cy = h * 0.50f
    val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

    val leftX = w * 0.18f
    val midX = w * 0.50f
    val rightX = w * 0.82f

    // Connecting rails
    drawLine(
      color = outlineColor,
      start = Offset(leftX + w * 0.08f, cy),
      end = Offset(midX - w * 0.10f, cy),
      strokeWidth = 2.dp.toPx(),
      cap = StrokeCap.Round,
    )
    drawLine(
      color = outlineColor,
      start = Offset(midX + w * 0.10f, cy),
      end = Offset(rightX - w * 0.08f, cy),
      strokeWidth = 2.dp.toPx(),
      cap = StrokeCap.Round,
    )

    // Traveling state signal
    val signalX = leftX + (rightX - leftX) * phase
    val signalColor = if (phase < 0.55f) primaryColor else tertiaryColor
    drawCircle(color = signalColor.copy(alpha = 0.25f), radius = 10.dp.toPx(), center = Offset(signalX, cy))
    drawCircle(color = signalColor, radius = 4.5.dp.toPx(), center = Offset(signalX, cy))

    // Left: Protected app card
    val cardW = w * 0.16f
    val cardH = h * 0.34f
    drawRoundRect(
      color = primaryColor.copy(alpha = 0.14f),
      topLeft = Offset(leftX - cardW / 2f, cy - cardH / 2f),
      size = Size(cardW, cardH),
      cornerRadius = CornerRadius(10.dp.toPx()),
    )
    drawRoundRect(
      color = primaryColor.copy(alpha = 0.7f),
      topLeft = Offset(leftX - cardW / 2f, cy - cardH / 2f),
      size = Size(cardW, cardH),
      cornerRadius = CornerRadius(10.dp.toPx()),
      style = stroke,
    )

    // Center: Active shield ring
    val shieldR = min(w, h) * 0.18f
    val activeGlow = if (phase in 0.30f..0.70f) 0.30f else 0.12f
    drawCircle(color = primaryColor.copy(alpha = activeGlow), radius = shieldR * 1.35f, center = Offset(midX, cy))
    drawCircle(color = primaryColor.copy(alpha = 0.20f), radius = shieldR, center = Offset(midX, cy))
    drawCircle(color = primaryColor, radius = shieldR, center = Offset(midX, cy), style = stroke)

    // Mini lock bars inside center ring
    val barW = shieldR * 0.85f
    for (row in -1..1) {
      val y = cy + row * (shieldR * 0.34f)
      drawLine(
        color = if (row == 0) tertiaryColor else primaryColor,
        start = Offset(midX - barW / 2f, y),
        end = Offset(midX + barW / 2f, y),
        strokeWidth = 2.5.dp.toPx(),
        cap = StrokeCap.Round,
      )
    }

    // Right: Restored check badge
    val restoreR = min(w, h) * 0.13f
    drawCircle(color = tertiaryColor.copy(alpha = 0.18f), radius = restoreR, center = Offset(rightX, cy))
    drawCircle(color = tertiaryColor, radius = restoreR, center = Offset(rightX, cy), style = stroke)
    val check =
      Path().apply {
        moveTo(rightX - restoreR * 0.38f, cy)
        lineTo(rightX - restoreR * 0.08f, cy + restoreR * 0.30f)
        lineTo(rightX + restoreR * 0.40f, cy - restoreR * 0.26f)
      }
    drawPath(path = check, color = tertiaryColor, style = stroke)
  }
}

@Preview
@Composable
private fun WardenShieldRadarDarkPreview() {
  WardenPlusTheme(AppThemeMode.DARK) {
    Surface {
      Box(Modifier.size(220.dp).padding(16.dp)) {
        WardenShieldRadarGraphic(Modifier.fillMaxSize())
      }
    }
  }
}

@Preview
@Composable
private fun WardenLifecycleLightPreview() {
  WardenPlusTheme(AppThemeMode.LIGHT) {
    Surface {
      Box(Modifier.size(260.dp, 160.dp).padding(16.dp)) {
        WardenLifecycleGraphic(Modifier.fillMaxSize())
      }
    }
  }
}
