package com.eried.eucplanet.ble

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eried.eucplanet.ble.virtual.VirtualWheelRegistry
import com.eried.eucplanet.data.repository.WheelRepository
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

/**
 * The V12 HS rider's power-cycle journey on a device, through the app's real
 * singletons: connect to the simulated wheel, see live data, switch the wheel
 * off, watch the app notice and hunt for it, switch it on, and see it
 * reconnect and live data resume without the rider touching anything.
 *
 * Uses the [WheelRepository] and [BleConnectionManager] that Koin built for the
 * app process, so the repository's own connect, poll and disconnect handling
 * runs, not a stand-in.
 */
@RunWith(AndroidJUnit4::class)
class V12HSReconnectJourneyTest {

    private val repo: WheelRepository get() = GlobalContext.get().get()
    private val ble: BleConnectionManager get() = GlobalContext.get().get()

    @After fun tearDown() {
        ble.setVirtualWheelPower(true)
        repo.disconnect()
    }

    private fun waitFor(what: String, timeoutMs: Long = 15_000, check: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (check()) return
            Thread.sleep(50)
        }
        fail("timed out waiting for: $what (state=${ble.connectionState.value}, " +
            "model=${repo.modelName.value}, voltage=${repo.wheelData.value.voltage})")
    }

    private fun connected() = ble.connectionState.value == ConnectionState.CONNECTED

    private fun waitForFreshFrame(what: String) {
        val before = repo.wheelData.value.timestamp
        waitFor(what) { repo.wheelData.value.timestamp > before && repo.wheelData.value.voltage > 60f }
    }

    @Test fun powerCyclingTheWheelReconnectsOnItsOwn() {
        repo.connect(VirtualWheelRegistry.pseudoAddress("V12HS"))
        waitFor("first connect", check = ::connected)
        waitFor("model detected") { repo.modelName.value?.contains("V12 HS") == true }
        waitForFreshFrame("live data after connect")

        assertTrue("the V12 simulator should have a power switch", ble.setVirtualWheelPower(false))
        waitFor("the drop is noticed") { !connected() }
        waitFor("the app hunts for the wheel") {
            ble.connectionState.value == ConnectionState.SCANNING
        }
        // The repository reset its per-connection state on the drop.
        waitFor("model cleared on disconnect") { repo.modelName.value == null }

        // Still off a few seconds later: no phantom reconnect.
        Thread.sleep(2_000)
        assertTrue(
            "reconnected while the wheel was off: ${ble.connectionState.value}",
            ble.connectionState.value == ConnectionState.SCANNING
        )

        ble.setVirtualWheelPower(true)
        waitFor("reconnect after power on", check = ::connected)
        waitFor("model detected again") { repo.modelName.value?.contains("V12 HS") == true }
        waitForFreshFrame("live data after reconnect")
    }

    @Test fun riderDisconnectIsNotUndoneByThePowerSwitch() {
        repo.connect(VirtualWheelRegistry.pseudoAddress("V12HS"))
        waitFor("connect", check = ::connected)
        repo.disconnect()
        waitFor("disconnected") { ble.connectionState.value == ConnectionState.DISCONNECTED }
        // No virtual wheel any more, so the switch does nothing and nothing reconnects.
        assertTrue(!ble.setVirtualWheelPower(true))
        Thread.sleep(1_000)
        assertTrue(ble.connectionState.value == ConnectionState.DISCONNECTED)
    }
}
