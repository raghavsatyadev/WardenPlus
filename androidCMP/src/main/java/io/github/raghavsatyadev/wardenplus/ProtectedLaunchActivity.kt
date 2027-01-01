package io.github.raghavsatyadev.wardenplus

import android.annotation.SuppressLint
import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import io.github.raghavsatyadev.appkit.energy.EnergyButton
import io.github.raghavsatyadev.appkit.energy.EnergyGhostButton
import io.github.raghavsatyadev.appkit.energy.EnergyOpenRing
import io.github.raghavsatyadev.appkit.energy.GlassPanel
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme
import io.github.raghavsatyadev.wardenplus.ui.AppTheme
import io.github.raghavsatyadev.wardenplus.ui.LaunchWidgetConfigActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal sealed interface LaunchUiState {
    data object Hidden : LaunchUiState
    data class Waiting(val appLabel: String) : LaunchUiState
    data class TimedOut(val appLabel: String) : LaunchUiState
}

internal sealed interface LaunchEvent {
    data class LaunchTarget(val toastMessage: String? = null) : LaunchEvent
    data object Cancelled : LaunchEvent
}

/**
 * Survives configuration changes (such as rotation) while [ProtectedLaunchActivity] is waiting on
 * slow app-hiding or showing the timeout prompt, avoiding a duplicate protect call and wait.
 */
class ProtectedLaunchViewModel(application: Application) : AndroidViewModel(application) {
    internal var uiState by mutableStateOf<LaunchUiState>(LaunchUiState.Hidden)
        private set

    private val _events = Channel<LaunchEvent>(Channel.BUFFERED)
    internal val events = _events.receiveAsFlow()

    private var started = false
    private var launchJob: Job? = null

    fun startIfNeeded(pkg: String) {
        if (started) return
        started = true
        val app = getApplication<Application>()
        launchJob = viewModelScope.launch {
            val label = app.packageManager.labelOrNull(pkg) ?: pkg
            val cfg = loadConfigOrNull(app)
            val blocker = blocker(app, pkg, cfg)
            if (blocker != null) {
                _events.trySend(LaunchEvent.LaunchTarget(app.getString(blocker, label)))
                return@launch
            }
            val managesHidden = cfg != null && cfg.managesHiddenApps &&
                (cfg.hiddenPackages - cfg.targetPackages).isNotEmpty()
            val timeoutMs = if (managesHidden) PROTECT_WITH_HIDE_TIMEOUT_MS else PROTECT_TIMEOUT_MS
            val progressJob = launch {
                delay(PROGRESS_DELAY_MS)
                if (uiState is LaunchUiState.Hidden) {
                    uiState = LaunchUiState.Waiting(label)
                }
            }
            val protected = try {
                protect(app, pkg, timeoutMs)
            } finally {
                progressJob.cancel()
            }
            if (!protected) {
                // Ask before opening the app unprotected.
                uiState = LaunchUiState.TimedOut(label)
                return@launch
            }
            SettingsController.awaitAdbDaemonStopped(app)
            _events.trySend(LaunchEvent.LaunchTarget())
        }
    }

    fun cancel() {
        launchJob?.cancel()
        _events.trySend(LaunchEvent.Cancelled)
    }

    private suspend fun loadConfigOrNull(app: Application): AppConfig? = try {
        ConfigStore(app).config.first()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun blocker(app: Application, pkg: String, cfg: AppConfig?): Int? {
        if (!SettingsController.hasWriteSecureSettings(app)) return R.string.launch_not_set_up
        if (cfg == null) return R.string.launch_timed_out
        return when {
            pkg !in cfg.targetPackages -> R.string.launch_not_watched
            cfg.isPaused(System.currentTimeMillis()) -> R.string.launch_paused
            else -> null
        }
    }

    private suspend fun protect(app: Application, pkg: String, timeoutMs: Long): Boolean {
        try {
            ForegroundMonitorService.protectLaunch(app, pkg)
        } catch (_: Exception) {
            return false
        }
        return withTimeoutOrNull(timeoutMs) {
            MonitorStatus.state.first { it is MonitorState.Protecting && it.packageName == pkg }
        } != null
    }

    private companion object {
        const val PROTECT_TIMEOUT_MS = 2_000L
        const val PROTECT_WITH_HIDE_TIMEOUT_MS = 25_000L
        const val PROGRESS_DELAY_MS = 600L
    }
}

/**
 * Trampoline behind Protected launch widgets and shortcuts: switches a watched app's settings off,
 * THEN opens it. Stays invisible on fast launches; when hiding apps makes startup slower, shows a
 * progress card and asks before opening the app unprotected if protection times out.
 *
 * It never writes settings itself. It asks [ForegroundMonitorService], which owns sessions,
 * snapshots and restore, so leaving the app restores exactly as usual.
 */
@SuppressLint("CustomSplashScreen")
open class ProtectedLaunchActivity : ComponentActivity() {

