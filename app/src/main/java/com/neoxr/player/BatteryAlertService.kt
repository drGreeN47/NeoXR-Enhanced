package com.neoxr.player

import android.app.*
import android.content.*
import android.hardware.display.DisplayManager
import android.media.*
import android.os.*

/** Battery-change-driven warning, retained while an external display stays connected. */
class BatteryAlertService:Service() {
    private val handler=Handler(Looper.getMainLooper())
    private var config=BatteryAlertConfig()
    private var gate=BatteryAlertGate()
    private var player:MediaPlayer?=null
    private var vibrator:Vibrator?=null
    private var wake:PowerManager.WakeLock?=null
    private var audioFocus:AudioFocusRequest?=null
    private var registered=false
    private var ready=false
    private var testing=false
    private var signalling=false
    private var lastMonitorText=""
    private var percent:Double?=null
    private var charging=false
    private val endSignal=Runnable {
        val wasTest=testing;stopSignal();testing=false
        if(wasTest)(getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(ALERT)
        refreshScope()
    }
    private val scopeCheck=Runnable{refreshScope()}
    private val receiver=object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent){battery(intent)}}
    private val displayListener=object:DisplayManager.DisplayListener {
        override fun onDisplayAdded(id:Int)=changed()
        override fun onDisplayRemoved(id:Int)=changed()
        override fun onDisplayChanged(id:Int)=changed()
        private fun changed(){handler.removeCallbacks(scopeCheck);handler.postDelayed(scopeCheck,1000)}
    }
    private val configListener=SharedPreferences.OnSharedPreferenceChangeListener{_,key->if(key==BatteryAlerts.PREF)refresh()}
    override fun onBind(intent:Intent?)=null
    override fun onCreate() {
        super.onCreate()
        BatteryAlerts.service=this;BatteryAlerts.problem=null
        config=BatteryAlerts.config(this);gate=BatteryAlertGate()
        val manager=getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel(MONITOR_CHANNEL,"Battery monitoring",NotificationManager.IMPORTANCE_LOW).apply{setSound(null,null);enableVibration(false)})
        manager.createNotificationChannel(NotificationChannel(ALERT_CHANNEL,"Low battery alarm",NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null,null);enableVibration(false);description="Sound and vibration are controlled in NeoXR Battery settings"
        })
        try {startForeground(MONITOR,monitorNotification("Battery alert armed"))}
        catch(error:RuntimeException){BatteryAlerts.problem="Battery alert monitoring could not start";stopSelf();return}
        ready=true
        getSharedPreferences("neoxr",0).registerOnSharedPreferenceChangeListener(configListener)
        (getSystemService(DISPLAY_SERVICE) as DisplayManager).registerDisplayListener(displayListener,handler)
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(!ready)return START_NOT_STICKY
        if(intent?.action==ACK){dismiss();return START_STICKY}
        testing=intent?.action==TEST
        if(!registered) {
            registered=true
            val filter=IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            @Suppress("DEPRECATION")
            if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED)else registerReceiver(receiver,filter)
        }
        if(testing)signal(true)
        else {
            val sticky=registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            sticky?.let{battery(it)}
            refreshScope()
        }
        return START_STICKY
    }
    private fun battery(intent:Intent) {
        if(!BatteryAlerts.notificationsAllowed(this)){stopSelf();return}
        val level=intent.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)
        val scale=intent.getIntExtra(BatteryManager.EXTRA_SCALE,-1)
        percent=if(level>=0 && scale>0)level*100.0/scale else null
        val state=intent.getIntExtra(BatteryManager.EXTRA_STATUS,-1)
        charging=state==BatteryManager.BATTERY_STATUS_CHARGING || state==BatteryManager.BATTERY_STATUS_FULL
        if(!testing && gate.update(percent,charging,config))signal(false)
        if(!testing && (charging || !gate.latched)) {
            stopSignal();(getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(ALERT)
        }
        val text="Warn at ${config.threshold}% · "+(percent?.let{String.format(java.util.Locale.ENGLISH,"Battery %.0f%%",it)}?:"Reading battery")
        if(text!=lastMonitorText) {
            lastMonitorText=text
            runCatching{(getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(MONITOR,monitorNotification(text))}
        }
    }
    fun refresh() {
        val next=BatteryAlerts.config(this)
        if(next.threshold!=config.threshold || next.enabled!=config.enabled) {
            stopSignal();gate.latched=false
        }
        config=next
        if(!config.enabled && !testing){stopSelf();return}
        registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let{battery(it)}
        refreshScope()
    }
    private fun refreshScope() {
        if(!BatteryAlerts.notificationsAllowed(this) || !testing && (!config.enabled || !BatteryAlerts.needed(this)))stopSelf()
    }
    fun scopeSoon(){handler.removeCallbacks(scopeCheck);handler.postDelayed(scopeCheck,1000)}
    fun dismiss() {
        val wasTest=testing
        stopSignal();testing=false
        if(!wasTest)gate.latched=true
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(ALERT)
        refreshScope()
    }
    private fun signal(test:Boolean) {
        BatteryAlerts.problem=null
        stopSignal();testing=test;signalling=true
        val seconds=if(test)5 else if(config.mode=="notification")1 else config.duration
        if(config.sound || config.vibrate)wake=(getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"NeoXR:battery-alert").apply{acquire((seconds+3)*1000L)}
        val attributes=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        if(config.sound) {
            audioFocus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener({change->if(change==AudioManager.AUDIOFOCUS_LOSS || change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)dismiss()},handler).build()
            val focus=runCatching{(getSystemService(AUDIO_SERVICE) as AudioManager).requestAudioFocus(requireNotNull(audioFocus))}.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
            val chosen=config.tone.takeIf{it.isNotBlank()}?.let{android.net.Uri.parse(it)}?:RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            fun open(uri:android.net.Uri?)=runCatching{MediaPlayer.create(this,uri,null,attributes,0)}.getOrNull()
            if(focus==AudioManager.AUDIOFOCUS_REQUEST_GRANTED)player=open(chosen)?:open(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            runCatching {
                player?.apply {
                    isLooping=true
                    if(Build.VERSION.SDK_INT>=28)AudioOutputs.devices(this@BatteryAlertService).firstOrNull{it.type==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER}?.let{setPreferredDevice(it)}
                    start()
                }
            }.onFailure{BatteryAlerts.problem="Alarm sound could not play. Check the selected tone and alarm volume."}
            if(player==null)BatteryAlerts.problem="Alarm sound could not play. Check the selected tone and alarm volume."
        }
        if(config.vibrate) {
            @Suppress("DEPRECATION")
            vibrator=if(Build.VERSION.SDK_INT>=31)(getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator else getSystemService(VIBRATOR_SERVICE) as? Vibrator
            runCatching{vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0,600,300,600,500),0),attributes)}
        }
        val manager=getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val stop=PendingIntent.getService(this,4203,Intent(this,BatteryAlertService::class.java).setAction(ACK),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val message=if(test)"Test signal · 5 seconds"else"Battery ${percent?.toInt()?:config.threshold}%. Disconnect the glasses or connect power."
        val alert=Notification.Builder(this,ALERT_CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(if(test)"NeoXR alarm test"else"NeoXR: low phone battery").setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message)).setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(openSettings()).setDeleteIntent(stop).setAutoCancel(false).setOnlyAlertOnce(false)
            .addAction(Notification.Action.Builder(null,"Stop alarm",stop).build()).build()
        runCatching{manager.notify(ALERT,alert)}
        handler.postDelayed(endSignal,seconds*1000L)
    }
    private fun stopSignal() {
        handler.removeCallbacks(endSignal)
        runCatching{player?.stop()};runCatching{player?.release()};player=null
        audioFocus?.let{request->runCatching{(getSystemService(AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(request)}};audioFocus=null
        runCatching{vibrator?.cancel()};vibrator=null
        runCatching{wake?.let{if(it.isHeld)it.release()}};wake=null
        signalling=false
    }
    private fun openSettings()=PendingIntent.getActivity(this,4200,Intent(this,MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("openBatterySettings",true),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun monitorNotification(text:String)=Notification.Builder(this,MONITOR_CHANNEL)
        .setSmallIcon(android.R.drawable.ic_lock_idle_low_battery).setContentTitle("NeoXR battery protection")
        .setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(openSettings()).build()
    override fun onDestroy() {
        stopSignal();handler.removeCallbacksAndMessages(null)
        if(registered)runCatching{unregisterReceiver(receiver)}
        (getSystemService(DISPLAY_SERVICE) as DisplayManager).unregisterDisplayListener(displayListener)
        getSharedPreferences("neoxr",0).unregisterOnSharedPreferenceChangeListener(configListener)
        if(BatteryAlerts.service===this)BatteryAlerts.service=null
        super.onDestroy()
    }
    companion object {
        const val TEST="com.neoxr.player.TEST_BATTERY_ALERT"
        const val ACK="com.neoxr.player.STOP_BATTERY_ALERT"
        private const val MONITOR_CHANNEL="battery_monitoring"
        private const val ALERT_CHANNEL="battery_alarm"
        private const val MONITOR=4201
        private const val ALERT=4202
    }
}
