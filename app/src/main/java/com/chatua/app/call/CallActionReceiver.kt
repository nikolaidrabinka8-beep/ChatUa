package com.chatua.app.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.chatua.app.ChatUaApp

/** Кнопка «Відхилити» в уведомлении о входящем звонке. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_DECLINE) {
            (context.applicationContext as ChatUaApp).container.calls.decline()
        }
    }

    companion object {
        const val ACTION_DECLINE = "com.chatua.app.CALL_DECLINE"
    }
}
