package com.neoxr.player

import android.content.Context
import android.content.Intent
import org.json.JSONArray
import java.util.UUID

/** Keep large folder listings out of the activity's Binder transaction. */
object FileQueue {
    fun attach(context: Context, intent: Intent, urls: List<String>): Intent {
        val token = UUID.randomUUID().toString()
        context.getSharedPreferences("file_queue", Context.MODE_PRIVATE).edit()
            .clear().putString("token", token)
            .putString("urls", JSONArray(urls).toString()).apply()
        return intent.putExtra("fileQueue", token)
    }

    fun read(context: Context, intent: Intent): List<String> {
        val token = intent.getStringExtra("fileQueue") ?: return emptyList()
        val prefs = context.getSharedPreferences("file_queue", Context.MODE_PRIVATE)
        if (prefs.getString("token", null) != token) return emptyList()
        return runCatching {
            val array = JSONArray(prefs.getString("urls", "[]"))
            List(array.length()) { array.getString(it) }
        }.getOrDefault(emptyList())
    }
}
