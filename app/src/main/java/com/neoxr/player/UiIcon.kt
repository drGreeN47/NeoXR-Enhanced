package com.neoxr.player

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.View
import kotlin.math.*

/** Monochrome symbols keep a consistent size in phone, SBS and glasses layouts. */
class UiIcon(context: Context, private val kind: String, var filled: Boolean = false) : View(context) {
    var tintOverride:Int?=null
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.save()
        val size = min(width, height) * if (kind == "sbs" || kind == "gear") 0.36f else 0.48f
        canvas.translate((width - size) / 2, (height - size) / 2)
        canvas.scale(size / 24, size / 24)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintOverride ?: context.uiColor(if (filled) R.color.primary else R.color.on_surface)
            strokeWidth = 1.8f; style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        fun line(x: Float, y: Float, xx: Float, yy: Float) = canvas.drawLine(x,y,xx,yy,p)
        when (kind) {
            "arrow" -> {line(2f,12f,22f,12f);line(2f,12f,10f,4f);line(2f,12f,10f,20f)}
            "add" -> {line(3f,12f,21f,12f);line(12f,3f,12f,21f)}
            "network" -> {
                canvas.drawRect(8f,2f,16f,8f,p);line(12f,8f,12f,12f);line(5f,12f,19f,12f)
                for(x in listOf(5f,19f)){line(x,12f,x,16f);canvas.drawRect(x-4,16f,x+4,22f,p)}
            }
            "battery" -> {canvas.drawRoundRect(1f,6f,21f,18f,2f,2f,p);line(23f,10f,23f,14f);line(5f,10f,5f,14f)}
            "history" -> {canvas.drawArc(RectF(3f,3f,21f,21f),190f,315f,false,p);line(3f,10f,1f,5f);line(3f,10f,8f,8f);line(12f,7f,12f,12f);line(12f,12f,16f,14f)}
            "download" -> {line(12f,2f,12f,16f);line(6f,10f,12f,16f);line(18f,10f,12f,16f);line(3f,21f,21f,21f)}
            "speaker" -> {
                canvas.drawPath(Path().apply{moveTo(2f,8f);lineTo(7f,8f);lineTo(13f,3f);lineTo(13f,21f);lineTo(7f,16f);lineTo(2f,16f);close()},p)
                canvas.drawArc(RectF(11f,5f,22f,19f),-60f,120f,false,p)
            }
            "cc","help","about" -> {
                if(kind=="cc")canvas.drawRoundRect(1f,5f,23f,19f,3f,3f,p)else canvas.drawCircle(12f,12f,10f,p)
                p.textSize=if(kind=="cc")10f else 15f;p.style=Paint.Style.FILL;p.textAlign=Paint.Align.CENTER
                canvas.drawText(when(kind){"cc"->"CC";"help"->"?";else->"i"},12f,if(kind=="cc")16f else 17f,p)
            }
            "palette" -> {canvas.drawCircle(12f,12f,10f,p);for(x in listOf(7f,12f,17f))canvas.drawCircle(x,if(x==12f)6f else 10f,1f,p);canvas.drawCircle(11f,17f,2f,p)}
            "star" -> {
                val path = Path()
                for (i in 0..9) {
                    val a = Math.PI * i / 5 - Math.PI / 2
                    val r = if (i % 2 == 0) 10 else 4.5
                    val x = 12 + cos(a).toFloat() * r.toFloat()
                    val y = 12 + sin(a).toFloat() * r.toFloat()
                    if (i == 0) path.moveTo(x,y) else path.lineTo(x,y)
                }
                path.close(); if (filled) p.style = Paint.Style.FILL
                canvas.drawPath(path,p)
            }
            "folder" -> {
                val path = Path().apply { moveTo(2f,19f); lineTo(2f,6f); lineTo(9f,6f)
                    lineTo(11f,8f); lineTo(21f,8f); lineTo(21f,11f)
                    moveTo(2f,19f); lineTo(6f,11f); lineTo(23f,11f); lineTo(19f,19f); close() }
                canvas.drawPath(path,p)
            }
            "back" -> {
                canvas.drawPath(Path().apply { moveTo(4f,7f); lineTo(15f,7f)
                    cubicTo(24f,7f,24f,19f,15f,19f); lineTo(10f,19f)
                    moveTo(9f,2f); lineTo(4f,7f); lineTo(9f,12f) },p)
            }
            "sbs" -> { canvas.drawRoundRect(2f,5f,22f,19f,2f,2f,p); line(12f,5f,12f,19f) }
            "gear" -> {
                canvas.drawCircle(12f,12f,6.6f,p); canvas.drawCircle(12f,12f,2.4f,p)
                for(i in 0..7) { val a=i*Math.PI/4
                    line(12+cos(a).toFloat()*7,12+sin(a).toFloat()*7,
                        12+cos(a).toFloat()*10,12+sin(a).toFloat()*10) }
            }
            "edit" -> { canvas.drawPath(Path().apply { moveTo(4f,20f); lineTo(5f,15f)
                lineTo(17f,3f); lineTo(21f,7f); lineTo(9f,19f); close() },p); line(15f,5f,19f,9f) }
            "grid" -> for (x in listOf(3f,14f)) for(y in listOf(3f,14f)) canvas.drawRect(x,y,x+7,y+7,p)
            "sort" -> { line(5f,4f,5f,20f);line(2f,17f,5f,20f);line(8f,17f,5f,20f);line(12f,5f,22f,5f);line(12f,11f,19f,11f);line(12f,17f,16f,17f) }
            "list" -> for (y in listOf(5f,12f,19f)) { canvas.drawRect(2f,y-2,6f,y+2,p); line(10f,y,22f,y) }
            "minus" -> line(6f,12f,18f,12f)
            "video" -> { canvas.drawRoundRect(1f,4f,23f,20f,2f,2f,p)
                p.style=Paint.Style.FILL; canvas.drawPath(Path().apply { moveTo(10f,8f); lineTo(17f,12f); lineTo(10f,16f); close() },p) }
            else -> { line(6f,6f,18f,18f); line(18f,6f,6f,18f) }
        }
        canvas.restore()
    }
}

