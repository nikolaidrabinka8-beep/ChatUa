package com.chatua.app.data

import android.content.Context
import com.chatua.app.R

/** Варианты таймера автоудаления (секунды); 0 — выключено. */
object Ttl {
    val options = listOf(0, 3600, 86_400, 604_800, 2_592_000)

    fun label(context: Context, seconds: Int): String = context.getString(
        when (seconds) {
            3600 -> R.string.ttl_hour
            86_400 -> R.string.ttl_day
            604_800 -> R.string.ttl_week
            2_592_000 -> R.string.ttl_month
            else -> R.string.ttl_off
        },
    )
}
