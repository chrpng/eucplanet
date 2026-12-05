package com.eried.eucplanet.service

import com.eried.eucplanet.ble.ConnectionState

/**
 * Whether a wheel Android reports as powered on should get a connect.
 *
 * Android tells the app when the wheel it was asked to watch for starts
 * advertising (see WheelPresenceService). This decides what to do with that.
 */
object WakeOnPowerPolicy {

    enum class Verdict {
        CONNECT,
        /** The rider switched the feature off. */
        OFF,
        /** Not the wheel this association is for. */
        OTHER_WHEEL,
        /** The rider has moved to another wheel since pairing; the old one is not reconnected behind their back. */
        STALE_ASSOCIATION,
        /** Already connecting or connected. */
        BUSY,
        /** Bluetooth permission was taken away; connecting would crash. */
        NO_PERMISSION,
        /** The rider is on the scan screen choosing a wheel. */
        SUPPRESSED,
    }

    fun decide(
        enabled: Boolean,
        appearedAddress: String?,
        wakeAddress: String,
        lastDeviceAddress: String?,
        state: ConnectionState,
        hasBluetoothPermission: Boolean,
        scanScreenOpen: Boolean,
    ): Verdict {
        if (!enabled || wakeAddress.isEmpty()) return Verdict.OFF
        if (appearedAddress == null || !appearedAddress.equals(wakeAddress, ignoreCase = true)) {
            return Verdict.OTHER_WHEEL
        }
        if (lastDeviceAddress == null || !lastDeviceAddress.equals(wakeAddress, ignoreCase = true)) {
            return Verdict.STALE_ASSOCIATION
        }
        if (!hasBluetoothPermission) return Verdict.NO_PERMISSION
        if (scanScreenOpen) return Verdict.SUPPRESSED
        // SCANNING is the reconnect hunt; a direct connect now is what it is waiting for.
        return when (state) {
            ConnectionState.DISCONNECTED, ConnectionState.SCANNING -> Verdict.CONNECT
            ConnectionState.CONNECTING, ConnectionState.INITIALIZING, ConnectionState.CONNECTED ->
                Verdict.BUSY
        }
    }
}
