package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class StereoMathTest {
    @Test fun depthScalesDisparityWithoutMovingItsZeroPlane() {
        // A matched point is at .6 in the left eye and .4 in the right.
        for (scale in listOf(.5f,1f,1.5f)) {
            val left=.5f+.1f*scale
            val right=.5f-.1f*scale
            assertEquals(.6f,StereoMath.sourceX(left,-.2f,scale),.00001f)
            assertEquals(.4f,StereoMath.sourceX(right,.2f,scale),.00001f)
            assertEquals(.5f,(left+right)/2,.00001f)
        }
        assertEquals(.37f,StereoMath.sourceX(.37f,0f,1.5f),0f)
    }
    @Test fun neutralDepthIsIdentityEverywhere() {
        for (x in listOf(0f,.2f,.8f,1f)) for (d in listOf(-.04f,0f,.04f))
            assertEquals(x,StereoMath.sourceX(x,d,1f),0f)
    }
    @Test fun fullSbsAndFullOuHaveIdenticalEyeProportions() {
        assertEquals(16f/9,StereoMath.eyeAspect(3840,1080,"sbs",true),.00001f)
        assertEquals(16f/9,StereoMath.eyeAspect(1920,2160,"tb",true),.00001f)
        assertEquals(0f,StereoMath.eyeAspect(1920,1080,"sbs",false),0f)
        assertEquals(0f,StereoMath.eyeAspect(1920,1080,"tb",false),0f)
        assertEquals(16f/9,StereoMath.eyeAspect(1920,1080,"off",true),.00001f)
    }
    @Test fun experimentalAndLegacySettingsCoexistAndResetTogether() {
        val disk=mutableMapOf<String,String>()
        fun open()=VideoSettingsStore({disk[it]},{key,value->if(value==null)disk.remove(key)else disk[key]=value})
        open().save("movie",JSONObject().put("depth",12).put("experimentalStereo",true)
            .put("stereoConvergence",.012).put("stereoDepth",1.25).put("fullStereo",true))
        open().save("other",JSONObject().put("depth",-4))
        val saved=open().load("movie")!!
        assertEquals(12,saved.getInt("depth"))
        assertEquals(1.25,saved.getDouble("stereoDepth"),0.0)
        assertEquals(.012,saved.getDouble("stereoConvergence"),0.0)
        assertTrue(saved.getBoolean("experimentalStereo"))
        assertTrue(saved.getBoolean("fullStereo"))
        assertFalse(open().load("other")!!.optBoolean("experimentalStereo",false))
        open().reset("movie");assertNull(open().load("movie"))
        assertEquals(-4,open().load("other")!!.getInt("depth"))
    }
}
