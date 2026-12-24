package com.neoxr.player

import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject

/** Shared library records. Removing a favorite or history item never deletes media. */
data class LibraryItem(val key: String, val url: String, val name: String,
    val kind: String, val folder: String = "", val time: Long = 0, val launch: String = "",
    val size: Long = -1, val created: Long = 0, val modified: Long = 0, val volume: String = "external_primary") {
    val isFolder get() = kind.endsWith("Folder") || kind == "localBucket"
    fun json() = JSONObject().put("key", key).put("url", url).put("name", name)
        .put("kind", kind).put("folder", folder).put("time", time).put("launch", launch)
        .put("size",size).put("created",created).put("modified",modified).put("volume",volume)
    companion object {
        fun from(o: JSONObject) = LibraryItem(o.getString("key"), o.getString("url"),
            o.optString("name"), o.optString("kind"), o.optString("folder"),
            o.optLong("time"), o.optString("launch"),o.optLong("size",-1),o.optLong("created"),
            o.optLong("modified"),o.optString("volume","external_primary"))
    }
}

class LibraryStore(context: Context) {
    private val contextForIntent = context.applicationContext
    private val prefs = context.getSharedPreferences("neoxr", Context.MODE_PRIVATE)
    fun list(key: String): List<LibraryItem> = runCatching {
        val a = JSONArray(prefs.getString(key, "[]"))
        List(a.length()) { LibraryItem.from(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())
    fun write(key: String, items: List<LibraryItem>) = prefs.edit()
        .putString(key, JSONArray(items.map { it.json() }).toString()).apply()
    fun contains(item: LibraryItem) = list(if (item.isFolder) "folder_favorites" else "video_favorites")
        .any { LibraryRules.sameFavorite(it,item) }
    fun toggle(item: LibraryItem) {
        val key = if (item.isFolder) "folder_favorites" else "video_favorites"
        val old = list(key)
        write(key, LibraryRules.favoritesAfterToggle(old,item))
    }
    fun alias(key: String, fallback: String) = prefs.getString("alias:$key", null) ?: fallback
    fun rename(key: String, name: String) = prefs.edit().apply {
        if (name.isBlank()) remove("alias:$key") else putString("alias:$key", name.trim())
    }.apply()
    fun migrate() {
        if (prefs.getBoolean("library_v2", false)) return
        val names = runCatching { JSONObject(prefs.getString("favorite_local_names", "{}")!!) }
            .getOrDefault(JSONObject())
        val local = prefs.getStringSet("favorite_local", emptySet()).orEmpty().map {
            LibraryItem("bucket:$it", it, names.optString(it, "Local folder"), "localBucket")
        }
        val network = prefs.getStringSet("favorite_smb", emptySet()).orEmpty().map {
            LibraryItem(it, it, Smb.display(it), "smbFolder")
        }
        write("folder_favorites", (list("folder_favorites") + local + network).distinctBy { it.key })
        prefs.edit().putBoolean("library_v2", true).apply()
    }
    fun playbackItem(intent: Intent, title: String, url: String):LibraryItem {
        // Keep only playback inputs, not arbitrary external Intent extras.
        val safe = Intent(contextForIntent, PlayerActivity::class.java)
        safe.action = intent.action
        safe.data = intent.data
        for (extra in listOf("stream", "videoUrl", "json", "displayTitle", "fileQueue", "browserFolder", "browserKind", "browserVolume")) {
            intent.getStringExtra(extra)?.let { safe.putExtra(extra,it) }
        }
        if (intent.action == Intent.ACTION_SEND) {
            safe.action = Intent.ACTION_VIEW
            safe.data = android.net.Uri.parse(url)
        }
        return LibraryItem(intent.getStringExtra("videoUrl") ?: url, url, title,
            intent.getStringExtra("browserKind") ?: if (Smb.isSmb(url)) "smbVideo" else "video",
            folder = intent.getStringExtra("browserFolder") ?: "", time = System.currentTimeMillis(),
            launch = safe.toUri(0),volume = intent.getStringExtra("browserVolume") ?: "external_primary")
    }
    fun record(intent:Intent,title:String,url:String) {
        write("history", LibraryRules.historyAfterVisit(list("history"),playbackItem(intent,title,url)))
    }
    fun clearHistorySince(cutoff: Long) = write("history", LibraryRules.historyBefore(list("history"),cutoff))
}
