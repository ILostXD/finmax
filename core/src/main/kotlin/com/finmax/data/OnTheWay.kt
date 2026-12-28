package com.finmax.data

/** Something asked for that isn't here yet. [key] is the title's ([SeerrItem.key]); [copy]: another copy of what is here. */
data class OnTheWay(
    val key: String, val name: String, val copy: Boolean,
    /** Where it is, in plain words. */
    val words: String,
    /** 0 to 1, once it is known. */
    val progress: Double? = null,
    /** It changes from one minute to the next, so it is worth asking often. */
    val moving: Boolean = false,
    /** It has no release yet, so nothing can happen for now. */
    val notOut: Boolean = false,
    /** When it comes out, in milliseconds, if HolyArrs knows. */
    val outAt: Long? = null,
    /** [words] in parts: what is happening, and how long it still takes. */
    val stage: String = words, val left: String? = null,
)

/** News about something asked for: it came, or it won't. */
data class Arrived(val key: String, val name: String, val kind: Kind, /** The reason, where one is known. */ val why: String? = null) {
    enum class Kind { READY, COPY_READY, COPY_FAILED, COPY_NOT_SENT, TURNED_DOWN }

    val good get() = kind == Kind.READY || kind == Kind.COPY_READY
    val text get() = when (kind) {
        Kind.READY -> "Ready to watch"
        Kind.COPY_READY -> "The new copy is in place"
        Kind.COPY_FAILED -> "The new copy didn't arrive. The old one stays"
        Kind.COPY_NOT_SENT -> "The new copy wasn't requested" + (why?.let { ": $it" } ?: ". The old one stays")
        Kind.TURNED_DOWN -> "The request was turned down"
    }
}

/** Something that ended lately, [at] a time in milliseconds. */
data class Past(val what: Arrived, val at: Long)
