package com.neoxr.player

import java.io.*
import org.junit.Assert.*
import org.junit.Test

class DownloadTransferTest {
    @Test fun copiesCompleteFileInBoundedChunks() {
        val bytes=ByteArray(2*1024*1024+57){(it*31).toByte()}
        val source=ByteArrayInputStream(bytes);val output=ByteArrayOutputStream()
        var maximum=0;var finalProgress=0L
        val count=DownloadTransfer.copy(bytes.size.toLong(),{b,o,n->maximum=maxOf(maximum,n);source.read(b,o,n)},output,progress={done,_->finalProgress=done})
        assertArrayEquals(bytes,output.toByteArray());assertEquals(bytes.size.toLong(),count)
        assertEquals(count,finalProgress);assertTrue(maximum<=256*1024)
    }
    @Test fun rejectsTruncatedSourceInsteadOfReportingSuccess() {
        val source=ByteArrayInputStream(byteArrayOf(1,2,3))
        assertThrows(EOFException::class.java) {
            DownloadTransfer.copy(20,{b,o,n->source.read(b,o,n)},ByteArrayOutputStream())
        }
    }
    @Test fun cancellationStopsBeforeTheWholeFileIsWritten() {
        val source=ByteArrayInputStream(ByteArray(1024*1024));val output=ByteArrayOutputStream()
        var cancel=false
        assertThrows(InterruptedIOException::class.java) {
            DownloadTransfer.copy(1024*1024,{b,o,n->source.read(b,o,n)},output,{cancel}){done,_->if(done>0)cancel=true}
        }
        assertTrue(output.size() in 1 until 1024*1024)
    }
    @Test fun writeFailureIsNotReportedAsACompletedCopy() {
        val output=object:OutputStream(){override fun write(value:Int){throw IOException("Storage full")}}
        assertThrows(IOException::class.java) {
            DownloadTransfer.copy(3,{b,_,_->b[0]=1;1},output)
        }
    }
    @Test fun unknownAndEmptyLengthsAreHandled() {
        val source=ByteArrayInputStream(byteArrayOf(1,2,3));val output=ByteArrayOutputStream()
        assertEquals(3L,DownloadTransfer.copy(-1,{b,o,n->source.read(b,o,n)},output))
        assertEquals(0L,DownloadTransfer.copy(0,{_,_,_->error("Empty source must not be read")},ByteArrayOutputStream()))
    }
    @Test fun progressUsesLongValuesForLargeVrMovies() {
        val length=3L*1024*1024*1024
        val sink=object:OutputStream(){override fun write(value:Int){};override fun write(b:ByteArray,o:Int,n:Int){}}
        var progress=0L
        val copied=DownloadTransfer.copy(length,{_,_,n->n},sink,progress={done,_->progress=done})
        assertEquals(length,copied);assertEquals(length,progress)
    }
}
