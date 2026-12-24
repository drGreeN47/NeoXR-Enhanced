package com.neoxr.player

import org.json.JSONObject

data class SubtitleSettings(val size:Int=40,val color:Int=0xFFFFFFFF.toInt(),val bold:Boolean=false,
    val bottom:Int=8,val stereo:Boolean=false,val background:Boolean=false) {
    fun json()=JSONObject().put("subSize",size).put("subColor",color).put("subBold",bold)
        .put("subBottom",bottom).put("subStereo",stereo).put("subBackground",background)
    companion object {
        val colors=listOf("White" to 0xFFFFFFFF.toInt(),"Yellow" to 0xFFFFE44D.toInt(),
            "Cyan" to 0xFF6FE7FF.toInt(),"Green" to 0xFF8CFF8C.toInt())
        fun read(data:JSONObject,defaults:SubtitleSettings=SubtitleSettings())=SubtitleSettings(
            data.optInt("subSize",defaults.size).coerceIn(16,120),
            data.optInt("subColor",defaults.color).let{value->if(colors.any{it.second==value})value else defaults.color},
            data.optBoolean("subBold",defaults.bold),data.optInt("subBottom",defaults.bottom).coerceIn(-20,100),
            data.optBoolean("subStereo",defaults.stereo),data.optBoolean("subBackground",defaults.background))
        fun hasOverride(file:JSONObject,revision:Int):Boolean {
            if(file.has("subtitleOverride"))return file.optBoolean("subtitleOverride",false) && file.optInt("subtitleRevision",-1)==revision
            // Preserve deliberate legacy CC changes, but not the old automatic 26 sp default.
            val legacy=SubtitleSettings(size=26)
            return revision==1 && read(file,legacy)!=legacy
        }
        fun forFile(defaults:SubtitleSettings,file:JSONObject,revision:Int):SubtitleSettings =
            if(hasOverride(file,revision))read(file,defaults)else defaults
    }
}
