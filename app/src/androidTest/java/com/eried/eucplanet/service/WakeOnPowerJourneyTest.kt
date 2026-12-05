package com.eried.eucplanet.service

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.eried.eucplanet.data.model.AppSettings
import com.eried.eucplanet.data.model.WakeOnPowerSettings
import com.eried.eucplanet.data.repository.SettingsRepository
import com.eried.eucplanet.data.repository.WheelRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

/**
 * The wake-on-power journey through Android's real companion-device stack:
 * a wheel is paired (by Android's test shell instead of the dialog), Android
 * is asked to watch for it, the shell reports it powering on, and Android
 * binds WheelPresenceService, which must decide to connect.
 */
@RunWith(AndroidJUnit4::class)
class WakeOnPowerJourneyTest {

    private val wheel = "02:00:00:12:34:56"
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    private val pkg = ctx.packageName
    private val settingsRepo: SettingsRepository get() = GlobalContext.get().get()
    private var saved: AppSettings? = null

    @get:Rule val bluetooth: GrantPermissionRule =
        if (Build.VERSION.SDK_INT >= 31) GrantPermissionRule.grant(android.Manifest.permission.BLUETOOTH_CONNECT)
        else GrantPermissionRule.grant()

    private fun shell(cmd: String): String =
        instr.uiAutomation.executeShellCommand(cmd).use { pfd ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().readText()
        }

    /** Association id for [wheel], from `cmd companiondevice list`. */
    private fun associationId(): Int? = shell("cmd companiondevice list 0").lines()
        .firstOrNull { it.contains(wheel, ignoreCase = true) }
        ?.let { line ->
            // Android 14 prints "<package> <mac> <id>"; other versions "... id=<n> ...".
            Regex("""\b(?:mId|id)=(\d+)""").find(line)?.groupValues?.get(1)?.toInt()
                ?: line.trim().split(Regex("\\s+")).lastOrNull()?.toIntOrNull()
        }

    @Before fun pair() {
        assumeTrue("needs Android 13", Build.VERSION.SDK_INT >= 33)
        assumeTrue("no companion device support", WheelAssociation.supported(ctx))
        saved = runBlocking { settingsRepo.get() }
        val out = shell("cmd companiondevice associate 0 $pkg $wheel")
        assertTrue(
            "the shell could not pair a test wheel. associate said: [$out]\n" +
                "list said: [${shell("cmd companiondevice list 0")}]",
            associationId() != null
        )
        assertTrue(WheelAssociation.observe(ctx, wheel))
    }

    @After fun unpair() {
        if (Build.VERSION.SDK_INT < 33) return
        WheelAssociation.forget(ctx, wheel, associationId() ?: -1)
        shell("cmd companiondevice disassociate 0 $pkg $wheel")
        saved?.let { s -> runBlocking { settingsRepo.update { s } } }
        runCatching { GlobalContext.get().get<WheelRepository>().disconnect() }
    }

    private fun setUp(lastWheel: String) = runBlocking {
        settingsRepo.update {
            it.copy(
                lastDeviceAddress = lastWheel,
                lastDeviceName = "V12HS-TEST",
                wakeOnPower = WakeOnPowerSettings(true, wheel, associationId() ?: -1),
            )
        }
    }

    private fun powerOn(): WakeOnPowerPolicy.Verdict? {
        val before = WheelWake.decisions
        val out = shell("cmd companiondevice simulate-device-appeared ${associationId()}")
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            if (WheelWake.decisions != before) return WheelWake.lastVerdict
            Thread.sleep(100)
        }
        throw AssertionError("Android never reported the wheel to the app. Shell said: $out\n" +
            shell("cmd companiondevice list 0"))
    }

    @Test fun androidWakesTheAppAndItConnects() {
        setUp(lastWheel = wheel)
        assertEquals(WakeOnPowerPolicy.Verdict.CONNECT, powerOn())
        shell("cmd companiondevice simulate-device-disappeared ${associationId()}")
    }

    @Test fun anOldWheelIsNotReconnectedAfterTheRiderMovedOn() {
        setUp(lastWheel = "02:00:00:AA:BB:CC")
        assertEquals(WakeOnPowerPolicy.Verdict.STALE_ASSOCIATION, powerOn())
        shell("cmd companiondevice simulate-device-disappeared ${associationId()}")
    }
}
