package com.chatua.app.call

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.chatua.app.MainActivity
import com.chatua.app.R
import kotlinx.coroutines.flow.MutableStateFlow

/** Держит микрофон (а при необходимости камеру и захват экрана) доступными, пока приложение свёрнуто. */
class CallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("call_active", getString(R.string.call_connected), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val open = PendingIntent.getActivity(
            this, 3,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, "call_active")
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setContentTitle(getString(R.string.call_connected))
            .setOngoing(true)
            .setContentIntent(open)
            .build()
        val screen = intent?.getBooleanExtra("screen", false) == true
        val camera = intent?.getBooleanExtra("camera", false) == true &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        var ok = false
        runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                if (screen) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                if (camera) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                startForeground(7, notification, type)
            } else {
                startForeground(7, notification)
            }
            ok = true
        }
        if (screen) screenReady.value = ok
        if (!ok) stopSelf()
        return START_NOT_STICKY
    }

    companion object {
        /** Становится true, когда служба с типом mediaProjection уже запущена и можно стартовать захват экрана. */
        val screenReady = MutableStateFlow(false)
    }
}