    private val vm: ProtectedLaunchViewModel by viewModels()

    protected open fun verifyCaller(): Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!verifyCaller()) {
            finish()
            return
        }
        val pkg = intent.getStringExtra(EXTRA_PACKAGE)
        val deepLinks = intent.getStringArrayListExtra(EXTRA_DEEP_LINKS).orEmpty()
        val scannerActivities = intent.getStringArrayListExtra(EXTRA_SCANNER_ACTIVITIES).orEmpty()
        val launch = pkg?.let { packageManager.getLaunchIntentForPackage(it) }
        if (pkg == null || launch == null) {
            handleMissingApp(pkg)
            return
        }

        setContent {
            AppTheme {
                ProtectedLaunchOverlay(
                    state = vm.uiState,
                    onCancel = { vm.cancel() },
                    onOpenAnyway = { launchTargetAndFinish(pkg, launch, deepLinks, scannerActivities) },
                )
            }
        }

        lifecycleScope.launch {
            vm.events.collect { event ->
                when (event) {
                    is LaunchEvent.LaunchTarget -> {
                        event.toastMessage?.let { toast(it) }
                        launchTargetAndFinish(pkg, launch, deepLinks, scannerActivities)
                    }
                    LaunchEvent.Cancelled -> finish()
                }
            }
        }

