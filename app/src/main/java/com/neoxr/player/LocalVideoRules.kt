package com.neoxr.player

object LocalVideoRules {
    fun isLocalFile(item:LibraryItem):Boolean = !item.isFolder && item.url.substringBefore(':').lowercase() in listOf("content","file")
}
