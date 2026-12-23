package com.l0gic0l.materialradar.wear.glance

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.l0gic0l.materialradar.wear.WatchApp
import java.util.concurrent.TimeUnit

/** Fetches what has become old on a tile or in a complication, and has them drawn again. Only they ask for it: without them the watch sleeps. */
class Refresh(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = WatchApp.of(applicationContext)
        val place = app.weather.state.value.pages.firstOrNull() ?: return Result.success()
        val done = if (inputData.getBoolean(RADAR, false)) {
            app.radars.make(RADAR_TILE, app.radarScene(place), app.resources.displayMetrics.density, ROOM)
        } else {
            app.weather.refresh(place, every = every(app.weather.state.value.prefs) ?: Int.MAX_VALUE)
            app.weather.status.value[place.id]?.problem == null
        }
        app.tell()
        // After that the next request has to do; it comes within the hour.
        return if (done) Result.success() else if (runAttemptCount < TRIES) Result.retry() else Result.failure()
    }

    companion object {
        /** The jobs, by what they fetch. */
        const val NAME = "weather"
        const val RADAR = "radar"

        private const val LATER = "later"

        private const val TRIES = 3

        /** Bytes the pictures of the radar tile may take in memory. */
        private const val ROOM = 4_000_000L

        /** Has the weather fetched, or the [radar], as soon as there is a connection. Asking again while that is on its way changes nothing. */
        fun ask(context: Context, radar: Boolean = false) {
            val job = OneTimeWorkRequestBuilder<Refresh>()
                .setInputData(workDataOf(RADAR to radar))
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            // Earlier systems would want a notification for it.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) job.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            WorkManager.getInstance(context).enqueueUniqueWork(if (radar) RADAR else NAME, ExistingWorkPolicy.KEEP, job.build())
        }

        /**
         * Leaves a job for a day that never comes. When none is left, WorkManager switches a part of the app off, and on
         * again for the next one. Each time the system reads all tiles anew, and some watches go back to their face then,
         * away from the very tile that has asked for news.
         */
        fun stayReady(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(LATER, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<Refresh>().setInitialDelay(3650, TimeUnit.DAYS).build())
        }
    }
}
