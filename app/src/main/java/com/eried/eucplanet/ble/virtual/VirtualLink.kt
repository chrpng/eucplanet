package com.eried.eucplanet.ble.virtual

/**
 * What the connection manager does with a virtual wheel's link on each tick.
 *
 * A real wheel that is switched off drops the GATT link; the app sees a
 * disconnect, hunts for the wheel, and reconnects once it advertises again.
 * A virtual wheel has no radio, so its power switch stands in: this decides
 * when the manager should treat the link as lost, when to start hunting, and
 * when to run the connect handshake again.
 */
object VirtualLink {

    enum class Action {
        /** Nothing changes this tick. */
        NONE,
        /** The wheel went dark: report a disconnect. */
        LOSE,
        /** Disconnect was reported last tick: start hunting, like the reconnect scan. */
        HUNT,
        /** The wheel is back: run the connect handshake again. */
        RESTORE,
    }

    enum class Link { UP, LOST, HUNTING }

    fun next(link: Link, poweredOn: Boolean): Action = when (link) {
        Link.UP -> if (poweredOn) Action.NONE else Action.LOSE
        // Restore straight from LOST too, so a quick off/on is not missed.
        Link.LOST -> if (poweredOn) Action.RESTORE else Action.HUNT
        Link.HUNTING -> if (poweredOn) Action.RESTORE else Action.NONE
    }
}
