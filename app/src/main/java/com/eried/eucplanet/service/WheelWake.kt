package com.eried.eucplanet.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.eried.eucplanet.ble.BleConnectionManager
import com.eried.eucplanet.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

/**
 * Carries out a wheel-appeared event from Android: asks [WakeOnPowerPolicy],
 * then starts the wheel service with an auto connect, the same intent the
 * dashboard's auto-connect sends.
 */
object WheelWake {

    private const val TAG = "WheelWake"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Last verdict, for logs and tests. */
    @Volatile var lastVerdict: WakeOnPowerPolicy.Verdict? = null
        private set

    /** Wheel-appeared events decided so far, so a test can tell a new one from the last. */
    @Volatile var decisions = 0
        private set

    fun onWheelAppeared(context: Context, address: String?) {
        val app = context.applicationContext
        scope.launch {
            val koin = GlobalContext.getOrNull() ?: run {
                Log.w(TAG, "wheel appeared before the app finished starting")
                return@launch
            }
            val settings = koin.get<SettingsRepository>().get()
            val ble = koin.get<BleConnectionManager>()
            val verdict = WakeOnPowerPolicy.decide(
                enabled = settings.wakeOnPower.enabled,
                appearedAddress = address,
                wakeAddress = settings.wakeOnPower.address,
                lastDeviceAddress = settings.lastDeviceAddress,
                state = ble.connectionState.value,
                hasBluetoothPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                    ContextCompat.checkSelfPermission(app, Manifest.permission.BLUETOOTH_CONNECT) ==
                    PackageManager.PERMISSION_GRANTED,
                scanScreenOpen = ble.autoConnectSuppressed,
            )
            lastVerdict = verdict
            decisions++
            com.eried.eucplanet.diagnostics.DiagnosticsLogger.note("Wheel appeared: $address -> $verdict")
            if (verdict != WakeOnPowerPolicy.Verdict.CONNECT) return@launch
            val intent = Intent(app, WheelService::class.java).apply {
                action = WheelService.ACTION_CONNECT
                putExtra(WheelService.EXTRA_ADDRESS, settings.wakeOnPower.address)
                putExtra(WheelService.EXTRA_NAME, settings.lastDeviceName)
                putExtra(WheelService.EXTRA_AUTO, true)
            }
            runCatching { ContextCompat.startForegroundService(app, intent) }
                .onFailure { Log.w(TAG, "could not start the wheel service", it) }
        }
    }
}
