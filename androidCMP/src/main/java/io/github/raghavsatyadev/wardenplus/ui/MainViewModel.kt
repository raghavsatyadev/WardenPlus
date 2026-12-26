package io.github.raghavsatyadev.wardenplus.ui

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.raghavsatyadev.wardenplus.ActivityLog
import io.github.raghavsatyadev.wardenplus.AppConfig
import io.github.raghavsatyadev.wardenplus.AppHideMode
import io.github.raghavsatyadev.wardenplus.ConfigStore
import io.github.raghavsatyadev.wardenplus.CustomSettingPresets
import io.github.raghavsatyadev.wardenplus.CustomSettingRule
import io.github.raghavsatyadev.wardenplus.ForegroundMonitorService
import io.github.raghavsatyadev.wardenplus.MonitorStatus
import io.github.raghavsatyadev.wardenplus.PauseLength
import io.github.raghavsatyadev.wardenplus.PendingHiddenState
import io.github.raghavsatyadev.wardenplus.Protection
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.Recovery
import io.github.raghavsatyadev.wardenplus.SelfTest
import io.github.raghavsatyadev.wardenplus.SelfTestResult
import io.github.raghavsatyadev.wardenplus.SessionRecord
import io.github.raghavsatyadev.wardenplus.SettingsController
import io.github.raghavsatyadev.wardenplus.ShizukuGrant
import io.github.raghavsatyadev.wardenplus.ShizukuPackageController
import io.github.raghavsatyadev.wardenplus.ShizukuStatus
import io.github.raghavsatyadev.wardenplus.WardenPlusApplication
import rikka.shizuku.Shizuku
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class A11yService(val id: String, val label: String)

/** What the device reports right now for each managed setting. Read off the main thread. */
data class DeviceValues(
    val usbOn: Boolean,
    val wirelessOn: Boolean,
    val devOn: Boolean,
    val a11yMasterOn: Boolean,
    val a11yEnabledServices: Set<ComponentName>,
) {
    fun isA11yOn(config: AppConfig): Boolean {
        if (!a11yMasterOn) return false
        if (config.accessibilityAll) return a11yEnabledServices.isNotEmpty()
        return config.accessibilityComponents
            .mapNotNull(ComponentName::unflattenFromString)
            .any { it in a11yEnabledServices }
    }
}

sealed interface SelfTestUiState {
    data object Idle : SelfTestUiState
    data object Confirm : SelfTestUiState
    data object Running : SelfTestUiState
    data class Result(val result: SelfTestResult) : SelfTestUiState
    data object Failed : SelfTestUiState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ConfigStore(app)
    private val activityLog = ActivityLog(app)

    private val configRead = MutableStateFlow(false)
    private val recordsRead = MutableStateFlow(false)
    private val customSettingsMutex = Mutex()

    val config = store.config
        .onEach { configRead.value = true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppConfig())

    val pendingHidden: StateFlow<PendingHiddenState> = store.pendingHidden
        .stateIn(viewModelScope, SharingStarted.Eagerly, PendingHiddenState())

    val selfTestSuggested: StateFlow<Boolean?> =
        store.selfTestSuggested.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun markSelfTestSuggested() = viewModelScope.launch { store.setSelfTestSuggested() }

    val monitorState = MonitorStatus.state
    val recoveryNotice = MonitorStatus.recoveryNotice

    val records: StateFlow<List<SessionRecord>> = activityLog.records
        .onEach { recordsRead.value = true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _a11yServices = MutableStateFlow<List<A11yService>?>(null)
    val a11yServices = _a11yServices.asStateFlow()

    private val _currentValues = MutableStateFlow<DeviceValues?>(null)
    val currentValues = _currentValues.asStateFlow()

    private val _shizukuStatus = MutableStateFlow(ShizukuStatus.NOT_INSTALLED)
    val shizukuStatus = _shizukuStatus.asStateFlow()

    private val shizukuPermListener = Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
        if (requestCode == ShizukuGrant.PERMISSION_REQUEST_CODE) {
            _shizukuStatus.value = ShizukuGrant.status(getApplication())
        }
    }

    private val shizukuBinderListener = Shizuku.OnBinderReceivedListener {
        _shizukuStatus.value = ShizukuGrant.status(getApplication())
    }

    private val _hideOpBusy = MutableStateFlow(false)
    val hideOpBusy = _hideOpBusy.asStateFlow()

