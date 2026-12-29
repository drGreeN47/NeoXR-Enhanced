package com.neoxr.player

import org.json.JSONObject
import java.security.MessageDigest

data class PlaybackPosition(val position:Long,val duration:Long=0,val completed:Boolean=false) {
    val canResume get()=!completed && position>=1000 && (duration<=0 || position<duration)
}
class PlaybackPositionStore(private val read:(String)->String?,private val write:(String,String?)->Unit) {
    // Keep the existing lowercase hex preference keys without formatting 32 strings per history item.
    private val digest by lazy { MessageDigest.getInstance("SHA-256") }
    @Synchronized private fun key(identity:String):String {
        val hex="0123456789abcdef"
        val bytes=digest.digest(identity.toByteArray())
        return buildString(bytes.size*2) {
            for(b in bytes) {
                val n=b.toInt() and 255
                append(hex[n ushr 4]);append(hex[n and 15])
            }
        }
    }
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
