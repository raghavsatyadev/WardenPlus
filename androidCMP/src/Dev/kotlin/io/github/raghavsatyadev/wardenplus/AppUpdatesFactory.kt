package io.github.raghavsatyadev.wardenplus

import android.content.Context
import io.github.raghavsatyadev.appkit.updater.AppUpdates
import io.github.raghavsatyadev.appkit.updater.GitHubReleasesClient
import io.github.raghavsatyadev.appkit.updater.android.AndroidGitHubUpdater

/** Side-loaded builds update themselves from GitHub Releases. */
fun createAppUpdates(context: Context): AppUpdates =
    AndroidGitHubUpdater(
        context = context,
        client = GitHubReleasesClient(
            owner = "raghavsatyadev",
            repo = "WardenPlus",
            userAgent = "WardenPlus/${BuildConfig.VERSION_NAME}",
        ),
        currentVersion = BuildConfig.VERSION_NAME,
    )