    private val _hideOpMessage = MutableStateFlow<String?>(null)
    val hideOpMessage = _hideOpMessage.asStateFlow()

    private val valuesLock = Mutex()

    init {
        runCatching { Shizuku.addRequestPermissionResultListener(shizukuPermListener) }
        runCatching { Shizuku.addBinderReceivedListenerSticky(shizukuBinderListener) }
        viewModelScope.launch {
            MonitorStatus.state.drop(1).collect { refreshDeviceValues() }
        }
    }

    override fun onCleared() {
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuPermListener) }
        runCatching { Shizuku.removeBinderReceivedListener(shizukuBinderListener) }
        super.onCleared()
    }

    val firstLoadDone: StateFlow<Boolean> =
        combine(configRead, recordsRead, _currentValues) { c, r, v -> c && r && v != null }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _selfTest = MutableStateFlow<SelfTestUiState>(SelfTestUiState.Idle)
    val selfTest = _selfTest.asStateFlow()

    @Volatile
    var lastSelfTest: SelfTestUiState = SelfTestUiState.Idle
        private set

    fun reconcileOnResume() = viewModelScope.launch {
        val ctx = getApplication<Application>()
        _shizukuStatus.value = ShizukuGrant.status(ctx)
        Recovery.restorePending(ctx, store)
        if (isMonitorRunning(ctx)) {
            runCatching { ForegroundMonitorService.recheck(ctx) }
        } else if (store.config.first().monitorEnabled) {
            startMonitor(ctx)
        }
    }

    private fun startMonitor(ctx: Context) {
        runCatching { ForegroundMonitorService.start(ctx) }
    }

    private fun isMonitorRunning(ctx: Context): Boolean {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        @Suppress("DEPRECATION")
        return am.getRunningServices(Int.MAX_VALUE)
            .any { it.service.className == ForegroundMonitorService::class.java.name }
    }

    fun refreshDeviceState() = viewModelScope.launch(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        _shizukuStatus.value = ShizukuGrant.status(ctx)
        _a11yServices.value = loadAccessibilityServices(ctx)
        refreshDeviceValues()
    }

    fun requestShizukuPermission() {
        val ctx = getApplication<Application>()
        if (!ShizukuGrant.requestPermission()) {
            _hideOpMessage.value = ctx.getString(R.string.hidden_apps_start_shizuku_first)
        }
        _shizukuStatus.value = ShizukuGrant.status(ctx)
    }

    private suspend fun refreshDeviceValues() = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        valuesLock.withLock { _currentValues.value = readDeviceValues(ctx) }
    }

    private fun loadAccessibilityServices(ctx: Context): List<A11yService> {
        val am = ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val pm = ctx.packageManager
        return am.installedAccessibilityServiceList
            .map {
                val info = it.resolveInfo.serviceInfo
                A11yService(
                    id = ComponentName(info.packageName, info.name).flattenToString(),
                    label = it.resolveInfo.loadLabel(pm).toString(),
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun readDeviceValues(ctx: Context): DeviceValues = DeviceValues(
        usbOn = SettingsController.readAdbEnabled(ctx) != 0,
        wirelessOn = SettingsController.readAdbWifiEnabled(ctx) != 0,
        devOn = SettingsController.readDevEnabled(ctx) != 0,
        a11yMasterOn = SettingsController.readA11yEnabled(ctx) != 0,
        a11yEnabledServices = SettingsController.readA11yServices(ctx)
            .split(':')
            .filter { it.isNotBlank() }
            .mapNotNull(ComponentName::unflattenFromString)
            .toSet(),
    )

    fun setAccessibilityAll(all: Boolean) = viewModelScope.launch { store.setAccessibilityAll(all) }

    fun setAccessibilityComponent(id: String, selected: Boolean) = viewModelScope.launch {
        store.setAccessibilityComponent(id, selected)
    }

    fun setManageUsb(v: Boolean) = viewModelScope.launch { store.setManageUsb(v) }
    fun setManageWireless(v: Boolean) = viewModelScope.launch { store.setManageWireless(v) }
    fun setManageDev(v: Boolean) = viewModelScope.launch { store.setManageDev(v) }
    fun setManageA11y(v: Boolean) = viewModelScope.launch { store.setManageA11y(v) }

    // ---- app hiding ----

    fun setManageHiddenApps(v: Boolean) = viewModelScope.launch { store.setManageHiddenApps(v) }

    fun toggleHiddenPackage(pkg: String, selected: Boolean) = viewModelScope.launch {
        store.toggleHiddenPackage(pkg, selected)
    }

    fun setAppHideMode(mode: AppHideMode) = viewModelScope.launch { store.setAppHideMode(mode) }

    fun autoDetectRemoteApps() = viewModelScope.launch(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        val cfg = store.config.first()
        val found = ShizukuPackageController.detectRemoteAccessApps(ctx) - cfg.targetPackages
        if (found.isEmpty()) {
            _hideOpMessage.value = ctx.getString(R.string.hidden_apps_detect_none)
        } else {
            store.setHiddenPackages(cfg.hiddenPackages + found)
            store.setManageHiddenApps(true)
            _hideOpMessage.value = ctx.resources.getQuantityString(
                R.plurals.hidden_apps_detect_found,
                found.size,
                found.size,
            )
        }
    }

    fun manualHideSelectedApps() {
        if (_hideOpBusy.value) return
        _hideOpBusy.value = true
        val ctx = getApplication<Application>()
        // Run on appScope so leaving the screen cannot cancel a hide midway (B1).
        WardenPlusApplication.appScope.launch(Dispatchers.IO) {
            try {
                val cfg = store.config.first()
                if (cfg.hiddenPackages.isEmpty()) {
                    _hideOpMessage.value = ctx.getString(R.string.hidden_apps_pick_first)
                    return@launch
                }
                SettingsController.lock.withLock {
                    val existingPending = store.pendingHidden.first().entries
                    val blocked = ShizukuPackageController.protectedPackages(ctx)
                    // Never hide watched apps (B3), already-pending apps (B10), essential apps (B11),
                    // or apps already disabled/uninstalled by the user (B9).
                    val candidates = cfg.hiddenPackages - cfg.targetPackages - existingPending.keys - blocked
                    val toHide = candidates
                        .filter { ShizukuPackageController.isPackageActiveForHide(ctx, it, cfg.appHideMode) }
                        .toSet()
                    if (toHide.isEmpty()) {
                        _hideOpMessage.value = if (cfg.hiddenPackages.any { it in existingPending }) {
                            ctx.getString(R.string.hidden_apps_already_hidden)
                        } else {
                            ctx.getString(R.string.hidden_apps_none_eligible)
                        }
                        return@withLock
                    }
                    // Persist BEFORE hiding so a crash or mid-call error never loses track (B1).
                    store.addPendingHidden(toHide, cfg.appHideMode, manual = true)
                    val result = withContext(NonCancellable) {
                        ShizukuPackageController.hidePackages(ctx, toHide, cfg.appHideMode)
                    }
                    if (result.failed.isNotEmpty()) {
                        val stillVisible = result.failed.keys
                            .filter { ShizukuPackageController.isPackageStillVisible(ctx, it, cfg.appHideMode) }
                            .toSet()
                        if (stillVisible.isNotEmpty()) {
                            withContext(NonCancellable) { store.removePendingHidden(stillVisible) }
                        }
                    }
                    _hideOpMessage.value = when {
                        result.shizukuUnavailable -> ctx.getString(R.string.hidden_apps_shizuku_unavailable)
                        result.allSucceeded -> ctx.resources.getQuantityString(
                            R.plurals.hidden_apps_hidden_ok,
                            result.succeeded.size,
                            result.succeeded.size,
                        )
                        else -> ctx.getString(
                            R.string.hidden_apps_hidden_partial,
                            result.succeeded.size,
                            result.failed.size,
                            result.failed.values.firstOrNull().orEmpty(),
                        )
                    }
                }
            } finally {
                _shizukuStatus.value = ShizukuGrant.status(ctx)
                _hideOpBusy.value = false
            }
        }
    }

    fun manualRestoreHiddenApps() {
        if (_hideOpBusy.value) return
        _hideOpBusy.value = true
        val ctx = getApplication<Application>()
        WardenPlusApplication.appScope.launch(Dispatchers.IO) {
            try {
                SettingsController.lock.withLock {
                    // Only restore tracked pending entries so we never enable apps the user disabled (B9).
                    val toRestore: Map<String, AppHideMode> =
                        store.pendingHidden.first().entries.mapValues { it.value.mode }
                    if (toRestore.isEmpty()) {
                        _hideOpMessage.value = ctx.getString(R.string.hidden_apps_restore_none)
                        return@withLock
                    }
                    val result = withContext(NonCancellable) {
                        ShizukuPackageController.restorePackageMap(ctx, toRestore)
                    }
                    if (result.succeeded.isNotEmpty()) {
                        withContext(NonCancellable) { store.removePendingHidden(result.succeeded) }
                    }
                    if (result.allSucceeded) {
                        MonitorStatus.clearRestoreFailure(Protection.HIDDEN_APPS)
                    }
                    val remainingCount = (toRestore.keys - result.succeeded).size
                    _hideOpMessage.value = when {
                        result.allSucceeded -> ctx.resources.getQuantityString(
                            R.plurals.hidden_apps_restored_ok,
                            result.succeeded.size,
                            result.succeeded.size,
                        )
                        result.shizukuUnavailable -> ctx.resources.getQuantityString(
                            R.plurals.hidden_apps_restore_need_shizuku,
                            remainingCount,
                            remainingCount,
                        )
                        else -> ctx.getString(
                            R.string.hidden_apps_restore_partial,
                            result.succeeded.size,
                            remainingCount,
                        )
                    }
                }
            } finally {
                _shizukuStatus.value = ShizukuGrant.status(ctx)
                _hideOpBusy.value = false
            }
        }
    }

    fun clearHideOpMessage() {
        _hideOpMessage.value = null
    }

    // ---- custom settings ----

    fun setManageCustomSettings(v: Boolean) = viewModelScope.launch { store.setManageCustomSettings(v) }

    fun addCustomSetting(rule: CustomSettingRule) = viewModelScope.launch {
        if (CustomSettingPresets.isReservedKey(rule.key)) return@launch
        customSettingsMutex.withLock {
            val current = store.config.first().customSettings
            val updated = current.filterNot { it.id == rule.id } + rule
            store.setCustomSettings(updated)
            store.setManageCustomSettings(true)
        }
    }

    /** Re-adds a removed rule on Undo without switching custom overrides on. */
    fun restoreCustomSetting(rule: CustomSettingRule) = viewModelScope.launch {
        if (CustomSettingPresets.isReservedKey(rule.key)) return@launch
        customSettingsMutex.withLock {
            val current = store.config.first().customSettings
            val updated = current.filterNot { it.id == rule.id } + rule
            store.setCustomSettings(updated)
        }
    }

    fun removeCustomSetting(id: String) = viewModelScope.launch {
        customSettingsMutex.withLock {
            val current = store.config.first().customSettings
            store.setCustomSettings(current.filterNot { it.id == id })
        }
    }

    // ---- monitor & activity ----

    fun setMonitor(enabled: Boolean) = viewModelScope.launch {
        store.setMonitorEnabled(enabled)
        // Turned off, the service sees the new config, restores if it has to and stops itself.
        if (enabled) startMonitor(getApplication())
    }

    fun pause(length: PauseLength) = viewModelScope.launch {
        store.setPausedUntil(length.pausedUntil(System.currentTimeMillis()))
    }

    fun resumeNow() = viewModelScope.launch { store.setPausedUntil(0L) }

    fun clearActivity(): List<SessionRecord> {
        val cleared = records.value
        viewModelScope.launch { activityLog.clear() }
        return cleared
    }

    fun restoreActivity(previous: List<SessionRecord>) = viewModelScope.launch {
        activityLog.restore(previous)
    }

    // ---- self-test ----

    fun requestSelfTest() {
        if (_selfTest.value == SelfTestUiState.Idle) _selfTest.value = SelfTestUiState.Confirm
    }

    fun runSelfTest() {
        if (_selfTest.value != SelfTestUiState.Confirm) return
        _selfTest.value = SelfTestUiState.Running
        markSelfTestSuggested()
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val outcome = try {
                SelfTestUiState.Result(SelfTest.run(ctx, store))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SelfTestUiState.Failed
            }
            lastSelfTest = outcome
            _selfTest.value = outcome
            refreshDeviceValues()
        }
    }

    fun dismissSelfTest() {
        if (_selfTest.value != SelfTestUiState.Running) _selfTest.value = SelfTestUiState.Idle
    }
}
