package com.finmax.holyarrs

import com.finmax.data.Arrived
import com.finmax.data.OnTheWay
import com.finmax.data.Past
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put

/**
 * Follows what someone asked HolyArrs for: their own requests, and the copies they chose to replace
 * one with. What is still open is remembered in [notes], so that an arrival is told once, also when
 * finmax was closed meanwhile, and nothing that arrived before finmax knew of it is.
 */
class HolyArrsArrivals(private val client: HolyArrsClient, private val notes: SecretPort, private val now: () -> Long) {
    class Look(val onTheWay: List<OnTheWay>, val arrived: List<Arrived>, /** What ended lately, newest first. */ val recent: List<Past>)

    private val lock = Mutex()

    /** [copy]'s replacement was chosen: tell when it has taken its place. */
    suspend fun expect(copy: Copy, key: String, name: String, season: Int?) = lock.withLock {
        val slot = copy.slotId ?: return@withLock
        val new = buildJsonObject {
            put("title", copy.titleId); put("slot", slot); put("file", copy.fileId); put("season", season)
            put("key", key); put("name", name); put("at", now())
        }
        val before = read()
        write(before.list("asks"), before.list("copies").filter { it.int("slot") != slot } + new, before.list("done").filter { it.str("name") != name })
    }

    /** A replacement was chosen but HolyArrs didn't take it: kept, so it isn't mistaken for one on its way. */
    suspend fun refused(key: String, name: String, why: String?) = lock.withLock {
        val before = read()
        write(before.list("asks"), before.list("copies"), done(before) + ended(Arrived(key, name, Arrived.Kind.COPY_NOT_SENT, why)))
    }

    /** Whether anything is open, as far as the last look knows. */
    val waiting get() = read().let { it.list("asks").isNotEmpty() || it.list("copies").isNotEmpty() }

    suspend fun look(): Look = lock.withLock {
        val before = read()
        val known = before.list("asks").mapNotNull { a -> a.int("id")?.let { it to a.str("key") } }.toMap()
        val way = mutableListOf<OnTheWay>()
        val arrived = mutableListOf<Arrived>()
        val open = mutableListOf<JsonObject>()
        val recent = mutableListOf<Past>()
        fun ended(a: JsonObject, at: String, what: Arrived) {
            time(a.str(at))?.takeIf { now() - it < RECENT_MS }?.let { recent += Past(what, it) }
        }
        for (a in client.get("asks", "mine" to "1", "limit" to "200").list("asks")) {
            val id = a.int("id") ?: continue
            val type = when (a.str("kind")) { "movie" -> "movie"; "show" -> "tv"; else -> continue }
            val key = "$type/${a.int("tmdb_id") ?: continue}"
            val name = a.str("name").orEmpty()
            when (a.str("state")) {
                "available" -> Arrived(key, name, Arrived.Kind.READY).let { if (known[id] == key) arrived += it; ended(a, "available_at", it) }
                "turned_down" -> Arrived(key, name, Arrived.Kind.TURNED_DOWN).let { if (known[id] == key) arrived += it; ended(a, "decided_at", it) }
                else -> {
                    way += asked(a, key, name)
                    open += buildJsonObject { put("id", id); put("key", key) }
                }
            }
        }
        val copies = mutableListOf<JsonObject>()
        for (c in before.list("copies")) {
            val key = c.str("key") ?: continue
            val name = c.str("name").orEmpty()
            val slot = slot(c)
            val file = slot.obj("file").int("ID")
            val coming = slot.obj("download")?.takeIf { it.bool("active") }
            when {
                file != null && file != c.int("file") -> arrived += Arrived(key, name, Arrived.Kind.COPY_READY)
                coming != null || slot.str("state") in MOVING -> {
                    val phase = if (slot.str("state") in MOVING_IN) slot.str("state") else coming.str("state")
                    way += moving(key, name, true, phase ?: "waiting", coming)
                    copies += c
                }
                // Sending it to a downloader takes HolyArrs a moment.
                now() - (c.double("at")?.toLong() ?: 0) < GRACE_MS -> { way += OnTheWay(key, name, true, "Getting started"); copies += c }
                else -> arrived += Arrived(key, name, Arrived.Kind.COPY_FAILED)
            }
        }
        val done = done(before) + arrived.filter { it.kind == Arrived.Kind.COPY_READY || it.kind == Arrived.Kind.COPY_FAILED }.map(::ended)
        write(open, copies, done)
        recent += done.mapNotNull { d ->
            val kind = Arrived.Kind.entries.firstOrNull { it.name == d.str("kind") } ?: return@mapNotNull null
            Past(Arrived(d.str("key") ?: return@mapNotNull null, d.str("name").orEmpty(), kind, d.str("why")), d.double("at")?.toLong() ?: 0)
        }
        Look(way, arrived, recent.sortedByDescending { it.at })
    }

    private fun ended(a: Arrived) = buildJsonObject { put("key", a.key); put("name", a.name); put("kind", a.kind.name); put("why", a.why); put("at", now()) }

    private fun done(o: JsonObject) = o.list("done").filter { now() - (it.double("at")?.toLong() ?: 0) < RECENT_MS }.takeLast(20)

