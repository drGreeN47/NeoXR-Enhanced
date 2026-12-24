package com.neoxr.player

object LibraryRules {
    fun sameFavorite(first:LibraryItem,second:LibraryItem):Boolean =
        if(first.isFolder || second.isFolder)first.isFolder && second.isFolder && first.key==second.key
        else first.key==second.key || first.url.isNotEmpty() && first.url==second.url

    fun favoritesAfterToggle(previous:List<LibraryItem>,item:LibraryItem):List<LibraryItem> =
        if(previous.any{sameFavorite(it,item)})previous.filterNot{sameFavorite(it,item)}else previous+item

    fun historyAfterVisit(previous: List<LibraryItem>, item: LibraryItem): List<LibraryItem> =
        (listOf(item) + previous.filter { it.key != item.key }).take(500)
    fun historyBefore(items: List<LibraryItem>, cutoff: Long) = items.filter { it.time < cutoff }
    fun folder(path: String,volume:String="external_primary") = LibraryItem("local:$volume:$path",path,
        path.trimEnd('/').substringAfterLast('/').ifEmpty { "Local videos" },"localFolder",volume=volume)
    fun localChildren(videos: List<LibraryItem>, path: String,volume:String?=null): List<LibraryItem> {
        val selected=videos.filter{volume==null || volume.isEmpty() || it.volume==volume}
        val directories = selected.filter { it.folder.startsWith(path) && it.folder != path }
            .map { folder(path + it.folder.removePrefix(path).substringBefore('/') + "/",it.volume) }
            .distinctBy { it.key }.sortedBy { it.name.lowercase() }
        return directories + selected.filter { it.folder == path }.sortedBy { it.name.lowercase() }
    }
}
