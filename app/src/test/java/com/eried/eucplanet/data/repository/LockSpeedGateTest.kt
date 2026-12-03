package com.eried.eucplanet.data.repository

import com.eried.eucplanet.data.repository.LockSpeedGate.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * When a lock may go to the wheel. A lock that lands mid-ride cuts the motor,
 * so the lock direction needs a fresh frame that says the wheel is slow.
 */
class LockSpeedGateTest {

    private val now = 1_000_000L
    private val poll = 250L

    private fun check(
        lock: Boolean = true,
        speed: Float = 0f,
        limit: Float = 5f,
        frameAgeMs: Long? = 100L,
        pollMs: Long = poll,
        anySpeed: Boolean = false,
    ) = LockSpeedGate.check(
        targetLocked = lock,
        speedKmh = speed,
        maxSpeedKmh = limit,
        lastTelemetryAtMs = frameAgeMs?.let { now - it },
        nowMs = now,
        pollIntervalMs = pollMs,
        lockAtAnySpeed = anySpeed,
    )

    @Test fun freshSlowFrameAllowsLock() =
        assertEquals(Verdict.ALLOW, check(speed = 2f))

    @Test fun freshFastFrameBlocksLock() =
        assertEquals(Verdict.BLOCK_MOVING, check(speed = 20f))

    @Test fun speedAtTheLimitBlocks() =
        assertEquals(Verdict.BLOCK_MOVING, check(speed = 5f, limit = 5f))

    @Test fun reverseSpeedCountsAsMoving() =
        assertEquals(Verdict.BLOCK_MOVING, check(speed = -12f))

    @Test fun staleZeroSpeedBlocksLock() =
        // The case this gate exists for: the link fades, frames stop, and the
        // last frame said 0 km/h while the rider is still riding.
        assertEquals(Verdict.BLOCK_STALE, check(speed = 0f, frameAgeMs = 5_000L))

    @Test fun noFrameSinceConnectBlocksLock() =
        assertEquals(Verdict.BLOCK_STALE, check(frameAgeMs = null))

    @Test fun windowEdgeIsStillFresh() =
        assertEquals(Verdict.ALLOW, check(frameAgeMs = LockSpeedGate.staleAfterMs(poll)))

    @Test fun justPastWindowIsStale() =
        assertEquals(Verdict.BLOCK_STALE, check(frameAgeMs = LockSpeedGate.staleAfterMs(poll) + 1))

    @Test fun windowHasAFloorForFastPolling() {
        assertEquals(LockSpeedGate.MIN_STALE_MS, LockSpeedGate.staleAfterMs(50L))
        assertEquals(Verdict.ALLOW, check(pollMs = 50L, frameAgeMs = 900L))
    }

    @Test fun windowGrowsWithSlowPolling() {
        // At the slowest poll rate a healthy link still allows a lock between frames.
        assertEquals(8_000L, LockSpeedGate.staleAfterMs(2_000L))
        assertEquals(Verdict.ALLOW, check(pollMs = 2_000L, frameAgeMs = 3_000L))
    }

    @Test fun unlockIsNeverBlocked() {
        assertEquals(Verdict.ALLOW, check(lock = false, speed = 30f))
        assertEquals(Verdict.ALLOW, check(lock = false, frameAgeMs = null))
        assertEquals(Verdict.ALLOW, check(lock = false, frameAgeMs = 60_000L))
    }

    @Test fun serviceModeOverrideStillSkipsTheChecks() {
        assertEquals(Verdict.ALLOW, check(anySpeed = true, speed = 30f))
        assertEquals(Verdict.ALLOW, check(anySpeed = true, frameAgeMs = null))
    }
}
