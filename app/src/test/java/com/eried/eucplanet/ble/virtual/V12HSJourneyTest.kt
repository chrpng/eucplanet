package com.eried.eucplanet.ble.virtual

import com.eried.eucplanet.ble.BegodeAdapter
import com.eried.eucplanet.ble.CompositeWheelAdapter
import com.eried.eucplanet.ble.DecodeResult
import com.eried.eucplanet.ble.InMotionV1Adapter
import com.eried.eucplanet.ble.InMotionV2Adapter
import com.eried.eucplanet.ble.InMotionV2Model
import com.eried.eucplanet.ble.KingsongAdapter
import com.eried.eucplanet.ble.NinebotAdapter
import com.eried.eucplanet.ble.VeteranAdapter
import com.eried.eucplanet.data.model.WheelData
import com.eried.eucplanet.data.model.WheelSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The V12 HS rider's main journey, end to end on the JVM: connect, see live
 * data, use the dashboard controls, lock, unlock, switch the wheel off.
 *
 * The simulator emits V12 wire bytes and the app's own [CompositeWheelAdapter]
 * (the same object the connection manager uses) routes and decodes them, so
 * this covers name routing, model detection, the V12 parsers and the V12
 * command forms together.
 */
class V12HSJourneyTest {

    private var now = 1_000_000L
    private lateinit var wheel: V12HSVirtualWheel
    private lateinit var adapter: CompositeWheelAdapter

    @Before fun connect() {
        wheel = V12HSVirtualWheel(clockMs = { now })
        adapter = CompositeWheelAdapter(
            InMotionV2Adapter(), InMotionV1Adapter(), KingsongAdapter(),
            BegodeAdapter(), VeteranAdapter(), NinebotAdapter(),
        )
        adapter.notifyConnectingTo(wheel.bleName)
        wheel.reset()
    }

    /** Write to the wheel and decode whatever it sends back. */
    private fun send(packet: ByteArray?): List<DecodeResult> {
        assertNotNull("the adapter produced no packet for this command", packet)
        return wheel.onWrite(packet!!).flatMap { adapter.onRawNotification(it) }
    }

    private fun handshake(): List<DecodeResult> = adapter.initSequence().flatMap { send(it) }

    private fun poll(): WheelData =
        send(adapter.pollRealtime()).filterIsInstance<DecodeResult.Telemetry>().single().data

    private fun settings(): WheelSettings =
        send(adapter.pollSettings()).filterIsInstance<DecodeResult.Settings>().single().data

    @Test fun connectIdentifiesTheWheelAsAV12HS() {
        val results = handshake()
        val model = results.filterIsInstance<DecodeResult.ModelName>().last()
        assertEquals(InMotionV2Model.V12HS, model.model)
        assertEquals("InMotion V12 HS", model.name)

        val fw = results.filterIsInstance<DecodeResult.Firmware>().single()
        assertEquals("2.0.15", fw.mainBoard)
        assertEquals("1.4.7", fw.driverBoard)
        assertEquals("1.1.3", fw.ble)

        val s = results.filterIsInstance<DecodeResult.Settings>().single().data
        assertEquals(50f, s.maxSpeedKmh, 0.01f)
        assertEquals(45f, s.alarmSpeedKmh, 0.01f)
        assertEquals(10, s.standbyDelayMinutes)
        assertFalse(s.mute)

        val odo = results.filterIsInstance<DecodeResult.TotalDistance>().single()
        assertEquals(3210f, odo.km, 0.01f)
    }

