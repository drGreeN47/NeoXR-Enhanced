package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.pow

class PaletteContrastTest {
    private fun luminance(hex:String):Double {
        val rgb=hex.removePrefix("#").chunked(2).map { it.toInt(16)/255.0 }
            .map { if(it<=0.04045) it/12.92 else ((it+0.055)/1.055).pow(2.4) }
        return rgb[0]*0.2126+rgb[1]*0.7152+rgb[2]*0.0722
    }
    @Test fun allFortyDayAndNightSchemesHaveReadableTextAndAccentOnEveryMainSurface() {
        val file=listOf(File("src/main/res/values/theme-palettes.xml"),
            File("app/src/main/res/values/theme-palettes.xml")).first{it.exists()}
        val document=DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val styles=document.getElementsByTagName("style")
        assertEquals(40,styles.length)
        for(i in 0 until styles.length) {
            val items=styles.item(i).childNodes
            val colors=mutableMapOf<String,String>()
            for(j in 0 until items.length) {
                val node=items.item(j)
                node.attributes?.getNamedItem("name")?.nodeValue?.let { colors[it]=node.textContent.trim() }
            }
            for(foreground in listOf("xrOnSurface","xrOnSurfaceVariant","xrPrimary"))
                for(background in listOf("xrBackdrop","xrSurface","xrSurfaceContainer","xrSurfaceHigh")) {
                    fun adjusted(hex:String,saturation:Int):String {
                        val color=hex.removePrefix("#").toLong(16).toInt() or 0xFF000000.toInt()
                        return "#"+"%06x".format(SaturationColors.scale(color,saturation) and 0xFFFFFF)
                    }
                    for(saturation in 0..100) {
                        val light=luminance(adjusted(colors.getValue(foreground),saturation))
                        val dark=luminance(adjusted(colors.getValue(background),saturation))
                        val contrast=(maxOf(light,dark)+0.05)/(minOf(light,dark)+0.05)
                        assertTrue("Palette $i at $saturation%: $foreground/$background contrast $contrast",contrast>=4.5)
                    }
                }
        }
    }
}
