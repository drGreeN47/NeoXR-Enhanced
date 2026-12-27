package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test

class BatteryAlertGateTest {
    private val config=BatteryAlertConfig()
    @Test fun defaultsUseTenPercentAndSoundWithVibration() {
        assertTrue(config.enabled);assertEquals(10,config.threshold)
        assertTrue(config.sound);assertTrue(config.vibrate);assertEquals(60,config.duration)
    }
    @Test fun firesAtThresholdOrWhenStartingBelowIt() {
        assertFalse(BatteryAlertGate().update(10.1,false,config))
        assertTrue(BatteryAlertGate().update(10.0,false,config))
        assertTrue(BatteryAlertGate().update(7.0,false,config))
        assertTrue(BatteryAlertGate().update(0.0,false,config))
    }
    @Test fun repeatedSamplesDoNotRepeatTheAlarm() {
        val gate=BatteryAlertGate()
        assertTrue(gate.update(10.0,false,config))
        for(level in listOf(10.0,9.0,8.0,11.0,12.0))assertFalse(gate.update(level,false,config))
    }
    @Test fun chargingSuppressesAndRearmsTheWarning() {
        val gate=BatteryAlertGate()
        assertTrue(gate.update(10.0,false,config))
        assertFalse(gate.update(9.0,true,config))
        assertTrue(gate.update(9.0,false,config))
    }
    @Test fun recoveryAboveHysteresisRearms() {
        val gate=BatteryAlertGate()
        assertTrue(gate.update(10.0,false,config))
        assertFalse(gate.update(13.0,false,config));assertTrue(gate.latched)
        assertFalse(gate.update(14.0,false,config));assertFalse(gate.latched)
        assertTrue(gate.update(10.0,false,config))
    }
    @Test fun disabledAndUnknownBatteryLevelsDoNotFire() {
        for(level in listOf(null,Double.NaN,-1.0,101.0))assertFalse(BatteryAlertGate().update(level,false,config))
        val gate=BatteryAlertGate(true)
        assertFalse(gate.update(1.0,false,config.copy(enabled=false)));assertFalse(gate.latched)
    }
    @Test fun customSettingsRoundTripAndBoundsAreSafe() {
        val custom=BatteryAlertConfig(true,35,"vibration","content://alarm/123",90)
        assertEquals(custom,BatteryAlertConfig.read(custom.json()))
        assertTrue(BatteryAlertGate().update(35.0,false,custom))
        assertFalse(BatteryAlertGate().update(35.1,false,custom))
        assertEquals(1,BatteryAlertConfig.read("{\"threshold\":-5}").threshold)
        assertEquals(100,BatteryAlertConfig.read("{\"threshold\":500}").threshold)
        assertEquals(5,BatteryAlertConfig.read("{\"duration\":0}").duration)
        assertEquals(120,BatteryAlertConfig.read("{\"duration\":999}").duration)
        assertEquals(config,BatteryAlertConfig.read("invalid-json"))
    }
    @Test fun alertTypesHaveIndependentSoundAndVibration() {
        val notification=config.copy(mode="notification");assertFalse(notification.sound);assertFalse(notification.vibrate)
        val vibration=config.copy(mode="vibration");assertFalse(vibration.sound);assertTrue(vibration.vibrate)
        val sound=config.copy(mode="sound");assertTrue(sound.sound);assertFalse(sound.vibrate)
        assertEquals("both",BatteryAlertConfig.read("{\"mode\":\"invalid\"}").mode)
    }
}
