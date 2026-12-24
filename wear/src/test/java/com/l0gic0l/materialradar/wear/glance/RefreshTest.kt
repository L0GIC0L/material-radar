package com.l0gic0l.materialradar.wear.glance

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.l0gic0l.materialradar.ui.away
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.wear.LARGE
import com.l0gic0l.materialradar.wear.MainActivity
import com.l0gic0l.materialradar.wear.TestWatch
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What a tile or a complication has fetched when it has become old. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = TestWatch::class, qualifiers = LARGE)
class RefreshTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestWatch>()
    private val forecasts get() = app.answers.asked.count { "v1/forecast" in it }
    private fun work(attempt: Int = 0, radar: Boolean = false) = runBlocking { TestListenableWorkerBuilder<Refresh>(app, workDataOf(Refresh.RADAR to radar)).setRunAttemptCount(attempt).build().doWork() }

    @Test fun fetchesTheFirstPlaceAlone() {
        app.weather.addPlace(home)
        app.weather.addPlace(away)
        assertEquals(Result.success(), work())
        assertNotNull(app.weather.reports.value[home.id]?.forecast)
        assertNull("the others are not on a tile", app.weather.reports.value[away.id])
        assertEquals(1, app.redrawn)
        assertEquals("and the radar only for its own tile", 0, app.maps.size)
    }

    @Test fun nothingTwice() {
        app.weather.addPlace(home)
        work()
        val before = forecasts
        app.time = app.time.plusSeconds(20 * 60)
        work()
        assertEquals(before, forecasts)
        app.time = app.time.plusSeconds(40 * 60)
        work()
        assertEquals(before + 1, forecasts)
    }

    @Test fun triesAgainForAWhile() {
        app.weather.addPlace(home)
        app.answers.down += "v1/forecast"
        assertEquals(Result.retry(), work())
        assertEquals(Result.retry(), work(attempt = 1))
        assertEquals("then the next request has to do", Result.failure(), work(attempt = 3))
        app.answers.down.clear()
        assertEquals(Result.success(), work())
    }

    @Test fun theRadarForItsTile() {
        app.weather.addPlace(home)
        assertEquals(Result.success(), work(radar = true))
        assertEquals(1, app.maps.size)
        assertTrue(app.redrawn > 0)
        app.answers.down += "https"
        app.time = app.time.plusSeconds(1200)
        assertEquals(Result.retry(), work(radar = true))
    }

    @Test fun withoutAPlaceThereIsNothingToDo() {
        assertEquals(Result.success(), work(radar = true))
        assertEquals(emptyList<String>(), app.answers.asked)
    }

    private fun settle(until: () -> Boolean = { false }) {
        val end = System.nanoTime() + (if (until()) 0 else 3_000_000_000L)
        do { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500)); Thread.sleep(20) } while (!until() && System.nanoTime() < end)
    }

    /**
     * When no job is left, WorkManager switches a part of the app off, and on again for the next one. The system tells
     * everybody then that the app has changed, and some watches leave the tile they show for their face.
     */
    @Test fun aTileStaysInSightWhileItIsFetched() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        val work = WorkManager.getInstance(app)
        fun left() = work.getWorkInfos(WorkQuery.fromStates(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED)).get().size
        repeat(2) { Robolectric.buildActivity(MainActivity::class.java).create() }
        assertEquals("one since the app was first opened", 1, left())
        app.weather.addPlace(home)
        Refresh.ask(app)
        fun job() = work.getWorkInfosForUniqueWork(Refresh.NAME).get().single()
        WorkManagerTestInitHelper.getTestDriver(app)!!.setAllConstraintsMet(job().id)
        settle { job().state == WorkInfo.State.SUCCEEDED }
        assertEquals(WorkInfo.State.SUCCEEDED, job().state)
        assertEquals("and still when everything is done", 1, left())
    }

    /** What the open app learns, and what is changed in it, shows on the tiles as well. */
    @Test fun theTilesFollowTheApp() {
        app.weather.addPlace(home)
        settle { app.redrawn > 0 }
        assertEquals("a new place", 1, app.redrawn)
        runBlocking { app.weather.refreshAll() }
        settle { app.redrawn > 1 }
        assertEquals("its weather", 2, app.redrawn)
        app.weather.select(home.id)
        app.weather.update { copy(camera = com.l0gic0l.materialradar.data.Camera(home.at, 5.0)) }
        settle()
        assertEquals("where the map was left is no news", 2, app.redrawn)
    }
}
