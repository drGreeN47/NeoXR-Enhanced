package com.neoxr.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract as D
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** All mutations go through a user-granted document tree, never raw filesystem paths. */
class LocalFileActions(private val context: Context) {
    private val prefs=context.getSharedPreferences("neoxr",0)
    private val resolver=context.contentResolver
    private val authority="com.android.externalstorage.documents"
    private fun volume(item:LibraryItem)=if(item.volume in listOf("","external","external_primary","primary")) "primary" else item.volume
    private fun path(item:LibraryItem)=if(item.isFolder)item.url.trim('/') else item.folder.trim('/')+"/"+item.name
    fun remember(tree:Uri,grantedFlags:Int=Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) {
        require(tree.authority==authority) { "Select a folder under Internal storage or an SD card." }
        resolver.takePersistableUriPermission(tree,grantedFlags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
        prefs.edit().putStringSet("documentTrees",prefs.getStringSet("documentTrees",emptySet()).orEmpty()+tree.toString()).apply()
    }
    fun rememberFile(item:LibraryItem,uri:Uri,grantedFlags:Int) {
        require(uri.authority==authority){"Select the file under Internal storage or the SD card, rather than Recents."}
        val id=D.getDocumentId(uri)
        val selected=info(uri)
        val originalId=Uri.parse(item.url).takeIf{it.authority==authority}?.let{runCatching{D.getDocumentId(it)}.getOrNull()}
        val expected=originalId?:if(item.folder.isNotEmpty())volume(item)+":"+path(item).trim('/')else null
        require(LocalOperationRules.matchesFileGrant(item.name,item.size,expected,selected.getString("name"),selected.optLong("size",-1),id)){"Select the exact file: ${item.name}"}
        resolver.takePersistableUriPermission(uri,grantedFlags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
        if(item.folder.isNotEmpty())prefs.edit().putString("documentFile:${item.volume}:${path(item)}",uri.toString()).apply()
        prefs.edit().putString("documentUri:${item.url}",uri.toString()).apply()
    }
    fun sourceInitial(item:LibraryItem)=D.buildDocumentUri(authority,volume(item)+":"+path(item).trim('/'))
    fun resolve(item:LibraryItem,write:Boolean=true):Uri? {
        if(!item.isFolder) {
            prefs.getString("documentUri:${item.url}",null)?.let{value->
                val uri=Uri.parse(value)
                if(resolver.persistedUriPermissions.any{it.uri==uri && if(write)it.isWritePermission else it.isReadPermission})return uri
            }
            val original=Uri.parse(item.url)
            if(original.scheme=="content" && D.isDocumentUri(context,original) && resolver.persistedUriPermissions.any{it.uri==original && if(write)it.isWritePermission else it.isReadPermission})return original
            if(!write && original.scheme=="content") {
                val uriAccess=context.checkUriPermission(original,android.os.Process.myPid(),android.os.Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==android.content.pm.PackageManager.PERMISSION_GRANTED
                val mediaPermission=if(android.os.Build.VERSION.SDK_INT>=33)android.Manifest.permission.READ_MEDIA_VIDEO else android.Manifest.permission.READ_EXTERNAL_STORAGE
                val mediaAccess=original.authority=="media" && context.checkSelfPermission(mediaPermission)==android.content.pm.PackageManager.PERMISSION_GRANTED
                if(uriAccess || mediaAccess || original.authority==context.packageName+".files")return original
            }
            // An opaque URI must never be guessed as a same-named file in a granted root.
            if(item.folder.isEmpty())return null
        }
        if(item.isFolder || item.folder.isNotEmpty())prefs.getString("documentFile:${item.volume}:${path(item)}",null)?.let{value->
            val uri=Uri.parse(value)
            if(resolver.persistedUriPermissions.any{it.uri==uri && if(write)it.isWritePermission else it.isReadPermission})return uri
        }
        val target=path(item).trim('/')
        for(value in prefs.getStringSet("documentTrees",emptySet()).orEmpty()) {
            val tree=Uri.parse(value)
            if(resolver.persistedUriPermissions.none{it.uri==tree && if(write)it.isWritePermission else it.isReadPermission})continue
            val id=runCatching{D.getTreeDocumentId(tree)}.getOrNull()?:continue
            val rootPath=id.substringAfter(':',"").trim('/')
            if(!id.substringBefore(':').equals(volume(item),true))continue
            if(target!=rootPath && rootPath.isNotEmpty() && !target.startsWith("$rootPath/"))continue
            return D.buildDocumentUriUsingTree(tree,id.substringBefore(':')+":"+target)
        }
        return null
    }
    fun initial(item:LibraryItem)=D.buildDocumentUri(authority,volume(item)+":"+(if(item.isFolder)item.url.trimEnd('/').substringBeforeLast('/',"") else item.folder).trim('/'))
    fun info(uri:Uri):JSONObject {
        return LocalMediaInfo.info(context,uri)
    }
    fun listFolder(folder:LibraryItem,media:List<LibraryItem>):List<LibraryItem> {
        val parent=resolve(folder,false)?:return emptyList()
        return children(parent).mapNotNull{uri->
            val metadata=info(uri);val name=metadata.getString("name")
            val directory=metadata.getString("mime")==D.Document.MIME_TYPE_DIR
            if(directory)LibraryRules.folder(folder.url.trimEnd('/')+"/"+name+"/",folder.volume)
                .copy(modified=metadata.optLong("modified"))
            else if(Smb.isVideo(name)) (media.firstOrNull{it.name==name && it.folder==folder.url && it.volume==folder.volume}
                ?:LibraryItem(uri.toString(),uri.toString(),name,"localVideo",folder.url,volume=folder.volume))
                .copy(size=metadata.optLong("size",-1),modified=metadata.optLong("modified"))
            else null
        }
    }
    fun rename(item:LibraryItem,name:String):Uri {
        require(LocalOperationRules.validName(name)) { "Enter a valid name." }
        return D.renameDocument(resolver,requireNotNull(resolve(item)),name) ?:error("Rename failed")
    }
    private fun children(uri:Uri):List<Uri> {
        val result=mutableListOf<Uri>()
        val query=D.buildChildDocumentsUriUsingTree(uri,D.getDocumentId(uri))
        resolver.query(query,arrayOf(D.Document.COLUMN_DOCUMENT_ID),null,null,null)?.use{c->
            while(c.moveToNext())result.add(D.buildDocumentUriUsingTree(uri,c.getString(0)))
        }
        return result
    }
    private fun copyDocument(source:Uri,target:Uri):Uri {
        val metadata=info(source)
        val name=metadata.getString("name")
        require(LocalOperationRules.validName(name)){"The provider returned an unsupported file name."}
        require(children(target).none{info(it).optString("name")==name}){"A destination item named $name already exists."}
        val created=D.createDocument(resolver,target,metadata.getString("mime"),name)?:error("Cannot create $name")
        try {
            if(metadata.getString("mime")==D.Document.MIME_TYPE_DIR)for(child in children(source))copyDocument(child,created)
            else {
                val bytes=resolver.openInputStream(source)!!.use { input ->resolver.openOutputStream(created,"w")!!.use{output->input.copyTo(output,256*1024)} }
                require(metadata.optLong("size",-1)<0 || bytes==metadata.optLong("size")){"The source changed while copying."}
            }
            return created
        } catch(error:Exception) {
            runCatching { D.deleteDocument(resolver,created) }
            throw error
        }
    }
    private fun snapshot(uri:Uri):Map<String,Pair<Long,Long>> {
        val result=mutableMapOf<String,Pair<Long,Long>>()
        fun read(current:Uri) {
            val metadata=info(current)
            result[D.getDocumentId(current)]=metadata.optLong("size",-1) to metadata.optLong("modified")
            if(metadata.getString("mime")==D.Document.MIME_TYPE_DIR)for(child in children(current))read(child)
        }
        read(uri);return result
    }
    fun transfer(item:LibraryItem,destination:Uri,move:Boolean):Uri {
        val source=requireNotNull(resolve(item,move)){"Folder access is required."}
        val sourceId=runCatching{D.getDocumentId(source).trimEnd('/')}.getOrNull()
        val destinationId=D.getTreeDocumentId(destination).trimEnd('/')
        require(!(sourceId!=null && destination.authority==source.authority && !LocalOperationRules.allowedDestination(sourceId,destinationId))){"Choose a destination outside the source folder."}
        val target=D.buildDocumentUriUsingTree(destination,D.getTreeDocumentId(destination))
        val before=if(move)snapshot(source) else emptyMap()
        val copied=copyDocument(source,target)
        if(move) {
            require(before==snapshot(source)){"Copy completed, but the original changed and was not deleted. Both copies were kept."}
            val deleted=runCatching { D.deleteDocument(resolver,source) }.getOrDefault(false)
            require(deleted){"Copy completed, but the original could not be deleted. Both copies were kept."}
        }
        return copied
    }
    fun delete(item:LibraryItem) { require(D.deleteDocument(resolver,requireNotNull(resolve(item)))){"Delete failed"} }
    fun shareFolder(item:LibraryItem):Uri {
        val source=requireNotNull(resolve(item,false))
        val directory=File(context.cacheDir,"shares").apply{mkdirs()}
        val output=File(directory,"${System.currentTimeMillis()}-${item.name.replace(Regex("[^\\p{L}\\p{N}._-]"),"_")}.zip")
        fun add(zip:ZipOutputStream,uri:Uri,prefix:String) {
            val metadata=info(uri);val name=metadata.getString("name").replace('/', '_').replace('\\','_')
            val entry=prefix+name
            if(metadata.getString("mime")==D.Document.MIME_TYPE_DIR) {
                zip.putNextEntry(ZipEntry("$entry/"));zip.closeEntry()
                for(child in children(uri))add(zip,child,"$entry/")
            }else {
                zip.putNextEntry(ZipEntry(entry));resolver.openInputStream(uri)!!.use{it.copyTo(zip,256*1024)};zip.closeEntry()
            }
        }
        try { ZipOutputStream(output.outputStream().buffered()).use { add(it,source,"") } }
        catch(error:Exception) {output.delete();throw error}
        return androidx.core.content.FileProvider.getUriForFile(context,context.packageName+".files",output)
    }
}
