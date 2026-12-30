package com.finmax.data

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Rotten Tomatoes scores by title ("movie/603"). Jellyfin knows them for few titles; the rest come
 * from Discover's service. They are kept for a week, so a page rarely has to wait for one.
 */
class Critics(context: Context, private val settings: SettingsStore, private val source: () -> DiscoverSource) {
    private val prefs = context.getSharedPreferences("critics", Context.MODE_PRIVATE)
    private val asking = Semaphore(3)

    /** [NONE] for a title that was asked for and has no score. */
    private val known = mutableStateMapOf<String, Int>()

    init {
        val today = day()
        val old = prefs.edit()
        prefs.all.forEach { (key, v) ->
            val (score, at) = (v as? String)?.split("@")?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 2 } ?: return@forEach
            if (today - at in 0 until 7) known[key] = score.toInt() else old.remove(key)
        }
        old.apply()
    }

    fun of(key: String): Int? = known[key]?.takeIf { it != NONE }

    suspend fun load(key: String) {
        if (settings.current.ratings == Ratings.STARS || key in known) return
        val from = source().takeIf { it.isConfigured } ?: return
        val (type, id) = key.split("/")
        val item = SeerrItem(id.toIntOrNull() ?: return, type, "", "", null, null, null, null, 1)
        asking.withPermit {
            if (key in known) return
            val score = try {
                from.critics(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                known[key] = NONE // not asked again until finmax starts anew
                return
            }
            known[key] = score ?: NONE
            prefs.edit().putString(key, "${score ?: NONE}@${day()}").apply()
        }
    }

    private fun day() = System.currentTimeMillis() / 86_400_000

    private companion object { const val NONE = -1 }
}
