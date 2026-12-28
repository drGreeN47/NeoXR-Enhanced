package com.neoxr.player

import android.app.Activity
import android.content.Intent
import android.widget.LinearLayout

object PageSettings {
    fun open(activity:Activity) {
        if(activity is PlayerActivity){activity.openGlobalSettings();return}
        activity.startActivity(Intent(activity,MainActivity::class.java).putExtra("settingsOnly",true).putExtra("openSettings",true))
    }
    fun icon(activity:Activity)=UiIcon(activity,"gear").apply {
        val size=(40*resources.displayMetrics.density).toInt()
        layoutParams=LinearLayout.LayoutParams(size,size)
        contentDescription="Settings";setUiBackground(R.drawable.bg_input)
        setOnClickListener{open(activity)}
    }
}
