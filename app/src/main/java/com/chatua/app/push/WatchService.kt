package com.chatua.app.push

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.Locales

/**
 * Фоновая служба: держит процесс живым, пока приложение закрыто. Слушатели Firestore в
 * [com.chatua.app.data.FirebaseBackend] продолжают получать сообщения, а бэкенд показывает уведомления.
 * Работает без Cloud Functions и тарифа Blaze.
 */
class WatchService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val context = Locales.wrap(this)
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(
                    Notifier.SERVICE_CHANNEL_ID,
                    context.getString(R.string.notif_service_channel),
                    NotificationManager.IMPORTANCE_MIN,
                ),
            )
        }
        val notification: Notification = NotificationCompat.Builder(this, Notifier.SERVICE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setContentText(context.getString(R.string.watch_notification))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setSilent(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
        return START_STICKY
    }

    companion object {
        /** Включает или выключает службу по текущим настройкам и состоянию входа. */
        fun sync(context: Context) {
            val app = context.applicationContext as? ChatUaApp ?: return
            val container = app.container
            val want = container.backend.isConfigured &&
                container.backend.user.value != null &&
                container.settings.notificationsEnabled.value &&
                container.settings.backgroundService.value
            val intent = Intent(context, WatchService::class.java)
            runCatching {
                if (want) ContextCompat.startForegroundService(context, intent) else context.stopService(intent)
            }
        }
    }
}
