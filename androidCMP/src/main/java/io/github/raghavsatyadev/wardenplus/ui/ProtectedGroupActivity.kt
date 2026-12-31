package io.github.raghavsatyadev.wardenplus.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import io.github.raghavsatyadev.appkit.energy.EnergyDivider
import io.github.raghavsatyadev.appkit.energy.EnergyHue
import io.github.raghavsatyadev.appkit.energy.EnergyIconButton
import io.github.raghavsatyadev.appkit.energy.GlassPanel
import io.github.raghavsatyadev.appkit.energy.OnEnergy
import io.github.raghavsatyadev.appkit.energy.fill
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.appkit.onboarding.OnboardingIcons
import io.github.raghavsatyadev.wardenplus.ProtectedLaunchActivity
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.loadWatchedApps
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme
import kotlinx.coroutines.launch

private val FolderPanelShape = RoundedCornerShape(28.dp)
private val FolderBadgeShape = RoundedCornerShape(12.dp)
private const val OVERLAY_SCRIM_ALPHA = 0.55f

/**
 * Behind the "Protected apps" group shortcut: a launcher-folder-style overlay over the home
 * screen. A tap goes through [ProtectedLaunchActivity]; this screen never touches settings.
 */
class ProtectedGroupActivity : ComponentActivity() {

    /** Null while loading. */
    private var apps by mutableStateOf<List<AppInfo>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val icons = TargetsIconCache(packageManager)
        val reducedMotion =
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        lifecycleScope.launch { apps = loadWatchedApps(applicationContext) }
        setContent {
            AppTheme {
                CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
                    ProtectedGroupOverlay(
                        apps = apps,
                        icons = icons,
                        onOpen = ::open,
                        onManage = ::manage,
                        onDismissed = ::finish,
                    )
                }
            }
        }
    }

    private fun open(packageName: String) {
        startActivity(
            ProtectedLaunchActivity.shortcutIntent(this, packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        finish()
    }

    private fun manage() {
        startActivity(MainActivity.openIntent(this))
        finish()
    }
}

@Composable
private fun ProtectedGroupOverlay(
    apps: List<AppInfo>?,
    icons: TargetsIconCache,
    onOpen: (String) -> Unit,
    onManage: () -> Unit,
    onDismissed: () -> Unit,
) {
    val visibility = remember { MutableTransitionState(false).apply { targetState = true } }
    var closing by remember { mutableStateOf(false) }
    val dismiss: () -> Unit = remember {
        {
            if (!closing) {
                closing = true
                visibility.targetState = false
            }
        }
    }
    BackHandler(enabled = !closing && visibility.targetState) { dismiss() }
    LaunchedEffect(closing, visibility.isIdle) {
        if (closing && visibility.isIdle) onDismissed()
    }

    val enter = modalTween<Float>()
    val exit = exitTween<Float>()
    val transition = rememberTransition(visibility, label = "protectedGroupOverlay")
    val scrim by transition.animateFloat(
        transitionSpec = { if (targetState) enter else exit },
        label = "protectedGroupScrim",
    ) { shown -> if (shown) OVERLAY_SCRIM_ALPHA else 0f }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = scrim
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .background(Color.Black)
                .pointerInput(Unit) { detectTapGestures { dismiss() } },
        )
        transition.AnimatedVisibility(
            visible = { it },
            enter = fadeIn(enter) + scaleIn(enter, initialScale = MODAL_INITIAL_SCALE),
            exit = fadeOut(exit) + scaleOut(exit, targetScale = MODAL_INITIAL_SCALE),
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 460.dp),
        ) {
            ProtectedGroupPanel(
                apps = apps,
                icons = icons,
                onOpen = onOpen,
                onManage = onManage,
                onClose = dismiss,
                modifier = Modifier.hiddenWhileExiting(this),
            )
        }
    }
}

@Composable
private fun ProtectedGroupPanel(
    apps: List<AppInfo>?,
    icons: TargetsIconCache,
    onOpen: (String) -> Unit,
    onManage: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.widget_group_label)
    val scheme = MaterialTheme.colorScheme
    GlassPanel(
        shape = FolderPanelShape,
        hue = EnergyHue.Emerald,
        glow = { 0.45f },
        modifier = modifier
            .fillMaxWidth()
            .semantics { paneTitle = title },
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 6.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(FolderBadgeShape)
                        .background(Brush.linearGradient(EnergyHue.Emerald.fill())),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = OnboardingIcons.Shield,
                        contentDescription = null,
                        tint = OnEnergy,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (apps != null) {
                        Text(
                            text = pluralStringResource(R.plurals.widget_group_count, apps.size, apps.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                EnergyIconButton(onClick = onManage) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.widget_group_manage),
                        tint = scheme.onSurfaceVariant,
                    )
                }
                EnergyIconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.widget_group_close),
                        tint = scheme.onSurfaceVariant,
                    )
                }
            }
            EnergyDivider()
            // Shrinks to fit (landscape, large text) so the header stays visible.
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    // Loading takes a few milliseconds; a spinner would only flash.
                    apps == null -> Spacer(Modifier.height(96.dp))
                    apps.isEmpty() -> {
                        Text(
                            text = stringResource(R.string.widget_group_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                        TonalButton(
                            label = stringResource(R.string.widget_group_manage),
                            modifier = SetupButtonModifier.fillMaxWidth(),
                            onClick = onManage,
                        )
                    }
                    else -> AppTileGrid(apps, { it.packageName }) { app, tileModifier ->
                        AppTile(
                            packageName = app.packageName,
                            label = app.label,
                            icons = icons,
                            onClick = { onOpen(app.packageName) },
                            modifier = tileModifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProtectedGroupSample() {
    val packageManager = LocalContext.current.packageManager
    val icons = remember(packageManager) { TargetsIconCache(packageManager) }
    Box(Modifier.padding(20.dp)) {
        ProtectedGroupPanel(
            apps = listOf("Bank", "Pay", "Wallet", "Trading", "UPI", "Cards").map { AppInfo("sample.$it", it) },
            icons = icons,
            onOpen = {},
            onManage = {},
            onClose = {},
        )
    }
}

@Preview(name = "Protected apps dark", widthDp = 360)
@Composable
private fun ProtectedGroupDarkPreview() {
    WardenPlusTheme(AppThemeMode.DARK) { ProtectedGroupSample() }
}

@Preview(name = "Protected apps light", widthDp = 360)
@Composable
private fun ProtectedGroupLightPreview() {
    WardenPlusTheme(AppThemeMode.LIGHT) { ProtectedGroupSample() }
}
