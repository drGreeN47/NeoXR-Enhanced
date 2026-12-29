package com.neoxr.player

object HomeSections {
    val names=linkedMapOf("resume" to "Continue watching","folders" to "Favorite folders",
        "network" to "Network","favorites" to "Favorite videos","history" to "History")
    val icons=mapOf("resume" to "video","folders" to "folder","network" to "network","favorites" to "star","history" to "history")
    fun order(saved:String?)=(saved.orEmpty().split(",").filter{it in names}+names.keys).distinct()
    private fun time(ms:Long):String {
        val s=ms.coerceAtLeast(0)/1000
        return (if(s>=3600)"${s/3600}:" else "")+(s/60%60).toString().padStart(2,'0')+":"+(s%60).toString().padStart(2,'0')
    }
    fun times(p:PlaybackPosition):String {
        val left=if(p.completed)"Watched" else time(p.position)
        return if(p.duration>0)left+" / "+time(p.duration) else left
    }
    val settings=linkedMapOf(
        "Personalization" to listOf(
            Triple("Appearance","palette","day night theme light dark color scheme saturation corner radius preview"),
            Triple("Home screen","grid","reorder sections hide empty remember collapsed cache thumbnails previews history favorites network")),
        "Playback" to listOf(
            Triple("Playback","video","background playback mini player resume remember settings for each file reset"),
            Triple("3D & VR","sbs","gyro sensitivity invert vertical touch fixed stereo depth convergence battery-only phone screen"),
            Triple("Audio output","speaker","sound speaker HDMI Bluetooth phone XR"),
            Triple("Subtitles","cc","tracks captions CC text size height bold background color")),
        "System" to listOf(
            Triple("Battery","battery","alarm alert threshold power charge warning tone vibration duration"),
            Triple("Downloads","download","SMB transfer cancel"),
            Triple("Quick guide","help","instructions help gestures"),
            Triple("About","about","version github license GPL")))
}
