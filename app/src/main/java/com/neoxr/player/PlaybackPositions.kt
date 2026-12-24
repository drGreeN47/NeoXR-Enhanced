package com.neoxr.player

import android.content.Context
import org.json.JSONArray

object PlaybackPositions {
    @Synchronized fun open(context:Context):PlaybackPositionStore {
        val prefs=context.getSharedPreferences("playback_positions",0)
        val store=PlaybackPositionStore({prefs.getString(it,null)},{key,value->
            prefs.edit().apply{if(value==null)remove(key)else putString(key,value)}.apply()
        })
        if(!prefs.getBoolean("legacyMigrated",false)) {
            runCatching {
                val old=JSONArray(context.getSharedPreferences("neoxr",0).getString("resume","[]"))
                for(index in 0 until old.length()) {
                    val entry=old.getJSONObject(index);val url=entry.optString("u");val pos=entry.optLong("p")
                    if(url.isNotEmpty() && pos>0 && store.get(url)==null)store.save(url,pos)
                }
            }
            prefs.edit().putBoolean("legacyMigrated",true).apply()
        }
        return store
    }
}
