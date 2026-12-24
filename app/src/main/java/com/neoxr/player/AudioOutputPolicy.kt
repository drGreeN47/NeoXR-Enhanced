package com.neoxr.player

import org.json.JSONObject

data class AudioOutputChoice(val group:String="auto",val type:Int=0,val address:String="",val name:String="") {
    fun encode():String=JSONObject().put("group",group).put("type",type).put("address",address).put("name",name).toString()
    companion object {
        fun decode(value:String?):AudioOutputChoice=runCatching {
            val data=JSONObject(value?:return AudioOutputChoice())
            val group=data.optString("group","auto")
            if(group !in listOf("auto","phone","bluetooth","xr"))return AudioOutputChoice()
            AudioOutputChoice(group,data.optInt("type"),data.optString("address"),data.optString("name"))
        }.getOrDefault(AudioOutputChoice())
    }
}
data class AudioOutputEndpoint(val id:Int,val type:Int,val group:String,val name:String,val address:String="",val transport:String="") {
    fun choice()=AudioOutputChoice(group,type,address,name)
}

object AudioOutputPolicy {
    fun select(choice:AudioOutputChoice,outputs:List<AudioOutputEndpoint>,currentId:Int?=null):AudioOutputEndpoint? {
        if(choice.group=="auto")return null
        val candidates=outputs.filter{it.group==choice.group}
        if(choice.group=="phone")return candidates.firstOrNull()
        if(choice.type==0)return candidates.firstOrNull{it.id==currentId}?:candidates.firstOrNull()
        val typed=candidates.filter{it.type==choice.type}
        if(choice.address.isNotEmpty())return typed.firstOrNull{it.address==choice.address}
        // A runtime AudioDeviceInfo.id is deliberately never persisted.
        return typed.filter{it.name==choice.name}.singleOrNull()
    }
}
