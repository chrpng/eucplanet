package com.eried.eucplanet.service

import com.eried.eucplanet.service.PlayOnConnectPolicy.Action
import com.eried.eucplanet.service.PlayOnConnectPolicy.FALLBACK_MS
import com.eried.eucplanet.service.PlayOnConnectPolicy.SAME_SESSION_MS
import com.eried.eucplanet.service.PlayOnConnectPolicy.WINDOW_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules for starting music when the wheel connects. */
class PlayOnConnectPolicyTest {

    /** A rider, a phone and a clock: ticks every 250 ms like telemetry. */
    private class Rider(
        var enabled: Boolean = true,
        var hasTarget: Boolean = true,
        var lockedDown: Boolean = false,
        var headphones: Boolean = true,
        var playing: Boolean = false,
    ) {
        var now = 1_000_000L
        var state = PlayOnConnectPolicy.State()
        val actions = mutableListOf<Action>()

        fun tick(connected: Boolean = true): Action {
            val step = PlayOnConnectPolicy.step(
                state, now, connected, enabled, hasTarget, lockedDown, headphones, playing,
            )
            state = step.state
            if (step.action != Action.NONE) actions += step.action
            now += 250
            return step.action
        }

        fun ride(ms: Long, connected: Boolean = true) {
            val end = now + ms
            while (now < end) tick(connected)
        }

        fun dropFor(ms: Long) {
            state = PlayOnConnectPolicy.disconnected(state)
            now += ms
        }
    }

    @Test fun connectingWithHeadphonesPlaysTheChosenPlayerOnce() {
        val r = Rider()
        assertEquals(Action.PLAY_TARGET, r.tick())
        r.playing = true             // Spotify answered
        r.ride(10 * 60_000L)
        assertEquals(listOf(Action.PLAY_TARGET), r.actions)
    }

    @Test fun aPlayerThatDoesNotAnswerGetsThePlainPlayKey() {
        val r = Rider()
        r.tick()
        r.ride(FALLBACK_MS + 500)    // nothing started
        assertEquals(listOf(Action.PLAY_TARGET, Action.PLAY_ANY), r.actions)
        r.ride(5 * 60_000L)
        assertEquals("the fallback fires once", 2, r.actions.size)
    }

    @Test fun lastPlayerModeSendsThePlainKeyStraightAway() {
        val r = Rider(hasTarget = false)
        assertEquals(Action.PLAY_ANY, r.tick())
        r.ride(60_000L)
        assertEquals(listOf(Action.PLAY_ANY), r.actions)
    }

    @Test fun aShortDropoutMidRideDoesNotRestartTheMusic() {
        val r = Rider()
        r.tick(); r.playing = true
        r.ride(5 * 60_000L)
        // The rider pauses, then the link blips for 20 s.
        r.playing = false
        r.dropFor(20_000L)
        r.ride(60_000L)
        assertEquals(listOf(Action.PLAY_TARGET), r.actions)
    }

    @Test fun aNewRideAfterABreakPlaysAgain() {
        val r = Rider()
        r.tick(); r.playing = true
        r.ride(60_000L)
        r.playing = false
        r.dropFor(SAME_SESSION_MS + 60_000L)   // parked for a coffee
        assertEquals(Action.PLAY_TARGET, r.tick())
    }

    @Test fun thePhoneSpeakerNeverPlays() {
        val r = Rider(headphones = false)
        r.ride(5 * 60_000L)
        assertTrue(r.actions.isEmpty())
    }

    @Test fun headphonesThatJoinSoonAfterStillStartTheMusic() {
        val r = Rider(headphones = false)
        r.ride(30_000L)
        r.headphones = true
        assertEquals(Action.PLAY_TARGET, r.tick())
    }

    @Test fun headphonesThatJoinLateDoNotSurpriseTheRider() {
        val r = Rider(headphones = false)
        r.ride(WINDOW_MS + 5_000L)
        r.headphones = true
        r.ride(60_000L)
        assertTrue(r.actions.isEmpty())
    }

    @Test fun musicAlreadyPlayingIsLeftAlone() {
        val r = Rider(playing = true)
        r.ride(60_000L)
        r.playing = false             // the rider stops it themselves
        r.ride(60_000L)
        assertTrue(r.actions.isEmpty())
    }

    @Test fun legalModeLockdownBlocksIt() {
        val r = Rider(lockedDown = true)
        r.ride(30_000L)
        assertTrue(r.actions.isEmpty())
    }

    @Test fun switchedOffDoesNothing() {
        val r = Rider(enabled = false)
        r.ride(60_000L)
        assertTrue(r.actions.isEmpty())
    }

    @Test fun theFallbackWaitsOutTheMediaBrowser() {
        // A plain key sent while the browser is still connecting could reach
        // another app first; the fallback must outlast the connect timeout.
        assertTrue(FALLBACK_MS > com.eried.eucplanet.audio.MusicStarter.MUSIC_BROWSER_CONNECT_MS + 1_000)
    }

    @Test fun nothingHappensWhileDisconnected() {
        val r = Rider()
        r.ride(60_000L, connected = false)
        assertTrue(r.actions.isEmpty())
        assertEquals(Action.PLAY_TARGET, r.tick())
    }
}
