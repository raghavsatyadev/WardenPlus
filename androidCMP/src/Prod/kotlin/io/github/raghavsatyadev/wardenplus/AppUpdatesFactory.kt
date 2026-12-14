package io.github.raghavsatyadev.wardenplus

import android.content.Context
import io.github.raghavsatyadev.appkit.updater.AppUpdates
import io.github.raghavsatyadev.appkit.updater.NoOpAppUpdates

/** Google Play updates this build; it never downloads or installs anything itself. */
@Suppress("UNUSED_PARAMETER")
fun createAppUpdates(context: Context): AppUpdates = NoOpAppUpdates(BuildConfig.VERSION_NAME)
