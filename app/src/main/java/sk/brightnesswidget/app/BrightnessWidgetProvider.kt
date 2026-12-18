package sk.brightnesswidget.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.widget.RemoteViews
import java.io.DataOutputStream
import java.io.File
import kotlin.concurrent.thread

class BrightnessWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_SET_BRIGHTNESS = "sk.brightnesswidget.app.ACTION_SET_BRIGHTNESS"
        const val EXTRA_VALUE = "brightness_value"
        const val BRIGHTNESS_PATH = "/sys/devices/platform/backlight/backlight/backlight/brightness"

        // Hodnoty (5–255)
        const val VAL_5 = 5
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

            val pending = goAsync()
            thread {
                try {
                    setBrightnessRoot(targetValue)

                    val manager = AppWidgetManager.getInstance(context)
                    val ids = manager.getAppWidgetIds(ComponentName(context, BrightnessWidgetProvider::class.java))
                    updateWidget(context, manager, ids, targetValue)
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    try { pending.finish() } catch (_: Exception) { }
                }
            }
        }
    }

    private fun setBrightnessRoot(value: Int) {
        val process = Runtime.getRuntime().exec("su")
        DataOutputStream(process.outputStream).use { os ->
            // 1. Vypne automatický/nočný režim jasu
            os.writeBytes("settings put system screen_brightness_mode 0\n")
            os.writeBytes("settings put system screen_brightness $value\n")
            
            // 2. Priamy zápis do sysfs (s prepočtom podľa max_brightness, ak nie je 255)
            os.writeBytes("MAX=$(cat /sys/devices/platform/backlight/backlight/backlight/max_brightness 2>/dev/null || echo 255)\n")
            os.writeBytes("SCALED=$(( $value * \$MAX / 255 ))\n")
            os.writeBytes("echo \$SCALED > $BRIGHTNESS_PATH\n")
            
            // 3. Systémový príkaz pre MTC/Hal9k MCU (rovnaký, aký používa posuvník v hornej lište)
            os.writeBytes("am broadcast -a com.microntek.BLIGHT --ei value $value\n")
            
            os.writeBytes("exit\n")
            os.flush()
        }
        process.waitFor()
    }

    private fun readCurrentBrightness(): Int {
        return try {
            File(BRIGHTNESS_PATH).readText().trim().toInt()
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
        val current = forcedValue ?: readCurrentBrightness()
        val views = RemoteViews(context.packageName, R.layout.widget_brightness)

        val activeColor = Color.parseColor("#38BDF8")
        val normalColor = Color.WHITE

        views.setTextColor(R.id.btn_5, if (current <= 30) activeColor else normalColor)
        views.setTextColor(R.id.btn_25, if (current in 31..120) activeColor else normalColor)
        views.setTextColor(R.id.btn_75, if (current in 121..220) activeColor else normalColor)
        views.setTextColor(R.id.btn_100, if (current > 220) activeColor else normalColor)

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
