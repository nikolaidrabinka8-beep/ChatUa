package com.chatua.app.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.chatua.app.MainActivity
import com.chatua.app.R
import com.chatua.app.data.Locales
import com.chatua.app.data.SettingsStore

/** Показывает системное уведомление о сообщении (из FCM или из фоновой службы). */
object Notifier {
    const val CHANNEL_ID = "messages"
    const val SERVICE_CHANNEL_ID = "background"
    const val EXTRA_CHAT = "chat_remote_id"

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun showMessage(
        base: Context, settings: SettingsStore, chatRemoteId: String, title: String, text: String,
        silent: Boolean = false, hidePreview: Boolean = false,
    ) {
        if (AppState.foreground || !settings.notificationsEnabled.value || !canNotify(base)) return
        val context = Locales.wrap(base)
        val name = title.ifBlank { context.getString(R.string.default_user) }
        val body = if (settings.notificationPreview.value && !hidePreview) text else context.getString(R.string.notif_new_message)

        if (Build.VERSION.SDK_INT >= 26) {
            base.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, context.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_HIGH),
            )
        }
        val tap = PendingIntent.getActivity(
            base,
            chatRemoteId.hashCode(),
            Intent(base, MainActivity::class.java)
                .putExtra(EXTRA_CHAT, chatRemoteId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(base, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setContentTitle(name)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setSilent(silent)
            .setContentIntent(tap)
            .build()
        // Без разрешения на уведомления (Android 13+) notify бросает SecurityException.
        runCatching { NotificationManagerCompat.from(base).notify(chatRemoteId.hashCode(), notification) }
    }

    fun cancelChat(context: Context, chatRemoteId: String) {
        NotificationManagerCompat.from(context).cancel(chatRemoteId.hashCode())
    }
}
