package com.eried.eucplanet.service

import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * Bound by Android when the paired wheel starts advertising, even if the app
 * is not running. Only reachable once [WheelAssociation] has paired a wheel,
 * which needs Android 13.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class WheelPresenceService : CompanionDeviceService() {

    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        WheelWake.onWheelAppeared(this, associationInfo.deviceMacAddress?.toString())
    }

    override fun onDeviceDisappeared(associationInfo: AssociationInfo) {
        // Nothing to do: the link drop is handled by the connection manager.
    }
}
