package com.finmax.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** One stretch of watching. Kept on this device only, for the year in review. */
data class Watching(
    val id: String, val title: String, val show: String?, val genres: List<String>,
    /** When it began, in epoch milliseconds. */
    val at: Long,
    /** Time the picture really ran: pauses and loading don't count. */
    val ms: Long,
    val finished: Boolean,
)

/** Adds up the time something runs. [now] only ever goes forward. */
class RunClock(private val now: () -> Long) {
    private var since: Long? = null
    private var sum = 0L

    fun run(on: Boolean) {
        val t = now()
        since?.let { sum += t - it }
        since = if (on) t else null
    }

    /** What has run since the last take; a running clock runs on. */
    fun take(): Long {
        run(since != null)
        return sum.also { sum = 0 }
    }
}

object ViewingCount {
    /** Shorter looks into a title are not watching it. */
    const val LEAST_MS = 60_000L

    fun line(w: Watching): String = JsonObject(
        buildMap {
            put("id", JsonPrimitive(w.id)); put("title", JsonPrimitive(w.title))
            w.show?.let { put("show", JsonPrimitive(it)) }
            put("genres", JsonArray(w.genres.map { JsonPrimitive(it) }))
            put("at", JsonPrimitive(w.at)); put("ms", JsonPrimitive(w.ms)); put("finished", JsonPrimitive(w.finished))
        },
    ).toString()

    /** A line cut off by a crash, or from another version, is left out. */
    fun parse(lines: Sequence<String>): List<Watching> = lines.mapNotNull { l ->
        val o = runCatching { Json.parseToJsonElement(l) as? JsonObject }.getOrNull() ?: return@mapNotNull null
        fun text(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
        fun number(k: String) = (o[k] as? JsonPrimitive)?.longOrNull
        Watching(
            text("id") ?: return@mapNotNull null, text("title").orEmpty(), text("show"),
            (o["genres"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
            number("at") ?: return@mapNotNull null, number("ms") ?: return@mapNotNull null, text("finished") == "true",
        )
    }.toList()

    /** "12 h 30 min, 4 films and 9 episodes", or null when nothing has been watched yet. */
    fun summary(all: List<Watching>): String? {
        val titles = all.groupBy { it.id }.values.filter { w -> w.sumOf { it.ms } >= LEAST_MS }
        if (titles.isEmpty()) return null
        val minutes = titles.sumOf { w -> w.sumOf { it.ms } } / 60_000
        val time = if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
        val episodes = titles.count { it.first().show != null }
        val films = titles.size - episodes
        fun many(n: Int, one: String) = if (n == 1) "1 $one" else "$n ${one}s"
        val what = listOfNotNull(many(films, "film").takeIf { films > 0 }, many(episodes, "episode").takeIf { episodes > 0 })
        return "$time, ${what.joinToString(" and ")}"
    }
}
