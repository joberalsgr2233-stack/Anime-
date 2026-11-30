package com.animoon.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.animoon.app.MainActivity
import com.animoon.app.R

object Notifier {
    const val CHANNEL = "episodes"

    fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    fun show(c: Context, items: List<NotificationItem>) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(c)
        items.forEach { n ->
            val intent = Intent(c, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                n.animeId?.let { putExtra("anime_id", it) }
            }
            val pi = PendingIntent.getActivity(c, n.id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notif = NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(n.title)
                .setContentText(n.body)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(c).notify(n.id, notif)
        }
    }
}

/** Polls for new-episode notifications every ~15 min (works without Google Play services / Firebase). */
class NewEpisodeWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (!Prefs.notifications || !Session.isLoggedIn) return Result.success()
        return try {
            val last = Prefs.lastNotificationId
            val items = Net.api.notifications(if (last < 0) 0 else last)
            val maxId = items.maxOfOrNull { it.id } ?: maxOf(last, 0)
            if (last >= 0 && items.isNotEmpty()) {
                Notifier.show(applicationContext, items.sortedBy { it.id }.takeLast(5))
            }
            Prefs.lastNotificationId = maxId
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