class SettingsGearDrawable(private val color:Int,private val size:Int):Drawable() {
    override fun getIntrinsicWidth()=size
    override fun getIntrinsicHeight()=size
    override fun setAlpha(alpha:Int){}
    override fun setColorFilter(filter:ColorFilter?){}
    @Suppress("DEPRECATION") override fun getOpacity()=PixelFormat.TRANSLUCENT
    override fun draw(canvas:Canvas) {
        canvas.save();canvas.translate(bounds.left.toFloat(),bounds.top.toFloat())
        canvas.scale(bounds.width()/24f,bounds.height()/24f)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color=this@SettingsGearDrawable.color;style=Paint.Style.STROKE;strokeWidth=1.8f;strokeCap=Paint.Cap.ROUND
        }
        canvas.drawCircle(12f,12f,6.6f,paint);canvas.drawCircle(12f,12f,2.4f,paint)
        for(i in 0..7) {
            val angle=i*Math.PI/4
            canvas.drawLine(12+cos(angle).toFloat()*7,12+sin(angle).toFloat()*7,
                12+cos(angle).toFloat()*10,12+sin(angle).toFloat()*10,paint)
        }
        canvas.restore()
    }
}

class SeekTenDrawable(private val forward: Boolean, private val color: Int, private val size: Int) : Drawable() {
    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Suppress("DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun draw(canvas: Canvas) {
        canvas.save(); canvas.translate(bounds.left.toFloat(),bounds.top.toFloat())
        canvas.scale(bounds.width()/24f,bounds.height()/24f)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=this@SeekTenDrawable.color; strokeWidth=2f; style=Paint.Style.STROKE; strokeCap=Paint.Cap.ROUND }
        if (!forward) { canvas.translate(24f,0f); canvas.scale(-1f,1f) }
        // Extend the top tangent to the shared tip. Only the icon is mirrored.
        val tipX = 15f
        val top = 4.5f
        paint.strokeJoin = Paint.Join.ROUND
        canvas.drawPath(Path().apply {
            moveTo(tipX, top)
            lineTo(12f, top)
            arcTo(RectF(3f, top, 21f, top + 18f), -90f, 305f)
            moveTo(tipX - 3.5f, top - 3f)
            lineTo(tipX, top)
            lineTo(tipX - 3.5f, top + 3f)
        }, paint)
        if (!forward) { canvas.scale(-1f,1f); canvas.translate(-24f,0f) }
        paint.style=Paint.Style.FILL; paint.textAlign=Paint.Align.CENTER; paint.textSize=10f; paint.typeface=Typeface.DEFAULT_BOLD
        canvas.drawText("10",12f,16f,paint); canvas.restore()
    }
}
