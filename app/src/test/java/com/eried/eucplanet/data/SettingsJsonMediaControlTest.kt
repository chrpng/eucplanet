package com.eried.eucplanet.data

import com.eried.eucplanet.data.model.AppSettings
import com.eried.eucplanet.data.model.MediaControlSettings
import com.eried.eucplanet.data.store.SettingsJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsJsonMediaControlTest {

    @Test
    fun requireExternalOutputSurvivesRoundTrip() {
        val settings = AppSettings().copy(
            mediaControl = AppSettings().mediaControl.copy(requireExternalOutput = true)
        )
        val roundTripped =
            SettingsJson.fromJson(JSONObject(SettingsJson.toJson(settings).toString()))
        assertTrue(roundTripped.mediaControl.requireExternalOutput)
    }

    @Test
    fun requireExternalOutputDefaultsTrueOnEmptyJson() {
        // New installs default to headphones/Bluetooth-only resume.
        val roundTripped = SettingsJson.fromJson(JSONObject("{}"))
        assertTrue(roundTripped.mediaControl.requireExternalOutput)
    }

    @Test
    fun playOnConnectDefaultsOffWithSpotify() {
        val s = SettingsJson.fromJson(JSONObject("{}")).mediaControl
        assertEquals(false, s.playOnConnect)
        assertEquals(MediaControlSettings.SPOTIFY_PACKAGE, s.playTargetPackage)
    }

    @Test
    fun playOnConnectAndLastPlayerSurviveRoundTrip() {
        val settings = AppSettings().copy(
            mediaControl = AppSettings().mediaControl.copy(
                playOnConnect = true, playTargetPackage = MediaControlSettings.LAST_PLAYER)
        )
        val s = SettingsJson.fromJson(JSONObject(SettingsJson.toJson(settings).toString())).mediaControl
        assertTrue(s.playOnConnect)
        assertEquals(MediaControlSettings.LAST_PLAYER, s.playTargetPackage)
    }

    @Test
    fun aMalformedPlayerIsResetToTheDefault() {
        val j = JSONObject("""{"mediaControl":{"playTargetPackage":"not a package; rm -rf"}}""")
        assertEquals(MediaControlSettings.SPOTIFY_PACKAGE,
            SettingsJson.fromJson(j).mediaControl.playTargetPackage)
        val ok = JSONObject("""{"mediaControl":{"playTargetPackage":"com.example.player"}}""")
        assertEquals("com.example.player", SettingsJson.fromJson(ok).mediaControl.playTargetPackage)
    }

    @Test
    fun requireExternalOutputFalseSurvivesRoundTrip() {
        // A rider who turned it off keeps it off, despite the true default.
        val settings = AppSettings().copy(
            mediaControl = AppSettings().mediaControl.copy(requireExternalOutput = false)
        )
        val roundTripped =
            SettingsJson.fromJson(JSONObject(SettingsJson.toJson(settings).toString()))
        assertEquals(false, roundTripped.mediaControl.requireExternalOutput)
    }
}