        vm.startIfNeeded(pkg)
    }

    private fun handleMissingApp(pkg: String?) {
        val installedLabel = pkg?.let { packageManager.labelOrNull(it) }
        if (installedLabel != null) {
            toast(getString(R.string.launch_cant_open, installedLabel))
            finish()
            return
        }
        toast(getString(R.string.launch_not_installed))
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        lifecycleScope.launch {
            try {
                LaunchWidgets.refresh(applicationContext, AppWidgetManager.getInstance(applicationContext), intArrayOf(widgetId))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Only the picture is stale; the picker still opens.
            }
            runCatching { startActivity(LaunchWidgetConfigActivity.intent(this@ProtectedLaunchActivity, widgetId)) }
            finish()
        }
    }

    private fun launchTargetAndFinish(
        pkg: String,
        launch: Intent,
        deepLinks: List<String>,
        scannerActivities: List<String>,
    ) {
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        val opened =
            deepLinks.any { uri ->
                val target = buildDeepLinkIntent(pkg, uri, flags) ?: return@any false
                val resolved = packageManager.resolveActivity(target, 0) ?: return@any false
                if (target.component != null && !resolved.activityInfo.exported) return@any false
                runCatching { startActivity(target) }.isSuccess
            } ||
                scannerActivities.any { activity ->
                    val target = Intent().setComponent(ComponentName(pkg, activity)).addFlags(flags)
                    val resolved = packageManager.resolveActivity(target, 0)
                    resolved != null && resolved.activityInfo.exported &&
                        runCatching { startActivity(target) }.isSuccess
                } ||
                runCatching { startActivity(launch.addFlags(flags)) }.isSuccess
        if (!opened) toast(getString(R.string.launch_not_installed))
        finish()
    }

    private fun buildDeepLinkIntent(pkg: String, uri: String, flags: Int): Intent? {
        if (uri.startsWith("intent:", ignoreCase = true)) {
            val parsed = runCatching { Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return null
            val component = parsed.component
            if (component != null && component.packageName != pkg) return null
            parsed.selector = null
            parsed.`package` = pkg
            return parsed.addFlags(flags)
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(pkg).addFlags(flags)
    }

    private fun toast(text: String) {
        Toast.makeText(applicationContext, text, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val EXTRA_PACKAGE = "io.github.raghavsatyadev.wardenplus.extra.LAUNCH_PACKAGE"
        private const val EXTRA_DEEP_LINKS = "io.github.raghavsatyadev.wardenplus.extra.DEEP_LINKS"
        private const val EXTRA_SCANNER_ACTIVITIES = "io.github.raghavsatyadev.wardenplus.extra.SCANNER_ACTIVITIES"

        fun pendingIntent(context: Context, appWidgetId: Int, packageName: String): PendingIntent =
            PendingIntent.getActivity(
                context,
                appWidgetId,
                Intent(context, ProtectedLaunchActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(EXTRA_PACKAGE, packageName)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        fun groupTemplate(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, ProtectedLaunchActivity::class.java)
                .setAction(ACTION_GROUP_LAUNCH)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
        )

        fun groupFillIn(packageName: String): Intent = Intent().putExtra(EXTRA_PACKAGE, packageName)

        private const val ACTION_GROUP_LAUNCH = "io.github.raghavsatyadev.wardenplus.action.GROUP_LAUNCH"

        fun shortcutIntent(context: Context, packageName: String): Intent =
            Intent(context, ProtectedLaunchActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .putExtra(EXTRA_PACKAGE, packageName)
    }
}

@Composable
private fun ProtectedLaunchOverlay(
    state: LaunchUiState,
    onCancel: () -> Unit,
    onOpenAnyway: () -> Unit,
) {
    if (state is LaunchUiState.Hidden) return
    BackHandler(onBack = onCancel)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassPanel(
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            glow = { 0.45f },
        ) {
            when (state) {
                LaunchUiState.Hidden -> Unit
                is LaunchUiState.Waiting -> Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        EnergyOpenRing(size = 28.dp, strokeWidth = 3.dp)
                        Text(
                            text = stringResource(R.string.launch_preparing, state.appLabel),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        EnergyGhostButton(onClick = onCancel) {
                            Text(stringResource(R.string.shortcut_add_cancel))
                        }
                    }
                }
                is LaunchUiState.TimedOut -> Column(
                    modifier = Modifier.padding(24.dp),
                ) {
                    Text(
                        text = stringResource(R.string.launch_timeout_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.launch_timeout_body, state.appLabel),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        EnergyGhostButton(onClick = onCancel) {
                            Text(stringResource(R.string.shortcut_add_cancel))
                        }
                        EnergyButton(onClick = onOpenAnyway) {
                            Text(stringResource(R.string.launch_open_anyway))
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Launch waiting dark", showBackground = true)
@Composable
private fun ProtectedLaunchWaitingDarkPreview() {
    WardenPlusTheme(AppThemeMode.DARK) {
        ProtectedLaunchOverlay(
            state = LaunchUiState.Waiting("HDFC Bank"),
            onCancel = {},
            onOpenAnyway = {},
        )
    }
}

@Preview(name = "Launch waiting light", showBackground = true)
@Composable
private fun ProtectedLaunchWaitingLightPreview() {
    WardenPlusTheme(AppThemeMode.LIGHT) {
        ProtectedLaunchOverlay(
            state = LaunchUiState.Waiting("HDFC Bank"),
            onCancel = {},
            onOpenAnyway = {},
        )
    }
}

@Preview(name = "Launch timed out dark", showBackground = true)
@Composable
private fun ProtectedLaunchTimedOutDarkPreview() {
    WardenPlusTheme(AppThemeMode.DARK) {
        ProtectedLaunchOverlay(
            state = LaunchUiState.TimedOut("HDFC Bank"),
            onCancel = {},
            onOpenAnyway = {},
        )
    }
}

@Preview(name = "Launch timed out light", showBackground = true)
@Composable
private fun ProtectedLaunchTimedOutLightPreview() {
    WardenPlusTheme(AppThemeMode.LIGHT) {
        ProtectedLaunchOverlay(
            state = LaunchUiState.TimedOut("HDFC Bank"),
            onCancel = {},
            onOpenAnyway = {},
        )
    }
}
