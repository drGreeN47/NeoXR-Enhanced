package com.neoxr.player

import kotlin.math.pow
import kotlin.math.roundToInt

/** Stronger chroma around neutral gray at constant linear-light luminance. */
object SaturationColors {
    private val linear=DoubleArray(256) { value->
        val s=value/255.0
        if(s<=0.04045)s/12.92 else ((s+0.055)/1.055).pow(2.4)
    }
    fun scale(color:Int,percent:Int):Int {
        val r=(color ushr 16)and 255;val g=(color ushr 8)and 255;val b=color and 255
        if(r==g && g==b)return color
        val channels=doubleArrayOf(linear[r],linear[g],linear[b])
        val gray=channels[0]*0.2126+channels[1]*0.7152+channels[2]*0.0722
        // Up to 3x the palette's chroma, stopping at the RGB gamut boundary without
        // clipping individual channels or changing the relative luminance/contrast.
        var maximum=3.0
        for(channel in channels) {
            val delta=channel-gray
            if(delta>0.0)maximum=minOf(maximum,(1.0-gray)/delta)
            else if(delta<0.0)maximum=minOf(maximum,-gray/delta)
        }
        val factor=maximum*percent.coerceIn(0,100)/100.0
        fun channel(value:Int):Int {
            val v=(gray+(linear[value]-gray)*factor).coerceIn(0.0,1.0)
            val s=if(v<=0.0031308)12.92*v else 1.055*v.pow(1.0/2.4)-0.055
            return (s*255).roundToInt().coerceIn(0,255)
        }
        return (color and -0x1000000) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }
}