    /** Which title a HolyArrs number is, once asked for. */
    private val keys = mutableMapOf<Int, String>()

    /**
     * Every movie and episode HolyArrs is downloading, whoever wanted it. It shows them to people who manage the
     * library ([manager]: with their session); others get their own.
     */
    suspend fun downloads(manager: Boolean): List<OnTheWay> = client.get("downloads/view", manager = manager).list("downloads").mapNotNull { d ->
        val phase = d.str("phase")?.takeIf { it in GOING } ?: return@mapNotNull null
        val type = when (d.str("kind")) { "movie" -> "movie"; "show" -> "tv"; else -> return@mapNotNull null }
        val title = d.int("title_id") ?: return@mapNotNull null
        val key = keys[title] ?: (client.get("titles/$title").obj("ids").int("tmdb") ?: return@mapNotNull null).let { "$type/$it" }.also { keys[title] = it }
        val covers = d.str("covers")?.let { "  $it" }.orEmpty()
        moving(key, d.str("title").orEmpty() + covers, false, phase, d)
    }

    private suspend fun slot(c: JsonObject): JsonObject? {
        val title = c.int("title")
        val items = c.int("season")?.let { client.get("titles/$title/episodes", "season" to "$it", "files" to "1").list("episodes") }
            ?: listOf(client.get("titles/$title") as JsonObject)
        return items.firstNotNullOfOrNull { i -> i.list("slots").firstOrNull { it.int("id") == c.int("slot") } }
    }

    private fun asked(a: JsonObject, key: String, name: String): OnTheWay {
        if (a.str("state") == "asked") return OnTheWay(key, name, false, "Waiting for approval")
        a.obj("download")?.let { return moving(key, name, false, it.str("phase").orEmpty(), it) }
        val step = a.obj("step")
        return OnTheWay(key, name, false, when (step.str("kind")) {
            "searching" -> "Looking for a copy"
            "downloading" -> "Downloading"
            "importing" -> "Almost ready"
            "waiting_on_admin" -> DECISION
            "waiting" -> "No copy found yet. HolyArrs keeps looking"
            "not_out" -> "Not out yet"
            "not_kept" -> "HolyArrs isn't looking for it"
            else -> "Getting started"
        }, notOut = step.str("kind") == "not_out", outAt = time(step.str("out_at")))
    }

    private fun moving(key: String, name: String, copy: Boolean, phase: String, d: JsonObject?): OnTheWay {
        val part = d.double("progress")?.coerceIn(0.0, 1.0)
        val eta = d.int("eta")
        // HolyArrs calls it downloading from the start; with nobody to get it from it would wait forever, unnoticed.
        val alone = d.int("seeds") == 0 && d.int("peers") == 0 && d.int("speed") == 0
        fun at(stage: String, left: String? = null) = OnTheWay(
            key, name, copy, listOfNotNull(stage, part?.let { "${(it * 100).toInt()}%" }, left).joinToString("  ·  "), part, true, stage = stage, left = left,
        )
        return when (phase) {
            "downloading" -> if (alone) at("Nobody to get it from right now") else at("Downloading", eta?.takeIf { it > 0 }?.let(::timeLeft))
            "stalled" -> at("Download is stuck")
            "paused" -> at("Download is paused").copy(moving = false)
            "finished", "seeding", "waiting_to_import", "importing" -> OnTheWay(key, name, copy, "Almost ready", 1.0, true)
            "needs_a_decision", "import_refused" -> OnTheWay(key, name, copy, DECISION)
            else -> OnTheWay(key, name, copy, "Waiting to download", moving = true)
        }
    }

    private fun read() = parseObject(notes.get(NOTES).orEmpty())

    private fun write(asks: List<JsonObject>, copies: List<JsonObject>, done: List<JsonObject>) = notes.put(
        NOTES,
        if (asks.isEmpty() && copies.isEmpty() && done.isEmpty()) null
        else buildJsonObject { put("asks", buildJsonArray { asks.forEach { add(it) } }); put("copies", buildJsonArray { copies.forEach { add(it) } }); put("done", buildJsonArray { done.forEach { add(it) } }) }.toString(),
    )

    companion object {
        private const val NOTES = "holyarrs_on_the_way"
        private const val DECISION = "Needs a decision in HolyArrs"
        private const val GRACE_MS = 10 * 60_000L
        private const val RECENT_MS = 14 * 24 * 60 * 60_000L
        private val GOING = setOf("waiting", "downloading", "stalled", "paused", "waiting_to_import", "importing", "needs_a_decision", "import_refused")
        private val MOVING_IN = setOf("importing", "needs_a_decision")
        private val MOVING = MOVING_IN + setOf("chosen", "held", "searching", "downloading", "stalled")

        @OptIn(kotlin.time.ExperimentalTime::class)
        private fun time(iso: String?): Long? = iso?.let { runCatching { kotlin.time.Instant.parse(it).toEpochMilliseconds() }.getOrNull() }

        internal fun timeLeft(seconds: Int): String {
            val min = (seconds + 59) / 60
            return when {
                min >= 24 * 60 -> "more than a day left"
                min >= 60 -> "${min / 60} h ${min % 60} min left"
                else -> "$min min left"
            }
        }
    }
}
