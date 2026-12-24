package com.neoxr.player

/** Screen-pixel radius, capped for both large menu containers and small controls. */
object CornerRounding {
    const val MAX = 50
    fun radius(value:Int,width:Int,height:Int):Float {
        val maximum=(minOf(width,height).coerceAtLeast(0))/2f
        return minOf(value.coerceIn(0,MAX).toFloat(),maximum)
    }
}
