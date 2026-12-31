package io.github.raghavsatyadev.wardenplus.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme

internal val TileCornerRadius = 18.dp
private val TileShape = RoundedCornerShape(TileCornerRadius)
private val TileIconContainerShape = RoundedCornerShape(14.dp)
private val TileIconContainer = 52.dp
private val TileIcon = 42.dp
private val TileGap = 8.dp
private val TileMinHeight = 104.dp
private val WideGridWidth = 400.dp

/** 3 columns on phones, 4 where there is room; 2 at very large text so names stay readable. */
private fun tileColumns(width: Dp, fontScale: Float): Int = when {
    fontScale >= 1.5f -> 2
    width >= WideGridWidth -> 4
    else -> 3
}

/**
 * Uniform grid of app tiles. Not lazy: it lives inside screens and dialogs that already scroll.
 * Tiles in a row share the tallest one's height.
 */
@Composable
internal fun <T> AppTileGrid(
    items: List<T>,
    itemId: (T) -> String,
    modifier: Modifier = Modifier,
    tile: @Composable (item: T, modifier: Modifier) -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = tileColumns(maxWidth, fontScale)
        Column(verticalArrangement = Arrangement.spacedBy(TileGap)) {
            items.chunked(columns).forEach { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(TileGap),
                ) {
                    row.forEach { item ->
                        key(itemId(item)) {
                            tile(item, Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** One app: its icon in a soft container over a centered name of up to two lines. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppTile(
    packageName: String,
    label: String,
    icons: TargetsIconCache,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    cornerAction: (@Composable BoxScope.() -> Unit)? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    // Lighter than the card or dialog it sits on, in both themes, so the tile reads as raised.
    val scheme = MaterialTheme.colorScheme
    val tileColor = if (scheme.surface.luminance() < 0.5f) scheme.surfaceBright else scheme.surfaceContainerLowest
    Surface(
        shape = TileShape,
        color = tileColor,
        modifier = modifier
            .pressScale(interactionSource)
            .heightIn(min = TileMinHeight),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(TileShape)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
        ) {
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(start = 6.dp, end = 6.dp, top = 14.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(shape = TileIconContainerShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Box(Modifier.size(TileIconContainer), contentAlignment = Alignment.Center) {
                        AppIcon(icons, packageName, label, TileIcon)
                    }
                }
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (cornerAction != null) {
                cornerAction()
            }
        }
    }
}

@Composable
private fun AppTileGridSample() {
    val packageManager = LocalContext.current.packageManager
    val icons = remember(packageManager) { TargetsIconCache(packageManager) }
    val apps = listOf("Bank", "Pay", "Work Profile Authenticator", "Wallet", "Trading")
        .map { AppInfo("sample.$it", it) }
    SectionCard("Apps to watch") {
        AppTileGrid(apps, { it.packageName }) { app, modifier ->
            AppTile(
                app.packageName,
                app.label,
                icons,
                onClick = {},
                modifier = modifier,
                cornerAction = {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 2.dp)
                            .size(16.dp),
                    )
                },
            )
        }
    }
}

@Preview(name = "App tiles dark", widthDp = 360)
@Composable
private fun AppTileGridDarkPreview() {
    WardenPlusTheme(AppThemeMode.DARK) { AppTileGridSample() }
}

@Preview(name = "App tiles light", widthDp = 360)
@Composable
private fun AppTileGridLightPreview() {
    WardenPlusTheme(AppThemeMode.LIGHT) { AppTileGridSample() }
}
