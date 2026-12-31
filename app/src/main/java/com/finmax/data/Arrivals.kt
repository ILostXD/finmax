package com.finmax.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.finmax.FinmaxApp
import com.finmax.MainActivity
import com.finmax.R
import com.finmax.ui.Device
import com.finmax.ui.discover.SeerrRequests
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What was asked of HolyArrs and isn't here yet. While finmax is in front it is asked often enough to watch a
 * download move; on a phone or tablet Android asks every quarter of an hour after that, for the notification.
 */
class Arrivals(private val app: FinmaxApp) {
    var onTheWay by mutableStateOf<List<OnTheWay>>(emptyList())
    /** What ended in the last two weeks, newest first. */
    var recent by mutableStateOf<List<Past>>(emptyList())
    /** Whether HolyArrs has answered since the profile was opened. */
    var looked by mutableStateOf(false)
    /** News to show inside finmax, oldest first. */
    val news = mutableStateListOf<Arrived>()
    /** The title behind a tapped notification, until a page can show it. */
    var toOpen by mutableStateOf<String?>(null)
    private val nudges = Channel<Unit>(Channel.CONFLATED)
    private val holyArrs get() = app.holyArrs

    fun of(key: String?) = onTheWay.filter { it.key == key }

    fun start() {
        app.appScope.launch {
            var whose: Any? = null
            combine(app.link.open, app.sessions.session) { open, session -> session.takeIf { open } }.collectLatest { session ->
                if (session == null) { if (!app.link.open.value) later(); return@collectLatest }
                // Coming back to finmax keeps what is known, or an open page would lose its rows and the focus.
                if (whose != session.user.userId) withContext(Dispatchers.Main) { onTheWay = emptyList(); recent = emptyList(); looked = false }
                whose = session.user.userId
                var opened = true
                while (true) {
                    runCatching { look() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    if (opened && onTheWay.isNotEmpty()) askOnce()
                    opened = false
                    val pause = if (onTheWay.any { it.moving }) 5_000L else if (onTheWay.isNotEmpty()) 30_000L else 5 * 60_000L
                    withTimeoutOrNull(pause) { nudges.receive() }
                }
            }
        }
    }

    /** Look now, not when the pause is over. */
    fun refresh() { nudges.trySend(Unit) }

    /** Something was just asked for. The first time, a phone asks whether it may tell when it's here. */
    fun asked() {
        refresh()
        askToTell()
    }

    /** What was asked for before finmax could tell, or on the TV, counts too: one question, when finmax is opened. */
    private suspend fun askOnce() {
        val prefs = app.getSharedPreferences("finmax_arrivals", Context.MODE_PRIVATE)
        if (prefs.getBoolean("asked", false)) return
        if (withContext(Dispatchers.Main) { askToTell() }) prefs.edit().putBoolean("asked", true).apply()
    }

    /** Whether the question was put. */
    private fun askToTell(): Boolean {
        if (!Device.touch || !app.settings.current.tellArrivals || !holyArrs.client.isSignedIn || Build.VERSION.SDK_INT < 33) return false
        if (app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return false
        app.link.activity?.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0) ?: return false
        return true
    }

    private val one = kotlinx.coroutines.sync.Mutex()
    /** One at a time, or two would both tell of the same arrival. */
    suspend fun look() = one.withLock { lookNow() }

    private suspend fun lookNow() {
        if (!holyArrs.client.isSignedIn) { if (onTheWay.isNotEmpty() || recent.isNotEmpty()) withContext(Dispatchers.Main) { onTheWay = emptyList(); recent = emptyList() }; return }
        val look = holyArrs.arrivals.look()
        if (look.arrived.isNotEmpty()) holyArrs.forgetLibrary()
        withContext(Dispatchers.Main) {
            onTheWay = look.onTheWay
            recent = look.recent
            looked = true
            look.arrived.forEach {
                if (it.kind == Arrived.Kind.READY) SeerrRequests.status[it.key] = 5
                if (it.kind == Arrived.Kind.TURNED_DOWN) SeerrRequests.status.remove(it.key)
            }
            if (look.arrived.any { it.good }) LiveItems.changed()
            if (!app.settings.current.tellArrivals) return@withContext
            if (app.link.open.value) news += look.arrived else look.arrived.forEach(::notify)
        }
    }

    /** finmax was left. A TV shows no notifications from apps like this one, so it tells when finmax is next opened; so does a phone that may not. */
    private fun later() {
        val jobs = app.getSystemService(JobScheduler::class.java)
        if (!Device.touch || !app.settings.current.tellArrivals || !holyArrs.client.isSignedIn || !holyArrs.arrivals.waiting ||
            !app.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) return jobs.cancel(JOB)
        jobs.schedule(
            JobInfo.Builder(JOB, ComponentName(app, ArrivalsJob::class.java))
                .setPeriodic(15 * 60_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build(),
        )
    }

    private fun notify(a: Arrived) {
        val to = app.getSystemService(NotificationManager::class.java)
        to.createNotificationChannel(NotificationChannel(CHANNEL, "Requests", NotificationManager.IMPORTANCE_DEFAULT))
        val open = Intent(app, MainActivity::class.java).setAction(a.key).putExtra(OPEN, a.key)
        to.notify(
            a.key, 1,
            android.app.Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_notice).setColor(0xFF9B6BE0.toInt())
                .setContentTitle(a.name).setContentText(a.text).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(app, a.key.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build(),
        )
    }

    companion object {
        private const val JOB = 1
        private const val CHANNEL = "requests"
        const val OPEN = "title"
    }
}

/** Asks for news while finmax is closed, until nothing is open anymore. */
class ArrivalsJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = FinmaxApp.instance
        work = app.appScope.launch {
            val worked = runCatching { app.arrivals.look() }.isSuccess
            if (worked && !app.holyArrs.arrivals.waiting) getSystemService(JobScheduler::class.java).cancel(params.jobId)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return false }
}
