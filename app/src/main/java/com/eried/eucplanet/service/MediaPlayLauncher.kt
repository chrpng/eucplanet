package com.eried.eucplanet.service

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent

/**
 * Sends a play key to one music app.
 *
 * Telling a particular app to play through its media session needs
 * notification access (see the note in AutomationManager), so this uses the
 * media-button broadcast instead: the same intent a headset button produces,
 * addressed to one package. Players such as Spotify register for it so a
 * headset can start them from cold. An app that is not installed, or does not
 * listen, simply ignores it, and [PlayOnConnectPolicy] falls back to a plain
 * play key.
 */
object MediaPlayLauncher {

    private const val TAG = "MediaPlayLauncher"

    /** The two broadcasts (key down, key up) sent for [packageName]. */
    fun playIntents(packageName: String, nowMs: Long = SystemClock.uptimeMillis()): List<Intent> =
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).map { action ->
            Intent(Intent.ACTION_MEDIA_BUTTON)
                .setPackage(packageName)
                .putExtra(
                    Intent.EXTRA_KEY_EVENT,
                    KeyEvent(nowMs, nowMs, action, KeyEvent.KEYCODE_MEDIA_PLAY, 0),
                )
        }

    fun playIn(context: Context, packageName: String) {
        for (intent in playIntents(packageName)) {
            runCatching { context.sendBroadcast(intent) }
                .onFailure { Log.w(TAG, "play broadcast to $packageName failed", it) }
        }
    }
}
