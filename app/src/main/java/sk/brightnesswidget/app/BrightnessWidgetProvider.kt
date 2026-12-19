package sk.brightnesswidget.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.RemoteViews
import android.widget.Toast
import java.io.File

class BrightnessWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_SET_BRIGHTNESS = "sk.brightnesswidget.app.ACTION_SET_BRIGHTNESS"
        const val EXTRA_VALUE = "brightness_value"
        const val BRIGHTNESS_PATH = "/sys/devices/platform/backlight/backlight/backlight/brightness"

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

            // 1. Kontrola povolenia WRITE_SETTINGS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(context)) {
                Toast.makeText(context, "Povoľte úpravu systémových nastavení", Toast.LENGTH_LONG).show()
                val permIntent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
                return
            }

            try {
                // 2. Manuálny režim jasu
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )

                // 3. Impulz cez DisplayManager (rovnako ako horná lišta)
                triggerSystemBrightness(context, targetValue)

                // 4. Zápis do systémových nastavení (aktualizuje posuvník v lište)
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    targetValue
                )

                // 5. Priamy zápis do hardvéru (súbor má práva 666, nepotrebuje su!)
                try {
                    File(BRIGHTNESS_PATH).writeText(targetValue.toString())
                } catch (e: Exception) {
                    Log.w("BrightnessWidget", "Priamy zápis do sysfs zlyhal: ${e.message}")
                }

                // 6. Okamžité prekreslenie widgetu
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, BrightnessWidgetProvider::class.java))
                updateWidget(context, manager, ids, targetValue)

            } catch (e: Exception) {
                Log.e("BrightnessWidget", "Chyba pri zmene jasu", e)
            }
        }
    }

    private fun triggerSystemBrightness(context: Context, value: Int) {
        try {
            val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            val methodInt = DisplayManager::class.java.getMethod("setTemporaryBrightness", Int::class.javaPrimitiveType)
            methodInt.invoke(displayManager, value)
        } catch (_: Exception) {
            try {
                val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                val methodFloat = DisplayManager::class.java.getMethod("setTemporaryBrightness", Int::class.javaPrimitiveType, Float::class.javaPrimitiveType)
                methodFloat.invoke(displayManager, 0, value / 255f)
            } catch (_: Exception) {
            }
        }
    }

    private fun readCurrentBrightness(context: Context): Int {
        return try {
            File(BRIGHTNESS_PATH).readText().trim().toInt()
        } catch (_: Exception) {
            try {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            } catch (_: Exception) {
                VAL_75
            }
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

        val activeColor = Color.parseColor("#38BDF8")
        val normalColor = Color.WHITE

        views.setTextColor(R.id.btn_5, if (current <= 35) activeColor else normalColor)
        views.setTextColor(R.id.btn_25, if (current in 36..120) activeColor else normalColor)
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
