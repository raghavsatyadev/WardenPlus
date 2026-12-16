package io.github.raghavsatyadev.wardenplus

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.core.graphics.drawable.toBitmap
import io.github.raghavsatyadev.wardenplus.ui.AppInfo
import kotlinx.coroutines.runBlocking

/** Feeds the Protected apps widget's grid. Bound only by the system. */
class ProtectedGroupWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        ProtectedGroupWidgetFactory(applicationContext)
}

private class ProtectedGroupWidgetFactory(private val context: Context) :
    RemoteViewsService.RemoteViewsFactory {

    @Volatile
    private var apps: List<AppInfo> = emptyList()

    override fun onCreate() = Unit

    /** Runs on a binder thread, where blocking for the read is expected. */
    override fun onDataSetChanged() {
        apps = runBlocking { loadWatchedApps(context) }
    }

    override fun onDestroy() {
        apps = emptyList()
    }

    override fun getCount(): Int = apps.size

    override fun getViewAt(position: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_group_item)
        val app = apps.getOrNull(position) ?: return views
        val px = (ICON_DP * context.resources.displayMetrics.density).toInt()
        runCatching { context.packageManager.getApplicationIcon(app.packageName).toBitmap(px, px) }
            .onSuccess { views.setImageViewBitmap(R.id.group_item_icon, it) }
        views.setTextViewText(R.id.group_item_label, app.label)
        views.setTextColor(R.id.group_item_label, GroupWidgetColors.current(context).text)
        views.setContentDescription(R.id.group_item, context.getString(R.string.widget_open_cd, app.label))
        views.setOnClickFillInIntent(R.id.group_item, ProtectedLaunchActivity.groupFillIn(app.packageName))
        return views
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long =
        apps.getOrNull(position)?.packageName?.hashCode()?.toLong() ?: position.toLong()

    override fun hasStableIds(): Boolean = true

    private companion object {
        const val ICON_DP = 48
    }
}
