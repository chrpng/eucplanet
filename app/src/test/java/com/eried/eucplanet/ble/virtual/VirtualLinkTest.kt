package com.eried.eucplanet.ble.virtual

import com.eried.eucplanet.ble.virtual.VirtualLink.Action
import com.eried.eucplanet.ble.virtual.VirtualLink.Link
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The virtual power switch drives the same drop, hunt, reconnect cycle a real wheel does. */
class VirtualLinkTest {

    @Test fun aRunningWheelStaysUp() = assertEquals(Action.NONE, VirtualLink.next(Link.UP, true))

    @Test fun switchingOffLosesTheLink() = assertEquals(Action.LOSE, VirtualLink.next(Link.UP, false))

    @Test fun aLostLinkStartsHunting() = assertEquals(Action.HUNT, VirtualLink.next(Link.LOST, false))

    @Test fun huntingWaitsWhileTheWheelIsOff() =
        assertEquals(Action.NONE, VirtualLink.next(Link.HUNTING, false))

    @Test fun switchingOnWhileHuntingReconnects() =
        assertEquals(Action.RESTORE, VirtualLink.next(Link.HUNTING, true))

    @Test fun aQuickOffOnIsNotMissed() =
        assertEquals(Action.RESTORE, VirtualLink.next(Link.LOST, true))

    @Test fun aFullCycle() {
        // Off for three ticks, then on: up, lose, hunt, wait, restore, up.
        var link = Link.UP
        val seen = mutableListOf<Action>()
        for (on in listOf(true, false, false, false, true, true)) {
            val a = VirtualLink.next(link, on)
            seen += a
            link = when (a) {
                Action.NONE -> link
                Action.LOSE -> Link.LOST
                Action.HUNT -> Link.HUNTING
                Action.RESTORE -> Link.UP
            }
        }
        assertEquals(
            listOf(Action.NONE, Action.LOSE, Action.HUNT, Action.NONE, Action.RESTORE, Action.NONE),
            seen,
        )
    }

    @Test fun theV12SimulatorHasAPowerSwitch() {
        val w: VirtualWheel = V12HSVirtualWheel()
        assertTrue(w.poweredOn)
        assertTrue(w.setPower(false))
        assertFalse(w.poweredOn)
        assertTrue(w.setPower(true))
        assertTrue(w.poweredOn)
    }

    @Test fun simulatorsWithoutASwitchSaySo() {
        val w: VirtualWheel = V14VirtualWheel()
        assertFalse(w.setPower(false))
        assertTrue(w.poweredOn)
    }
}