    @Test fun liveDataDecodesAtTheV12Offsets() {
        handshake()
        val parked = poll()
        assertEquals(0f, parked.speed, 0.01f)
        assertEquals(90, parked.batteryPercent)
        assertEquals(82.4f, parked.voltage, 0.05f)
        assertEquals(1, parked.pcMode)
        assertFalse(parked.charging)
        // MOS, MOT, BOARD, CPU, IMU: the always-zero battery sensor is skipped.
        assertEquals(listOf(40f, 38f, 35f, 42f, 33f), parked.temperatures)
        assertEquals(42f, parked.maxTemperature, 0.01f)
        assertEquals(50f, parked.dynamicSpeedLimit, 0.01f)

        // Ride for 40 s at the default 250 ms poll.
        var top = 0f
        var last = parked
        repeat(160) { now += 250; last = poll(); top = maxOf(top, last.speed) }
        assertTrue("never got moving, top=$top", top > 20f)
        assertTrue("pwm should track speed", last.pwm > 10f)
        assertTrue("trip distance should grow, was ${last.tripDistance}", last.tripDistance > 0.05f)
        assertTrue("battery should not rise while riding", last.batteryPercent <= 90)
    }

    @Test fun dashboardControlsReachTheWheelInV12Form() {
        handshake()

        send(adapter.setLight(true))
        assertTrue(wheel.lowBeam && wheel.highBeam)
        assertTrue(poll().lightOn)
        send(adapter.setLight(false))
        assertFalse(poll().lightOn)

        send(adapter.horn())
        assertEquals(1, wheel.hornCount)

        // Tiltback goes in the short form, the alarm in its own two-tier packet.
        send(adapter.setMaxSpeed(35f, 30f))
        send(adapter.setAlarmSpeedCommit(30f))
        assertEquals(35f, wheel.tiltbackKmh, 0.01f)
        assertEquals(30f, wheel.alarm1Kmh, 0.01f)
        assertEquals(30f, wheel.alarm2Kmh, 0.01f)
        val s = settings()
        assertEquals(35f, s.maxSpeedKmh, 0.01f)
        assertEquals(30f, s.alarmSpeedKmh, 0.01f)

        send(adapter.setVolume(20))
        assertEquals(20, wheel.volume)
    }

    @Test fun lockRunsTheAuthEchoThenStopsTheWheel() {
        handshake()
        now += 20_000
        poll()
        now += 250
        assertTrue("should be riding before the lock", poll().speed > 1f)

        // The repository's lock path: request key, echo it, then lock.
        val key = send(adapter.requestAuthKey()).filterIsInstance<DecodeResult.AuthKey>().single()
        assertTrue(key.encryptedKey.contentEquals(V12HSVirtualWheel.AUTH_KEY))
        val confirm = send(adapter.verifyAuth(key.encryptedKey))
            .filterIsInstance<DecodeResult.AuthConfirm>().single()
        assertTrue(confirm.success)

        send(adapter.setLock(true))
        assertTrue(wheel.locked)
        now += 250
        val locked = poll()
        assertEquals(0, locked.pcMode)
        assertEquals(0f, locked.speed, 0.01f)

        send(adapter.setLock(false))
        now += 250
        assertEquals(1, poll().pcMode)
    }

    @Test fun aWrongAuthEchoIsRejected() {
        handshake()
        val confirm = send(adapter.verifyAuth(ByteArray(16)))
            .filterIsInstance<DecodeResult.AuthConfirm>().single()
        assertFalse(confirm.success)
    }

    @Test fun aSwitchedOffWheelGoesSilent() {
        handshake()
        poll()
        wheel.poweredOn = false
        assertTrue(wheel.onWrite(adapter.pollRealtime()).isEmpty())
        assertTrue(adapter.initSequence().all { wheel.onWrite(it).isEmpty() })
        wheel.poweredOn = true
        assertEquals(InMotionV2Model.V12HS,
            handshake().filterIsInstance<DecodeResult.ModelName>().last().model)
    }

    @Test fun theSimulatorIsRegistered() {
        assertTrue(VirtualWheelRegistry.all().any { it.id == "V12HS" })
        assertTrue(VirtualWheelRegistry.create("V12HS") is V12HSVirtualWheel)
    }
}
