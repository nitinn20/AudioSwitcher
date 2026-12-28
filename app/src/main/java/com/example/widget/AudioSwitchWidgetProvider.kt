package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.example.R
import com.example.audio.AudioRoute
import com.example.audio.AudioRouteManager
import com.example.audio.AudioRoutePreferences

/**
 * Compact 2x1 home screen widget allowing one-tap audio output toggling between
 * Phone Speaker and Bluetooth without disconnecting Bluetooth.
 */
class AudioSwitchWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (widgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_AUDIO_ROUTE) {
            AudioRouteManager.getInstance(context).toggleRoute()
            updateAllWidgets(context)
        }
    }

    companion object {
        const val ACTION_TOGGLE_AUDIO_ROUTE = "com.example.action.TOGGLE_AUDIO_ROUTE"
        private const val REQUEST_CODE_TOGGLE = 2201

        fun updateAllWidgets(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val componentName = ComponentName(appContext, AudioSwitchWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(componentName)
            for (id in ids) {
                updateWidget(appContext, manager, id)
            }
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val route = AudioRoutePreferences.getSelectedRoute(context)
            val isSpeaker = route == AudioRoute.SPEAKER
            val lastBtName = AudioRoutePreferences.getLastBluetoothName(context)

            val views = RemoteViews(context.packageName, R.layout.widget_audio_switch)

            val bgRes = if (isSpeaker) R.drawable.widget_bg_speaker else R.drawable.widget_bg_bluetooth
            val iconRes = if (isSpeaker) R.drawable.ic_phone_speaker else R.drawable.ic_bluetooth_audio
            val dotRes = if (isSpeaker) R.drawable.widget_dot_speaker else R.drawable.widget_dot_bluetooth
            val accentColor = ContextCompat.getColor(
                context,
                if (isSpeaker) R.color.speaker_amber else R.color.bt_cyan
            )
            val labelText = if (isSpeaker) {
                context.getString(R.string.widget_label_speaker)
            } else {
                context.getString(R.string.widget_label_bluetooth)
            }
            val sublabelText = when {
                isSpeaker -> "Active • Tap for BT"
                !lastBtName.isNullOrBlank() -> lastBtName
                else -> "Tap for Speaker"
            }

            views.setInt(R.id.widget_root, "setBackgroundResource", bgRes)
            views.setImageViewResource(R.id.widget_icon, iconRes)
            views.setInt(R.id.widget_icon, "setColorFilter", accentColor)
            views.setImageViewResource(R.id.widget_status_dot, dotRes)
            views.setTextViewText(R.id.widget_label, labelText)
            views.setTextViewText(R.id.widget_sublabel, sublabelText)

            val toggleIntent = Intent(context, AudioSwitchWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_AUDIO_ROUTE
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                REQUEST_CODE_TOGGLE,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
