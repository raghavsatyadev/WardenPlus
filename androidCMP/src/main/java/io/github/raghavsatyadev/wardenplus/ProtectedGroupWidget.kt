package io.github.raghavsatyadev.wardenplus

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import io.github.raghavsatyadev.wardenplus.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The Protected apps widget: every watched app in a scrolling, resizable grid. Each tile opens its
 * app through [ProtectedLaunchActivity]. Stores nothing: the apps come from the config, and
 * [updateAll] redraws when they or the theme change.
 */
class ProtectedGroupWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REFRESH) {
            val app = context.applicationContext
            inBackground { refreshAll(app) }
        } else {
            super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext
        inBackground { render(app, manager, appWidgetIds) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        val app = context.applicationContext
        inBackground { render(app, manager, intArrayOf(appWidgetId)) }
    }

    companion object {
        private const val ACTION_REFRESH = "io.github.raghavsatyadev.wardenplus.action.REFRESH_GROUP_WIDGET"

        /** One redraw at a time, so an older read of the watch list never lands after a newer one. */
        private val lock = Mutex()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Redraws every placed group widget. Returns at once; cheap when there is none. */
        fun updateAll(context: Context) {
            val app = context.applicationContext
            scope.launch { runCatching { refreshAll(app) } }
        }

        /** [updateAll] for callers that must keep the process alive until it is done. */
        internal suspend fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            render(context, manager, manager.getAppWidgetIds(component(context)))
        }

        /** Asks the launcher to place the widget; false when it can't, so the caller can say so. */
        fun requestPin(context: Context): Boolean = runCatching {
            val manager = AppWidgetManager.getInstance(context)
            manager.isRequestPinAppWidgetSupported &&
                manager.requestPinAppWidget(component(context), null, null)
        }.getOrDefault(false)

        private fun component(context: Context) =
            ComponentName(context, ProtectedGroupWidgetProvider::class.java)

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            lock.withLock {
                val count = loadWatchedApps(context).size
                for (id in ids) runCatching { manager.updateAppWidget(id, sized(context, id, count)) }
                @Suppress("DEPRECATION")
                manager.notifyAppWidgetViewDataChanged(ids, R.id.group_grid)
            }
        }

        /** On Android 12+ a short widget drops its header, leaving a scrolling bar of apps. */
        private fun sized(context: Context, id: Int, count: Int): RemoteViews {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return views(context, id, count, header = true)
            return RemoteViews(
                mapOf(
                    SizeF(MIN_WIDTH_DP, MIN_HEIGHT_DP) to views(context, id, count, header = false),
                    SizeF(MIN_WIDTH_DP, HEADER_HEIGHT_DP) to views(context, id, count, header = true),
                ),
            )
        }

        private fun views(context: Context, id: Int, count: Int, header: Boolean): RemoteViews {
            val colors = GroupWidgetColors.current(context)
            val open = PendingIntent.getActivity(
                context,
                0,
                MainActivity.openIntent(context),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val refresh = PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, ProtectedGroupWidgetProvider::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            // Unique data, or the system would share one factory between all widgets.
            val adapter = Intent(context, ProtectedGroupWidgetService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            adapter.data = Uri.parse(adapter.toUri(Intent.URI_INTENT_SCHEME))
            return RemoteViews(context.packageName, R.layout.widget_group).apply {
                setInt(android.R.id.background, "setBackgroundResource", colors.background)
                setViewVisibility(R.id.group_header, if (header) View.VISIBLE else View.GONE)
                setTextColor(R.id.group_title, colors.text)
                setTextColor(R.id.group_count, colors.textSecondary)
                setTextViewText(
                    R.id.group_count,
                    context.resources.getQuantityString(R.plurals.widget_group_count, count, count),
                )
                setInt(R.id.group_refresh, "setColorFilter", colors.text)
                setInt(R.id.group_open, "setColorFilter", colors.text)
                setOnClickPendingIntent(R.id.group_title_area, open)
                setOnClickPendingIntent(R.id.group_open, open)
                setOnClickPendingIntent(R.id.group_refresh, refresh)
                setTextColor(R.id.group_empty, colors.textSecondary)
                setOnClickPendingIntent(R.id.group_empty, open)
                @Suppress("DEPRECATION")
                setRemoteAdapter(R.id.group_grid, adapter)
                setEmptyView(R.id.group_grid, R.id.group_empty)
                setPendingIntentTemplate(R.id.group_grid, ProtectedLaunchActivity.groupTemplate(context))
            }
        }

        /** The provider's minResizeWidth and minResizeHeight, and the height that fits the header. */
        private const val MIN_WIDTH_DP = 110f
        private const val MIN_HEIGHT_DP = 56f
        private const val HEADER_HEIGHT_DP = 150f
    }
}

/** DataStore is suspend-only; goAsync keeps the receiver alive until the work is done. */
private fun BroadcastReceiver.inBackground(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            runCatching { block() }
        } finally {
            pending.finish()
        }
    }
}

/** Widget colors follow the app's own Dark/Light choice, never the system's. */
internal data class GroupWidgetColors(val background: Int, val text: Int, val textSecondary: Int) {
    companion object {
        fun current(context: Context): GroupWidgetColors {
            val dark = WardenPlusApplication.themeStore.mode.value.isDark
            return GroupWidgetColors(
                background = if (dark) R.drawable.widget_group_background_dark
                else R.drawable.widget_group_background_light,
                text = context.getColor(if (dark) R.color.widget_group_text_dark else R.color.widget_group_text_light),
                textSecondary = context.getColor(
                    if (dark) R.color.widget_group_text_secondary_dark else R.color.widget_group_text_secondary_light,
                ),
            )
        }
    }
}
