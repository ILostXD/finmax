package com.finmax.data

/** Some languages have two three-letter codes: a film may say "rum" or "ron", and both are Romanian. */
object Languages {
    private val other = mapOf(
        "ger" to "deu", "fre" to "fra", "chi" to "zho", "dut" to "nld", "cze" to "ces", "gre" to "ell", "per" to "fas",
        "rum" to "ron", "slo" to "slk", "alb" to "sqi", "arm" to "hye", "baq" to "eus", "bur" to "mya", "geo" to "kat",
        "ice" to "isl", "mac" to "mkd", "mao" to "mri", "may" to "msa", "tib" to "bod", "wel" to "cym",
    )

    private fun one(code: String) = code.lowercase().let { other[it] ?: it }

    fun same(a: String?, b: String?) = if (a == null || b == null) a == b else one(a) == one(b)
}
