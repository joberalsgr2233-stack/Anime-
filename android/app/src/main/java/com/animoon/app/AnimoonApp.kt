package com.animoon.app

import android.app.Application
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.animoon.app.data.NewEpisodeWorker
import com.animoon.app.data.Notifier
import com.animoon.app.data.Session
import java.util.concurrent.TimeUnit

class AnimoonApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Session.init(this)
        Notifier.ensureChannel(this)
        val request = PeriodicWorkRequestBuilder<NewEpisodeWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("new-episodes", ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
