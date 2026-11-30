package com.animoon.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

object Prefs {
    private fun p() = Session.context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    var dataSaver: Boolean
        get() = p().getBoolean("data_saver", false)
        set(v) = p().edit().putBoolean("data_saver", v).apply()

    var notifications: Boolean
        get() = p().getBoolean("notifications", true)
        set(v) = p().edit().putBoolean("notifications", v).apply()

    /** -1 = not initialised yet (first poll only records the current position, no flood of old alerts). */
    var lastNotificationId: Int
        get() = p().getInt("last_notification_id", -1)
        set(v) = p().edit().putInt("last_notification_id", v).apply()
}

/** Set when a notification is tapped; the nav host consumes it. */
object DeepLink {
    val animeId = MutableStateFlow<Int?>(null)
}
