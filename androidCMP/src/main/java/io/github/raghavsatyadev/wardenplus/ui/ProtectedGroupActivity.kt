package io.github.raghavsatyadev.wardenplus.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.wardenplus.ProtectedLaunchActivity
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.loadWatchedApps
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme
import kotlinx.coroutines.launch

/**
 * Behind the "Protected apps" group shortcut: the watched apps in a dialog over the home screen.
 * A tap goes through [ProtectedLaunchActivity]; this screen never touches settings.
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
                    DialogHost {
                        AnimatedDialog(onDismissRequest = ::finish) { dismiss ->
                            ProtectedGroupContent(
                                apps = apps,
                                icons = icons,
                                onOpen = ::open,
                                onManage = ::manage,
                                onClose = dismiss,
                            )
                        }
                    }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProtectedGroupContent(
    apps: List<AppInfo>?,
    icons: TargetsIconCache,
    onOpen: (String) -> Unit,
    onManage: () -> Unit,
    onClose: () -> Unit,
) {
    val title = stringResource(R.string.widget_group_label)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .semantics { paneTitle = title },
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(12.dp))
        // Shrinks to fit (landscape, large text) so the buttons stay on screen.
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            when {
                // Loading takes a few milliseconds; a spinner would only flash.
                apps == null -> Unit
                apps.isEmpty() -> Text(
                    stringResource(R.string.widget_group_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> AppTileGrid(apps, { it.packageName }) { app, modifier ->
                    AppTile(app.packageName, app.label, icons, onClick = { onOpen(app.packageName) }, modifier = modifier)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onManage, modifier = SetupButtonModifier) {
                Text(stringResource(R.string.widget_group_manage))
            }
            TextButton(onClick = onClose, modifier = SetupButtonModifier) {
                Text(stringResource(R.string.widget_group_close))
            }
        }
    }
}

@Composable
private fun ProtectedGroupSample() {
    val packageManager = LocalContext.current.packageManager
    val icons = remember(packageManager) { TargetsIconCache(packageManager) }
    Card(Modifier.padding(16.dp)) {
        ProtectedGroupContent(
            apps = listOf("Bank", "Pay", "Wallet", "Trading").map { AppInfo("sample.$it", it) },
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
