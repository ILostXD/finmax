package com.finmax.data

import android.os.SystemClock
import com.finmax.FinmaxApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.model.api.BaseItemDto
import java.io.File

/** The private list of what each profile watched on this device ([ViewingCount]). It is never sent anywhere. */
class ViewingLog(private val app: FinmaxApp) {
    private val dir = File(app.filesDir, "viewing")
    private fun file(user: String) = File(dir, "${user.filter { it.isLetterOrDigit() }}.jsonl")

    /** One playing of [item]. [stretch] writes down what has run since the last call. */
    inner class Sitting(private val user: String, private val item: BaseItemDto) {
        private val clock = RunClock(SystemClock::elapsedRealtime)

        fun playing(on: Boolean) = clock.run(on)

        fun stretch(finished: Boolean = false) {
            val ms = clock.take()
            if (!app.settings.current.viewingCount || ms < 1_000 && !finished) return
            val line = ViewingCount.line(
                Watching(item.id.toString(), item.name.orEmpty(), item.seriesName, item.genres.orEmpty(), System.currentTimeMillis() - ms, ms, finished),
            )
            runCatching { synchronized(this@ViewingLog) { dir.mkdirs(); file(user).appendText(line + "\n") } }
        }
    }

    suspend fun summary(user: String): String? = withContext(Dispatchers.IO) {
        runCatching { file(user).useLines { ViewingCount.summary(ViewingCount.parse(it)) } }.getOrNull()
    }

    fun clear(user: String) { synchronized(this) { file(user).delete() } }
}
