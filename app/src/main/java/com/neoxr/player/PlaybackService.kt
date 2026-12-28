package com.neoxr.player

import android.app.*
import android.content.*
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.*
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.lang.ref.WeakReference

/** A single app-context player can outlive its Activity without retaining its UI. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
object BackgroundPlayback {
    data class Entry(val player:ExoPlayer,val identity:String,val title:String,val reopen:Intent,var owner:WeakReference<PlayerActivity>)
    var entry:Entry?=null
        private set
    internal var service:PlaybackService?=null
    fun enabled(context:Context)=context.getSharedPreferences("neoxr",0).getBoolean("backgroundPlayback",false) || MiniPlayer.retaining
    fun owns(player:ExoPlayer?)=player!=null && entry?.player===player
    fun adopt(activity:PlayerActivity,identity:String):ExoPlayer? {
        val current=entry?.takeIf{it.identity==identity && enabled(activity)}?:return null
        current.owner.get()?.takeIf{it!==activity}?.detachBackgroundPlayer(current.player)
        current.owner=WeakReference(activity)
        return current.player
    }
    fun start(activity:PlayerActivity,player:ExoPlayer,identity:String,title:String):Boolean {
        if(!enabled(activity))return false
        if(entry?.player!==player) {
            stop(activity,false)
            entry=Entry(player,identity,title,Intent(activity.intent).setClass(activity,PlayerActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP),WeakReference(activity))
        }
        BatteryMonitor.start();BatteryMonitor.mode("Playback")
        player.setWakeMode(C.WAKE_MODE_LOCAL)
        return runCatching {
            activity.startForegroundService(Intent(activity,PlaybackService::class.java))
            true
        }.getOrElse {
            // Return ownership to the visible Activity if Android refuses the service.
            service?.unbindPlayer()
            entry=null
            activity.stopService(Intent(activity,PlaybackService::class.java))
            (activity.applicationContext as? NeoXrApplication)?.backgroundPlaybackStopped()
            false
        }
    }
    fun checkpoint(context:Context,current:Entry) {
        val p=current.player
        if(p.isCurrentMediaItemLive)return
        val store=PlaybackPositions.open(context)
        if(p.playbackState==Player.STATE_ENDED)store.save(current.identity,0,p.duration.coerceAtLeast(0),true)
        else if(p.isCurrentMediaItemSeekable)store.save(current.identity,p.currentPosition.coerceAtLeast(0),p.duration.coerceAtLeast(0))
    }
    fun returnToUi(activity:PlayerActivity) {
        val current=entry?.takeIf{it.owner.get()===activity}?:return
        entry=null;service?.unbindPlayer()
        current.player.setWakeMode(C.WAKE_MODE_NONE)
        activity.stopService(Intent(activity,PlaybackService::class.java))
    }
    fun stop(context:Context,stopService:Boolean=true) {
        val current=entry?:return
        entry=null
        MiniPlayer.stopped()
        service?.unbindPlayer()
        checkpoint(context,current)
        current.owner.get()?.detachBackgroundPlayer(current.player)
        current.player.release()
        if(stopService)context.stopService(Intent(context,PlaybackService::class.java))
        (context.applicationContext as? NeoXrApplication)?.backgroundPlaybackStopped()
        BatteryAlerts.service?.scopeSoon()
    }
}

/** Foreground media playback with native Android lock-screen / headset controls. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class PlaybackService:Service() {
    private val handler=Handler(Looper.getMainLooper())
    private var bound:ExoPlayer?=null
    private lateinit var session:MediaSession
    private var foreground=false
    private var audioMonitor:AudioOutputMonitor?=null
    private val listener=object:Player.Listener {
        override fun onEvents(player:Player,events:Player.Events){update()}
    }
    private val prefsListener=SharedPreferences.OnSharedPreferenceChangeListener{_,key->
        if(key=="backgroundPlayback" && !BackgroundPlayback.enabled(this))BackgroundPlayback.stop(this)
    }
    private val checkpoint=object:Runnable {
        override fun run() {
            BackgroundPlayback.entry?.let{BackgroundPlayback.checkpoint(this@PlaybackService,it)}
            handler.postDelayed(this,10000)
        }
    }
    override fun onBind(intent:Intent?)=null
    override fun onCreate() {
        super.onCreate()
        BackgroundPlayback.service=this
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(
            NotificationChannel(CHANNEL,"Background playback",NotificationManager.IMPORTANCE_LOW).apply{setSound(null,null);enableVibration(false)})
        session=MediaSession(this,"NeoXR playback").apply {
            setCallback(object:MediaSession.Callback() {
                override fun onPlay(){play()}
                override fun onPause(){MiniPlayer.userPaused();bound?.pause()}
                override fun onStop(){BackgroundPlayback.stop(this@PlaybackService)}
                override fun onSeekTo(position:Long){seek(position)}
                override fun onRewind(){bound?.let{seek(it.currentPosition-10000)}}
                override fun onFastForward(){bound?.let{seek(it.currentPosition+10000)}}
            },handler)
            isActive=true
        }
        getSharedPreferences("neoxr",0).registerOnSharedPreferenceChangeListener(prefsListener)
        audioMonitor=AudioOutputMonitor(this){
            val devices=AudioOutputs.devices(this)
            val selected=AudioOutputPolicy.select(AudioOutputs.choice(this),AudioOutputs.endpoints(devices),null)
            runCatching{bound?.setPreferredAudioDevice(devices.firstOrNull{it.id==selected?.id})}
        }.also{it.start()}
        handler.post(checkpoint)
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        val current=BackgroundPlayback.entry
        if(current==null || !BackgroundPlayback.enabled(this)){stopSelf();return START_NOT_STICKY}
        if(bound!==current.player){unbindPlayer();bound=current.player;bound?.addListener(listener)}
        if(!foreground) {
            try {startForeground(NOTIFICATION,notification(current));foreground=true}
            catch(error:RuntimeException){bound?.pause();BackgroundPlayback.stop(this);stopSelf();return START_NOT_STICKY}
        }
        when(intent?.action) {
            TOGGLE->bound?.let{if(it.playWhenReady){MiniPlayer.userPaused();it.pause()}else play()}
            STOP->BackgroundPlayback.stop(this)
            BACK->bound?.let{seek(it.currentPosition-10000)}
            FORWARD->bound?.let{seek(it.currentPosition+10000)}
        }
        update()
        return START_NOT_STICKY
    }
    private fun play(){bound?.let{if(it.playbackState==Player.STATE_ENDED)it.seekTo(0);if(it.playerError!=null)it.prepare();it.play()}}
    private fun seek(position:Long){bound?.takeIf{it.isCurrentMediaItemSeekable}?.let{it.seekTo(position.coerceAtLeast(0).let{value->if(it.duration>0)value.coerceAtMost(it.duration)else value})}}
    internal fun unbindPlayer(){bound?.removeListener(listener);bound=null}
    private fun update() {
        val current=BackgroundPlayback.entry?:return
        val p=bound?:return
        session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,current.title)
            .putLong(MediaMetadata.METADATA_KEY_DURATION,p.duration.coerceAtLeast(0)).build())
        val state=when {
            p.playerError!=null->PlaybackState.STATE_ERROR
            p.playbackState==Player.STATE_BUFFERING->PlaybackState.STATE_BUFFERING
            p.isPlaying->PlaybackState.STATE_PLAYING
            p.playbackState==Player.STATE_ENDED->PlaybackState.STATE_STOPPED
            else->PlaybackState.STATE_PAUSED
        }
        var actions=PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
        if(p.isCurrentMediaItemSeekable)actions=actions or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_REWIND or PlaybackState.ACTION_FAST_FORWARD
        session.setPlaybackState(PlaybackState.Builder().setActions(actions).setState(state,p.currentPosition,if(p.isPlaying)p.playbackParameters.speed else 0f,SystemClock.elapsedRealtime()).build())
        if(foreground)(getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIFICATION,notification(current))
        if(p.playbackState==Player.STATE_ENDED)BackgroundPlayback.checkpoint(this,current)
    }
    private fun notification(current:BackgroundPlayback.Entry):Notification {
        val open=PendingIntent.getActivity(this,4300,current.reopen,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        session.setSessionActivity(open)
        fun action(icon:Int,title:String,command:String)=Notification.Action.Builder(icon,title,
            PendingIntent.getService(this,command.hashCode(),Intent(this,PlaybackService::class.java).setAction(command),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
        return Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(current.title).setContentText(if(current.player.playWhenReady)"NeoXR · Background playback"else"NeoXR · Paused")
            .setContentIntent(open).setCategory(Notification.CATEGORY_TRANSPORT).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true).setOngoing(true)
            .addAction(action(android.R.drawable.ic_media_rew,"Back 10 s",BACK))
            .addAction(action(if(current.player.playWhenReady)android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,if(current.player.playWhenReady)"Pause"else"Play",TOGGLE))
            .addAction(action(android.R.drawable.ic_media_ff,"Forward 10 s",FORWARD))
            .addAction(action(android.R.drawable.ic_menu_close_clear_cancel,"Stop",STOP))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0,1,3)).build()
    }
    override fun onTaskRemoved(rootIntent:Intent?){BackgroundPlayback.stop(this);stopSelf()}
    override fun onDestroy() {
        val previous=bound
        if(BackgroundPlayback.service===this)BackgroundPlayback.service=null
        if(BackgroundPlayback.owns(previous))BackgroundPlayback.stop(this)
        unbindPlayer();audioMonitor?.stop();handler.removeCallbacksAndMessages(null)
        getSharedPreferences("neoxr",0).unregisterOnSharedPreferenceChangeListener(prefsListener)
        if(::session.isInitialized)session.release()
        super.onDestroy()
    }
    companion object {
        private const val CHANNEL="background_playback"
        private const val NOTIFICATION=4301
        private const val TOGGLE="neoxr.PLAYBACK_TOGGLE"
        private const val STOP="neoxr.PLAYBACK_STOP"
        private const val BACK="neoxr.PLAYBACK_BACK"
        private const val FORWARD="neoxr.PLAYBACK_FORWARD"
    }
}
