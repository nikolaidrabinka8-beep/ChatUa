package com.chatua.app.push

import com.chatua.app.ChatUaApp
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** Принимает push от Cloud Function (если она развёрнута) и показывает уведомление. */
class ChatUaMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        (application as? ChatUaApp)?.container?.backend?.onNewPushToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val container = (application as ChatUaApp).container
        val chatId = message.data["chatId"] ?: return
        Notifier.showMessage(
            this, container.settings, chatId,
            message.data["title"].orEmpty(), message.data["body"].orEmpty(),
        )
    }

    companion object {
        const val EXTRA_CHAT = Notifier.EXTRA_CHAT
    }
}
