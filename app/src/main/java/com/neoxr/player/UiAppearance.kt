package com.neoxr.player

import android.content.Context
import android.graphics.drawable.*
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.content.res.ColorStateList
import android.util.TypedValue

object UiAppearance {
    private val listeners=java.util.WeakHashMap<View,View.OnLayoutChangeListener>()
    private fun update(view:View,colors:Map<Int,Int> = palette(view.context)) {
        if(view.background==null)return
        val prefs=view.context.getSharedPreferences("neoxr",0)
        val stored=prefs.getInt("cornerRadius",8)
        val setting=stored.coerceIn(0,CornerRounding.MAX)
        if(stored!=setting)prefs.edit().putInt("cornerRadius",setting).apply()
        val radius=CornerRounding.radius(setting,view.width,view.height)
        view.background?.mutate()?.let{style(it,radius,colors)}
        view.invalidateOutline()
        if(!listeners.containsKey(view)) {
            val listener=View.OnLayoutChangeListener { changed,_,_,_,_,_,_,_,_ -> update(changed) }
            listeners[view]=listener
            view.addOnLayoutChangeListener(listener)
        }
    }
    private fun palette(context:Context):Map<Int,Int> {
        val value=TypedValue()
        return UiTheme.attributes.values.mapNotNull { attribute ->
            if(context.theme.resolveAttribute(attribute,value,true)) value.data to
                SaturationColors.scale(value.data,context.getSharedPreferences("neoxr",0).getInt("saturation",100)) else null
        }.toMap()
    }
    private fun style(drawable:Drawable?,radius:Float,colors:Map<Int,Int>) {
        when(drawable) {
            is ColorDrawable -> colors[drawable.color]?.let{drawable.color=it}
            is GradientDrawable -> {
                if(drawable.shape==GradientDrawable.RECTANGLE)drawable.cornerRadius=radius
                drawable.color?.defaultColor?.let{color->colors[color]?.let{drawable.setColor(it)}}
                if(android.os.Build.VERSION.SDK_INT>=29)drawable.colors?.let{values->drawable.colors=values.map{colors[it]?:it}.toIntArray()}
            }
            is LayerDrawable -> for(index in 0 until drawable.numberOfLayers)style(drawable.getDrawable(index),radius,colors)
            is StateListDrawable -> style(drawable.current,radius,colors)
            is InsetDrawable -> style(drawable.drawable,radius,colors)
            is ClipDrawable -> style(drawable.drawable,radius,colors)
            is com.google.android.material.shape.MaterialShapeDrawable -> {
                drawable.shapeAppearanceModel=drawable.shapeAppearanceModel.toBuilder().setAllCornerSizes(radius).build()
                drawable.fillColor?.defaultColor?.let{colors[it]?.let{color->drawable.fillColor=ColorStateList.valueOf(color)}}
            }
        }
    }
    fun apply(view:View) {
        val colors=palette(view.context)
        fun visit(child:View) {
            update(child,colors)
            if(child is TextView)colors[child.currentTextColor]?.let{child.setTextColor(it)}
            if(child is android.widget.ProgressBar) {
                style(child.progressDrawable,2f*child.resources.displayMetrics.density,colors)
                if(android.os.Build.VERSION.SDK_INT<29) {
                    child.progressTintList=ColorStateList.valueOf(child.context.uiColor(R.color.primary))
                    child.progressBackgroundTintList=ColorStateList.valueOf(child.context.uiColor(R.color.surface_stroke))
                }
            }
            if(child is android.widget.AbsSeekBar)child.thumb?.setTint(child.context.uiColor(R.color.primary))
            if(child is ViewGroup)for(index in 0 until child.childCount)visit(child.getChildAt(index))
        }
        visit(view)
    }
    fun background(view:View,id:Int) {
        if(id in listOf(R.drawable.bg_input,R.drawable.bg_tile,R.drawable.bg_thumb)) {
            view.background=GradientDrawable().apply{
                shape=GradientDrawable.RECTANGLE
                setColor(view.context.uiColor(if(id==R.drawable.bg_tile)R.color.surface_high else R.color.surface_container))
                if(id!=R.drawable.bg_thumb)setStroke(view.resources.displayMetrics.density.toInt().coerceAtLeast(1),view.context.uiColor(R.color.surface_stroke))
            }
        }else view.setBackgroundResource(id)
        update(view)
    }
}
fun View.setUiBackground(id:Int)=UiAppearance.background(this,id)
