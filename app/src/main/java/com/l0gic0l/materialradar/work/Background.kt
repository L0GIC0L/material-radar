package com.l0gic0l.materialradar.work

import android.content.Context
import android.text.format.DateFormat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.l0gic0l.materialradar.RadarApp
import com.l0gic0l.materialradar.data.AlertLevel
import com.l0gic0l.materialradar.data.AppState
import com.l0gic0l.materialradar.data.Locator
import com.l0gic0l.materialradar.data.Store
import com.l0gic0l.materialradar.data.Weather
import com.l0gic0l.materialradar.widget.Widgets
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What happens while nobody is looking: the weather is brought up to date, what was asked for is told, and the widgets and the watch get it. */
class Background(
    private val context: Context,
    private val weather: Weather,
    private val locator: Locator,
    private val store: Store,
    private val gadgets: Gadgets,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> ZonedDateTime = ZonedDateTime::now,
) {
    private val notifier = Notifier(context)
    private val telling = Mutex()

    /** False if something could not be fetched. */
    suspend fun update(): Boolean {
        val prefs = weather.state.value.prefs
        if (prefs.followInBackground && locator.allowedInBackground) weather.follow(locator)
        // A little less than was set, for the phone is never on the dot.
        weather.refreshAll(every = (if (prefs.refreshMinutes > 0) prefs.refreshMinutes else 60) * 60 - 5 * 60)
        tell()
        gadgets.send()
        Widgets.refresh(context)
        return weather.status.value.values.none { it.problem != null }
    }

    private suspend fun tell() = telling.withLock {
        // Without permission nothing would be seen, and it must not count as told.
        if (!notifier.allowed) return@withLock
        val state = weather.state.value
        val now = clock()
        val units = state.prefs.units(context.resources.configuration.locales[0], DateFormat.is24HourFormat(context))
        val before = withContext(io) { store.read(SENT, Sent.serializer()) } ?: Sent()
        val due = Notices.due(state, weather.reports.value, before, now, units)
        // First written down, then sent: rather once too few than again and again.
        if (due.sent != before) withContext(io) { store.write(SENT, Sent.serializer(), due.sent) }
        due.over.forEach(notifier::remove)
        due.notices.forEach { notifier.show(it, state.prefs, now.toInstant()) }
    }

    private companion object { const val SENT = "sent.json" }
}

/** The phone wakes the app for this every now and then. */
class Updates(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = if (RadarApp.of(applicationContext).background.update() || runAttemptCount >= TRIES) Result.success() else Result.retry()

    private companion object { const val TRIES = 2 }
}

/** When the phone is to wake the app. */
object Schedule {
    const val NAME = "updates"

    /** The shortest time Android allows. */
    private const val OFTEN = 15

    /** Minutes between two updates, or 0 for none. Notifications have to look often to come in time, and a [radar] on the home screen ages fast. */
    fun every(s: AppState, radar: Boolean = false): Int = when {
        s.pages.isEmpty() -> 0
        radar || s.prefs.alertLevel != AlertLevel.OFF || s.prefs.rainSoon || s.prefs.briefing -> OFTEN
        else -> s.prefs.refreshMinutes
    }

    fun set(context: Context, minutes: Int, wifiOnly: Boolean) {
        val phone = WorkManager.getInstance(context)
        if (minutes == 0) { phone.cancelUniqueWork(NAME); return }
        val work = PeriodicWorkRequestBuilder<Updates>(minutes.toLong(), TimeUnit.MINUTES).setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build()).build()
        phone.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, work)
    }

    /** An update in a moment, for a widget that is new or was made larger. */
    fun now(context: Context) {
        val work = OneTimeWorkRequestBuilder<Updates>().setInitialDelay(1, TimeUnit.SECONDS).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork("$NAME-now", ExistingWorkPolicy.REPLACE, work)
    }
}
