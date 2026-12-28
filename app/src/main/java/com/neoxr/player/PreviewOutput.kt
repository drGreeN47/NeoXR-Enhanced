package com.neoxr.player

import android.opengl.*
import android.view.Surface

/** Secondary phone preview on the existing XR GL thread. No extra decoder or CPU frame copies. */
class PreviewOutput {
    data class Target(val surface:Surface,val width:Int,val height:Int)
    @Volatile var target:Target?=null
    private var current:Target?=null
    private var window:EGLSurface=EGL14.EGL_NO_SURFACE
    private var display:EGLDisplay=EGL14.EGL_NO_DISPLAY
    private var context:EGLContext=EGL14.EGL_NO_CONTEXT
    private var lastDraw=0L
    fun draw(render:(Int,Int)->Unit) {
        val requested=target
        if(requested==null && current==null)return
        val activeDisplay=EGL14.eglGetCurrentDisplay()
        val activeContext=EGL14.eglGetCurrentContext()
        if(current!==requested || context!=activeContext) {
            if(window!=EGL14.EGL_NO_SURFACE && display!=EGL14.EGL_NO_DISPLAY)EGL14.eglDestroySurface(display,window)
            window=EGL14.EGL_NO_SURFACE;current=requested;display=activeDisplay;context=activeContext
        }
        if(requested==null || !requested.surface.isValid || requested.width<=0 || requested.height<=0)return
        val now=android.os.SystemClock.elapsedRealtime()
        if(now-lastDraw<66)return // Preview only: preserve the primary display's rendering budget.
        lastDraw=now
        val draw=EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
        val read=EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
        try {
            if(window==EGL14.EGL_NO_SURFACE) {
                val id=IntArray(1);val count=IntArray(1);val configs=arrayOfNulls<EGLConfig>(1)
                if(!EGL14.eglQueryContext(display,context,EGL14.EGL_CONFIG_ID,id,0))return
                if(!EGL14.eglChooseConfig(display,intArrayOf(EGL14.EGL_CONFIG_ID,id[0],EGL14.EGL_NONE),0,configs,0,1,count,0) || count[0]==0)return
                window=EGL14.eglCreateWindowSurface(display,configs[0],requested.surface,intArrayOf(EGL14.EGL_NONE),0)
            }
            if(window!=EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(display,window,window,context)) {
                EGL14.eglSwapInterval(display,0)
                render(requested.width,requested.height)
                if(!EGL14.eglSwapBuffers(display,window)){EGL14.eglDestroySurface(display,window);window=EGL14.EGL_NO_SURFACE}
            }
        }catch(error:RuntimeException) {
            android.util.Log.w("NeoXR","Phone mini preview unavailable",error)
        }finally {
            // The GLSurfaceView must always get its original draw/read surfaces back.
            EGL14.eglMakeCurrent(activeDisplay,draw,read,activeContext)
            EGL14.eglSwapInterval(activeDisplay,1)
        }
    }
}
