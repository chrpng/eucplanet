package com.eried.eucplanet.service

import com.eried.eucplanet.ble.ConnectionState
import com.eried.eucplanet.service.WakeOnPowerPolicy.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test

/** What happens when Android says the paired wheel just powered on. */
class WakeOnPowerPolicyTest {

    private val wheel = "02:00:00:12:34:56"

    private fun decide(
        enabled: Boolean = true,
        appeared: String? = wheel,
        wakeAddress: String = wheel,
        last: String? = wheel,
        state: ConnectionState = ConnectionState.DISCONNECTED,
        permission: Boolean = true,
        scanScreen: Boolean = false,
    ) = WakeOnPowerPolicy.decide(enabled, appeared, wakeAddress, last, state, permission, scanScreen)

    @Test fun theRidersWheelPoweringOnConnects() = assertEquals(Verdict.CONNECT, decide())

    @Test fun addressCaseDoesNotMatter() =
        assertEquals(Verdict.CONNECT, decide(appeared = wheel.lowercase()))

    @Test fun duringTheReconnectHuntItConnectsNow() =
        assertEquals(Verdict.CONNECT, decide(state = ConnectionState.SCANNING))

    @Test fun switchedOffDoesNothing() {
        assertEquals(Verdict.OFF, decide(enabled = false))
        assertEquals(Verdict.OFF, decide(wakeAddress = ""))
    }

    @Test fun anotherDeviceIsIgnored() {
        assertEquals(Verdict.OTHER_WHEEL, decide(appeared = "02:00:00:AA:BB:CC"))
        assertEquals(Verdict.OTHER_WHEEL, decide(appeared = null))
    }

    @Test fun aWheelTheRiderMovedOnFromIsNotReconnected() {
        assertEquals(Verdict.STALE_ASSOCIATION, decide(last = "02:00:00:AA:BB:CC"))
        assertEquals(Verdict.STALE_ASSOCIATION, decide(last = null))
    }

    @Test fun alreadyConnectingOrConnectedIsLeftAlone() {
        for (s in listOf(ConnectionState.CONNECTING, ConnectionState.INITIALIZING, ConnectionState.CONNECTED)) {
            assertEquals(s.name, Verdict.BUSY, decide(state = s))
        }
    }

    @Test fun missingBluetoothPermissionNeverConnects() =
        assertEquals(Verdict.NO_PERMISSION, decide(permission = false))

    @Test fun theScanScreenHoldsItBackLikeOtherAutoConnects() =
        assertEquals(Verdict.SUPPRESSED, decide(scanScreen = true))
}
