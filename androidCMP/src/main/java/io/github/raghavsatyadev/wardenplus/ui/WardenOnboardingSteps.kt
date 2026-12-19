package io.github.raghavsatyadev.wardenplus.ui

import android.content.res.Resources
import androidx.compose.runtime.Composable
import io.github.raghavsatyadev.appkit.onboarding.OnboardingFeature
import io.github.raghavsatyadev.appkit.onboarding.OnboardingIcons
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSetupItem
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSetupStatus
import io.github.raghavsatyadev.appkit.onboarding.OnboardingStep
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSummaryHighlight
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.ShizukuStatus

/** Everything the setup guide shows live. Granted states are re-read whenever the app resumes. */
internal data class WardenOnboardingState(
    val setup: SetupState = SetupState(),
    val shizukuGrant: ShizukuGrantState = ShizukuGrantState(),
    val watchedAppCount: Int = 0,
    val adbCommand: String = "",
    val adbCopied: Boolean = false,
    /** Usage access is a "restricted setting" on Android 15+, and the user came back without it. */
    val showRestrictedHelp: Boolean = false,
    val notificationsRefused: Boolean = false,
)

internal data class WardenOnboardingActions(
    val openUsageAccess: () -> Unit = {},
    val openAppSettings: () -> Unit = {},
    val grantWithShizuku: () -> Unit = {},
    val copyAdbCommand: () -> Unit = {},
    val requestBattery: () -> Unit = {},
    val requestNotifications: () -> Unit = {},
    val openNotificationSettings: () -> Unit = {},
    val chooseApps: () -> Unit = {},
)

/** The guide: what it does, apps, each permission, the one-time grant. Every step can be skipped. */
internal fun wardenOnboardingSteps(
    res: Resources,
    state: WardenOnboardingState,
    actions: WardenOnboardingActions,
    appPicker: @Composable () -> Unit,
): List<OnboardingStep> = listOf(
    featuresStep(res),
    OnboardingStep.CustomStep(
        id = "apps",
        eyebrow = res.getString(R.string.onboarding_apps_eyebrow),
        title = res.getString(R.string.onboarding_apps_title),
        subtitle = res.getString(R.string.onboarding_apps_subtitle),
    ) { appPicker() },
    usageStep(res, state, actions),
    grantStep(res, state, actions),
    batteryStep(res, state, actions),
    notificationStep(res, state, actions),
    readyStep(res, state),
)

private fun featuresStep(res: Resources) = OnboardingStep.WalkthroughStep(
    id = "features",
    eyebrow = res.getString(R.string.onboarding_features_eyebrow),
    title = res.getString(R.string.onboarding_features_title),
    subtitle = res.getString(R.string.onboarding_features_subtitle),
    features = listOf(
        OnboardingFeature(
            res.getString(R.string.onboarding_feature_switch_title),
            res.getString(R.string.onboarding_feature_switch_desc),
            OnboardingIcons.Shield,
        ),
        OnboardingFeature(
            res.getString(R.string.onboarding_feature_real_title),
            res.getString(R.string.onboarding_feature_real_desc),
            OnboardingIcons.Check,
        ),
        OnboardingFeature(
            res.getString(R.string.onboarding_feature_hide_title),
            res.getString(R.string.onboarding_feature_hide_desc),
            OnboardingIcons.Sparkle,
        ),
        OnboardingFeature(
            res.getString(R.string.onboarding_feature_control_title),
            res.getString(R.string.onboarding_feature_control_desc),
            OnboardingIcons.Play,
        ),
    ),
)

