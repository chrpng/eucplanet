package com.eried.eucplanet.service

import android.app.NotificationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import com.eried.eucplanet.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The charge alert, posted for real.
 *
 * It shipped wearing the ongoing notification's Bluetooth icon, and nothing
 * could have caught that: the resource existed, the notification posted, and
 * the only symptom was the wrong glyph in a rider's status bar. So the icon is
 * asserted, and the notification is actually posted so the shade can be looked
 * at rather than reasoned about.
 */
@RunWith(AndroidJUnit4::class)
class ChargeAlertNotificationTest {

    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    /** Android 13+ drops notifications from an app without POST_NOTIFICATIONS. */
    @get:Rule val notifications: GrantPermissionRule =
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            GrantPermissionRule.grant(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            GrantPermissionRule.grant()
        }

    @Test fun itWearsTheBatteryIcon() {
        val n = ChargeAlertNotification.build(
            ctx, R.string.charge_alert_80_title, R.string.charge_alert_80_text, null,
        )
        assertNotNull(n)
        @Suppress("DEPRECATION")
        assertEquals(
            "the charge alert is not using the battery icon",
            R.drawable.ic_notification_charge, n.icon,
        )
    }

    @Test fun itPostsAndCanBeSeen() {
        ChargeAlertNotification.ensureChannel(ctx)
        val n = ChargeAlertNotification.build(
            ctx, R.string.charge_alert_80_title, R.string.charge_alert_80_text, null,
        )
        ctx.getSystemService(NotificationManager::class.java)
            .notify(ChargeAlertNotification.NOTIFICATION_ID, n)
        // Left posted on purpose: the point of this one is the screenshot.
        // notify() is asynchronous, so give the system a moment to list it.
        val nm = ctx.getSystemService(NotificationManager::class.java)
        var count = 0
        val deadline = android.os.SystemClock.uptimeMillis() + 5_000
        while (android.os.SystemClock.uptimeMillis() < deadline) {
            count = nm.activeNotifications.count { it.id == ChargeAlertNotification.NOTIFICATION_ID }
            if (count > 0) break
            Thread.sleep(100)
        }
        assertEquals(
            "the alert did not reach the shade (notifications enabled: ${nm.areNotificationsEnabled()})",
            1,
            count,
        )
    }
}
