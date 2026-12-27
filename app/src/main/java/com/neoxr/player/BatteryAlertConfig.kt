package com.neoxr.player

import org.json.JSONObject

data class BatteryAlertConfig(val enabled:Boolean=true,val threshold:Int=10,val mode:String="both",
    val tone:String="",val duration:Int=60) {
    val sound get()=mode=="sound" || mode=="both"
    val vibrate get()=mode=="vibration" || mode=="both"
    fun json()=JSONObject().put("enabled",enabled).put("threshold",threshold).put("mode",mode)
        .put("tone",tone).put("duration",duration).toString()
    companion object {
        val modes=listOf("notification" to "Notification only","vibration" to "Vibration",
            "sound" to "Alarm sound","both" to "Alarm + vibration")
        fun read(value:String?):BatteryAlertConfig=runCatching {
            val data=JSONObject(value?:"{}")
            BatteryAlertConfig(data.optBoolean("enabled",true),data.optInt("threshold",10).coerceIn(1,100),
                data.optString("mode","both").let{value->if(modes.any{it.first==value})value else "both"},
                data.optString("tone",""),data.optInt("duration",60).coerceIn(5,120))
        }.getOrDefault(BatteryAlertConfig())
    }
}

/** One alert per discharge interval; charging or recovery by 3% rearms it. */
class BatteryAlertGate(var latched:Boolean=false) {
    fun update(percent:Double?,charging:Boolean,config:BatteryAlertConfig):Boolean {
        if(!config.enabled || charging) {latched=false;return false}
        if(percent==null || !percent.isFinite() || percent !in 0.0..100.0)return false
        if(percent>config.threshold+3){latched=false;return false}
        if(percent<=config.threshold && !latched){latched=true;return true}
        return false
    }
}
