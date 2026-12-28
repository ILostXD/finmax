package com.finmax.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteRulesTest {
    private val me = "0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d"
    private fun drive(client: String? = "finmax", user: String? = me, device: String? = "tv", obeys: Boolean = true) =
        RemoteRules.canDrive(client, user, device, obeys, me, "phone")

    @Test fun onlyMyOwnOpenFinmaxOnAnotherDevice() {
        assertTrue(drive())
        assertTrue("ids come with and without dashes", drive(user = me.replace("-", "").uppercase()))
        assertFalse(drive(client = "Jellyfin Web"))
        assertFalse(drive(user = "ffffffff-4e5f-4a6b-8c7d-9e0f1a2b3c4d"))
        assertFalse(drive(user = null))
        assertFalse(drive(device = "phone"))
        assertFalse(drive(obeys = false))
    }

    @Test fun strangersAreIgnored() {
        assertTrue(RemoteRules.mayCommand(me.replace("-", ""), me))
        assertTrue(RemoteRules.mayCommand(null, me))
        assertFalse(RemoteRules.mayCommand("ffffffff4e5f4a6b8c7d9e0f1a2b3c4d", me))
    }

    @Test fun clockRunsOnOnlyWhilePlaying() {
        assertEquals(12_000L, RemoteRules.positionNow(10_000, 2_000, false, 60_000))
        assertEquals(10_000L, RemoteRules.positionNow(10_000, 2_000, true, 60_000))
        assertEquals(60_000L, RemoteRules.positionNow(59_000, 5_000, false, 60_000))
        assertEquals(5_000L, RemoteRules.positionNow(5_000, -300, false, 0))
    }

    @Test fun oldAnswersDontUndoAJump() {
        assertEquals("uneven timing", 30_000L, RemoteRules.position(30_000, 29_000, 60_000))
        assertEquals("an answer from before the jump", 90_000L, RemoteRules.position(90_000, 30_000, 800))
        assertEquals("someone used the TV's own remote", 30_000L, RemoteRules.position(90_000, 30_000, 5_000))
    }
}
