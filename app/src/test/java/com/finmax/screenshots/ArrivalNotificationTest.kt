package com.finmax.screenshots

import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobScheduler
import com.finmax.FinmaxApp
import com.finmax.data.Arrivals
import com.finmax.data.Arrived
import com.finmax.ui.Device
import com.finmax.ui.discover.SeerrRequests
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A request that arrives while finmax is closed: the whole way from HolyArrs' answer to the notification. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = PreviewApp::class)
class ArrivalNotificationTest {
    private val app get() = FinmaxApp.instance
    private val notifications get() = app.getSystemService(NotificationManager::class.java)
    private var state = "approved"

    @Before fun signIn() = runBlocking<Unit> {
        app.sessions.login(app.sessions.findServer("demo.local").getOrThrow(), "Alex", "preview").getOrThrow()
        app.settings.update { it.copy(holyArrsUrl = "http://demo.local:6262", tellArrivals = true) }
        val me = app.sessions.session.value!!.user.userId
        app.secure.put("holyarrs_for/$me", "http://demo.local:6262"); app.secure.put("holyarrs_token/$me", "t")
        PreviewApp.server.seerr = { path, _ ->
            if (path.endsWith("/asks")) """{"asks":[{"id":3,"kind":"movie","tmdb_id":"900","name":"The Quiet Harbour","state":"$state"}]}""" else "{}"
        }
        Device.touch = true
        app.link.open.value = false
        shadowOf(notifications).setNotificationsEnabled(true)
    }

    @After fun tidy() { PreviewApp.server.seerr = null; Device.touch = false; SeerrRequests.status.clear() }

    /** On another thread, as Android's job does it; the main one keeps running meanwhile. */
    private fun look() {
        val work = app.appScope.launch { app.arrivals.look() }
        val end = System.currentTimeMillis() + 10_000
        while (!work.isCompleted && System.currentTimeMillis() < end) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertTrue(work.isCompleted)
    }

    @Test fun anArrivalWhileClosedBecomesANotificationThatOpensTheTitle() {
        look()
        assertEquals("Getting started", app.arrivals.of("movie/900").single().words)
        assertEquals(0, notifications.activeNotifications.size)
        state = "available"
        look()
        val n = shadowOf(notifications).allNotifications.single()
        assertEquals("The Quiet Harbour", n.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Ready to watch", n.extras.getString(Notification.EXTRA_TEXT))
        assertEquals("movie/900", shadowOf(n.contentIntent).savedIntent.getStringExtra(Arrivals.OPEN))
        assertEquals(5, SeerrRequests.status["movie/900"])
        look()
        assertEquals("told once", 1, shadowOf(notifications).allNotifications.size)
    }

    @Test fun switchedOffItStaysQuiet() {
        app.settings.update { it.copy(tellArrivals = false) }
        look(); state = "available"; look()
        assertEquals(0, shadowOf(notifications).allNotifications.size)
        assertTrue(app.arrivals.news.isEmpty())
    }

    @Test fun inFrontItIsToldInsideFinmax() {
        look(); state = "available"
        app.link.open.value = true
        look()
        assertEquals(0, shadowOf(notifications).allNotifications.size)
        assertEquals(Arrived.Kind.READY, app.arrivals.news.first().kind)
        app.arrivals.news.clear()
    }

    /** Leaving finmax hands the asking to Android, but only while something is open. */
    @Test fun leavingSchedulesTheAskingOnlyWhileSomethingIsOpen() {
        val jobs = app.getSystemService(JobScheduler::class.java)
        fun settle() = repeat(30) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
        fun leave() { app.link.open.value = true; settle(); app.link.open.value = false; settle() }
        look(); leave()
        assertNotNull(jobs.getPendingJob(1))
        // Without permission nothing is asked in the background: the news waits for finmax to be opened.
        shadowOf(notifications).setNotificationsEnabled(false); leave()
        assertNull(jobs.getPendingJob(1))
        shadowOf(notifications).setNotificationsEnabled(true); leave()
        assertNotNull(jobs.getPendingJob(1))
        state = "available"; look(); leave()
        assertNull(jobs.getPendingJob(1))
    }
}
