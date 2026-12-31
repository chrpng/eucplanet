package com.eried.eucplanet.data

import com.eried.eucplanet.data.model.AppSettings
import com.eried.eucplanet.data.model.WakeOnPowerSettings
import com.eried.eucplanet.data.repository.sanitized
import com.eried.eucplanet.data.store.SettingsJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsJsonWakeOnPowerTest {

    private fun roundTrip(s: AppSettings) =
        SettingsJson.fromJson(JSONObject(SettingsJson.toJson(s).toString()))

    @Test fun offByDefault() {
        val w = SettingsJson.fromJson(JSONObject("{}")).wakeOnPower
        assertFalse(w.enabled)
        assertEquals("", w.address)
        assertEquals(-1, w.associationId)
    }

    @Test fun aPairingSurvivesRoundTrip() {
        val w = roundTrip(AppSettings(wakeOnPower = WakeOnPowerSettings(true, "02:00:00:12:34:56", 7))).wakeOnPower
        assertTrue(w.enabled)
        assertEquals("02:00:00:12:34:56", w.address)
        assertEquals(7, w.associationId)
    }

    @Test fun aLowerCaseAddressIsNormalisedOnRead() {
        val j = JSONObject("""{"wakeOnPower":{"enabled":true,"address":"02:00:00:ab:cd:ef","associationId":3}}""")
        assertEquals("02:00:00:AB:CD:EF", SettingsJson.fromJson(j).sanitized().wakeOnPower.address)
    }

    @Test fun enabledWithoutAValidWheelIsSwitchedOffOnRead() {
        val j = JSONObject("""{"wakeOnPower":{"enabled":true,"address":"not a mac","associationId":3}}""")
        val w = SettingsJson.fromJson(j).sanitized().wakeOnPower
        assertFalse(w.enabled)
        assertEquals("", w.address)
        assertEquals(-1, w.associationId)
    }
}
