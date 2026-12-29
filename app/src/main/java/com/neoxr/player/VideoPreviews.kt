package com.neoxr.player

import android.graphics.Bitmap
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.content.Context
import android.net.Uri
import android.widget.ImageView
import android.util.LruCache
import java.util.concurrent.Executors

/** Small, bounded thumbnail jobs; cached frames are shared between grid/list modes. */
object VideoPreviews {
    private val pool = java.util.concurrent.ThreadPoolExecutor(2, 2, 0,
        java.util.concurrent.TimeUnit.MILLISECONDS, java.util.concurrent.ArrayBlockingQueue<Runnable>(64),
        java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy())
    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private fun frame(retriever: MediaMetadataRetriever): Bitmap? {
        if (android.os.Build.VERSION.SDK_INT >= 27)
            return retriever.getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 180)
        val original = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
        val ratio = minOf(320f / original.width, 180f / original.height, 1f)
        val scaled = Bitmap.createScaledBitmap(original, maxOf(1,(original.width*ratio).toInt()),
            maxOf(1,(original.height*ratio).toInt()),true)
        if (scaled !== original) original.recycle()
        return scaled
    }
    @Volatile private var generation=0L
    private fun directory(context:Context)=java.io.File(context.cacheDir,"video-thumbs")
    fun bytes(context:Context)=directory(context).listFiles()?.sumOf{it.length()}?:0L
    @Synchronized fun clear(context:Context) {
        generation++
        cache.evictAll()
        directory(context).listFiles()?.forEach{it.delete()}
    }
    private fun cacheFile(context:Context,url:String):java.io.File {
        val key=java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        return java.io.File(directory(context),android.util.Base64.encodeToString(key,11)+".jpg")
    }
    @Synchronized private fun save(context:Context,file:java.io.File,bitmap:Bitmap,version:Long) {
        if(version!=generation)return
        val dir=directory(context)
        dir.mkdirs()
        val tmp=java.io.File.createTempFile("frame",".tmp",dir)
        try {
            if(tmp.outputStream().use{bitmap.compress(Bitmap.CompressFormat.JPEG,86,it)})tmp.renameTo(file)
        }finally{tmp.delete()}
        val files=dir.listFiles()?:return
        var total=files.sumOf{it.length()}
        if(total>64L*1024*1024)for(old in files.sortedBy{it.lastModified()}) {
            val size=old.length()
            if(old.delete())total-=size
            if(total<=60L*1024*1024)break
        }
    }
    fun load(context: Context, url: String, view: ImageView) {
        view.tag = url
        val enabled=context.getSharedPreferences("neoxr",0).getBoolean("cachePreviews",true)
        val version=generation
        if(enabled)cache.get(url)?.let { view.setImageBitmap(it); return }
        pool.execute {
            if(version!=generation)return@execute
            val file=cacheFile(context,url)
            val disk=if(enabled && file.isFile && System.currentTimeMillis()-file.lastModified()<7L*86400000)
                android.graphics.BitmapFactory.decodeFile(file.path) else null
            val frame = disk ?: runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    if (Smb.isSmb(url)) {
                        Smb.withRandomAccess(url) { file, length ->
                            retriever.setDataSource(object : MediaDataSource() {
                                @Synchronized override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                                    if (position >= length) return -1
                                    file.seek(position)
                                    return file.read(buffer, offset, minOf(size.toLong(), length - position).toInt())
                                }
                                override fun getSize() = length
                                override fun close() {}
                            })
                            frame(retriever)
                        }
                    } else {
                        retriever.setDataSource(context, Uri.parse(url))
                        frame(retriever)
                    }
                } finally { retriever.release() }
            }.getOrNull()
            if (frame != null) {
                if(enabled && generation==version) {
                    synchronized(this){if(generation==version)cache.put(url,frame)}
                    if(disk==null)runCatching{save(context,file,frame,version)}
                }
                view.post { if (view.tag == url) view.setImageBitmap(frame) }
            }
        }
    }
}
