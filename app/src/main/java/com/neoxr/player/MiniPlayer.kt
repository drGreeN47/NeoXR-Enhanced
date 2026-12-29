package com.neoxr.player

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.opengl.GLSurfaceView
import android.os.*
import android.view.*
import android.widget.*
import java.lang.ref.WeakReference

/** An app-local mini window, never a system alert window. The existing player keeps its position. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
object MiniPlayer {
    var minimized=false
        private set
    var settingsHold=false
    val retaining get()=minimized || settingsHold
    private var renderer=WeakReference<VrRenderer>(null)
    private var external=false
    private var lastBrowser=WeakReference<Activity>(null)
    private var host:Host?=null
    private val handler=Handler(Looper.getMainLooper())
    private var resumeAfterHidden=false
    private val hidden=Runnable {
        val context=BackgroundPlayback.service?:BackgroundPlayback.entry?.owner?.get()?.applicationContext
        if(retaining && context!=null && !context.getSharedPreferences("neoxr",0).getBoolean("backgroundPlayback",false)) {
            BackgroundPlayback.entry?.player?.let{resumeAfterHidden=it.playWhenReady;it.pause()}
        }
    }
    fun enabled(activity:Activity)=activity.getSharedPreferences("neoxr",0).getBoolean("miniPlayer",false)
    fun begin(activity:PlayerActivity,source:VrRenderer,onGlasses:Boolean):Boolean {
        if(!enabled(activity))return false
        minimized=true;renderer=WeakReference(source);external=onGlasses
        if(!activity.retainForBrowsing()){minimized=false;return false}
        val target=lastBrowser.get()?.takeIf{!it.isFinishing && !it.isDestroyed}
        activity.startActivity(Intent(activity,target?.javaClass?:MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        return true
    }
    fun playerResumed(activity:PlayerActivity) {
        minimized=false;settingsHold=false;resumeAfterHidden=false
        detach()
        if(!activity.getSharedPreferences("neoxr",0).getBoolean("backgroundPlayback",false))BackgroundPlayback.returnToUi(activity)
    }
    fun resume(activity:Activity) {
        handler.removeCallbacks(hidden)
        if(resumeAfterHidden){resumeAfterHidden=false;BackgroundPlayback.entry?.player?.play()}
        if(activity is PlayerActivity){detach();return}
        if(!activity.intent.getBooleanExtra("settingsOnly",false))lastBrowser=WeakReference(activity)
        detach()
        if(minimized && BackgroundPlayback.entry!=null)host=Host(activity).also{it.attach()}
    }
    fun pause(activity:Activity){if(host?.activity===activity)detach()}
    fun appHidden(){handler.removeCallbacks(hidden);handler.postDelayed(hidden,500)}
    fun userPaused(){resumeAfterHidden=false}
    fun backToHome(activity:Activity):Boolean {
        if(!minimized)return false
        activity.startActivity(Intent(activity,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        activity.finish()
        return true
    }
    fun stopped(){minimized=false;settingsHold=false;resumeAfterHidden=false;handler.removeCallbacks(hidden);detach();renderer.clear()}
    fun expand(activity:Activity){BackgroundPlayback.entry?.let{activity.startActivity(Intent(it.reopen))}}
    private fun detach(){host?.close();host=null}

    private class Host(val activity:Activity) {
        private val d=activity.resources.displayMetrics.density
        private fun dp(value:Int)=(value*d).toInt()
        private val root=activity.findViewById<FrameLayout>(android.R.id.content)
        private val panel=LinearLayout(activity).apply {
            orientation=LinearLayout.VERTICAL;setUiBackground(R.drawable.bg_input);elevation=dp(12).toFloat()
            contentDescription="Mini player";isClickable=true
        }
        private var previewSurface:Surface?=null
        private var glView:GLSurfaceView?=null
        private var previewRenderer:VrRenderer?=null
        private val keepInside=View.OnLayoutChangeListener{_,_,_,_,_,_,_,_,_->
            (panel.layoutParams as? FrameLayout.LayoutParams)?.let{params->
                val left=params.leftMargin.coerceIn(0,(root.width-panel.width).coerceAtLeast(0))
                val top=params.topMargin.coerceIn(0,(root.height-panel.height-((activity as? MainActivity)?.navigationReserve ?: 0)).coerceAtLeast(0))
                if(left!=params.leftMargin || top!=params.topMargin){params.leftMargin=left;params.topMargin=top;panel.layoutParams=params}
            }
        }
        private lateinit var pause:TextView
        private val tick=object:Runnable {
            override fun run() {
                val current=BackgroundPlayback.entry
                if(current==null || !minimized){close();return}
                pause.text=if(current.player.playWhenReady)"❙❙"else"▶"
                pause.contentDescription=if(current.player.playWhenReady)"Pause"else"Play"
                panel.bringToFront()
                handler.postDelayed(this,500)
            }
        }
        fun attach() {
            val width=minOf(dp(280),(activity.resources.displayMetrics.widthPixels*.64f).toInt()).coerceAtLeast(dp(160))
            val frame=FrameLayout(activity).apply{setBackgroundColor(Color.BLACK)}
            panel.addView(frame,LinearLayout.LayoutParams(-1,width*9/16))
            if(external) {
                val message=TextView(activity).apply {
                    text="Video in glasses · preview loading…";textSize=11f;gravity=Gravity.CENTER;setTextColor(Color.WHITE)
                }
                frame.addView(TextureView(activity).apply {
                    surfaceTextureListener=object:TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(texture:SurfaceTexture,w:Int,h:Int) {
                            previewSurface=Surface(texture)
                            renderer.get()?.previewOutput?.target=PreviewOutput.Target(requireNotNull(previewSurface),w,h)
                        }
                        override fun onSurfaceTextureSizeChanged(texture:SurfaceTexture,w:Int,h:Int){previewSurface?.let{renderer.get()?.previewOutput?.target=PreviewOutput.Target(it,w,h)}}
                        override fun onSurfaceTextureDestroyed(texture:SurfaceTexture):Boolean {renderer.get()?.previewOutput?.target=null;previewSurface?.release();previewSurface=null;return true}
                        override fun onSurfaceTextureUpdated(texture:SurfaceTexture){message.visibility=View.GONE}
                    }
                },FrameLayout.LayoutParams(-1,-1))
                frame.addView(message,FrameLayout.LayoutParams(-1,-1))
                panel.postDelayed({if(message.visibility==View.VISIBLE)message.text="Preview unavailable · video continues in glasses"},2500)
            }else {
                val source=renderer.get()
                val vr=VrRenderer { texture ->
                    activity.runOnUiThread {
                        if(minimized && host===this@Host) {
                            val surface=Surface(texture)
                            previewSurface?.release()
                            previewSurface=surface
                            BackgroundPlayback.entry?.player?.setVideoSurface(surface)
                        }
                    }
                }
                if(source!=null)vr.copyViewFrom(source)
                vr.monoOutput=true;previewRenderer=vr
                val gl=GLSurfaceView(activity.applicationContext).apply {
                    setEGLContextClientVersion(2);preserveEGLContextOnPause=true
                    setRenderer(vr);renderMode=GLSurfaceView.RENDERMODE_CONTINUOUSLY
                }
                glView=gl;frame.addView(gl,FrameLayout.LayoutParams(-1,-1))
            }
            val drag=View(activity).apply{contentDescription="Expand or drag mini player"}
            frame.addView(drag,FrameLayout.LayoutParams(-1,-1))
            val bar=LinearLayout(activity).apply{gravity=Gravity.CENTER_VERTICAL}
            fun button(label:String,description:String,action:()->Unit)=TextView(activity).apply {
                text=label;contentDescription=description;gravity=Gravity.CENTER;textSize=18f
                setTextColor(activity.uiColor(R.color.on_surface));setOnClickListener{action()}
                bar.addView(this,LinearLayout.LayoutParams(dp(42),dp(40)))
            }
            pause=button("❙❙","Pause"){
                BackgroundPlayback.entry?.player?.let{if(it.playWhenReady){userPaused();it.pause()}else it.play()}
            }
            bar.addView(TextView(activity).apply {
                text=BackgroundPlayback.entry?.title.orEmpty();textSize=10f;maxLines=1
                ellipsize=android.text.TextUtils.TruncateAt.END;setTextColor(activity.uiColor(R.color.on_surface))
                setOnClickListener{expand(activity)}
            },LinearLayout.LayoutParams(0,-2,1f))
            button("⛶","Expand mini player"){expand(activity)}
            button("✕","Close video completely"){BackgroundPlayback.stop(activity)}
            panel.addView(bar)
            val params=FrameLayout.LayoutParams(width,-2,Gravity.TOP or Gravity.START).apply {
                leftMargin=(activity.resources.displayMetrics.widthPixels-width-dp(12)).coerceAtLeast(0)
                topMargin=(activity.resources.displayMetrics.heightPixels-width*9/16-dp(120)).coerceAtLeast(dp(64))
            }
            root.addView(panel,params)
            root.addOnLayoutChangeListener(keepInside)
            var x=0f;var y=0f;var left=0;var top=0;var moved=false
            drag.setOnTouchListener{view,event->
                when(event.actionMasked) {
                    MotionEvent.ACTION_DOWN->{x=event.rawX;y=event.rawY;left=params.leftMargin;top=params.topMargin;moved=false;true}
                    MotionEvent.ACTION_MOVE->{
                        if(kotlin.math.abs(event.rawX-x)+kotlin.math.abs(event.rawY-y)>dp(8))moved=true
                        params.leftMargin=(left+(event.rawX-x).toInt()).coerceIn(0,(root.width-width).coerceAtLeast(0))
                        params.topMargin=(top+(event.rawY-y).toInt()).coerceIn(0,(root.height-panel.height-((activity as? MainActivity)?.navigationReserve ?: 0)).coerceAtLeast(0))
                        panel.layoutParams=params;true
                    }
                    MotionEvent.ACTION_UP->{if(!moved){view.performClick();expand(activity)};true}
                    else->true
                }
            }
            panel.keepScreenOn=true
            handler.post(tick)
        }
        fun close() {
            handler.removeCallbacks(tick)
            root.removeOnLayoutChangeListener(keepInside)
            if(external)renderer.get()?.previewOutput?.target=null
            else previewSurface?.let{BackgroundPlayback.entry?.player?.clearVideoSurface(it)}
            glView?.onPause();glView=null
            previewSurface?.release();previewSurface=null
            (panel.parent as? ViewGroup)?.removeView(panel)
        }
    }
}
