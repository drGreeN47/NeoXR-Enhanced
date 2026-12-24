package com.neoxr.player

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SubtitleSettingsTest {
    @Test fun largerDefaultAndSizeRangeAreApplied() {
        assertEquals(40,SubtitleSettings().size)
        assertEquals(16,SubtitleSettings.read(JSONObject().put("subSize",0)).size)
        assertEquals(120,SubtitleSettings.read(JSONObject().put("subSize",500)).size)
    }
    @Test fun legacyAutomaticTwentySixDoesNotMaskGlobalSettings() {
        val global=SubtitleSettings(size=64)
        assertEquals(global,SubtitleSettings.forFile(global,JSONObject().put("subSize",26),1))
        assertEquals(global,SubtitleSettings.forFile(global,JSONObject().put("subSize",26).put("subtitleOverride",true),1))
    }
    @Test fun explicitCurrentRevisionOverrideRemainsFileSpecific() {
        val global=SubtitleSettings()
        val custom=SubtitleSettings(size=72,bold=true,background=true,bottom=20)
        val saved=custom.json().put("subtitleOverride",true).put("subtitleRevision",3)
        assertEquals(custom,SubtitleSettings.forFile(global,saved,3))
        assertEquals(global,SubtitleSettings.forFile(global,JSONObject(),3))
    }
    @Test fun globalChangeSupersedesEarlierFileOverride() {
        val global=SubtitleSettings(size=80,color=0xFFFFE44D.toInt())
        val saved=SubtitleSettings(size=26).json().put("subtitleOverride",true).put("subtitleRevision",3)
        assertEquals(global,SubtitleSettings.forFile(global,saved,4))
    }
    @Test fun deliberateLegacyCcChangesSurviveUpgradeUntilGlobalEdit() {
        val saved=JSONObject().put("subSize",60).put("subBold",true)
        assertTrue(SubtitleSettings.hasOverride(saved,1))
        assertEquals(60,SubtitleSettings.forFile(SubtitleSettings(),saved,1).size)
        assertEquals(SubtitleSettings(),SubtitleSettings.forFile(SubtitleSettings(),saved,2))
    }
    @Test fun allTextSettingsRoundTripWithoutLosingBackgroundOrStereo() {
        val style=SubtitleSettings(96,0xFF6FE7FF.toInt(),true,-10,true,true)
        assertEquals(style,SubtitleSettings.read(JSONObject(style.json().toString())))
    }
    @Test fun unsupportedColorAndOutOfBoundsPositionUseSafeValues() {
        assertEquals(-20,SubtitleSettings.read(JSONObject().put("subBottom",-500)).bottom)
        assertEquals(100,SubtitleSettings.read(JSONObject().put("subBottom",500)).bottom)
        assertEquals(SubtitleSettings().color,SubtitleSettings.read(JSONObject().put("subColor",0)).color)
    }
}
