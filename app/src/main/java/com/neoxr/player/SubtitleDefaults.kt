package com.neoxr.player

import android.content.Context
import org.json.JSONObject

object SubtitleDefaults {
    private fun prefs(context:Context)=context.getSharedPreferences("neoxr",0)
    fun load(context:Context):SubtitleSettings=runCatching {
        SubtitleSettings.read(JSONObject(prefs(context).getString("subtitleDefaults","{}")?:"{}"))
    }.getOrDefault(SubtitleSettings())
    fun revision(context:Context)=prefs(context).getInt("subtitleDefaultsRevision",1)
    fun save(context:Context,settings:SubtitleSettings) {
        prefs(context).edit().putString("subtitleDefaults",settings.json().toString())
            .putInt("subtitleDefaultsRevision",revision(context)+1).apply()
    }
}
