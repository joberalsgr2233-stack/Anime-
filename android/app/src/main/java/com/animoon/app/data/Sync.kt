package com.animoon.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Background sync of watch progress between this device and the account. */
object Sync {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private fun utc(pattern: String) = SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    private fun iso(ms: Long): String = utc("yyyy-MM-dd'T'HH:mm:ss'Z'").format(Date(ms))
    private fun parseIso(s: String): Long =
        try { utc("yyyy-MM-dd'T'HH:mm:ss").parse(s.take(19))?.time ?: 0L } catch (e: Exception) { 0L }

    fun pushAsync(c: Context) {
        if (!Session.isLoggedIn) return
        val app = c.applicationContext
        scope.launch {
            mutex.withLock {
                try {
                    val pending = ProgressStore.pending(app)
                    if (pending.isEmpty()) return@withLock
                    Net.api.syncProgress(
                        pending.map { (id, e) -> ProgressItem(id, (e.posMs / 1000).toInt(), (e.durMs / 1000).toInt(), iso(e.ts)) }
                    )
                    ProgressStore.clearPending(app, pending)
                } catch (e: Exception) {
                    // stays pending; retried on next push
                }
            }
        }
    }

    fun pullAsync(c: Context) {
        if (!Session.isLoggedIn) return
        val app = c.applicationContext
        scope.launch {
            try {
                Net.api.history().forEach {
                    ProgressStore.applyRemote(app, it.episodeId, it.positionSec, it.durationSec, parseIso(it.updatedAt))
                }
            } catch (e: Exception) {
                // offline: local data is still used
            }
        }
    }
}
