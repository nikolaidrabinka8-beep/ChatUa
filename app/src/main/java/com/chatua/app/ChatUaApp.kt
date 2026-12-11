package com.chatua.app

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.chatua.app.data.ChatDatabase
import com.chatua.app.data.ChatRepository
import com.chatua.app.data.FirebaseBackend
import com.chatua.app.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ChatUaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Ручной DI-контейнер: хватает для приложения такого размера. */
class AppContainer(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val database = Room.databaseBuilder(context, ChatDatabase::class.java, "chatua.db")
        .fallbackToDestructiveMigration()
        .build()

    val settings = SettingsStore(context)
    val backend = FirebaseBackend(context, database.chatDao(), scope, settings)
    val updater = com.chatua.app.update.Updater(context, CoroutineScope(SupervisorJob() + Dispatchers.Main))
    val repository = ChatRepository(context, database.chatDao(), scope, backend)
    val calls = com.chatua.app.call.CallManager(context.applicationContext, backend)

    init {
        scope.launch { repository.seedIfNeeded(settings) }
    }
}
