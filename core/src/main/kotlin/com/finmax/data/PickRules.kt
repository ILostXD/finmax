package com.finmax.data

import kotlin.random.Random

/** One title "Pick for me" may suggest. [minutes] of a show is one episode; null when the server doesn't know. */
data class Pickable(
    val id: String, val show: Boolean, val minutes: Int?, val genres: List<String>,
    /** Half watched: Continue Watching already offers it. */
    val begun: Boolean = false,
    val disliked: Boolean = false,
)

/** How long there is to watch. */
enum class PickTime(val label: String, val minutes: Int?) {
    HOUR("Under an hour", 60),
    SHORT("An hour and a half", 95),
    TWO("Two hours", 125),
    ANY("All evening", null),
}

/** What to feel like, by the genres that usually bring it. Genre names come from the server, in English or German. */
enum class PickMood(val label: String, val genres: Set<String>, /** Turns a match away while there are others. */ val not: Set<String> = emptySet()) {
    ANY("Surprise me", emptySet()),
    LIGHT(
        "Something light", setOf("comedy", "family", "animation", "music", "musical", "komödie", "familie", "musik"),
        setOf("horror", "thriller", "crime", "war", "mystery", "krimi", "kriegsfilm"),
    ),
    EXCITING(
        "Exciting",
        setOf("action", "adventure", "thriller", "action & adventure", "sci-fi", "scifi", "science fiction", "science-fiction", "abenteuer"),
        setOf("romance", "liebesfilm", "family", "familie"),
    ),
    SCARY("Scary", setOf("horror"), setOf("comedy", "komödie", "family", "familie")),
    MOVING(
        "Moving", setOf("drama", "romance", "liebesfilm"),
        setOf("horror", "action", "action & adventure", "thriller", "comedy", "komödie", "crime", "krimi", "war", "kriegsfilm"),
    ),
}

object PickRules {
    const val COUNT = 3

    private fun key(genre: String) = genre.trim().lowercase()

    /** The server's own names for a mood's genres. */
    fun genresFor(mood: PickMood, library: List<String>): List<String> = library.filter { key(it) in mood.genres }

    /** Moods this library has titles for; "Surprise me" always. */
    fun moods(library: List<String>): List<PickMood> = PickMood.entries.filter { it == PickMood.ANY || genresFor(it, library).isNotEmpty() }

    /** A film may run five minutes over: that much is credits. A show fits by the episode. */
    fun fits(t: Pickable, time: PickTime): Boolean {
        val limit = time.minutes ?: return true
        val runs = t.minutes ?: return t.show
        return runs <= if (t.show) limit else limit + 5
    }

    /**
     * Up to [COUNT] ids out of [pool], none of them in [seen]. Titles that fit the mood best come first, and with
     * time for a film at most one of the three is a show.
     */
    fun pick(pool: List<Pickable>, time: PickTime, mood: PickMood, seen: Set<String>, random: Random = Random): List<String> {
        val open = pool.filter { t ->
            t.id !in seen && !t.begun && !t.disliked && fits(t, time) && (mood == PickMood.ANY || t.genres.any { key(it) in mood.genres })
        }.shuffled(random)
        val (off, best) = open.partition { t -> t.genres.any { key(it) in mood.not } }
        val ranked = best + off
        if (time == PickTime.HOUR) return ranked.take(COUNT).map { it.id }
        val show = ranked.firstOrNull { it.show }
        val first = ranked.filter { !it.show || it === show }.take(COUNT)
        return (first + (ranked - first.toSet())).take(COUNT).map { it.id }
    }
}
