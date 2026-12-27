package com.neoxr.player

import android.app.*
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.*
import android.provider.DocumentsContract
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class SmbDownloadStatus(val name:String,val destination:String,val state:String="starting",
    val copied:Long=0,val total:Long=-1,val error:String="") {
    val running get()=state in listOf("starting","downloading","cancelling")
}

/** A user-initiated file copy, separate from playback and its streaming buffers. */
class SmbDownloadService:Service() {
    private val worker=Executors.newSingleThreadExecutor()
    private val cancelled=AtomicBoolean(false)
    private var started=false
    private val main=Handler(Looper.getMainLooper())
    override fun onBind(intent:Intent?)=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(intent?.action==CANCEL) {
            cancelled.set(true)
            status=status?.let{if(it.running)it.copy(state="cancelling")else it}
            if(!started)stopSelf()
            return START_NOT_STICKY
        }
        if(started)return START_NOT_STICKY
        val source=intent?.getStringExtra("source")
        val destination=intent?.data
        if(source==null || !Smb.isSmb(source) || destination==null){stopSelf();return START_NOT_STICKY}
        started=true
        val name=intent.getStringExtra("name")?:"Video"
        status=SmbDownloadStatus(name,destination.toString())
        val notifications=getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notifications.createNotificationChannel(NotificationChannel(CHANNEL,"Downloads",NotificationManager.IMPORTANCE_LOW))
        try { startForeground(ID,notification(requireNotNull(status))) }
        catch(error:RuntimeException) {
            worker.execute{if(removePartial(this,destination))clearPending(this,destination)}
            status=requireNotNull(status).copy(state="failed",error="Could not start the download service")
            stopSelf();return START_NOT_STICKY
        }
        worker.execute {
            var lastUpdate=0L
            val result=runCatching {
                Smb.withRandomAccess(source) { input,length ->
                    // Reopen/truncate the newly created destination if authentication retries.
                    requireNotNull(contentResolver.openOutputStream(destination,"wt")){"Cannot write the selected destination"}.use { output->
                        DownloadTransfer.copy(length,{buffer,offset,count->input.read(buffer,offset,count)},output,{cancelled.get()}){copied,total->
                            val current=SmbDownloadStatus(name,destination.toString(),if(cancelled.get())"cancelling"else"downloading",copied,total)
                            status=current
                            val now=SystemClock.elapsedRealtime()
                            if(now-lastUpdate>=1000){lastUpdate=now;runCatching{notifications.notify(ID,notification(current))}}
                        }
                    }
                }
            }
            val previous=status?:SmbDownloadStatus(name,destination.toString())
            if(result.isSuccess && !cancelled.get()) {
                clearPending(this,destination)
                status=previous.copy(state="complete",copied=result.getOrThrow())
            }else {
                Thread.interrupted()
                val removed=removePartial(this,destination)
                if(removed)clearPending(this,destination)
                val error=result.exceptionOrNull()
                val message=if(cancelled.get())""else (error?.let{Smb.explain(it)}?:"Download failed")
                    .replace(source,Smb.display(source)).replace(Regex("(?i)smb://[^\\s/]*@"),"smb://").take(300)
                status=previous.copy(state=if(cancelled.get())"cancelled"else"failed",
                    error=message+if(removed)""else" Incomplete file could not be removed; delete it in the chosen folder.")
            }
            main.post {
                stopForeground(STOP_FOREGROUND_REMOVE)
                status?.let{runCatching{notifications.notify(ID,notification(it))}}
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }
    private fun notification(value:SmbDownloadStatus):Notification {
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("showDownload",true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val text=when(value.state) {
            "complete"->"Saved to the selected location"
            "cancelled"->"Download cancelled"
            "failed"->value.error
            "cancelling"->"Cancelling…"
            else->if(value.total>0)"${(value.copied.toDouble()/value.total*100).toInt()}%"else"Downloading…"
        }
        val builder=Notification.Builder(this,CHANNEL).setSmallIcon(if(value.state=="complete")android.R.drawable.stat_sys_download_done else android.R.drawable.stat_sys_download)
            .setContentTitle(value.name).setContentText(text).setContentIntent(open).setOnlyAlertOnce(true)
            .setOngoing(value.running).setAutoCancel(!value.running)
        if(value.running) {
            builder.setProgress(100,if(value.total>0)(value.copied.toDouble()/value.total*100).toInt()else 0,value.total<=0)
            val cancel=PendingIntent.getService(this,1,Intent(this,SmbDownloadService::class.java).setAction(CANCEL),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(Notification.Action.Builder(null,"Cancel",cancel).build())
        }
        return builder.build()
    }
    override fun onTimeout(startId:Int,fgsType:Int) {cancelled.set(true);stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()}
    override fun onDestroy(){cancelled.set(true);worker.shutdown();super.onDestroy()}
    companion object {
        const val CANCEL="com.neoxr.player.CANCEL_DOWNLOAD"
        private const val CHANNEL="smb_downloads"
        private const val ID=2405
        @Volatile var status:SmbDownloadStatus?=null
            private set
        fun start(context:Context,source:String,name:String,destination:Uri) {
            check(status?.running!=true){"Another download is already running"}
            context.getSharedPreferences("smb_download",0).edit().putString("pending",destination.toString()).commit()
            status=SmbDownloadStatus(name,destination.toString())
            try {context.startForegroundService(Intent(context,SmbDownloadService::class.java).setData(destination)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                .putExtra("source",source).putExtra("name",name))}
            catch(error:RuntimeException){status=null;clearPending(context,destination);throw error}
        }
        private fun removePartial(context:Context,uri:Uri):Boolean=runCatching{DocumentsContract.deleteDocument(context.contentResolver,uri)}.getOrDefault(false)
        private fun clearPending(context:Context,uri:Uri) {
            val prefs=context.getSharedPreferences("smb_download",0)
            if(prefs.getString("pending",null)==uri.toString())prefs.edit().remove("pending").commit()
        }
        fun cleanupInterrupted(context:Context) {
            val pending=context.getSharedPreferences("smb_download",0).getString("pending",null)?:return
            Thread({val uri=Uri.parse(pending);if(removePartial(context,uri))clearPending(context,uri)},"NeoXR-download-cleanup").start()
        }
    }
}
