package com.neoxr.player

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

object AudioOutputs {
    const val PREF="audioOutput"
    fun preferences(context:Context)=context.getSharedPreferences("neoxr",Context.MODE_PRIVATE)
    fun choice(context:Context)=AudioOutputChoice.decode(preferences(context).getString(PREF,null))
    fun save(context:Context,choice:AudioOutputChoice) { preferences(context).edit().putString(PREF,choice.encode()).apply() }
    fun groupName(group:String)=when(group) {
        "phone"->"Phone speaker"
        "bluetooth"->"Bluetooth"
        "xr"->"HDMI / XR glasses"
        else->"Automatic (Android)"
    }
    fun title(choice:AudioOutputChoice)=groupName(choice.group)+if(choice.type!=0 && choice.name.isNotBlank())" — "+choice.name else ""
    fun devices(context:Context):List<AudioDeviceInfo> = runCatching {
        (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
    }.getOrDefault(emptyList())
    fun endpoints(devices:List<AudioDeviceInfo>):List<AudioOutputEndpoint> = devices.mapNotNull { device->
        val group=when(device.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE->"phone"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,AudioDeviceInfo.TYPE_BLE_BROADCAST,AudioDeviceInfo.TYPE_HEARING_AID->"bluetooth"
            AudioDeviceInfo.TYPE_HDMI,AudioDeviceInfo.TYPE_HDMI_ARC,AudioDeviceInfo.TYPE_HDMI_EARC,
            AudioDeviceInfo.TYPE_USB_DEVICE,AudioDeviceInfo.TYPE_USB_ACCESSORY,AudioDeviceInfo.TYPE_USB_HEADSET->"xr"
            else->return@mapNotNull null
        }
        val transport=when(device.type) {
            AudioDeviceInfo.TYPE_USB_DEVICE,AudioDeviceInfo.TYPE_USB_ACCESSORY,AudioDeviceInfo.TYPE_USB_HEADSET->"USB audio"
            AudioDeviceInfo.TYPE_HDMI,AudioDeviceInfo.TYPE_HDMI_ARC,AudioDeviceInfo.TYPE_HDMI_EARC->"HDMI / DisplayPort"
            else->groupName(group)
        }
        val name=runCatching{device.productName.toString()}.getOrDefault(transport).ifBlank{transport}
        val address=if(android.os.Build.VERSION.SDK_INT>=28)runCatching{device.address}.getOrDefault("")else""
        AudioOutputEndpoint(device.id,device.type,group,name,address,transport)
    }.sortedWith(compareBy<AudioOutputEndpoint>{if(it.type==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)0 else 1}
        .thenBy{it.name.lowercase(java.util.Locale.ROOT)}.thenBy{it.address}.thenBy{it.id})
    fun description(choice:AudioOutputChoice,selected:AudioOutputEndpoint?):String=when {
        choice.group=="auto"->"Requested output: Automatic (Android)"
        selected==null->"${title(choice)} unavailable. Using Android default; selection kept."
        else->"Requested output: ${groupName(choice.group)} — ${selected.name}"
    }
}

/** Observes available output devices and our preference, without changing global/call audio modes. */
class AudioOutputMonitor(context:Context,private val changed:()->Unit) {
    private val manager=context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val prefs=AudioOutputs.preferences(context)
    private val handler=Handler(Looper.getMainLooper())
    private var running=false
    private val callback=object:AudioDeviceCallback() {
        override fun onAudioDevicesAdded(devices:Array<out AudioDeviceInfo>) { if(running)changed() }
        override fun onAudioDevicesRemoved(devices:Array<out AudioDeviceInfo>) { if(running)changed() }
    }
    private val listener=SharedPreferences.OnSharedPreferenceChangeListener { _,key->if(running && key==AudioOutputs.PREF)changed() }
    fun start() {
        if(running)return
        running=true
        manager.registerAudioDeviceCallback(callback,handler)
        prefs.registerOnSharedPreferenceChangeListener(listener)
        changed()
    }
    fun stop() {
        if(!running)return
        running=false
        manager.unregisterAudioDeviceCallback(callback)
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }
}
