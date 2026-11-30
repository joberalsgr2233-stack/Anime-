package com.animoon.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Holds the signed-in user and JWT. Stored in app-private storage. */
object Session {
    private lateinit var app: Context
    private val _token = MutableStateFlow<String?>(null)
    val token: StateFlow<String?> = _token.asStateFlow()
    private val _user = MutableStateFlow<UserInfo?>(null)
    val user: StateFlow<UserInfo?> = _user.asStateFlow()

    val isLoggedIn: Boolean get() = _token.value != null
    val context: Context get() = app

    private fun prefs() = app.getSharedPreferences("session", Context.MODE_PRIVATE)

    fun init(c: Context) {
        app = c.applicationContext
        val p = prefs()
        val t = p.getString("token", null)
        val name = p.getString("username", null)
        if (t != null && name != null) {
            _user.value = UserInfo(p.getInt("id", 0), p.getString("email", "") ?: "", name, p.getString("role", "user") ?: "user")
            _token.value = t
        }
    }

    fun save(token: String, user: UserInfo) {
        prefs().edit()
            .putString("token", token).putInt("id", user.id).putString("email", user.email)
            .putString("username", user.username).putString("role", user.role).apply()
        _user.value = user
        _token.value = token
    }

    fun logout() {
        if (!::app.isInitialized) return
        prefs().edit().clear().apply()
        ProgressStore.clearAll(app)
        Prefs.lastNotificationId = -1
        _user.value = null
        _token.value = null
    }
}
