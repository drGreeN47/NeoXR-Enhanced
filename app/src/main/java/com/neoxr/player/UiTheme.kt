package com.neoxr.player
import android.app.Activity
import android.content.Context
import android.util.TypedValue
object UiTheme {
 val names = listOf("Violet","Azure","Ocean","Teal","Mint","Forest","Olive","Sand","Amber","Copper","Terracotta","Rose","Raspberry","Plum","Indigo","Slate","Graphite","Steel","Lavender","Ice")
 private val styles = intArrayOf(R.style.Theme_NeoXR_Palette0,R.style.Theme_NeoXR_Palette1,R.style.Theme_NeoXR_Palette2,R.style.Theme_NeoXR_Palette3,R.style.Theme_NeoXR_Palette4,R.style.Theme_NeoXR_Palette5,R.style.Theme_NeoXR_Palette6,R.style.Theme_NeoXR_Palette7,R.style.Theme_NeoXR_Palette8,R.style.Theme_NeoXR_Palette9,R.style.Theme_NeoXR_Palette10,R.style.Theme_NeoXR_Palette11,R.style.Theme_NeoXR_Palette12,R.style.Theme_NeoXR_Palette13,R.style.Theme_NeoXR_Palette14,R.style.Theme_NeoXR_Palette15,R.style.Theme_NeoXR_Palette16,R.style.Theme_NeoXR_Palette17,R.style.Theme_NeoXR_Palette18,R.style.Theme_NeoXR_Palette19)
 private val dayStyles = intArrayOf(R.style.Theme_NeoXR_DayPalette0,R.style.Theme_NeoXR_DayPalette1,R.style.Theme_NeoXR_DayPalette2,R.style.Theme_NeoXR_DayPalette3,R.style.Theme_NeoXR_DayPalette4,R.style.Theme_NeoXR_DayPalette5,R.style.Theme_NeoXR_DayPalette6,R.style.Theme_NeoXR_DayPalette7,R.style.Theme_NeoXR_DayPalette8,R.style.Theme_NeoXR_DayPalette9,R.style.Theme_NeoXR_DayPalette10,R.style.Theme_NeoXR_DayPalette11,R.style.Theme_NeoXR_DayPalette12,R.style.Theme_NeoXR_DayPalette13,R.style.Theme_NeoXR_DayPalette14,R.style.Theme_NeoXR_DayPalette15,R.style.Theme_NeoXR_DayPalette16,R.style.Theme_NeoXR_DayPalette17,R.style.Theme_NeoXR_DayPalette18,R.style.Theme_NeoXR_DayPalette19)
 fun signature(context: Context): Int {
     val prefs=context.getSharedPreferences("neoxr",0)
     return prefs.getInt("palette",0).coerceIn(0,styles.lastIndex) + (if(prefs.getBoolean("dayMode",false)) styles.size else 0) + prefs.getInt("saturation",100).coerceIn(0,100)*100
 }
 fun apply(activity: Activity) {
     val selected=signature(activity)%100
     activity.setTheme(if(selected>=styles.size) dayStyles[selected-styles.size] else styles[selected])
 }
 val attributes = mapOf(R.color.backdrop to R.attr.xrBackdrop,
R.color.surface to R.attr.xrSurface,
R.color.surface_container to R.attr.xrSurfaceContainer,
R.color.surface_high to R.attr.xrSurfaceHigh,
R.color.surface_stroke to R.attr.xrSurfaceStroke,
R.color.on_surface to R.attr.xrOnSurface,
R.color.surface_variant to R.attr.xrSurfaceVariant,
R.color.on_surface_variant to R.attr.xrOnSurfaceVariant,
R.color.outline to R.attr.xrOutline,
R.color.beam_start to R.attr.xrBeamStart,
R.color.beam_end to R.attr.xrBeamEnd,
R.color.primary to R.attr.xrPrimary,
R.color.on_primary to R.attr.xrOnPrimary,
R.color.primary_container to R.attr.xrPrimaryContainer,
R.color.on_primary_container to R.attr.xrOnPrimaryContainer,
R.color.secondary_container to R.attr.xrSecondaryContainer,
R.color.on_secondary_container to R.attr.xrOnSecondaryContainer)
}
fun Context.uiColor(id: Int): Int {
 val attribute = UiTheme.attributes[id] ?: return getColor(id)
 val value = TypedValue()
 return SaturationColors.scale(if (theme.resolveAttribute(attribute,value,true)) value.data else getColor(id),
     getSharedPreferences("neoxr",0).getInt("saturation",100))
}
