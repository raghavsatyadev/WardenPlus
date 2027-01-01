package io.github.raghavsatyadev.wardenplus

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import io.github.raghavsatyadev.wardenplus.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The Protected apps widget: every watched app in a scrolling, resizable grid. Columns (1-5) and
 * tile size (compact / regular / large) adapt to the widget's available width, height and app
 * count. Stores nothing: the apps come from the config, and [updateAll] redraws when they or the
 * theme change.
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
        private const val EXTRA_REDRAW = "redraw"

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
                for (id in ids) runCatching { manager.updateAppWidget(id, sized(context, manager, id, count)) }
            }
        }

        private fun sized(context: Context, manager: AppWidgetManager, id: Int, count: Int): RemoteViews {
            val redraw = System.currentTimeMillis()
            val options = manager.getAppWidgetOptions(id)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val reportedSizes = reportedSizes(options)
                if (reportedSizes.isNotEmpty()) {
                    val map = reportedSizes.associateWith { size ->
                        val layout = GroupWidgetLayout.forSize(size.width.toInt(), size.height.toInt(), count)
                        views(context, id, count, layout, redraw)
                    }
                    return RemoteViews(map)
                }
            }
            val layout = GroupWidgetLayout.forWidget(context, manager, id, count)
            return views(context, id, count, layout, redraw)
        }

        private fun reportedSizes(options: Bundle): List<SizeF> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return emptyList()
            val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
            } else {
                @Suppress("DEPRECATION")
                options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            }
            return list.orEmpty().filter { it.width > 0f && it.height > 0f }
        }

        private fun views(
            context: Context,
            id: Int,
            count: Int,
            layout: GroupWidgetLayout,
            redraw: Long,
        ): RemoteViews {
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
            // Unique data per widget and per redraw: a new adapter always loads fresh tiles. Don't go
            // back to notifyAppWidgetViewDataChanged: with it, on the Android 18 beta, the widget kept
            // its old colors and dead tap intents after a force stop.
            val adapter = Intent(context, ProtectedGroupWidgetService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(EXTRA_REDRAW, redraw)
            adapter.data = Uri.parse(adapter.toUri(Intent.URI_INTENT_SCHEME))
            return RemoteViews(context.packageName, layout.gridLayoutRes).apply {
                setInt(android.R.id.background, "setBackgroundResource", colors.background)
                setViewVisibility(R.id.group_header, if (layout.showHeader) View.VISIBLE else View.GONE)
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
    }
}

/** Item size tier for the group widget's grid cells. */
internal enum class WidgetItemTier(
    @LayoutRes val layoutRes: Int,
    val iconBitmapDp: Int,
) {
    COMPACT(R.layout.widget_group_item_compact, 48),
    REGULAR(R.layout.widget_group_item, 64),
    LARGE(R.layout.widget_group_item_large, 72),
}

/**
 * Responsive grid geometry computed from the widget's available space and app count.
 * Expands to 3xX / 4xX / 5xX as width grows, avoids empty columns when few apps are watched,
 * and scales tile icons and text up when each cell has generous room.
 */
internal data class GroupWidgetLayout(
    val columns: Int,
    val showHeader: Boolean,
    val tier: WidgetItemTier,
) {
    @get:LayoutRes
    val gridLayoutRes: Int
        get() = when (columns) {
            1 -> R.layout.widget_group_cols_1
            2 -> R.layout.widget_group_cols_2
            4 -> R.layout.widget_group_cols_4
            5 -> R.layout.widget_group_cols_5
            else -> R.layout.widget_group
        }

    companion object {
        private const val DEFAULT_WIDTH_DP = 250
        private const val DEFAULT_HEIGHT_DP = 180
        private const val HEADER_HEIGHT_DP = 140

        fun forWidget(
            context: Context,
            manager: AppWidgetManager?,
            appWidgetId: Int,
            appCount: Int,
        ): GroupWidgetLayout {
            val options = if (manager != null && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                manager.getAppWidgetOptions(appWidgetId)
            } else {
                Bundle.EMPTY
            }
            val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val rawWidth = options.getInt(
                if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
                0,
            )
            val rawHeight = options.getInt(
                if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,
                0,
            )
            val widthDp = if (rawWidth > 0) rawWidth else DEFAULT_WIDTH_DP
            val heightDp = if (rawHeight > 0) rawHeight else DEFAULT_HEIGHT_DP
            return forSize(widthDp, heightDp, appCount)
        }

        fun forSize(widthDp: Int, heightDp: Int, appCount: Int): GroupWidgetLayout {
            val showHeader = heightDp >= HEADER_HEIGHT_DP
            val gridWidthDp = (widthDp - 8).coerceAtLeast(80)
            val gridHeightDp = (heightDp - if (showHeader) 60 else 8).coerceAtLeast(48)

            val maxColumns = when {
                gridWidthDp < 130 -> 1
                gridWidthDp < 190 -> 2
                gridWidthDp < 295 -> 3
                gridWidthDp < 420 -> 4
                else -> 5
            }
            val columns = if (appCount > 0) maxColumns.coerceAtMost(appCount) else maxColumns
            val cellWidthDp = gridWidthDp / columns

            // GridView scrolls vertically, so size tiles for comfortable icons based on cell width
            // and widget height rather than shrinking every tile to fit all apps on one page.
            val tier = when {
                gridHeightDp < 92 || cellWidthDp < 68 -> WidgetItemTier.COMPACT
                cellWidthDp >= 96 && gridHeightDp >= 140 -> WidgetItemTier.LARGE
                else -> WidgetItemTier.REGULAR
            }
            return GroupWidgetLayout(columns = columns, showHeader = showHeader, tier = tier)
        }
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
