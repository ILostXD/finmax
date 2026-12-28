package com.finmax.data

/** What a person has done so far; unknown numbers are null. */
data class Career(val movies: Int? = null, val shows: Int? = null, val since: Int? = null) {
    /** "42 movies · 12 shows · since 1996" */
    val line get() = listOfNotNull(
        movies?.takeIf { it > 0 }?.let { if (it == 1) "1 movie" else "$it movies" },
        shows?.takeIf { it > 0 }?.let { if (it == 1) "1 show" else "$it shows" },
        since?.takeIf { it > 0 }?.let { "since $it" },
    ).joinToString("  ·  ")
}

/** Talk shows and award nights: being there as oneself says little about someone's work. */
fun playsSelf(role: String?) = role != null && Regex("^(self|herself|himself|themselves)\\b", RegexOption.IGNORE_CASE).containsMatchIn(role.trim())

/** Counted from the full list of someone's titles. */
fun careerOf(credits: List<SeerrItem>): Career {
    val work = credits.filterNot { playsSelf(it.role) }
    return Career(work.count { it.isMovie }, work.count { !it.isMovie }, work.mapNotNull { it.year?.toIntOrNull() }.minOrNull())
}

/** TMDB's department as the word for the person. */
fun jobOf(department: String?) = when (department) {
    null, "" -> null
    "Acting" -> "Actor"
    "Directing" -> "Director"
    "Writing" -> "Writer"
    "Production" -> "Producer"
    else -> department
}

/** What the library doesn't have: [library] holds the keys ("movie/603") of everything in it. */
fun List<SeerrItem>.notIn(library: Set<String>) = filter { it.key !in library && it.status != 5 }.distinctBy { it.key }
