package io.github.raghavsatyadev.wardenplus

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.core.graphics.drawable.toBitmap
import io.github.raghavsatyadev.wardenplus.ui.AppInfo
import kotlinx.coroutines.runBlocking

/** Feeds the Protected apps widget's grid. Bound only by the system. */
class ProtectedGroupWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        return ProtectedGroupWidgetFactory(applicationContext, widgetId)
    }
}

private class ProtectedGroupWidgetFactory(
    private val context: Context,
    private val appWidgetId: Int,
) : RemoteViewsService.RemoteViewsFactory {

    @Volatile
    private var apps: List<AppInfo> = emptyList()

    @Volatile
    private var tier: WidgetItemTier = WidgetItemTier.REGULAR

    override fun onCreate() = Unit

    /** Runs on a binder thread, where blocking for the read is expected. */
    override fun onDataSetChanged() {
        val loaded = runBlocking { loadWatchedApps(context) }
        apps = loaded
        tier = GroupWidgetLayout.forWidget(
            context = context,
            manager = AppWidgetManager.getInstance(context),
            appWidgetId = appWidgetId,
            appCount = loaded.size,
        ).tier
    }

    override fun onDestroy() {
        apps = emptyList()
    }

    override fun getCount(): Int = apps.size

    override fun getViewAt(position: Int): RemoteViews {
        val currentTier = tier
        val views = RemoteViews(context.packageName, currentTier.layoutRes)
        val app = apps.getOrNull(position) ?: return views
        val px = (currentTier.iconBitmapDp * context.resources.displayMetrics.density).toInt()
        runCatching { context.packageManager.getApplicationIcon(app.packageName).toBitmap(px, px) }
            .onSuccess { views.setImageViewBitmap(R.id.group_item_icon, it) }
        views.setTextViewText(R.id.group_item_label, app.label)
        views.setTextColor(R.id.group_item_label, GroupWidgetColors.current(context).text)
        views.setContentDescription(R.id.group_item, context.getString(R.string.widget_open_cd, app.label))
        views.setOnClickFillInIntent(R.id.group_item, ProtectedLaunchActivity.groupFillIn(app.packageName))
        return views
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = WidgetItemTier.entries.size

    override fun getItemId(position: Int): Long =
        apps.getOrNull(position)?.packageName?.hashCode()?.toLong() ?: position.toLong()

    override fun hasStableIds(): Boolean = true
}
