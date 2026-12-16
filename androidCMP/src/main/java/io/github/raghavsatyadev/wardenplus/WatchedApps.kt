package io.github.raghavsatyadev.wardenplus

import android.content.Context
import io.github.raghavsatyadev.wardenplus.ui.AppInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Watched apps that can be opened right now, sorted by name, for the group shortcut and widget.
 * Read-only: an unreadable config gives an empty list.
 */
internal suspend fun loadWatchedApps(context: Context): List<AppInfo> = withContext(Dispatchers.IO) {
    val targets = try {
        ConfigStore(context.applicationContext).config.first().targetPackages
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptySet()
    }
    val pm = context.packageManager
    targets
        .filter { runCatching { pm.getLaunchIntentForPackage(it) }.getOrNull() != null }
        .mapNotNull { pkg -> pm.labelOrNull(pkg)?.let { AppInfo(pkg, it) } }
        .sortedBy { it.label.lowercase() }
}
