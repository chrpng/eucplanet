package com.eried.eucplanet.audio

import android.content.Context
import android.util.Log
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Ways to make one music app play without notification access, shared by
 * the Flic "start music" action and play on connect.
 *
 * Moved unchanged from FlicManager so both callers use the same, tested-in-
 * the-field code.
 */
object MusicStarter {

    private const val TAG = "MusicStarter"
    /** How long a media browser gets to connect before the caller tries something else. */
    const val MUSIC_BROWSER_CONNECT_MS = 3000L
    /** How long the browser stays connected after play, so the session can start. */
    private const val MUSIC_BROWSER_HOLD_MS = 10_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Connect to [pkg]'s media browser service and press play on the session
     * it hands back. True when play was pressed, false when the app has no
     * such service, refused the connection or did not answer in time.
     */
    suspend fun playThroughBrowser(context: Context, pkg: String): Boolean {
        val service = context.packageManager.queryIntentServices(
            android.content.Intent("android.media.browse.MediaBrowserService").setPackage(pkg), 0,
        ).firstOrNull()?.serviceInfo
        if (service == null) {
            Log.i(TAG, "start music: $pkg has no media browser service")
            return false
        }
        // The browser calls back on the thread that made it, which needs a looper.
        return kotlinx.coroutines.withContext(Dispatchers.Main) {
            var browser: android.media.browse.MediaBrowser? = null
            val played = kotlinx.coroutines.withTimeoutOrNull(MUSIC_BROWSER_CONNECT_MS) {
                kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { cont ->
                    fun finish(ok: Boolean) { if (cont.isActive) cont.resumeWith(Result.success(ok)) }
                    val callback = object : android.media.browse.MediaBrowser.ConnectionCallback() {
                        override fun onConnected() {
                            finish(runCatching {
                                android.media.session.MediaController(context, browser!!.sessionToken)
                                    .transportControls.play()
                            }.isSuccess)
                        }
                        override fun onConnectionFailed() {
                            Log.i(TAG, "start music: $pkg refused the media browser connection")
                            finish(false)
                        }
                        override fun onConnectionSuspended() = finish(false)
                    }
                    browser = android.media.browse.MediaBrowser(
                        context,
                        android.content.ComponentName(service.packageName, service.name),
                        callback,
                        // Asks for the recent root, the one the system's own
                        // playback resumption uses, which apps answer more often.
                        android.os.Bundle().apply {
                            putBoolean(android.service.media.MediaBrowserService.BrowserRoot.EXTRA_RECENT, true)
                        },
                    )
                    runCatching { browser!!.connect() }.onFailure {
                        Log.i(TAG, "start music: media browser connect threw: ${it.message}")
                        finish(false)
                    }
                }
            } ?: false.also { Log.i(TAG, "start music: $pkg's media browser did not answer") }
            if (played) Log.i(TAG, "start music: play pressed through $pkg's media browser")
            // Let the session start before letting go; disconnecting at once
            // can stop a service that was started only for us.
            val b = browser
            scope.launch(Dispatchers.Main) {
                kotlinx.coroutines.delay(MUSIC_BROWSER_HOLD_MS)
                runCatching { b?.disconnect() }
            }
            played
        }
    }

    /**
     * A media key delivered to one app's own media button receiver, the way
     * a headset press reaches it, instead of to the session Android routes
     * keys to. That session belongs to whichever app played last, often a
     * video app in an error state, and the music app just opened would never
     * hear the key. False when the app has no such receiver.
     */
    fun sendMediaKeyTo(context: Context, pkg: String, keyCode: Int): Boolean {
        val probe = android.content.Intent(android.content.Intent.ACTION_MEDIA_BUTTON).setPackage(pkg)
        val receiver = context.packageManager.queryBroadcastReceivers(probe, 0)
            .firstOrNull()?.activityInfo ?: return false
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            context.sendBroadcast(
                android.content.Intent(android.content.Intent.ACTION_MEDIA_BUTTON)
                    .setClassName(receiver.packageName, receiver.name)
                    .putExtra(android.content.Intent.EXTRA_KEY_EVENT, KeyEvent(action, keyCode))
            )
        }
        return true
    }

    /**
     * Play on connect's order: the media browser first (it starts a closed
     * player), then the player's own button receiver. Runs in the background;
     * the caller's fallback covers a player that answers neither.
     */
    fun startIn(context: Context, pkg: String) {
        scope.launch {
            if (playThroughBrowser(context, pkg)) return@launch
            if (!sendMediaKeyTo(context, pkg, KeyEvent.KEYCODE_MEDIA_PLAY)) {
                Log.i(TAG, "start music: $pkg has no media button receiver either")
            }
        }
    }
}
