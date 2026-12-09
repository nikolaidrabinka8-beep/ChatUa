package com.chatua.app.push

/** Видно ли приложение прямо сейчас: если да, системное уведомление не нужно. */
object AppState {
    @Volatile
    var foreground: Boolean = false
}
