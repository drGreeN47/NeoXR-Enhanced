package com.neoxr.player

/** Display an address, never its credentials, signed query or fragment. */
object PlaybackPath {
    fun address(value:String):String=runCatching {
        val uri=java.net.URI(value)
        val authority=uri.rawAuthority?.substringAfterLast('@')?:return@runCatching value.substringBefore('?').substringBefore('#')
        "${uri.scheme}://$authority${uri.path.orEmpty()}"
    }.getOrElse {
        val scheme=value.substringBefore("://","")
        if(scheme.isEmpty())value else {
            val rest=value.substringAfter("://")
            val authority=rest.substringBefore('/').substringAfterLast('@')
            val path=if(rest.contains('/'))"/"+rest.substringAfter('/')else""
            "$scheme://$authority"+path.substringBefore('?').substringBefore('#')
        }
    }
    fun join(folder:String,name:String)=folder.trimEnd('/')+"/"+name
}
