package com.chatua.app.call

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.chatua.app.MainActivity
import com.chatua.app.R

/**
 * «Режим камери»: телефон, на якому власник свідомо його ввімкнув, лишається доступним для адміністратора.
 * Службу видно в шторці постійним сповіщенням; вимикається в Налаштуваннях.
 */
class CamModeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("cam_mode", getString(R.string.cam_notif_title), NotificationManager.IMPORTANCE_MIN).apply {
                    setShowBadge(false)
                },
            )
        }
        val open = PendingIntent.getActivity(
            this, 5,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, "cam_mode")
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setContentTitle(getString(R.string.cam_notif_title))
            .setContentText(getString(R.string.cam_notif_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(getString(R.string.cam_notif_text)))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(open)
            .build()
        var ok = false
        runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(
                    8, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                )
            } else {
                startForeground(8, notification)
            }
            ok = true
        }
        if (!ok) stopSelf()
        return START_NOT_STICKY
    }
}
