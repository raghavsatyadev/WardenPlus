package io.github.raghavsatyadev.wardenplus.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.raghavsatyadev.appkit.onboarding.ChecklistSparkGraphic
import io.github.raghavsatyadev.appkit.onboarding.OnboardingIcons
import io.github.raghavsatyadev.appkit.onboarding.OnboardingMedia
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSetupItem
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSetupStatus
import io.github.raghavsatyadev.appkit.onboarding.OnboardingStep
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSummaryHighlight
import io.github.raghavsatyadev.appkit.onboarding.OnboardingVideoSource
import io.github.raghavsatyadev.appkit.onboarding.ShieldPulseGraphic
import io.github.raghavsatyadev.wardenplus.R
import io.github.raghavsatyadev.wardenplus.ShizukuStatus
import io.github.raghavsatyadev.wardenplus.shell.WardenLifecycleGraphic
import io.github.raghavsatyadev.wardenplus.shell.WardenShieldRadarGraphic

/** Pre-resolved localized strings for the WardenPlus onboarding graph. */
internal data class WardenOnboardingCopy(
    val featuresEyebrow: String,
    val featuresTitle: String,
    val featuresSubtitle: String,
    val features: List<String>,
    val setupEyebrow: String,
    val setupTitle: String,
    val setupSubtitle: String,
    val usageTitle: String,
    val usageSubtitle: String,
    val usageAction: String,
    val itemShizukuTitle: String,
    val itemShizukuSubtitle: String,
    val itemShizukuAction: String,
    val shizukuErrorText: String?,
    val itemAdbTitle: String,
    val itemAdbSubtitle: String,
    val itemAdbAction: String,
    val batteryTitle: String,
    val batterySubtitle: String,
    val batteryAction: String,
    val notifTitle: String,
    val notifSubtitle: String,
    val notifAction: String,
    val walkthroughEyebrow: String,
    val walkthroughTitle: String,
    val walkthroughSubtitle: String,
    val videoTitle: String,
    val videoSubtitle: String,
    val videoDuration: String,
    val bullets: List<String>,
    val readyEyebrow: String,
    val readyTitle: String,
    val readySubtitle: String,
    val readyCta: String,
    val summaryMethodLabel: String,
    val summaryMethodValue: String,
    val summaryPermLabel: String,
    val summaryPermValue: String,
    val summaryAppsLabel: String,
    val summaryAppsValue: String,
)

