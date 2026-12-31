package com.eried.eucplanet.service

import android.bluetooth.le.ScanFilter
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.IntentSender
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

/**
 * Pairs the app with one wheel through Android's companion-device dialog and
 * asks Android to watch for it. Android 13 and later only.
 */
object WheelAssociation {

    private const val TAG = "WheelAssociation"

    fun supported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.packageManager.hasSystemFeature("android.software.companion_device_setup")

    interface Listener {
        /** Show Android's confirm dialog. */
        fun onPending(sender: IntentSender)
        fun onCreated(associationId: Int)
        fun onFailed(reason: String?)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun associate(context: Context, address: String, listener: Listener) {
        val cdm = context.getSystemService(CompanionDeviceManager::class.java) ?: run {
            listener.onFailed("no companion device manager"); return
        }
        val request = AssociationRequest.Builder()
            .addDeviceFilter(
                BluetoothLeDeviceFilter.Builder()
                    .setScanFilter(ScanFilter.Builder().setDeviceAddress(address).build())
                    .build()
            )
            .setSingleDevice(true)
            .build()
        cdm.associate(request, context.mainExecutor, object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) = listener.onPending(intentSender)
            override fun onAssociationCreated(associationInfo: AssociationInfo) {
                listener.onCreated(associationInfo.id)
            }
            override fun onFailure(error: CharSequence?) = listener.onFailed(error?.toString())
        })
    }

    /** Ask Android to wake WheelPresenceService when [address] appears. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun observe(context: Context, address: String): Boolean = runCatching {
        @Suppress("DEPRECATION")
        context.getSystemService(CompanionDeviceManager::class.java).startObservingDevicePresence(address)
    }.onFailure { Log.w(TAG, "startObservingDevicePresence failed", it) }.isSuccess

    /** Stop watching and drop the pairing. Safe to call with nothing paired. */
    fun forget(context: Context, address: String, associationId: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val cdm = context.getSystemService(CompanionDeviceManager::class.java) ?: return
        if (address.isNotEmpty()) {
            runCatching {
                @Suppress("DEPRECATION")
                cdm.stopObservingDevicePresence(address)
            }
        }
        if (associationId >= 0) runCatching { cdm.disassociate(associationId) }
    }
}
