package com.neoxr.player

import android.app.Application
import android.app.Activity
import android.os.*
import android.content.*

object BatteryMonitor {
    data class Status(val percent:Double?,val charging:Boolean,val state:String,val temperature:Double?,val voltage:Double?,
        val estimate:BatteryTrend.Estimate,val mode:String,val playbackRate:Double?,val playbackTime:Long)
    private lateinit var context:Context
    private val handler=Handler(Looper.getMainLooper())
    private val trend=BatteryTrend()
    private var running=false
    private var mode="Browsing"
    private var playbackRate:Double?=null
    private var playbackTime=0L
    var status=Status(null,false,"Unavailable",null,null,trend.estimate(),mode,null,0)
        private set
    private val tick=object:Runnable {override fun run(){if(running){sample();handler.postDelayed(this,30000)}}}
    private val stopLater=Runnable{running=false;handler.removeCallbacks(tick);sample();rememberPlayback();trend.reset()}
    fun init(app:Context) {
        context=app.applicationContext
        val prefs=context.getSharedPreferences("battery_observations",0)
        val rate=prefs.getFloat("playbackRate",0f).toDouble()
        playbackTime=prefs.getLong("playbackTime",0)
        if(System.currentTimeMillis()-playbackTime in 0L..86400000L && rate>0)playbackRate=rate
    }
    fun start(){handler.removeCallbacks(stopLater);if(!running){running=true;trend.reset();handler.post(tick)}}
    fun stop(){handler.postDelayed(stopLater,500)}
    fun mode(value:String) {
        if(mode==value)return
        sample()
        rememberPlayback()
        mode=value;trend.reset();sample()
    }
    private fun rememberPlayback() {
        if(mode=="Playback")trend.estimate().percentPerHour?.let{rate->
            playbackRate=rate;playbackTime=System.currentTimeMillis()
            context.getSharedPreferences("battery_observations",0).edit().putFloat("playbackRate",rate.toFloat()).putLong("playbackTime",playbackTime).apply()
        }
    }
    private fun sample() {
        if(!::context.isInitialized)return
        val battery=runCatching{context.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))}.getOrNull()?:return
        val level=battery.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)
        val scale=battery.getIntExtra(BatteryManager.EXTRA_SCALE,-1)
        val percent=if(level>=0 && scale>0)(level*100.0/scale).coerceIn(0.0,100.0)else null
        val state=battery.getIntExtra(BatteryManager.EXTRA_STATUS,BatteryManager.BATTERY_STATUS_UNKNOWN)
        val charging=state==BatteryManager.BATTERY_STATUS_CHARGING || state==BatteryManager.BATTERY_STATUS_FULL
        val manager=context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val charge=runCatching{manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)?.toLong()}.getOrNull()?.takeIf{it>0}
        if(percent!=null)trend.add(BatteryTrend.Sample(SystemClock.elapsedRealtime(),percent,charge,charging))
        val temp=battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE).takeIf{it!=Int.MIN_VALUE}?.div(10.0)
        val volts=battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE,0).takeIf{it>0}?.div(1000.0)
        status=Status(percent,charging,when(state){BatteryManager.BATTERY_STATUS_CHARGING->"Charging";BatteryManager.BATTERY_STATUS_FULL->"Full";BatteryManager.BATTERY_STATUS_DISCHARGING->"Discharging";BatteryManager.BATTERY_STATUS_NOT_CHARGING->"Not charging";else->"Unknown"},temp,volts,trend.estimate(),mode,playbackRate,playbackTime)
    }
}

class NeoXrApplication:Application(),Application.ActivityLifecycleCallbacks {
    private var started=0
    private var resumed:Activity?=null
    override fun onCreate(){
        super.onCreate()
        val prefs=getSharedPreferences("neoxr",0)
        val retired=listOf("bufferSeconds","bufferingEnabled","lastBufferSeconds")
        if(retired.any{prefs.contains(it)})prefs.edit().apply{retired.forEach{remove(it)}}.apply()
        SmbDownloadService.cleanupInterrupted(this)
        BatteryMonitor.init(this);registerActivityLifecycleCallbacks(this)
    }
    override fun onActivityStarted(activity:Activity){started++;BatteryMonitor.start()}
    override fun onActivityStopped(activity:Activity){started--;if(started<=0){MiniPlayer.appHidden();if(BackgroundPlayback.entry==null)BatteryMonitor.stop()}}
    override fun onActivityResumed(activity:Activity){
        resumed=activity;BatteryAlerts.playerVisible=activity is PlayerActivity
        BatteryMonitor.mode(if(activity is PlayerActivity || BackgroundPlayback.entry!=null)"Playback"else"Browsing")
        BatteryAlerts.sync(activity)
        MiniPlayer.resume(activity)
    }
    internal fun backgroundPlaybackStopped(){
        if(started<=0)BatteryMonitor.stop()
        else if(resumed !is PlayerActivity)BatteryMonitor.mode("Browsing")
    }
    override fun onActivityCreated(activity:Activity,state:Bundle?){}
    override fun onActivityPaused(activity:Activity){
        MiniPlayer.pause(activity)
        if(resumed===activity){resumed=null;BatteryAlerts.playerVisible=false}
        BatteryAlerts.service?.scopeSoon()
    }
    override fun onActivitySaveInstanceState(activity:Activity,state:Bundle){}
    override fun onActivityDestroyed(activity:Activity){}
}
