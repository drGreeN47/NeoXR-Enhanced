package com.neoxr.player

import org.json.JSONObject
import java.security.MessageDigest

data class PlaybackPosition(val position:Long,val duration:Long=0,val completed:Boolean=false) {
    val canResume get()=!completed && position>=1000 && (duration<=0 || position<duration)
}
class PlaybackPositionStore(private val read:(String)->String?,private val write:(String,String?)->Unit) {
    private fun key(identity:String)=MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).joinToString(""){"%02x".format(it)}
    fun get(identity:String):PlaybackPosition?=runCatching {
        val data=JSONObject(read(key(identity))?:return null)
        PlaybackPosition(data.optLong("position"),data.optLong("duration"),data.optBoolean("completed"))
    }.getOrNull()
    fun save(identity:String,position:Long,duration:Long=0,completed:Boolean=false) {
        val ended=completed || duration>0 && position>=duration
        write(key(identity),JSONObject().put("position",if(ended)0 else position.coerceAtLeast(0))
            .put("duration",duration.coerceAtLeast(0)).put("completed",ended).put("updated",System.currentTimeMillis()).toString())
    }
    fun copy(from:String,to:String) {
        val data=read(key(from))?:return
        val existing=read(key(to))
        val sourceTime=runCatching{JSONObject(data).optLong("updated")}.getOrDefault(0)
        val targetTime=existing?.let{runCatching{JSONObject(it).optLong("updated")}.getOrDefault(0)}?:-1
        if(targetTime<=sourceTime)write(key(to),data)
    }
    fun forget(identity:String)=write(key(identity),null)
}
