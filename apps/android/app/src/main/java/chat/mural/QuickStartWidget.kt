package chat.mural

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import chat.mural.core.DailySuggestion

/**
 * Home-screen widget: today's suggestion (a topic to talk about, a lesson or a review) plus a plain Talk button.
 * The app publishes the suggestion whenever learning changes; the widget only displays it.
 */
class QuickStartWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val kind = prefs.getString(KIND, null)?.let { runCatching { DailySuggestion.Kind.valueOf(it) }.getOrNull() } ?: DailySuggestion.Kind.free
        val title = prefs.getString(TITLE, null).orEmpty()
        val key = prefs.getString(KEY, null)
        val views = RemoteViews(context.packageName, R.layout.widget_quick_start)
        views.setTextViewText(R.id.widget_label, context.getString(when (kind) {
            DailySuggestion.Kind.talk -> R.string.widget_kind_talk
            DailySuggestion.Kind.review -> R.string.widget_kind_review
            DailySuggestion.Kind.lesson -> R.string.widget_kind_lesson
            DailySuggestion.Kind.free -> R.string.widget_kind_free
        }))
        views.setTextViewText(R.id.widget_title, title.ifBlank { context.getString(R.string.widget_description) })
        views.setOnClickPendingIntent(R.id.widget_root, pending(context, 1, kind, key))
        views.setOnClickPendingIntent(R.id.widget_talk, pending(context, 2, DailySuggestion.Kind.free, null))
        ids.forEach { manager.updateAppWidget(it, views) }
    }

    companion object {
        const val ACTION_QUICK_START = "chat.mural.action.QUICK_START"
        const val EXTRA_KIND = "chat.mural.extra.KIND"
        const val EXTRA_KEY = "chat.mural.extra.KEY"
        private const val PREFS = "mural_widget"
        private const val KIND = "kind"; private const val TITLE = "title"; private const val KEY = "key"

        private fun pending(context: Context, code: Int, kind: DailySuggestion.Kind, key: String?): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).setAction(ACTION_QUICK_START)
                .putExtra(EXTRA_KIND, kind.name).putExtra(EXTRA_KEY, key)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        /** Stores the suggestion and redraws any widgets; cheap enough to call on every change. */
        fun publish(context: Context, suggestion: DailySuggestion) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getString(KIND, null) == suggestion.kind.name && prefs.getString(TITLE, null) == suggestion.title &&
                prefs.getString(KEY, null) == suggestion.key) return
            prefs.edit().putString(KIND, suggestion.kind.name).putString(TITLE, suggestion.title).putString(KEY, suggestion.key).apply()
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, QuickStartWidget::class.java))
            if (ids.isNotEmpty()) QuickStartWidget().onUpdate(context, manager, ids)
        }
    }
}
