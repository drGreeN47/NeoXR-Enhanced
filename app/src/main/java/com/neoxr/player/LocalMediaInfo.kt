package com.neoxr.player

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import org.json.JSONObject
import java.io.File

/** Reads provider metadata without assuming that every local video came from MediaStore. */
object LocalMediaInfo {
    fun info(context:Context,uri:Uri):JSONObject {
        if(uri.scheme=="file") {
            val file=File(requireNotNull(uri.path))
            require(file.isFile && file.canRead()){"File is unavailable"}
            return JSONObject().put("name",file.name).put("mime","video/*").put("size",file.length())
                .put("modified",file.lastModified()).put("diskPath",file.absolutePath)
        }
        context.contentResolver.query(uri,null,null,null,null)?.use{cursor->
            require(cursor.moveToFirst()){"Object no longer exists"}
            fun value(vararg names:String):String? {
                for(name in names){val column=cursor.getColumnIndex(name);if(column>=0 && !cursor.isNull(column))return cursor.getString(column)}
                return null
            }
            return JSONObject().put("name",value("_display_name")?:uri.lastPathSegment?:"Video")
                .put("mime",value("mime_type")?:context.contentResolver.getType(uri)?:"application/octet-stream")
                .put("size",value("_size")?.toLongOrNull()?:-1L)
                .put("modified",value("last_modified")?.toLongOrNull()?:((value("date_modified")?.toLongOrNull()?:0)*1000))
                .put("diskPath",value("_data")?:"").put("folder",value("relative_path")?:"")
                .put("volume",value("volume_name")?:"")
        }
        error("Cannot read object")
    }
    fun enrich(context:Context,item:LibraryItem):LibraryItem {
        if(!LocalVideoRules.isLocalFile(item))return item
        val uri=Uri.parse(item.url)
        val metadata=runCatching{info(context,uri)}.getOrElse{return item.copy(kind="localVideo")}
        val media=if(Build.VERSION.SDK_INT>=29 && uri.scheme=="content")runCatching{
            MediaStore.getMediaUri(context,uri)?.takeIf{it!=uri}?.let{info(context,it)}
        }.getOrNull()else null
        var disk=media?.optString("diskPath")?.takeIf{it.isNotBlank()}?:metadata.optString("diskPath")
        var folder=media?.optString("folder")?.takeIf{it.isNotBlank()}?:metadata.optString("folder").ifBlank{item.folder}
        var volume=media?.optString("volume")?.takeIf{it.isNotBlank()}?:metadata.optString("volume").ifBlank{item.volume}
        val document=runCatching{DocumentsContract.getDocumentId(uri)}.getOrNull()
        if(uri.authority=="com.android.externalstorage.documents" && document!=null) {
            volume=document.substringBefore(':').let{if(it=="primary")"external_primary"else it}
            folder=document.substringAfter(':').substringBeforeLast('/',"")
        }else if(document?.startsWith("raw:")==true)disk=document.removePrefix("raw:")
        if(disk.startsWith("/storage/emulated/0/") || disk.startsWith("/sdcard/")) {
            volume="external_primary"
            folder=disk.removePrefix("/storage/emulated/0/").removePrefix("/sdcard/").substringBeforeLast('/',"")
        }else if(disk.startsWith("/storage/")) {
            val relative=disk.removePrefix("/storage/")
            volume=relative.substringBefore('/');folder=relative.substringAfter('/',"").substringBeforeLast('/',"")
        }
        if(folder.isNotBlank())folder=folder.trim('/')+"/"
        val created=if(disk.isNotBlank())runCatching{
            java.nio.file.Files.readAttributes(java.nio.file.Paths.get(disk),java.nio.file.attribute.BasicFileAttributes::class.java).creationTime().toMillis()
        }.getOrDefault(item.created)else item.created
        return item.copy(kind="localVideo",name=metadata.optString("name").ifBlank{item.name},
            size=metadata.optLong("size",-1).takeIf{it>=0}?:item.size,modified=metadata.optLong("modified",0).takeIf{it>0}?:item.modified,
            folder=folder,volume=volume,created=created)
    }
}
