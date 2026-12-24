package com.neoxr.player

import org.json.JSONObject

/** One independent record per file; callers supply private app storage. */
class VideoSettingsStore(
    private val read: (String) -> String?,
    private val write: (String, String?) -> Unit
) {
    private fun record(key: String) = runCatching {
        JSONObject(read(key) ?: "{}")
    }.getOrDefault(JSONObject())

    fun isEnabled(key: String) = record(key).optBoolean("enabled", true)

    fun load(key: String): JSONObject? = record(key).let {
        if (it.optBoolean("enabled", true)) it.optJSONObject("settings") else null
    }

    fun save(key: String, settings: JSONObject) {
        if (isEnabled(key)) write(key, JSONObject().put("enabled", true)
            .put("settings", settings).toString())
    }

    fun setEnabled(key: String, enabled: Boolean) {
        write(key, JSONObject().put("enabled", enabled).toString())
    }

    fun reset(key: String) = write(key, null)
}
