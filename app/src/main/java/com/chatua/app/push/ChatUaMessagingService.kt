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
import com.chatua.app.ChatUaApp
import com.chatua.app.MainActivity
import com.chatua.app.R
import com.chatua.app.data.Locales
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Принимает push от Cloud Function (data-сообщение), даже когда приложение закрыто,
 * и показывает системное уведомление. Если приложение открыто — молчит.
 */
class ChatUaMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        (application as? ChatUaApp)?.container?.backend?.onNewPushToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val container = (application as ChatUaApp).container
        val settings = container.settings
        if (AppState.foreground || !settings.notificationsEnabled.value) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val chatId = message.data["chatId"] ?: return
        val context = Locales.wrap(this)
        val title = message.data["title"].orEmpty().ifBlank { context.getString(R.string.default_user) }
        val body = if (settings.notificationPreview.value) {
            message.data["body"].orEmpty()
        } else {
            context.getString(R.string.notif_new_message)
        }

        ensureChannel(context)
        val tap = PendingIntent.getActivity(
            this,
            chatId.hashCode(),
            Intent(this, MainActivity::class.java)
                .putExtra(EXTRA_CHAT, chatId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(tap)
            .build()
        NotificationManagerCompat.from(this).notify(chatId.hashCode(), notification)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_HIGH),
        )
    }

    companion object {
        const val CHANNEL_ID = "messages"
        const val EXTRA_CHAT = "chat_remote_id"
    }
}