private fun usageStep(res: Resources, state: WardenOnboardingState, actions: WardenOnboardingActions) =
    OnboardingStep.PermissionStep(
        id = "usage_access",
        eyebrow = res.getString(R.string.onboarding_permission_eyebrow),
        title = res.getString(R.string.onboarding_usage_title),
        subtitle = res.getString(R.string.onboarding_usage_subtitle),
        granted = state.setup.usageAccess,
        actionLabel = res.getString(R.string.setup_usage_action),
        onRequest = actions.openUsageAccess,
        reasons = listOf(
            OnboardingFeature(
                res.getString(R.string.onboarding_usage_reason_title),
                res.getString(R.string.setup_usage_why),
                OnboardingIcons.Shield,
            ),
        ),
        grantedLabel = res.getString(R.string.onboarding_allowed),
        notNowLabel = res.getString(R.string.onboarding_not_now),
        deniedMessage =
            if (state.showRestrictedHelp) res.getString(R.string.setup_usage_restricted) else null,
        settingsLabel = res.getString(R.string.setup_usage_open_app_settings),
        onOpenSettings = actions.openAppSettings,
    )

private fun grantStep(
    res: Resources,
    state: WardenOnboardingState,
    actions: WardenOnboardingActions,
): OnboardingStep.SetupStep {
    val granted = state.setup.writeSecureSettings
    val done = res.getString(R.string.onboarding_grant_done)
    val error = state.shizukuGrant.error
    return OnboardingStep.SetupStep(
        id = "grant",
        eyebrow = res.getString(R.string.onboarding_grant_eyebrow),
        title = res.getString(R.string.onboarding_grant_title),
        subtitle = res.getString(R.string.onboarding_grant_subtitle),
        items = listOf(
            OnboardingSetupItem(
                id = "shizuku_grant",
                title = res.getString(R.string.onboarding_shizuku_title),
                subtitle = if (granted) {
                    done
                } else {
                    res.getString(
                        when (state.setup.shizuku) {
                            ShizukuStatus.NOT_INSTALLED -> R.string.onboarding_shizuku_missing
                            ShizukuStatus.NOT_RUNNING -> R.string.onboarding_shizuku_not_running
                            ShizukuStatus.NEEDS_PERMISSION, ShizukuStatus.READY -> R.string.onboarding_shizuku_ready
                        },
                    )
                },
                actionLabel = res.getString(
                    when (state.setup.shizuku) {
                        ShizukuStatus.NOT_INSTALLED -> R.string.setup_shizuku_get
                        ShizukuStatus.NOT_RUNNING -> R.string.setup_shizuku_open
                        ShizukuStatus.NEEDS_PERMISSION, ShizukuStatus.READY -> R.string.setup_shizuku_grant
                    },
                ),
                status = when {
                    granted -> OnboardingSetupStatus.Completed
                    state.shizukuGrant.busy -> OnboardingSetupStatus.InProgress
                    error != null -> OnboardingSetupStatus.NeedsAttention(res.getString(error))
                    else -> OnboardingSetupStatus.Pending
                },
                onAction = actions.grantWithShizuku,
            ),
            OnboardingSetupItem(
                id = "adb_grant",
                title = res.getString(R.string.onboarding_adb_title),
                subtitle = if (granted) done else res.getString(R.string.onboarding_adb_pending),
                actionLabel = res.getString(
                    if (state.adbCopied) R.string.setup_grant_copied else R.string.onboarding_adb_copy,
                ),
                status = if (granted) OnboardingSetupStatus.Completed else OnboardingSetupStatus.Pending,
                helperHint = if (granted) null else state.adbCommand,
                onAction = actions.copyAdbCommand,
            ),
        ),
    )
}

private fun batteryStep(
    res: Resources,
    state: WardenOnboardingState,
    actions: WardenOnboardingActions,
): OnboardingStep.PermissionStep {
    // "Restricted" overrides the exemption prompt; only the app's own battery page can change it.
    val restricted = state.setup.backgroundRestricted
    return OnboardingStep.PermissionStep(
        id = "battery",
        eyebrow = res.getString(R.string.onboarding_permission_eyebrow),
        title = res.getString(R.string.setup_battery_title),
        subtitle = res.getString(R.string.onboarding_battery_subtitle),
        granted = state.setup.batteryUnrestricted,
        actionLabel = res.getString(
            if (restricted) R.string.setup_battery_open_app_settings else R.string.setup_battery_action,
        ),
        onRequest = if (restricted) actions.openAppSettings else actions.requestBattery,
        reasons = buildList {
            add(
                OnboardingFeature(
                    res.getString(R.string.onboarding_battery_reason_title),
                    res.getString(R.string.setup_battery_why),
                    OnboardingIcons.Shield,
                ),
            )
            PhoneMaker.current.batteryHint?.let {
                add(
                    OnboardingFeature(
                        res.getString(R.string.onboarding_battery_maker_title),
                        res.getString(it),
                        OnboardingIcons.Warning,
                    ),
                )
            }
        },
        grantedLabel = res.getString(R.string.onboarding_allowed),
        notNowLabel = res.getString(R.string.onboarding_not_now),
        deniedMessage = if (restricted) res.getString(R.string.setup_battery_restricted) else null,
    )
}