@Composable
internal fun rememberWardenOnboardingCopy(
    setup: SetupState,
    shizukuGrant: ShizukuGrantState,
    watchedAppCount: Int,
    adbCopied: Boolean,
): WardenOnboardingCopy = WardenOnboardingCopy(
    featuresEyebrow = stringResource(R.string.onboarding_features_eyebrow),
    featuresTitle = stringResource(R.string.onboarding_features_title),
    featuresSubtitle = stringResource(R.string.onboarding_features_subtitle),
    features = listOf(
        stringResource(R.string.onboarding_feature_lock),
        stringResource(R.string.onboarding_feature_hide),
        stringResource(R.string.onboarding_feature_control),
    ),
    setupEyebrow = stringResource(R.string.onboarding_setup_eyebrow),
    setupTitle = stringResource(R.string.onboarding_setup_title),
    setupSubtitle = stringResource(R.string.onboarding_setup_subtitle),
    usageTitle = stringResource(R.string.onboarding_item_usage_title),
    usageSubtitle = stringResource(R.string.onboarding_item_usage_subtitle),
    usageAction = stringResource(R.string.onboarding_item_usage_action),
    itemShizukuTitle = stringResource(R.string.onboarding_item_shizuku_title),
    itemShizukuSubtitle = when {
        setup.writeSecureSettings -> stringResource(R.string.onboarding_item_shizuku_done_subtitle)
        setup.shizuku == ShizukuStatus.NOT_INSTALLED -> stringResource(R.string.onboarding_item_shizuku_missing_subtitle)
        setup.shizuku == ShizukuStatus.NOT_RUNNING -> stringResource(R.string.onboarding_item_shizuku_not_running_subtitle)
        else -> stringResource(R.string.onboarding_item_shizuku_ready_subtitle)
    },
    itemShizukuAction = when (setup.shizuku) {
        ShizukuStatus.NOT_INSTALLED -> stringResource(R.string.onboarding_item_shizuku_action_get)
        ShizukuStatus.NOT_RUNNING -> stringResource(R.string.onboarding_item_shizuku_action_open)
        ShizukuStatus.NEEDS_PERMISSION, ShizukuStatus.READY -> stringResource(R.string.onboarding_item_shizuku_action_authorize)
    },
    shizukuErrorText = shizukuGrant.error?.let { stringResource(it) },
    itemAdbTitle = stringResource(R.string.onboarding_item_adb_title),
    itemAdbSubtitle = if (setup.writeSecureSettings) {
        stringResource(R.string.onboarding_item_adb_done_subtitle)
    } else {
        stringResource(R.string.onboarding_item_adb_pending_subtitle)
    },
    itemAdbAction = if (adbCopied) {
        stringResource(R.string.onboarding_item_adb_action_copied)
    } else {
        stringResource(R.string.onboarding_item_adb_action_copy)
    },
    batteryTitle = stringResource(R.string.onboarding_item_battery_title),
    batterySubtitle = stringResource(R.string.onboarding_item_battery_subtitle),
    batteryAction = stringResource(R.string.onboarding_item_battery_action),
    notifTitle = stringResource(R.string.onboarding_item_notifications_title),
    notifSubtitle = stringResource(R.string.onboarding_item_notifications_subtitle),
    notifAction = stringResource(R.string.onboarding_item_notifications_action),
    walkthroughEyebrow = stringResource(R.string.onboarding_walkthrough_eyebrow),
    walkthroughTitle = stringResource(R.string.onboarding_walkthrough_title),
    walkthroughSubtitle = stringResource(R.string.onboarding_walkthrough_subtitle),
    videoTitle = stringResource(R.string.onboarding_video_title),
    videoSubtitle = stringResource(R.string.onboarding_video_subtitle),
    videoDuration = stringResource(R.string.onboarding_video_duration),
    bullets = listOf(
        stringResource(R.string.onboarding_bullet_real),
        stringResource(R.string.onboarding_bullet_safe),
        stringResource(R.string.onboarding_bullet_fast),
    ),
    readyEyebrow = stringResource(R.string.onboarding_ready_eyebrow),
    readyTitle = stringResource(R.string.onboarding_ready_title),
    readySubtitle = stringResource(R.string.onboarding_ready_subtitle),
    readyCta = stringResource(R.string.onboarding_ready_cta),
    summaryMethodLabel = stringResource(R.string.onboarding_summary_method),
    summaryMethodValue = if (setup.writeSecureSettings) {
        stringResource(R.string.onboarding_summary_method_done)
    } else {
        stringResource(R.string.onboarding_summary_method_pending)
    },
    summaryPermLabel = stringResource(R.string.onboarding_summary_permissions),
    summaryPermValue = if (setup.requiredComplete) {
        stringResource(R.string.onboarding_summary_permissions_done)
    } else {
        stringResource(R.string.onboarding_summary_permissions_pending)
    },
    summaryAppsLabel = stringResource(R.string.onboarding_summary_apps),
    summaryAppsValue = if (watchedAppCount > 0) {
        pluralStringResource(R.plurals.onboarding_summary_apps_count, watchedAppCount, watchedAppCount)
    } else {
        stringResource(R.string.onboarding_summary_apps_none)
    },
)

