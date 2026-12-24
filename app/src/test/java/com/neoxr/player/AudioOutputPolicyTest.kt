package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test

class AudioOutputPolicyTest {
    private val speaker=AudioOutputEndpoint(1,2,"phone","Phone")
    private val bluetooth=AudioOutputEndpoint(2,8,"bluetooth","Headphones","AA:BB")
    private val hdmi=AudioOutputEndpoint(3,9,"xr","Glasses","hdmi:0")
    private val usb=AudioOutputEndpoint(4,22,"xr","USB glasses","usb:1")
    private val outputs=listOf(speaker,bluetooth,hdmi,usb)

    @Test fun categoriesSelectTheirOwnOutputsOnly() {
        assertEquals(speaker,AudioOutputPolicy.select(AudioOutputChoice("phone"),outputs))
        assertEquals(bluetooth,AudioOutputPolicy.select(AudioOutputChoice("bluetooth"),outputs))
        assertEquals(hdmi,AudioOutputPolicy.select(AudioOutputChoice("xr"),outputs))
        assertEquals(usb,AudioOutputPolicy.select(usb.choice(),outputs))
    }
    @Test fun specificDeviceReconnectsWithANewRuntimeId() {
        val saved=AudioOutputChoice.decode(bluetooth.choice().encode())
        val reconnected=bluetooth.copy(id=987,name="Renamed headphones")
        assertEquals(reconnected,AudioOutputPolicy.select(saved,listOf(speaker,reconnected)))
    }
    @Test fun missingSpecificDeviceDoesNotSelectAnotherDevice() {
        val different=bluetooth.copy(id=55,address="CC:DD")
        val saved=bluetooth.choice()
        assertNull(AudioOutputPolicy.select(saved,listOf(speaker,different,hdmi)))
        assertEquals(bluetooth,AudioOutputPolicy.select(saved,outputs))
        assertNull(AudioOutputPolicy.select(AudioOutputChoice("xr"),listOf(speaker,bluetooth)))
    }
    @Test fun genericChoiceKeepsTheActiveDeviceWhenAnotherIsConnected() {
        val another=bluetooth.copy(id=9,address="CC:DD")
        assertEquals(bluetooth,AudioOutputPolicy.select(AudioOutputChoice("bluetooth"),listOf(another,bluetooth),bluetooth.id))
        assertEquals(another,AudioOutputPolicy.select(AudioOutputChoice("bluetooth"),listOf(another),bluetooth.id))
    }
    @Test fun unnamedAddressUsesUniqueTypeAndNameButRejectsAmbiguousMatches() {
        val device=usb.copy(address="")
        val choice=device.choice()
        assertEquals(device.copy(id=81),AudioOutputPolicy.select(choice,listOf(device.copy(id=81))))
        assertNull(AudioOutputPolicy.select(choice,listOf(device,device.copy(id=81))))
        assertNull(AudioOutputPolicy.select(choice,listOf(device.copy(name="Other USB device"))))
    }
    @Test fun choiceRoundTripsAndInvalidPreferencesRestoreAutomatic() {
        assertEquals(hdmi.choice(),AudioOutputChoice.decode(hdmi.choice().encode()))
        assertEquals(AudioOutputChoice(),AudioOutputChoice.decode(null))
        assertEquals(AudioOutputChoice(),AudioOutputChoice.decode("invalid-json"))
        assertEquals(AudioOutputChoice(),AudioOutputChoice.decode("{\"group\":\"invalid\"}"))
        assertFalse(bluetooth.choice().encode().contains("\"id\""))
    }
    @Test fun automaticRestoresAndroidRoutingEvenWithAnActiveDevice() {
        assertNull(AudioOutputPolicy.select(AudioOutputChoice(),outputs,bluetooth.id))
        assertNull(AudioOutputPolicy.select(AudioOutputChoice("bluetooth"),emptyList()))
    }
}
