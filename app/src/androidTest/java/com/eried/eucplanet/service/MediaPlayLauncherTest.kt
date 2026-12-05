package com.eried.eucplanet.service

import android.content.Intent
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The play key sent to the rider's chosen player is a headset button press, addressed to that app only. */
@RunWith(AndroidJUnit4::class)
class MediaPlayLauncherTest {

    @Test fun itIsAPlayPressAndReleaseForThatAppOnly() {
        val intents = MediaPlayLauncher.playIntents("com.spotify.music", nowMs = 1000L)
        assertEquals(2, intents.size)
        for (i in intents) {
            assertEquals(Intent.ACTION_MEDIA_BUTTON, i.action)
            assertEquals("com.spotify.music", i.`package`)
        }
        @Suppress("DEPRECATION")
        val keys = intents.map { it.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)!! }
        assertEquals(listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP), keys.map { it.action })
        // PLAY, not PLAY_PAUSE: a player that is already going must not stop.
        keys.forEach { assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY, it.keyCode) }
    }
}
