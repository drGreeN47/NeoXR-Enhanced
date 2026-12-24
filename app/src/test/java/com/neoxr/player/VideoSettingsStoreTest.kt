package com.neoxr.player

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VideoSettingsStoreTest {
    private val disk = mutableMapOf<String, String>()
    private fun store() = VideoSettingsStore({ disk[it] }, { key, value ->
        if (value == null) disk.remove(key) else disk[key] = value
    })

    @Test fun filesKeepIndependentSettingsAcrossReopens() {
        store().save("first", JSONObject().put("single", true).put("angle", 180)
            .put("tracks", "serialized-selection").put("gamma", 0.8))
        store().save("second", JSONObject().put("single", false).put("angle", 0))
        val reopened = store()
        assertTrue(reopened.load("first")!!.getBoolean("single"))
        assertEquals(180, reopened.load("first")!!.getInt("angle"))
        assertEquals(0.8, reopened.load("first")!!.getDouble("gamma"), 0.001)
        assertEquals("serialized-selection", reopened.load("first")!!.getString("tracks"))
        assertFalse(reopened.load("second")!!.getBoolean("single"))
        assertNull(reopened.load("new-file"))
    }

    @Test fun disablingRememberingClearsPriorSettingsAndIgnoresLaterChanges() {
        val settings = store()
        settings.save("first", JSONObject().put("single", true))
        settings.setEnabled("first", false)
        store().save("first", JSONObject().put("single", false))
        assertFalse(store().isEnabled("first"))
        assertNull(store().load("first"))
        settings.setEnabled("first", true)
        settings.save("first", JSONObject().put("zoom", 150))
        assertEquals(150, store().load("first")!!.getInt("zoom"))
    }

    @Test fun resettingOneFileRestoresDefaultPolicyWithoutTouchingOtherFiles() {
        val settings = store()
        settings.setEnabled("first", false)
        settings.save("second", JSONObject().put("single", true))
        settings.reset("first")
        assertTrue(store().isEnabled("first"))
        assertNull(store().load("first"))
        assertTrue(store().load("second")!!.getBoolean("single"))
        disk["corrupted"] = "invalid-json"
        assertNull(store().load("corrupted"))
    }
}
