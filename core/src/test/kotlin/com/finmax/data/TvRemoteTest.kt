package com.finmax.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

/** Expected bytes are worked out by hand from the field numbers. */
class TvRemoteTest {
    private fun hex(s: String) = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)

    @Test fun keysAndLinks() {
        // field 10 { 1: key, 2: SHORT }
        assertArrayEquals(hex("52 04 08 03 10 03"), TvRemote.key(TvRemote.HOME))
        assertArrayEquals(hex("52 05 08 e0 01 10 03"), TvRemote.key(224))
        // field 90 { 1: "a:b" }
        assertArrayEquals(hex("d2 05 05 0a 03 61 3a 62"), TvRemote.open("a:b"))
        assertArrayEquals(hex("02 08 01"), TvRemote.frame(hex("08 01")))
        assertEquals(302, TvRemote.frame(ByteArray(300)).size)
    }

    @Test fun greeting() {
        // The TV offers 623; finmax takes only what it uses of it (547).
        val reply = TvRemote.answer(hex("0a 03 08 ef 04"))!!
        assertArrayEquals(hex("08 a3 04"), reply.copyOfRange(2, 5))
        assertArrayEquals(hex("12 03 08 a3 04"), TvRemote.answer(hex("12 00")))
        assertArrayEquals("a ping comes back with its number", hex("4a 02 08 07"), TvRemote.answer(hex("42 04 08 07 10 01")))
        assertNull(TvRemote.answer(hex("c2 02 02 08 01")))
        assertTrue(TvRemote.isReady(hex("c2 02 02 08 01")))
        assertTrue("asleep: the field is there but empty", TvRemote.isReady(hex("c2 02 00")))
        assertTrue(TvRemote.isOn(hex("c2 02 02 08 01")))
        assertEquals(false, TvRemote.isOn(hex("c2 02 00")))
        assertNull(TvRemote.answer(hex("0a 7f 01")))
    }

    @Test fun pairingSteps() {
        val ok = "08 02 10 c8 01 "
        val options = TvRemote.pairingAnswer(hex(ok + "5a 00")) as TvRemote.Pairing.Reply
        assertArrayEquals(hex(ok + "a2 01 08 0a 04 08 03 10 06 18 01"), options.bytes)
        val config = TvRemote.pairingAnswer(hex(ok + "a2 01 00")) as TvRemote.Pairing.Reply
        assertArrayEquals(hex(ok + "f2 01 08 0a 04 08 03 10 06 10 01"), config.bytes)
        assertEquals(TvRemote.Pairing.AskCode, TvRemote.pairingAnswer(hex(ok + "fa 01 00")))
        assertEquals(TvRemote.Pairing.Done, TvRemote.pairingAnswer(hex(ok + "ca 02 00")))
        assertEquals("bad secret", TvRemote.Pairing.Refused, TvRemote.pairingAnswer(hex("08 02 10 92 03")))
    }

    @Test fun code() {
        val mine = TvRemote.RsaKey(hex("00 c1 02"), hex("01 00 01"))
        val tv = TvRemote.RsaKey(hex("d3 04"), hex("01 00 01"))
        val hash = sha(hex("c1 02 01 00 01 d3 04 01 00 01 ab 12"))
        val first = "%02X".format(hash[0])
        assertArrayEquals(hash, TvRemote.pairingSecret(first + "ab12", mine, tv, ::sha))
        val wrong = "%02X".format((hash[0] + 1).toByte())
        assertNull(TvRemote.pairingSecret(wrong + "AB12", mine, tv, ::sha))
        assertNull(TvRemote.pairingSecret("12345", mine, tv, ::sha))
        assertNull(TvRemote.pairingSecret("zz1234", mine, tv, ::sha))
    }
}
