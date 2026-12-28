package com.neoxr.player

import android.graphics.*
import android.graphics.drawable.Drawable

/** Small monochrome battery for the black phone-only idle screen. */
class BatteryIconDrawable(private val percent:Float?):Drawable() {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.WHITE}
    override fun draw(canvas:Canvas) {
        canvas.save()
        canvas.translate(bounds.left.toFloat(),bounds.top.toFloat())
        canvas.scale(bounds.width()/24f,bounds.height()/24f)
        paint.style=Paint.Style.STROKE;paint.strokeWidth=1.5f
        canvas.drawRoundRect(2f,6f,20f,18f,1.5f,1.5f,paint)
        paint.style=Paint.Style.FILL
        canvas.drawRect(20f,9f,22f,15f,paint)
        percent?.takeIf{it.isFinite() && it>0}?.let {
            canvas.drawRect(4f,8f,4f+14f*(it/100f).coerceIn(0f,1f),16f,paint)
        }
        canvas.restore()
    }
    override fun setAlpha(alpha:Int){paint.alpha=alpha;invalidateSelf()}
    override fun setColorFilter(filter:ColorFilter?){paint.colorFilter=filter;invalidateSelf()}
    @Suppress("DEPRECATION") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