/** Resolves the onboarding steps. Everyone sees the same ones; every setup item is optional. */
internal fun resolveWardenOnboardingSteps(
    copy: WardenOnboardingCopy,
    setup: SetupState,
    shizukuGrant: ShizukuGrantState,
    adbCommand: String,
    onOpenUsageAccess: () -> Unit,
    onShizukuAction: () -> Unit,
    onCopyAdbCommand: () -> Unit,
    onRequestBattery: () -> Unit,
    onRequestNotifications: () -> Unit,
    interactivePicker: @Composable (Modifier) -> Unit,
): List<OnboardingStep> {
    val shizukuStatus = when {
        setup.writeSecureSettings -> OnboardingSetupStatus.Completed
        shizukuGrant.busy -> OnboardingSetupStatus.InProgress
        copy.shizukuErrorText != null -> OnboardingSetupStatus.NeedsAttention(copy.shizukuErrorText)
        else -> OnboardingSetupStatus.Pending
    }

    val setupItems = buildList {
        add(
            OnboardingSetupItem(
                id = "usage_access",
                title = copy.usageTitle,
                subtitle = copy.usageSubtitle,
                actionLabel = copy.usageAction,
                status = if (setup.usageAccess) OnboardingSetupStatus.Completed else OnboardingSetupStatus.Pending,
                required = false,
                icon = OnboardingIcons.Shield,
                onAction = onOpenUsageAccess,
            ),
        )
        add(
            OnboardingSetupItem(
                id = "shizuku_grant",
                title = copy.itemShizukuTitle,
                subtitle = copy.itemShizukuSubtitle,
                actionLabel = copy.itemShizukuAction,
                status = shizukuStatus,
                required = false,
                icon = OnboardingIcons.Sparkle,
                onAction = onShizukuAction,
            ),
        )
        add(
            OnboardingSetupItem(
                id = "adb_grant",
                title = copy.itemAdbTitle,
                subtitle = copy.itemAdbSubtitle,
                actionLabel = copy.itemAdbAction,
                status = if (setup.writeSecureSettings) OnboardingSetupStatus.Completed else OnboardingSetupStatus.Pending,
                required = false,
                helperHint = adbCommand,
                icon = OnboardingIcons.Sparkle,
                onAction = onCopyAdbCommand,
            ),
        )
        add(
            OnboardingSetupItem(
                id = "battery",
                title = copy.batteryTitle,
                subtitle = copy.batterySubtitle,
                actionLabel = copy.batteryAction,
                status = if (setup.batteryUnrestricted) OnboardingSetupStatus.Completed else OnboardingSetupStatus.Pending,
                required = false,
                icon = OnboardingIcons.Check,
                onAction = onRequestBattery,
            ),
        )
        add(
            OnboardingSetupItem(
                id = "notifications",
                title = copy.notifTitle,
                subtitle = copy.notifSubtitle,
                actionLabel = copy.notifAction,
                status = if (setup.notificationsAllowed) OnboardingSetupStatus.Completed else OnboardingSetupStatus.Pending,
                required = false,
                icon = OnboardingIcons.Check,
                onAction = onRequestNotifications,
            ),
        )
    }

    return listOf(
        OnboardingStep.WalkthroughStep(
            id = "features",
            eyebrow = copy.featuresEyebrow,
            title = copy.featuresTitle,
            subtitle = copy.featuresSubtitle,
            media = OnboardingMedia.Graphic { WardenShieldRadarGraphic(it) },
            highlights = copy.features,
        ),
        OnboardingStep.SetupStep(
            id = "setup",
            eyebrow = copy.setupEyebrow,
            title = copy.setupTitle,
            subtitle = copy.setupSubtitle,
            media = OnboardingMedia.Graphic { ShieldPulseGraphic(it) },
            items = setupItems,
        ),
        OnboardingStep.WalkthroughStep(
            id = "how_it_works",
            eyebrow = copy.walkthroughEyebrow,
            title = copy.walkthroughTitle,
            subtitle = copy.walkthroughSubtitle,
            media = OnboardingMedia.Video(
                source = OnboardingVideoSource(
                    uri = "",
                    title = copy.videoTitle,
                    subtitle = copy.videoSubtitle,
                    durationLabel = copy.videoDuration,
                ),
                fallbackGraphic = { WardenLifecycleGraphic(it) },
            ),
            highlights = copy.bullets,
            interactiveDemo = interactivePicker,
        ),
        OnboardingStep.ReadyStep(
            id = "ready",
            eyebrow = copy.readyEyebrow,
            title = copy.readyTitle,
            subtitle = copy.readySubtitle,
            media = OnboardingMedia.Graphic { ChecklistSparkGraphic(it) },
            summaryItems = listOf(
                OnboardingSummaryHighlight(copy.summaryMethodLabel, copy.summaryMethodValue, OnboardingIcons.Shield),
                OnboardingSummaryHighlight(copy.summaryPermLabel, copy.summaryPermValue, OnboardingIcons.Check),
                OnboardingSummaryHighlight(copy.summaryAppsLabel, copy.summaryAppsValue, OnboardingIcons.Sparkle),
            ),
            primaryActionLabel = copy.readyCta,
        ),
    )
}
