package sk.brightnesswidget.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.provider.Settings
import android.widget.RemoteViews

class BrightnessWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_SET_BRIGHTNESS = "sk.brightnesswidget.app.ACTION_SET_BRIGHTNESS"
        const val EXTRA_VALUE = "brightness_value"

        // Hodnoty (20–255 podľa rozsahu vášho displeja)
        const val VAL_5 = 20
        const val VAL_25 = 64
        const val VAL_75 = 191
        const val VAL_100 = 255
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidget(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_SET_BRIGHTNESS) {
            val targetValue = intent.getIntExtra(EXTRA_VALUE, -1)
            if (targetValue < 0) return

            // 1. Overený príkaz pre vaše rádio (Hal9k / Microntek MTCE)
            val blightIntent = Intent("com.microntek.BLIGHT_SET").apply {
                putExtra("level", targetValue)
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            }
            context.sendBroadcast(blightIntent)

            // 2. Okamžité prekreslenie farieb na widgete
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, BrightnessWidgetProvider::class.java))
            updateWidget(context, manager, ids, targetValue)
        }
    }

    private fun readCurrentBrightness(context: Context): Int {
        return try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        } catch (_: Exception) {
            VAL_75
        }
    }

    private fun updateWidget(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
        forcedValue: Int? = null
    ) {
        if (ids.isEmpty()) return

        val current = forcedValue ?: readCurrentBrightness(context)
        val views = RemoteViews(context.packageName, R.layout.widget_brightness)

        // Jemná polopriehľadná modrá (70 %) pre aktívny jas, ostatné nechajú tlmenú bielu z XML
        val activeColor = Color.parseColor("#B338BDF8")
        val inactiveColor = Color.TRANSPARENT

        views.setInt(R.id.btn_5, "setColorFilter", if (current <= 35) activeColor else inactiveColor)
        views.setInt(R.id.btn_25, "setColorFilter", if (current in 36..120) activeColor else inactiveColor)
        views.setInt(R.id.btn_75, "setColorFilter", if (current in 121..220) activeColor else inactiveColor)
        views.setInt(R.id.btn_100, "setColorFilter", if (current > 220) activeColor else inactiveColor)

        views.setOnClickPendingIntent(R.id.btn_5, createPendingIntent(context, 1, VAL_5))
        views.setOnClickPendingIntent(R.id.btn_25, createPendingIntent(context, 2, VAL_25))
        views.setOnClickPendingIntent(R.id.btn_75, createPendingIntent(context, 3, VAL_75))
        views.setOnClickPendingIntent(R.id.btn_100, createPendingIntent(context, 4, VAL_100))

        manager.updateAppWidget(ids, views)
    }

    private fun createPendingIntent(context: Context, requestCode: Int, value: Int): PendingIntent {
        val intent = Intent(context, BrightnessWidgetProvider::class.java).apply {
            action = ACTION_SET_BRIGHTNESS
            putExtra(EXTRA_VALUE, value)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, requestCode, intent, flags)
    }
}
