package com.neoxr.player

object BrowserSorting {
    val names=listOf("Name","Size","Date created","Last viewed")
    fun orderName(method:Int,descending:Boolean):String=when(method) {
        0 -> if(descending)"Z → A"else"A → Z"
        1 -> if(descending)"Largest → Smallest"else"Smallest → Largest"
        else -> if(descending)"Newest → Oldest"else"Oldest → Newest"
    }
    fun lastViewed(item:LibraryItem,history:List<LibraryItem>):Long = history.filter { entry ->
        entry.url==item.url || (item.isFolder && if(item.kind=="smbFolder")
            entry.url.startsWith(item.url.trimEnd('/')+"/") else
            entry.volume==item.volume && entry.folder.startsWith(item.url))
    }.maxOfOrNull{it.time}?:0L

    fun sort(items:List<LibraryItem>,method:Int,descending:Boolean,history:List<LibraryItem>):List<LibraryItem> {
        val dates=history.groupBy{it.url}.mapValues{it.value.maxOf{entry->entry.time}}
        val values=items.associate{it.key to when(method){1->it.size;2->it.created;3->if(it.isFolder)lastViewed(it,history)else dates[it.url]?:0L;else->0L}}
        fun value(item:LibraryItem)=values[item.key]?:0L
        return items.sortedWith { a,b ->
            if(a.isFolder!=b.isFolder) return@sortedWith if(a.isFolder)-1 else 1
            val order=if(method==0) a.name.compareTo(b.name,true) else {
                val av=value(a);val bv=value(b)
                if((if(method==1)av<0 else av<=0) && (if(method==1)bv>=0 else bv>0))return@sortedWith 1
                if((if(method==1)bv<0 else bv<=0) && (if(method==1)av>=0 else av>0))return@sortedWith -1
                av.compareTo(bv)
            }
            val directed=if(descending)-order else order
            if(directed!=0)directed else a.name.compareTo(b.name,true)
        }
    }
}
