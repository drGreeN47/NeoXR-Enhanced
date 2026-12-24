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
    fun load(context: Context, url: String, view: ImageView) {
        view.tag = url
        cache.get(url)?.let { view.setImageBitmap(it); return }
        pool.execute {
            val frame = runCatching {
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
                cache.put(url, frame)
                view.post { if (view.tag == url) view.setImageBitmap(frame) }
            }
        }
    }
}
