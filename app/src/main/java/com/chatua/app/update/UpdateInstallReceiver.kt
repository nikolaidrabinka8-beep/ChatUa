package com.chatua.app.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import com.chatua.app.ChatUaApp

/**
 * Колбэк от PackageInstaller.Session после commit(): когда он просит подтверждение —
 * показываем системный диалог «Оновити» (единственный шаг, без «встановлення невідомого
 * застосунку» щоразу), когда успех/отказ — сообщаем об этом Updater'у.
 */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as ChatUaApp).container.updater
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirm) }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> updater.onInstalled()
            else -> updater.onInstallFailed()
        }
    }
}
