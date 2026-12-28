package com.neoxr.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.view.Display

object BatteryAlerts {
    const val PREF="batteryAlert"
    @Volatile var playerVisible=false
    @Volatile internal var service:BatteryAlertService?=null
    @Volatile var problem:String?=null
        internal set
    fun config(context:Context)=BatteryAlertConfig.read(context.getSharedPreferences("neoxr",0).getString(PREF,null))
    fun save(context:Context,value:BatteryAlertConfig) {
        context.getSharedPreferences("neoxr",0).edit().putString(PREF,value.json()).apply()
        if(context is Activity)sync(context)
    }
    fun external(context:Context)=runCatching {
        (context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager)
            .getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).any{it.displayId!=Display.DEFAULT_DISPLAY && it.isValid}
    }.getOrDefault(false)
    fun needed(context:Context)=playerVisible || external(context) || BackgroundPlayback.entry!=null
    fun notificationsAllowed(context:Context):Boolean {
        val manager=context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        return manager.areNotificationsEnabled() && manager.getNotificationChannel("battery_alarm")?.importance!=android.app.NotificationManager.IMPORTANCE_NONE
    }
    fun requestNotifications(activity:Activity) {
        if(android.os.Build.VERSION.SDK_INT>=33 && activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            activity.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),83)
        else activity.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,activity.packageName))
    }
    fun sync(activity:Activity) {
        service?.let{it.refresh();return}
        if(!config(activity).enabled || !needed(activity))return
        if(!notificationsAllowed(activity)) {
            problem="Allow NeoXR notifications to enable battery alerts."
            val prefs=activity.getSharedPreferences("neoxr",0)
            if(android.os.Build.VERSION.SDK_INT>=33 && !prefs.getBoolean("batteryAlertPermissionAsked",false)) {
                prefs.edit().putBoolean("batteryAlertPermissionAsked",true).apply()
                runCatching{requestNotifications(activity)}
            }
            return
        }
        runCatching {
            activity.startForegroundService(Intent(activity,BatteryAlertService::class.java))
        }.onFailure{problem="Battery alert monitoring could not start: "+it.javaClass.simpleName}
    }
    fun test(activity:Activity) {
        if(!notificationsAllowed(activity)){problem="Allow NeoXR notifications before testing the alert.";return}
        runCatching {activity.startForegroundService(Intent(activity,BatteryAlertService::class.java).setAction(BatteryAlertService.TEST))}
            .onFailure{problem="Alarm test could not start: "+it.javaClass.simpleName}
    }
    fun dismiss(context:Context) {
        service?.dismiss()
    }
}
