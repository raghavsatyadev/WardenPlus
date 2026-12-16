package io.github.raghavsatyadev.wardenplus.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Cohesive Material-style outline (unselected) and filled (selected) 24dp vector icons for the
 * 4-tab [io.github.raghavsatyadev.appkit.components.FloatingTabBar] and the VPN-style hero orb.
 */
internal object WardenTabIcons {

    val ShieldOutline: ImageVector by lazy {
        icon("WardenShieldOutline") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 2.5f)
                lineTo(4.5f, 5.8f)
                verticalLineTo(11.3f)
                curveTo(4.5f, 16.3f, 7.7f, 20.6f, 12f, 21.8f)
                curveTo(16.3f, 20.6f, 19.5f, 16.3f, 19.5f, 11.3f)
                verticalLineTo(5.8f)
                close()
            }
        }
    }

    val ShieldFilled: ImageVector by lazy {
        icon("WardenShieldFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 2.2f)
                lineTo(4.2f, 5.6f)
                verticalLineTo(11.3f)
                curveTo(4.2f, 16.5f, 7.5f, 20.9f, 12f, 22.1f)
                curveTo(16.5f, 20.9f, 19.8f, 16.5f, 19.8f, 11.3f)
                verticalLineTo(5.6f)
                close()
            }
        }
    }

    val ShieldCheckFilled: ImageVector by lazy {
        icon("WardenShieldCheckFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 2.2f)
                lineTo(4.2f, 5.6f)
                verticalLineTo(11.3f)
                curveTo(4.2f, 16.5f, 7.5f, 20.9f, 12f, 22.1f)
                curveTo(16.5f, 20.9f, 19.8f, 16.5f, 19.8f, 11.3f)
                verticalLineTo(5.6f)
                close()
                moveTo(10.6f, 15.8f)
                lineTo(7.4f, 12.6f)
                lineTo(8.8f, 11.2f)
                lineTo(10.6f, 13.0f)
                lineTo(15.2f, 8.4f)
                lineTo(16.6f, 9.8f)
                close()
            }
        }
    }

    val AppsOutline: ImageVector by lazy {
        icon("WardenAppsOutline") {
            val s = SolidColor(Color.Black)
            roundedRectOutline(s, 3.8f, 3.8f, 7f, 7f)
            roundedRectOutline(s, 13.2f, 3.8f, 7f, 7f)
            roundedRectOutline(s, 3.8f, 13.2f, 7f, 7f)
            roundedRectOutline(s, 13.2f, 13.2f, 7f, 7f)
        }
    }

    val AppsFilled: ImageVector by lazy {
        icon("WardenAppsFilled") {
            val f = SolidColor(Color.Black)
            roundedRectFilled(f, 3.5f, 3.5f, 7.4f, 7.4f)
            roundedRectFilled(f, 13.1f, 3.5f, 7.4f, 7.4f)
            roundedRectFilled(f, 3.5f, 13.1f, 7.4f, 7.4f)
            roundedRectFilled(f, 13.1f, 13.1f, 7.4f, 7.4f)
        }
    }

    val RulesOutline: ImageVector by lazy {
        icon("WardenRulesOutline") {
            val s = SolidColor(Color.Black)
            path(stroke = s, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 7f); lineTo(14f, 7f)
                moveTo(18f, 7f); lineTo(20f, 7f)
                moveTo(4f, 12f); lineTo(7f, 12f)
                moveTo(11f, 12f); lineTo(20f, 12f)
                moveTo(4f, 17f); lineTo(13f, 17f)
                moveTo(17f, 17f); lineTo(20f, 17f)
            }
            circleOutline(s, 16f, 7f, 2f)
            circleOutline(s, 9f, 12f, 2f)
            circleOutline(s, 15f, 17f, 2f)
        }
    }

    val RulesFilled: ImageVector by lazy {
        icon("WardenRulesFilled") {
            val s = SolidColor(Color.Black)
            path(stroke = s, strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 7f); lineTo(20f, 7f)
                moveTo(4f, 12f); lineTo(20f, 12f)
                moveTo(4f, 17f); lineTo(20f, 17f)
            }
            circleFilled(s, 16f, 7f, 2.6f)
            circleFilled(s, 9f, 12f, 2.6f)
            circleFilled(s, 15f, 17f, 2.6f)
        }
    }

    val ActivityOutline: ImageVector by lazy {
        icon("WardenActivityOutline") {
            val s = SolidColor(Color.Black)
            circleOutline(s, 12f, 12f, 8.6f)
            path(
                stroke = s,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 7.5f)
                lineTo(12f, 12.2f)
                lineTo(15.2f, 14.2f)
            }
        }
    }

    val ActivityFilled: ImageVector by lazy {
        icon("WardenActivityFilled") {
            path(fill = SolidColor(Color.Black)) {
                // Outer circle
                moveTo(12f, 2.8f)
                arcToRelative(9.2f, 9.2f, 0f, true, false, 0f, 18.4f)
                arcToRelative(9.2f, 9.2f, 0f, true, false, 0f, -18.4f)
                close()
                // Clock hands cutout
                moveTo(15.7f, 15.1f)
                lineTo(11.1f, 12.6f)
                verticalLineTo(7.2f)
                horizontalLineTo(12.9f)
                verticalLineTo(11.6f)
                lineTo(16.6f, 13.6f)
                close()
            }
        }
    }

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()

    private fun ImageVector.Builder.roundedRectOutline(
        stroke: SolidColor,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
    ) {
        val r = 1.8f
        path(stroke = stroke, strokeLineWidth = 1.9f, strokeLineJoin = StrokeJoin.Round) {
            moveTo(x + r, y)
            lineTo(x + w - r, y)
            quadTo(x + w, y, x + w, y + r)
            lineTo(x + w, y + h - r)
            quadTo(x + w, y + h, x + w - r, y + h)
            lineTo(x + r, y + h)
            quadTo(x, y + h, x, y + h - r)
            lineTo(x, y + r)
            quadTo(x, y, x + r, y)
            close()
        }
    }

    private fun ImageVector.Builder.roundedRectFilled(
        fill: SolidColor,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
    ) {
        val r = 2f
        path(fill = fill) {
            moveTo(x + r, y)
            lineTo(x + w - r, y)
            quadTo(x + w, y, x + w, y + r)
            lineTo(x + w, y + h - r)
            quadTo(x + w, y + h, x + w - r, y + h)
            lineTo(x + r, y + h)
            quadTo(x, y + h, x, y + h - r)
            lineTo(x, y + r)
            quadTo(x, y, x + r, y)
            close()
        }
    }

    private fun ImageVector.Builder.circleOutline(
        stroke: SolidColor,
        cx: Float,
        cy: Float,
        r: Float,
    ) {
        path(stroke = stroke, strokeLineWidth = 1.9f) {
            moveTo(cx - r, cy)
            arcToRelative(r, r, 0f, true, false, r * 2f, 0f)
            arcToRelative(r, r, 0f, true, false, -r * 2f, 0f)
            close()
        }
    }

    private fun ImageVector.Builder.circleFilled(
        fill: SolidColor,
        cx: Float,
        cy: Float,
        r: Float,
    ) {
        path(fill = fill) {
            moveTo(cx - r, cy)
            arcToRelative(r, r, 0f, true, false, r * 2f, 0f)
            arcToRelative(r, r, 0f, true, false, -r * 2f, 0f)
            close()
        }
    }
}
