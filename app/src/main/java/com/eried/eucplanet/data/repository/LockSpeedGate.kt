package com.eried.eucplanet.data.repository

/**
 * Decides whether a lock or unlock request may go to the wheel.
 *
 * A lock that lands while the wheel is moving cuts the motor mid-ride, so the
 * lock direction is refused when the wheel is at or above the rider's lock
 * speed limit. That check is only as good as the speed it reads: the last
 * telemetry frame. When frames stop arriving (a fading link, which is exactly
 * when proximity auto-lock acts) the last speed can be old, and an old 0 km/h
 * would wave a lock through while the rider is riding. So the lock direction
 * is also refused when the newest frame is stale.
 *
 * Pure, no Android, so it is unit tested in [LockSpeedGateTest].
 * [WheelRepository.toggleLock] is the single caller; every lock entry path
 * (dashboard, Flic, watch, volume keys, HUD, proximity auto-lock) lands there.
 */
object LockSpeedGate {

    enum class Verdict {
        ALLOW,
        /** Wheel reports a speed at or above the lock limit. */
        BLOCK_MOVING,
        /** No telemetry yet this session, or the newest frame is too old to trust. */
        BLOCK_STALE,
    }

    /** Floor for the staleness window, so fast poll rates still tolerate a dropped frame or two. */
    const val MIN_STALE_MS = 1000L

    /** How many poll intervals without a frame make the reading stale. */
    const val STALE_POLLS = 4

    /** How old the newest frame may be before its speed is no longer trusted. */
    fun staleAfterMs(pollIntervalMs: Long): Long =
        maxOf(MIN_STALE_MS, pollIntervalMs * STALE_POLLS)

    /**
     * @param targetLocked true for a lock request, false for an unlock.
     * @param speedKmh speed from the newest telemetry frame.
     * @param maxSpeedKmh the rider's lock speed limit (Advanced settings).
     * @param lastTelemetryAtMs monotonic time of the newest telemetry frame,
     *   null when none has arrived since connecting.
     * @param nowMs monotonic now, same clock as [lastTelemetryAtMs].
     * @param pollIntervalMs the wheel poll interval, which sets how often frames are expected.
     * @param lockAtAnySpeed the Service Mode override that skips the speed checks.
     */
    fun check(
        targetLocked: Boolean,
        speedKmh: Float,
        maxSpeedKmh: Float,
        lastTelemetryAtMs: Long?,
        nowMs: Long,
        pollIntervalMs: Long,
        lockAtAnySpeed: Boolean,
    ): Verdict {
        // Unlocking never cuts the motor.
        if (!targetLocked) return Verdict.ALLOW
        // The rider explicitly asked to skip the speed checks for this session.
        if (lockAtAnySpeed) return Verdict.ALLOW
        if (lastTelemetryAtMs == null || nowMs - lastTelemetryAtMs > staleAfterMs(pollIntervalMs)) {
            return Verdict.BLOCK_STALE
        }
        if (kotlin.math.abs(speedKmh) >= maxSpeedKmh) return Verdict.BLOCK_MOVING
        return Verdict.ALLOW
    }
}
