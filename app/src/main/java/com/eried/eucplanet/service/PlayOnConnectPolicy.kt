package com.eried.eucplanet.service

/**
 * Start the rider's music when the wheel connects, as a pure state machine.
 *
 * Rules:
 * - Once per riding session. A reconnect within [SAME_SESSION_MS] of the last
 *   frame is a blip in the same session and does not play again, so a link
 *   that drops for a few seconds mid-ride never restarts music the rider
 *   paused.
 * - Only on an external output (headphones, Bluetooth, wired, USB), never the
 *   phone speaker. Headphones that connect up to [WINDOW_MS] after the wheel
 *   still count; after that the session gives up.
 * - Never while music is already playing, and never during Legal Mode lockdown.
 * - A chosen player is started first (its media browser, then its own
 *   button receiver, see MusicStarter). If nothing is playing [FALLBACK_MS]
 *   later, a plain play key goes to whichever player Android last used.
 */
object PlayOnConnectPolicy {

    const val SAME_SESSION_MS = 120_000L
    const val WINDOW_MS = 60_000L
    /** Covers the media browser's 3 s connect timeout plus the player starting. */
    const val FALLBACK_MS = 6_000L

    enum class Action {
        NONE,
        /** Send play to the chosen player. */
        PLAY_TARGET,
        /** Send play to whichever player Android last used. */
        PLAY_ANY,
    }

    data class State(
        /** Played, or decided not to, for this session. */
        val done: Boolean = false,
        /** When the current link came up; 0 while disconnected. */
        val linkSinceMs: Long = 0L,
        /** Time of the last connected tick, to tell a blip from a new session. */
        val lastConnectedMs: Long = 0L,
        /** When a play went to the chosen player; 0 when not waiting on one. */
        val targetSentMs: Long = 0L,
    )

    data class Step(val state: State, val action: Action)

    /** The link went down. The session survives until [SAME_SESSION_MS] passes. */
    fun disconnected(state: State): State = state.copy(linkSinceMs = 0L)

    fun step(
        state: State,
        nowMs: Long,
        connected: Boolean,
        enabled: Boolean,
        hasTarget: Boolean,
        lockedDown: Boolean,
        externalOutput: Boolean,
        musicActive: Boolean,
    ): Step {
        if (!connected) return Step(disconnected(state), Action.NONE)

        var s = state
        if (s.linkSinceMs == 0L) {
            val blip = s.lastConnectedMs != 0L && nowMs - s.lastConnectedMs <= SAME_SESSION_MS
            s = if (blip) s.copy(linkSinceMs = nowMs) else State(linkSinceMs = nowMs)
        }
        s = s.copy(lastConnectedMs = nowMs)

        // Waiting to hear whether the chosen player answered.
        if (s.targetSentMs != 0L) {
            return when {
                musicActive -> Step(s.copy(targetSentMs = 0L, done = true), Action.NONE)
                nowMs - s.targetSentMs >= FALLBACK_MS ->
                    Step(s.copy(targetSentMs = 0L, done = true), Action.PLAY_ANY)
                else -> Step(s, Action.NONE)
            }
        }

        if (s.done || !enabled || lockedDown) return Step(s, Action.NONE)
        // Already playing: nothing to start, and nothing to start later either.
        if (musicActive) return Step(s.copy(done = true), Action.NONE)
        if (nowMs - s.linkSinceMs > WINDOW_MS) return Step(s.copy(done = true), Action.NONE)
        if (!externalOutput) return Step(s, Action.NONE)

        return if (hasTarget) Step(s.copy(targetSentMs = nowMs), Action.PLAY_TARGET)
        else Step(s.copy(done = true), Action.PLAY_ANY)
    }
}
