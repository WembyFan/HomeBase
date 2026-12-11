package com.homebase.app.system

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.homebase.app.MainActivity
import com.homebase.app.R
import com.homebase.app.data.HomeData
import com.homebase.app.data.HomeStore
import com.homebase.app.data.nextCollection
import com.homebase.app.data.upcoming
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** Home-screen widget: weather, bins, what's due and the shopping count. */
class HomeWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        HomeStore.init(context)
        val views = build(context, HomeStore.current, LocalDate.now())
        ids.forEach { manager.updateAppWidget(it, views) }
    }

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, HomeWidget::class.java))
            if (ids.isEmpty()) return
            HomeStore.init(context)
            val views = build(context, HomeStore.current, LocalDate.now())
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        fun lines(context: Context, d: HomeData, today: LocalDate): List<String> {
            val out = mutableListOf<String>()
            d.bins.nextCollection(today)?.let { (day, bins) ->
                val days = ChronoUnit.DAYS.between(today, day)
                if (days <= 2) {
                    val whenText = when (days) { 0L -> "Today"; 1L -> "Tomorrow"; else -> day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault()) }
                    out += "🗑️ $whenText: ${bins.joinToString(" + ") { it.name }}"
                }
            }
            d.upcoming(today, 7).take(3).forEach { out += "📅 ${it.title} · ${it.detail}" }
            val toBuy = d.shopping.count { !it.done }
            if (toBuy > 0) out += "🛒 $toBuy to buy"
            if (d.deliveries.any { !it.delivered }) out += "📦 ${d.deliveries.count { !it.delivered }} on the way"
            if (out.isEmpty()) out += "Nothing due. Tap to open Home Base."
            return out
        }

        private fun build(context: Context, d: HomeData, today: LocalDate): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget_home)
            val date = today.format(DateTimeFormatter.ofPattern("EEEE d MMM", Locale.getDefault()))
            val w = Weather.cached(context)
            val weather = w?.let { val (icon, _) = Weather.describe(it.code); "  $icon ${it.temp.roundToInt()}°" } ?: ""
            v.setTextViewText(R.id.widget_title, date + weather)
            v.setTextViewText(R.id.widget_body, lines(context, d, today).take(6).joinToString("\n"))
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            v.setOnClickPendingIntent(R.id.widget_root, open)
            return v
        }
    }
}
