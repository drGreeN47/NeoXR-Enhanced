package com.neoxr.player

import java.io.EOFException
import java.io.InterruptedIOException
import java.io.OutputStream

/** Bounded-memory, exact-length copy; callers own source/destination cleanup. */
object DownloadTransfer {
    fun copy(length:Long,read:(ByteArray,Int,Int)->Int,output:OutputStream,
        cancelled:()->Boolean={false},progress:(Long,Long)->Unit={_,_->}):Long {
        val buffer=ByteArray(256*1024)
        var copied=0L
        progress(0,length)
        while(length<0 || copied<length) {
            if(cancelled() || Thread.currentThread().isInterrupted)throw InterruptedIOException("Download cancelled")
            val wanted=if(length<0)buffer.size else minOf(buffer.size.toLong(),length-copied).toInt()
            val count=read(buffer,0,wanted)
            if(count<0) { if(length>=0)throw EOFException("Source ended before the complete file was received");break }
            if(count==0)throw java.io.IOException("Source returned no data")
            require(count<=wanted){"Invalid source read length"}
            output.write(buffer,0,count);copied+=count;progress(copied,length)
        }
        if(cancelled())throw InterruptedIOException("Download cancelled")
        output.flush()
        return copied
    }
}
