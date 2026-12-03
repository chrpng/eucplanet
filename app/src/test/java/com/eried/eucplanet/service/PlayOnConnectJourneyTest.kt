package com.eried.eucplanet.service

import com.eried.eucplanet.ble.BegodeAdapter
import com.eried.eucplanet.ble.CompositeWheelAdapter
import com.eried.eucplanet.ble.DecodeResult
import com.eried.eucplanet.ble.InMotionV1Adapter
import com.eried.eucplanet.ble.InMotionV2Adapter
import com.eried.eucplanet.ble.KingsongAdapter
import com.eried.eucplanet.ble.NinebotAdapter
import com.eried.eucplanet.ble.VeteranAdapter
import com.eried.eucplanet.ble.virtual.V12HSVirtualWheel
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Play on connect against the simulated V12 HS: the policy ticks only when a
 * real telemetry frame decodes, the way AutomationManager is driven, and the
 * wheel's power switch produces the drops.
 */
class PlayOnConnectJourneyTest {

    private var now = 5_000_000L
    private val wheel = V12HSVirtualWheel(clockMs = { now })
    private val adapter = CompositeWheelAdapter(
        InMotionV2Adapter(), InMotionV1Adapter(), KingsongAdapter(),
        BegodeAdapter(), VeteranAdapter(), NinebotAdapter(),
    )
    private var state = PlayOnConnectPolicy.State()
    private val sent = mutableListOf<PlayOnConnectPolicy.Action>()
    private var playing = false
    private var headphones = true

    private fun connect() {
        adapter.notifyConnectingTo(wheel.bleName)
        adapter.initSequence().forEach { p -> wheel.onWrite(p).forEach { adapter.onRawNotification(it) } }
    }

    /** One telemetry poll; the policy runs only if a frame came back, like evaluate(). */
    private fun poll() {
        val frames = wheel.onWrite(adapter.pollRealtime()).flatMap { adapter.onRawNotification(it) }
        if (frames.none { it is DecodeResult.Telemetry }) return
        val step = PlayOnConnectPolicy.step(
            state, now, connected = true, enabled = true, hasTarget = true,
            lockedDown = false, externalOutput = headphones, musicActive = playing,
        )
        state = step.state
        if (step.action == PlayOnConnectPolicy.Action.PLAY_TARGET) playing = true
        if (step.action != PlayOnConnectPolicy.Action.NONE) sent += step.action
    }

    private fun ride(ms: Long) {
        val end = now + ms
        while (now < end) { poll(); now += 250 }
    }

    /** What WheelService does when the link drops. */
    private fun powerCycle(offMs: Long) {
        wheel.poweredOn = false
        adapter.onDisconnect()
        state = PlayOnConnectPolicy.disconnected(state)
        ride(offMs)                      // polls go unanswered
        wheel.poweredOn = true
        connect()
    }

    @Test fun connectPlaysOnceAndAPowerBlipDoesNotReplay() {
        connect()
        ride(60_000L)
        assertEquals(listOf(PlayOnConnectPolicy.Action.PLAY_TARGET), sent)

        playing = false                  // rider pauses at a crossing
        powerCycle(offMs = 15_000L)      // wheel switched off and on again
        ride(60_000L)
        assertEquals("a quick power cycle is the same ride", 1, sent.size)
    }

    @Test fun switchingOnAfterABreakIsANewRide() {
        connect()
        ride(10_000L)
        playing = false
        powerCycle(offMs = PlayOnConnectPolicy.SAME_SESSION_MS + 30_000L)
        ride(10_000L)
        assertEquals(2, sent.size)
    }

    @Test fun thePhoneSpeakerAloneNeverPlays() {
        headphones = false
        connect()
        ride(3 * 60_000L)
        assertEquals(emptyList<PlayOnConnectPolicy.Action>(), sent)
    }
}
