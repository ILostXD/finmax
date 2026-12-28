package com.finmax.data

/**
 * The language of Android TV's own remote control ("Android TV Remote", version 2), as far as finmax needs it:
 * pairing once with a code from the TV, waking it, and opening an app by its link. The TV listens even while it
 * sleeps. Only the messages live here; the encrypted connection is the platform's part. Field numbers follow
 * the open description in github.com/tronikos/androidtvremote2.
 */
object TvRemote {
    const val PORT = 6466
    const val PAIRING_PORT = 6467
    const val SERVICE = "_androidtvremote2._tcp"
    const val HOME = 3
    /** Pings, keys, power and app links: all finmax asks for. */
    private const val FEATURES = 1L or 2L or 32L or 512L

    fun key(code: Int): ByteArray = message { bytes(10) { int(1, code.toLong()); int(2, 3) } }
    fun open(link: String): ByteArray = message { bytes(90) { text(1, link) } }

    /** What to send back for a message from the TV, or null when it needs no answer. */
    fun answer(message: ByteArray): ByteArray? {
        val m = Fields.read(message) ?: return null
        val features = { m.inner(1)?.int(1)?.let { it and FEATURES } ?: FEATURES }
        return when {
            m.has(1) -> message { bytes(1) { int(1, features()); bytes(2) { int(3, 1); text(4, "1"); text(5, "finmax"); text(6, "1") } } }
            m.has(2) -> message { bytes(2) { int(1, FEATURES) } }
            m.has(8) -> message { bytes(9) { int(1, m.inner(8)?.int(1) ?: 0) } }
            else -> null
        }
    }

    /** The TV has finished its greeting and takes keys. */
    fun isReady(message: ByteArray): Boolean = Fields.read(message)?.has(40) == true

    /** The same message says whether the TV is on. */
    fun isOn(message: ByteArray): Boolean = Fields.read(message)?.inner(40)?.int(1) == 1L

    // ---- Pairing ------------------------------------------------------------------------------

    fun pairingHello(phone: String): ByteArray = pairing { bytes(10) { text(1, "atvremote"); text(2, phone) } }

    sealed interface Pairing {
        class Reply(val bytes: ByteArray) : Pairing
        /** The TV shows its code now. */
        data object AskCode : Pairing
        data object Done : Pairing
        data object Refused : Pairing
    }

    fun pairingAnswer(message: ByteArray): Pairing {
        val m = Fields.read(message) ?: return Pairing.Refused
        fun ByteWriter.sixHexDigits(field: Int) = bytes(field) { int(1, 3); int(2, 6) }
        return when {
            m.int(2) != 200L -> Pairing.Refused
            m.has(11) -> Pairing.Reply(pairing { bytes(20) { sixHexDigits(1); int(3, 1) } })
            m.has(20) -> Pairing.Reply(pairing { bytes(30) { sixHexDigits(1); int(2, 1) } })
            m.has(31) -> Pairing.AskCode
            m.has(41) -> Pairing.Done
            else -> Pairing.Refused
        }
    }

    /** Proof of having read the code, tied to both sides' keys; null when the code is wrong. */
    fun pairingSecret(code: String, mine: RsaKey, theirs: RsaKey, sha256: (ByteArray) -> ByteArray): ByteArray? {
        val c = code.trim()
        if (c.length != 6) return null
        val digits = c.chunked(2).map { it.toIntOrNull(16)?.toByte() ?: return null }
        val hash = sha256(mine.modulus.bare() + mine.exponent.bare() + theirs.modulus.bare() + theirs.exponent.bare() + digits[1] + digits[2])
        return hash.takeIf { it[0] == digits[0] }
    }

    fun pairingProof(secret: ByteArray): ByteArray = pairing { bytes(40) { bytes(1, secret) } }

    class RsaKey(val modulus: ByteArray, val exponent: ByteArray)

    /** Without the zeros a signed number may start with. */
    private fun ByteArray.bare() = dropWhile { it == 0.toByte() }.toByteArray()

    private fun pairing(fill: ByteWriter.() -> Unit) = message { int(1, 2); int(2, 200); fill() }
    private fun message(fill: ByteWriter.() -> Unit) = ByteWriter().apply(fill).done()

    // ---- Protocol Buffers, the few parts used ---------------------------------------------------

    /** A message with its length in front, as it goes over the wire. */
    fun frame(message: ByteArray): ByteArray = ByteWriter().apply { number(message.size.toLong()) }.done() + message

    private class ByteWriter {
        private val out = ArrayList<Byte>()
        fun done() = out.toByteArray()
        fun number(value: Long) {
            var v = value
            while (v and 0x7f.inv() != 0L) { out += ((v and 0x7f) or 0x80).toByte(); v = v ushr 7 }
            out += v.toByte()
        }
        fun int(field: Int, value: Long) { number(field.toLong() shl 3); number(value) }
        fun bytes(field: Int, value: ByteArray) { number((field.toLong() shl 3) or 2); number(value.size.toLong()); value.forEach { out += it } }
        fun bytes(field: Int, fill: ByteWriter.() -> Unit) = bytes(field, ByteWriter().apply(fill).done())
        fun text(field: Int, value: String) = bytes(field, value.encodeToByteArray())
    }

    private class Fields(private val ints: Map<Int, Long>, private val parts: Map<Int, ByteArray>) {
        fun has(field: Int) = field in ints || field in parts
        fun int(field: Int) = ints[field]
        fun inner(field: Int) = parts[field]?.let { read(it) }

        companion object {
            /** Null when the bytes make no sense. */
            fun read(b: ByteArray): Fields? {
                val ints = HashMap<Int, Long>()
                val parts = HashMap<Int, ByteArray>()
                var at = 0
                fun number(): Long? {
                    var v = 0L
                    var shift = 0
                    while (at < b.size && shift < 64) {
                        val x = b[at++].toLong()
                        v = v or ((x and 0x7f) shl shift)
                        if (x and 0x80 == 0L) return v
                        shift += 7
                    }
                    return null
                }
                while (at < b.size) {
                    val tag = number() ?: return null
                    val field = (tag ushr 3).toInt()
                    val size = when ((tag and 7).toInt()) {
                        0 -> { ints[field] = number() ?: return null; continue }
                        1 -> 8L
                        2 -> number() ?: return null
                        5 -> 4L
                        else -> return null
                    }
                    if (size < 0 || size > b.size - at) return null
                    parts[field] = b.copyOfRange(at, at + size.toInt())
                    at += size.toInt()
                }
                return Fields(ints, parts)
            }
        }
    }
}
