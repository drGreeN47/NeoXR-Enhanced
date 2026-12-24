package com.neoxr.player

/** Display-only timeline marker. Buffering itself uses ExoPlayer defaults. */
object BufferedProgress {
    fun progress(position:Long,buffered:Long,duration:Long):Int {
        if(duration<=0)return 0
        return (maxOf(0L,position,buffered).coerceAtMost(duration)/1000).toInt()
    }
}
