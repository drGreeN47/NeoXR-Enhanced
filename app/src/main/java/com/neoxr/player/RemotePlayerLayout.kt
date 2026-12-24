package com.neoxr.player

import kotlin.math.min

/** Shared geometry keeps the phone's persistent transport below the gyro/readout. */
data class RemotePlayerLayout(val centerX:Float,val centerY:Float,val half:Float,
    val readoutY:Float,val transportTop:Float,val hintY:Float,val secondHintY:Float?,val transportHeight:Float) {
    companion object {
        fun calculate(width:Float,height:Float,density:Float,safeTop:Float=0f):RemotePlayerLayout {
            val portrait=height>width
            val hint=safeTop+(if(portrait)96 else 60)*density
            val second=if(portrait)hint+16*density else null
            val top=(second?:hint)+16*density
            val buttonHeight=52*density
            val lastCenter=height-20*density-buttonHeight-38*density
            val available=(lastCenter-top).coerceAtLeast(0f)
            val half=min(min(width,height)*.24f,available/2)
            val low=top+half
            val high=(lastCenter-half).coerceAtLeast(low)
            val center=(height*(if(portrait)0.27f else 0.44f)).coerceIn(low,high)
            val readout=center+half+26*density
            return RemotePlayerLayout(width/2,center,half,readout,readout+12*density,hint,second,buttonHeight)
        }
    }
}