private fun notificationStep(res: Resources, state: WardenOnboardingState, actions: WardenOnboardingActions) =
    OnboardingStep.PermissionStep(
        id = "notifications",
        eyebrow = res.getString(R.string.onboarding_permission_eyebrow),
        title = res.getString(R.string.onboarding_notifications_title),
        subtitle = res.getString(R.string.onboarding_notifications_subtitle),
        granted = state.setup.notificationsAllowed,
        actionLabel = res.getString(R.string.setup_notifications_allow),
        onRequest = actions.requestNotifications,
        reasons = listOf(
            OnboardingFeature(
                res.getString(R.string.onboarding_notifications_reason_title),
                res.getString(R.string.setup_notifications_why),
                OnboardingIcons.Warning,
            ),
        ),
        grantedLabel = res.getString(R.string.onboarding_allowed),
        notNowLabel = res.getString(R.string.onboarding_not_now),
        deniedMessage =
            if (state.notificationsRefused) res.getString(R.string.onboarding_notifications_denied) else null,
        settingsLabel = res.getString(R.string.setup_notifications_open_settings),
        onOpenSettings = actions.openNotificationSettings,
    )

private fun readyStep(res: Resources, state: WardenOnboardingState): OnboardingStep.ReadyStep {
    val setup = state.setup
    val missing = res.getString(R.string.onboarding_summary_missing)
    val off = res.getString(R.string.onboarding_summary_off)
    fun row(label: Int, done: Boolean, otherwise: String, optional: Boolean = false) = OnboardingSummaryHighlight(
        label = res.getString(label),
        value = if (done) res.getString(R.string.onboarding_summary_done) else otherwise,
        icon = when {
            done -> OnboardingIcons.Check
            optional -> null
            else -> OnboardingIcons.Warning
        },
    )
    val ready = setup.requiredComplete
    val apps = state.watchedAppCount
    return OnboardingStep.ReadyStep(
        id = "ready",
        eyebrow = res.getString(R.string.onboarding_ready_eyebrow),
        title = res.getString(
            when {
                !ready -> R.string.onboarding_unfinished_title
                apps == 0 -> R.string.onboarding_no_apps_title
                else -> R.string.onboarding_ready_title
            },
        ),
        subtitle = res.getString(
            when {
                !ready -> R.string.onboarding_unfinished_subtitle
                apps == 0 -> R.string.onboarding_no_apps_subtitle
                else -> R.string.onboarding_ready_subtitle
            },
        ),
        summaryItems = listOf(
            OnboardingSummaryHighlight(
                label = res.getString(R.string.onboarding_summary_apps),
                value = if (apps > 0) {
                    res.getQuantityString(R.plurals.onboarding_picker_selected, apps, apps)
                } else {
                    res.getString(R.string.onboarding_summary_apps_none)
                },
                icon = if (apps > 0) OnboardingIcons.Check else OnboardingIcons.Warning,
            ),
            row(R.string.onboarding_summary_usage, setup.usageAccess, missing),
            row(R.string.onboarding_summary_grant, setup.writeSecureSettings, missing),
            row(R.string.onboarding_summary_battery, setup.batteryUnrestricted, off, optional = true),
            row(R.string.onboarding_summary_notifications, setup.notificationsAllowed, off, optional = true),
        ),
        primaryActionLabel = res.getString(R.string.onboarding_ready_cta),
    )
}
