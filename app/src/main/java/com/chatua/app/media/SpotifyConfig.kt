package com.chatua.app.media

import com.chatua.app.BuildConfig

/** Облікові дані застосунку ChatUa в Spotify Dashboard (Client ID не є секретом, Client Secret передається тільки через CI-секрет). */
object SpotifyConfig {
    const val CLIENT_ID: String = BuildConfig.SPOTIFY_CLIENT_ID
    const val CLIENT_SECRET: String = BuildConfig.SPOTIFY_CLIENT_SECRET
    const val REDIRECT_URI: String = "chatua://spotify-callback"

    /** true, якщо застосунок взагалі налаштований для Spotify (секрети задані в CI). */
    val isConfigured: Boolean get() = CLIENT_ID.isNotBlank() && CLIENT_SECRET.isNotBlank()
}
