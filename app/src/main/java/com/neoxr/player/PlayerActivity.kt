package com.neoxr.player

import android.app.Activity
import android.content.Intent
import android.app.Presentation
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import kotlin.concurrent.thread

/**
 * Controls: drag = look around, single tap = show/hide the control bar (playback
 * toggles only via its ▶/⏸ button), double tap = recenter,
 * long press = recenter the view.
 *
 * Output: with the glasses plugged in over USB-C (DisplayPort alt mode they are a
 * real external display), the video renders DIRECTLY on them via a [Presentation] —
 * full native frame, none of the mirror-path rescaling — and the phone screen
 * becomes a plain remote: same controls, regular size, no SBS doubling, gyro and
 * swipe still steer the view. Without glasses everything stays on the phone as
 * before. Plug/unplug mid-play recreates the activity, keeping the position.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class PlayerActivity : Activity(), SensorEventListener {

    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: VrRenderer
    private var player: ExoPlayer? = null
    private var uiPlayerListener:Player.Listener?=null
    private var activityResumed=false
    private var preferredAudioOutputId:Int?=null
    private var lastAudioOutputMessage:String?=null
    private val audioOutputMonitor by lazy { AudioOutputMonitor(this) { applyAudioOutput() } }
    private var videoSurface: Surface? = null
    private var surfaceTexture: SurfaceTexture? = null
    private var streamUrl: String? = null
    private var presentation: Presentation? = null
    private var glassesDisplay: Display? = null
    private var resumeChoiceMade = false
    private var resumeChoicePending = false
    private var resumeDialog:View? = null
    private var resumeSource:TextView? = null
    private var lastPositionCheckpoint = 0L
    private val positions by lazy { PlaybackPositions.open(this) }
    private val playbackIdentity:String get()=intent.getStringExtra("videoUrl")?:intent.data?.toString()
        ?:intent.getStringExtra("stream")?:defaultSourceUrl?:streamUrl.orEmpty()
    private var resumePos = 0L // carried across output switches (plug/unplug recreate)

    // named sbsOverlay, not "overlay": inside any View.apply{} scope a bare `overlay`
    // silently resolves to View.getOverlay() instead of this field
    private lateinit var sbsOverlay: SbsFrameLayout
    private lateinit var controlsBar: View
    private var batteryBadge:TextView? = null
    private var phoneRoot:FrameLayout? = null
    private var settingsGear:View?=null
    private var minimizeButton:View?=null
    private var appearanceSignature=0
    private val globalSettingsListener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,key->
        if(::sbsOverlay.isInitialized && (key=="fixed3dEnabled" || key=="fixed3dValue"))applyEyeShift()
    }
    private var phoneTransport:LinearLayout?=null
    private var phonePlay:TextView?=null
    private var phoneGyro:TextView?=null
    private var btnGyro:TextView?=null
    private lateinit var sourcePath: TextView
    private val playbackLibrary by lazy { LibraryStore(this) }
    private var playbackFavorite:LibraryItem?=null
    private var favoriteButton:UiIcon?=null
    private var feedTitle:String?=null
    private var sourcePathGeneration = 0
    private lateinit var btnPlay: TextView
    private lateinit var btnQuality: TextView
    private lateinit var btn3d: TextView
    private lateinit var timePos: TextView
    private lateinit var timeDur: TextView
    private lateinit var seek: SeekBar
    private lateinit var qualityList: LinearLayout
    private lateinit var trackList: LinearLayout
    private lateinit var trackScroll: View
    // side columns with the format buttons (inside the SBS overlay, see buildSidePanels)
    private lateinit var leftPanel: LinearLayout
    private lateinit var rightPanel: LinearLayout
    private lateinit var fileButtons: LinearLayout
    private var changingFile = false
    private lateinit var btnSingle: TextView
    private var settingsLoaded = false
    private var applyingSettings = false
    private var rememberSettings = true
    private var startupControlsShown = false
    private var historyRecorded = false
    private var controlsLayoutReady = false
    private var ambientStep = 0
    private var defaultSourceUrl: String? = null
    private var defaultAngle = 180
    private var defaultStereo = "sbs"
    private var wantHeadTracking = false
    private var restoredTrackParameters: androidx.media3.common.TrackSelectionParameters? = null
    private var trackChoices = org.json.JSONObject()
    private val restoredTrackTypes = mutableSetOf<Int>()
    private val videoPrefs by lazy { getSharedPreferences("video_settings", MODE_PRIVATE) }
    private val settingsStore by lazy {
        VideoSettingsStore({ videoPrefs.getString(it, null) }, { key, value ->
            videoPrefs.edit().apply {
                if (value == null) remove(key) else putString(key, value)
            }.apply()
        })
    }
    private val settingsKey: String by lazy {
        val identity = intent.getStringExtra("videoUrl") ?: intent.data?.toString()
            ?: intent.getStringExtra("stream") ?: intent.getStringExtra("json") ?: ""
        java.security.MessageDigest.getInstance("SHA-256").digest(identity.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
    private var btnScreen: TextView? = null // display switcher (multi-display devices)
    // media3's SubtitleView, not a TextView: film rips often carry bitmap subtitles
    // (PGS, VobSub) which have no text at all, and it renders both kinds.
    private var subtitleView: androidx.media3.ui.SubtitleView? = null // phone-side
    private var glassesSubs: androidx.media3.ui.SubtitleView? = null  // on the glasses
    private var btnTracks: TextView? = null
    private var audioDisabled = false // set after an undecodable audio track
    // Subtitle size in sp. The glasses squeeze each half horizontally, so text that
    // looks fine on a phone reads tiny there — hence a large default and a control.
    private var subSizeSp = 40
    private var subBackground=false
    private var subtitleOverride=false
    private var subtitleRevision=1
    private var subColor = 0xFFFFFFFF.toInt()
    // Some releases ship subtitle tracks already rendered as a stereo pair (one for
    // each eye). Duplicating those per eye — right for ordinary tracks — shows four
    // copies, so the duplication has to be switchable.
    private var subStereoSource = false
    private var subBold = false
    /** Distance of the subtitle baseline from the bottom, percent of the view height. */
    private var subBottomPct = 8
    private var subsWrap: SbsFrameLayout? = null
    private lateinit var btnRw: TextView
    private lateinit var btnFf: TextView
    private lateinit var btnPrevious:TextView
    private lateinit var btnNext:TextView
    private var playGroup: LinearLayout? = null // RW/play/FF, regrouped in portrait
    private var sideGroup: LinearLayout? = null // CC + quality, regrouped in portrait
    private val screenBtns = HashMap<Int, TextView>()
    private val layoutBtns = HashMap<String, TextView>()
    private var sources: List<Pair<Int, String>> = emptyList()
    // fallback quality menu for raw intercepted streams (no feed JSON): the variant
    // heights ExoPlayer parsed out of the HLS/DASH manifest
    private var trackHeights: List<Int> = emptyList()
    private var qualityCap = 0 // 0 = adaptive
    private var screenAngle = 180 // projection: 0 = flat screen, else dome width in degrees
    private var stereo = "sbs" // eye layout: "sbs" | "tb" | "off"
    private var formatFromFeed = false // feed metadata set the format — never re-guess
    private var formatAuto = true // no manual override yet — may refine on first frame size
    private var eyeShiftDp = 0
    private var widthPct = 100
    private var heightPct = 100
    private var zoomPct = 100 // camera magnification, in tan space
    private var seekDragging = false
    private val handler = Handler(Looper.getMainLooper())
    private val hideControls = Runnable {
        if (stereoPanelInteracting) return@Runnable
        controlsBar.visibility = View.GONE
        qualityList.visibility = View.GONE
        trackScroll.visibility = View.GONE
        leftPanel.visibility = View.GONE
        rightPanel.visibility = View.GONE
        fileButtons.visibility = View.GONE
        btnScreen?.visibility = View.GONE
        settingsGear?.visibility=View.GONE
        findViewById<View>(R.id.eyePanel)?.visibility = View.GONE
        updatePhoneTransportVisibility()
    }
    private val progressTick = object : Runnable {
        override fun run() {
            updateBatteryBadge()
            if (::sbsOverlay.isInitialized) sbsOverlay.findViewWithTag<TextView>("stereoStatus")?.text = renderer.stereoStatus
            val checkpoint=android.os.SystemClock.elapsedRealtime()
            if(player?.isPlaying==true && (player?.currentPosition?:0)>=1000 && checkpoint-lastPositionCheckpoint>=10000) {
                rememberPosition();lastPositionCheckpoint=checkpoint
            }
            updateProgress()
            handler.postDelayed(this, 500)
        }
    }

    private var gyroEnabled = false
    private var dragYaw = 0f
    private var dragPitch = 0f
    private var invertVerticalDrag = false
    private var sensorYaw = 0f
    private var sensorPitch = 0f
    private var zeroYaw = 0f
    /** Percent of real head/phone rotation carried into the view; 100 = one-to-one. */
    private var headSensitivity = 100
    private var popupIsPicture = false
    private var zeroPitch = 0f
    private var yawZeroed = false // first sensor sample zeroes YAW (and only yaw)
    // glasses-IMU head tracking (Imu.kt): when on, it feeds sensorYaw/sensorPitch
    // instead of the phone sensor — recenter/drag/gyro-toggle logic stays identical
    private var headTracker: HeadTracker? = null
    private var headMode = false
    private var btnHead: TextView? = null
    private var levelView: LevelView? = null // remote-mode gyro instrument
    // live value readouts inside the remote steppers ([−  W 100  +] rows)
    private var wValue: TextView? = null
    private var zValue: TextView? = null
    private var hValue: TextView? = null
    private var wRow: LinearLayout? = null // W stepper row (portrait only)
    private var hRow: LinearLayout? = null // H stepper row (portrait only)
    private val stepperRows = mutableListOf<LinearLayout>() // resized on rotation
    // No full auto-centering on the first sensor sample: recenter() also zeroes PITCH,
    // which would capture whatever pose the phone happens to be in at launch. Laying
    // the phone down flat afterwards then reads as -90° ("looking at the floor") and
    // the video goes black. Only a deliberate long-press recenter, made once the phone
    // is where it will stay, has a meaningful pitch reference. See onSensorChanged for
    // the yaw-only zeroing that IS safe.

    override fun onCreate(savedInstanceState: Bundle?) {
        UiTheme.apply(this)
        super.onCreate(savedInstanceState)
        appearanceSignature=UiTheme.signature(this)
        getSharedPreferences("neoxr",MODE_PRIVATE).registerOnSharedPreferenceChangeListener(globalSettingsListener)
        applySubtitleSettings(SubtitleDefaults.load(this))
        subtitleRevision=SubtitleDefaults.revision(this)
        fullscreenOverCutout()
        resumePos = savedInstanceState?.getLong("pos") ?: 0L
        resumeChoiceMade = savedInstanceState?.getBoolean("resumeChoiceMade",false)?:false
        // diagnostic pass: dump every display the system exposes
        for (d in (getSystemService(DISPLAY_SERVICE) as DisplayManager).displays) {
            android.util.Log.i(
                "NeoXR",
                "display id=${d.displayId} name=${d.name} flags=0x${d.flags.toString(16)} " +
                        "mode=${d.mode} state=${d.state} valid=${d.isValid}"
            )
        }
        glassesDisplay = findGlasses()
        android.util.Log.i("NeoXR", "glassesDisplay=${glassesDisplay?.displayId}")
        // remote mode: the phone is a controller, not a video surface — let it follow
        // the grip. The manifest also follows the current user orientation, so
        // launch does not briefly force a landscape layout.
        if (glassesDisplay != null) {
            requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }
        (getSystemService(DISPLAY_SERVICE) as DisplayManager)
            .registerDisplayListener(displayListener, handler)

        // when the glasses display exists, the GL view lives on IT (via Presentation),
        // so it must be built with the presentation's display context
        val ext = glassesDisplay
        if (ext != null) presentation = Presentation(this, ext)
        renderer = VrRenderer { st ->
            android.util.Log.i("NeoXR", "GL surface ready (onSurfaceReady)")
            runOnUiThread {
                surfaceTexture = st
                if(player!=null)attachVideoSurface(st)else maybeStart()
            }
        }
        glView = GLSurfaceView(presentation?.context ?: this).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            keepScreenOn = true
        }
        // Native-resolution output on the glasses: their fastest mode at the link's
        // resolution (Glasses.bestMode — a 3840x1080 full-SBS link gives a true 1920
        // per eye) and the GL buffer pinned to physical pixels — sidesteps the scaled
        // "logical" resolution some OEM display stacks run external displays at.
        val bestMode = ext?.let { Glasses.bestMode(it) }
        if (bestMode != null) {
            pickedModeId = bestMode.modeId
            presentation?.window?.let { w ->
                w.attributes = w.attributes.apply { preferredDisplayModeId = bestMode.modeId }
            }
            glView.holder.setFixedSize(bestMode.physicalWidth, bestMode.physicalHeight)
        }
        // controls overlay: drawn SBS on the phone-only path (so it merges in the
        // mirroring glasses); a plain single copy in remote mode — the phone screen
        // is just a controller there and nobody looks at it through lenses
        sbsOverlay = SbsFrameLayout(this).apply { sbs = ext == null }
        layoutInflater.inflate(R.layout.player_controls, sbsOverlay, true)
        val root = FrameLayout(this)
        phoneRoot=root
        root.keepScreenOn = true
        if (ext == null) {
            root.addView(glView)
        } else {
            // remote mode: the phone shows an instrument, not a text dump — a
            // crosshair level whose bubbles ride the live yaw/pitch (the gyro made
            // visible), with a mono readout and one line of gesture hints
            root.setBackgroundColor(uiColor(R.color.backdrop))
            levelView = LevelView(this)
            root.addView(levelView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }
        root.addView(sbsOverlay)
        buildSidePanels()
        setContentView(root)
        sbsOverlay.visibility = View.INVISIBLE
        sbsOverlay.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                sbsOverlay.viewTreeObserver.removeOnPreDrawListener(this)
                applyRemoteDims()
                UiAppearance.apply(sbsOverlay)
                controlsLayoutReady = true
                sbsOverlay.visibility = View.VISIBLE
                showControls()
                return false // draw only after the orientation-specific layout is applied
            }
        })
        presentation?.let {
            try {
                // subtitles have to live on the GLASSES, next to the video — the
                // phone side is the remote and nobody is looking at it. Drawn by us
                // in an overlay above the GL view, doubled per eye by the wrapper.
                val glassesRoot = FrameLayout(it.context)
                glassesRoot.addView(glView, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                ))
                val subs = SbsFrameLayout(it.context).apply { sbs = !subStereoSource }
                subsWrap = subs
                subs.addView(androidx.media3.ui.SubtitleView(it.context).apply {
                    glassesSubs = this
                    styleSubtitles(this)
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    ).apply {
                        bottomMargin = (36 * resources.displayMetrics.density).toInt()
                    }
                })
                glassesRoot.addView(subs, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                ))
                it.setContentView(glassesRoot)
                it.show()
                android.util.Log.i("NeoXR", "presentation shown on display ${ext?.displayId}")
            } catch (e: Exception) {
                // The display listed itself but refuses windows. Rather than leave a
                // remote controlling nothing, move the video back onto the phone.
                android.util.Log.e("NeoXR", "presentation FAILED: $e")
                it.dismiss()
                presentation = null
                glassesDisplay = null
                levelView?.let { lv -> root.removeView(lv) }
                (glView.parent as? android.view.ViewGroup)?.removeView(glView)
                root.addView(glView, 0)
                sbsOverlay.sbs = true
                sbsOverlay.flash("Glasses output unavailable — playing on the phone")
            }
        }
        controlsBar = sbsOverlay.findViewById(R.id.controlsBar)
        sourcePath = sbsOverlay.findViewById<TextView>(R.id.sourcePath).apply {
            isSelected = true
            setTextColor(uiColor(R.color.on_surface_variant))
            setOnClickListener { showControls() }
            setOnTouchListener { _,event ->
                when(event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> handler.removeCallbacks(hideControls)
                    MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> handler.postDelayed(hideControls,4000)
                }
                false
            }
        }
        btnPlay = sbsOverlay.findViewById(R.id.btnPlay)
        favoriteButton=UiIcon(this,"star").apply {
            isEnabled=false;alpha=0.4f
            contentDescription="Favorites: loading video"
            setOnClickListener {
                val item=playbackFavorite?:return@setOnClickListener
                if(!playbackLibrary.contains(item) && intent.flags and android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION!=0 && item.url.startsWith("content:")) {
                    runCatching { contentResolver.takePersistableUriPermission(android.net.Uri.parse(item.url),android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
                playbackLibrary.toggle(item)
                refreshPlaybackFavorite()
                showControls()
                sbsOverlay.flash(if(playbackLibrary.contains(item))"Added to Favorites videos"else"Removed from Favorites videos")
            }
            sbsOverlay.findViewById<FrameLayout>(R.id.playbackFavoriteContainer).addView(this,FrameLayout.LayoutParams(-1,-1))
        }
        btnQuality = sbsOverlay.findViewById(R.id.btnQuality)
        timePos = sbsOverlay.findViewById(R.id.timePos)
        timeDur = sbsOverlay.findViewById(R.id.timeDur)
        seek = sbsOverlay.findViewById(R.id.seek)
        (seek.progressDrawable as? android.graphics.drawable.LayerDrawable)
            ?.findDrawableByLayerId(android.R.id.secondaryProgress)?.apply {
                setTint(uiColor(R.color.primary))
                alpha = 110
            }
        qualityList = sbsOverlay.findViewById(R.id.qualityList)
        trackList = sbsOverlay.findViewById(R.id.trackList)
        trackScroll = sbsOverlay.findViewById(R.id.trackScroll)

        btnPlay.setOnClickListener {
            player?.let { if (it.isPlaying) it.pause() else it.play() }
            showControls()
        }
        // relative seek: fine for both local files and streams (CLOSEST_SYNC keeps
        // local seeks instant), and the most-requested missing control
        fun seekBy(deltaMs: Long,revealControls:Boolean=true) {
            player?.let {
                if (!it.isCurrentMediaItemSeekable) {
                    sbsOverlay.flash("This video does not support seeking")
                    return@let
                }
                val dur = it.duration.coerceAtLeast(0)
                var to = it.currentPosition + deltaMs
                if (dur > 0) to = to.coerceAtMost(dur - 1000)
                it.seekTo(to.coerceAtLeast(0))
            }
            if(revealControls)showControls()
        }
        btnRw = sbsOverlay.findViewById(R.id.btnRw)
        btnFf = sbsOverlay.findViewById(R.id.btnFf)
        btnRw.setOnClickListener { seekBy(-10_000) }
        btnFf.setOnClickListener { seekBy(+10_000) }
        btnRw.text = ""
        btnFf.text = ""
        val seekIconSize = (26 * resources.displayMetrics.density).toInt()
        for ((view, forward) in listOf(btnRw to false, btnFf to true)) {
            view.contentDescription = if (forward) "Forward 10 seconds" else "Back 10 seconds"
            val drawable = SeekTenDrawable(forward, uiColor(R.color.primary), seekIconSize)
            drawable.setBounds(0,0,seekIconSize,seekIconSize)
            view.setCompoundDrawables(drawable,null,null,null)
        }
        btnRw.setOnLongClickListener { seekBy(-60_000); true }
        btnFf.setOnLongClickListener { seekBy(+300_000); true }
        if(glassesDisplay!=null)buildPhoneTransport({seekBy(it,false)},{
            player?.let{
                if(it.playbackState==Player.STATE_ENDED){it.seekTo(0);it.play()}
                else if(it.playWhenReady)it.pause()else it.play()
            }
            updateProgress()
        })

        subtitleView = sbsOverlay.findViewById<androidx.media3.ui.SubtitleView>(R.id.subtitleText)
            .apply { styleSubtitles(this); visibility = View.VISIBLE }
        btnTracks = sbsOverlay.findViewById<TextView>(R.id.btnTracks).apply {
            setOnClickListener {
                if (trackScroll.visibility == View.VISIBLE) trackScroll.visibility = View.GONE
                else { qualityList.visibility = View.GONE; buildTrackMenu() }
                showControls()
            }
        }
        sbsOverlay.findViewById<TextView>(R.id.btnPicture).setOnClickListener {
            if (trackScroll.visibility == View.VISIBLE && popupIsPicture) {
                trackScroll.visibility = View.GONE
            } else {
                qualityList.visibility = View.GONE
                buildPictureMenu()
            }
            showControls()
        }
        btnQuality.setOnClickListener {
            trackScroll.visibility = View.GONE
            if (qualityList.visibility == View.VISIBLE) qualityList.visibility = View.GONE
            else showPopup(qualityList)
            showControls()
        }
        // File-specific corrections are restored once the source is known.
        applyEyeShift()
        applyFov()
        renderer.heightScale = 1f
        val eyePanel = sbsOverlay.findViewById<View>(R.id.eyePanel)
        buildExperimentalStereoPanel()
        btn3d = sbsOverlay.findViewById(R.id.btn3d)
        btn3d.setUiBackground(R.drawable.bg_input)
        val gearSize=(20*resources.displayMetrics.density).toInt()
        val gear=SettingsGearDrawable(uiColor(R.color.primary),gearSize).apply{setBounds(0,0,gearSize,gearSize)}
        btn3d.setCompoundDrawables(gear,null,null,null)
        btn3d.compoundDrawablePadding=(4*resources.displayMetrics.density).toInt()
        applyRemoteDims()
        btn3d.setOnClickListener {
            eyePanel.visibility =
                if (eyePanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            fitEyePanel()
            showControls()
        }
        sbsOverlay.findViewById<TextView>(R.id.btnEyeMinus).setOnClickListener { adjustEyeShift(-2) }
        sbsOverlay.findViewById<TextView>(R.id.btnEyePlus).setOnClickListener { adjustEyeShift(2) }
        sbsOverlay.findViewById<TextView>(R.id.btnHMinus).setOnClickListener { adjustHeight(-5) }
        sbsOverlay.findViewById<TextView>(R.id.btnHPlus).setOnClickListener { adjustHeight(+5) }
        sbsOverlay.findViewById<TextView>(R.id.btnMono).apply {
            visibility = View.VISIBLE
            setOnClickListener { toggleSingle() }
        }
        sbsOverlay.findViewById<TextView>(R.id.btnRemember).setOnClickListener {
            if (!getSharedPreferences("neoxr", MODE_PRIVATE).getBoolean("rememberFiles", true)) {
                sbsOverlay.flash("Enable remembering in Settings first")
                return@setOnClickListener
            }
            rememberSettings = !rememberSettings
            settingsStore.setEnabled(settingsKey, rememberSettings)
            refreshSettingsLabels()
            showControls()
        }
        sbsOverlay.findViewById<TextView>(R.id.btnAmbient).setOnClickListener {
            ambientStep = (ambientStep + 1) % AMBIENT_STEPS.size
            renderer.ambientLevel = AMBIENT_STEPS[ambientStep]
            refreshSettingsLabels()
            showControls()
        }
        refreshSettingsLabels()
        sbsOverlay.findViewById<TextView>(R.id.btnWMinus).setOnClickListener { adjustWidth(-5) }
        sbsOverlay.findViewById<TextView>(R.id.btnWPlus).setOnClickListener { adjustWidth(+5) }
        sbsOverlay.findViewById<TextView>(R.id.btnEyeSwap).setOnClickListener { btn ->
            // Some sources ship the eyes in reverse order.
            renderer.swapEyes = !renderer.swapEyes
            (btn as TextView).setTextColor(
                uiColor(if (renderer.swapEyes) R.color.primary else R.color.on_surface)
            )
            showControls()
        }

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, value: Int, fromUser: Boolean) {
                if (fromUser) timePos.text = Deo.formatDuration(value)
            }

            override fun onStartTrackingTouch(sb: SeekBar) {
                seekDragging = true
                handler.removeCallbacks(hideControls)
            }

            override fun onStopTrackingTouch(sb: SeekBar) {
                seekDragging = false
                player?.let {
                    // surface the reason instead of a silently dead slider
                    if (it.isCurrentMediaItemSeekable) it.seekTo(sb.progress * 1000L)
                    else sbsOverlay.flash("This video does not support seeking")
                }
                showControls()
            }
        })

        val gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                dragYaw += dx * 0.12f
                dragPitch += dy * 0.12f * if(invertVerticalDrag) 1f else -1f
                applyView()
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                // A tap reveals the controls again after their four-second timeout.
                if (controlsBar.visibility == View.VISIBLE) {
                    handler.removeCallbacks(hideControls)
                    hideControls.run()
                } else {
                    showControls()
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                recenter()
                applyView()
                saveVideoSettings()
                sbsOverlay.flash("View centered")
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                recenter()
                applyView()
                saveVideoSettings()
            }
        })
        // look-around gestures: on the GL view itself when it is on the phone, on the
        // whole phone screen (acting as a touchpad) when the video is on the glasses
        (if (glassesDisplay == null) glView else root).setOnTouchListener { _, ev ->
            gestures.onTouchEvent(ev)
            true
        }
        showControls() // show immediately while loading; restart the timer when playback begins

        // local video handed over by the system: a file manager's "Open with"
        // (ACTION_VIEW) or the share sheet (ACTION_SEND). Format is guessed from the
        // real file name (SAF content:// URIs are opaque — resolve DISPLAY_NAME),
        // then refined from the frame aspect like any intercepted stream.
        val extUri: android.net.Uri? = when (intent.action) {
            android.content.Intent.ACTION_VIEW -> intent.data
            android.content.Intent.ACTION_SEND ->
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM)
            else -> null
        }
        if (extUri != null) {
            val (angle, layout) = Deo.guessFormat(displayName(extUri) ?: extUri.toString())
            setFormat(angle, layout)
            streamUrl = extUri.toString()
            buildQualityList()
            maybeStart()
            return
        }

        // direct stream handed over from the in-app browser — no DeoVR JSON involved.
        // Guess the format from URL tokens now; refined once from the real frame size
        // when the decoder reports it (onVideoSizeChanged), unless overridden manually.
        intent.getStringExtra("stream")?.let { url ->
            val (angle, layout) = Deo.guessFormat(url)
            setFormat(angle, layout)
            streamUrl = url
            buildQualityList()
            maybeStart()
            return
        }

        thread {
            try {
                val vi = fetchVideoInfo(intent.getStringExtra("videoUrl"), intent.getStringExtra("json"))
                runOnUiThread {
                    formatFromFeed = true
                    feedTitle=vi.title
                    setFormat(vi.angleDeg, vi.stereo)
                    streamUrl = vi.url
                    sources = vi.sources
                    buildQualityList()
                    maybeStart()
                }
            } catch (e: Exception) {
                // shown in-layout so it is readable in the glasses; Back exits
                runOnUiThread { sbsOverlay.flash("Error: ${e.message}") }
            }
        }
    }

    private fun fetchVideoInfo(videoUrl: String?, inlineJson: String?): VideoInfo {
        for (attempt in 0..2) {
            try {
                val body = if (attempt == 0 && inlineJson != null) inlineJson
                    else Deo.httpGet(requireNotNull(videoUrl))
                return Deo.parseVideo(body)
            } catch (error: Exception) {
                if (attempt == 2 || videoUrl == null || error.message?.contains("Premium") == true) throw error
                Thread.sleep(600)
            }
        }
        error("No video source")
    }

    private fun stopHeadTracking() {
        if (!headMode) return
        headMode = false
        headTracker?.stop()
        headTracker = null
        btnHead?.let { mark(it, false) }
    }

    private var stereoPanelInteracting=false

    private fun buildExperimentalStereoPanel() {
        val panel=(sbsOverlay.findViewById<android.widget.ScrollView>(R.id.eyePanel).getChildAt(0) as LinearLayout)
        val d=resources.displayMetrics.density
        btnGyro=android.widget.Button(this).apply {
            text="Gyro Off";textSize=14f;isAllCaps=false;setUiBackground(R.drawable.bg_input)
            setOnClickListener{toggleGyro(true)}
        }
        panel.addView(btnGyro,0,LinearLayout.LayoutParams(-1,(48*d).toInt()))
        refreshGyroButtons()
        fun text(value:String,tagValue:String?=null,action:(()->Unit)?=null):TextView = TextView(this).apply {
            text=value;tag=tagValue;textSize=14f
            setTextColor(uiColor(R.color.on_surface))
            setPadding((14*d).toInt(),(10*d).toInt(),(14*d).toInt(),(10*d).toInt())
            if(action!=null) { minHeight=(48*d).toInt();setOnClickListener{action();refreshExperimentalStereoPanel();showControls()} }
        }
        panel.addView(text("", "fixed3dStatus"))
        applyEyeShift()
        panel.addView(text("Experimental stereoscopic image"))
        panel.addView(text("", "stereoEnable") {
            renderer.experimentalStereo=!renderer.experimentalStereo;renderer.compareOriginal=false
        })
        panel.addView(text("", "stereoPacking") { renderer.fullStereo=!renderer.fullStereo })
        fun slider(tagValue:String,maxValue:Int,action:(Int)->Unit) {
            panel.addView(text("",tagValue+"Label"))
            panel.addView(SeekBar(this).apply {
                tag=tagValue;max=maxValue
                contentDescription=if(tagValue=="stereoConvergence")"3D Convergence" else "3D Depth"
                setPadding((14*d).toInt(),0,(14*d).toInt(),0)
                setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb:SeekBar,value:Int,fromUser:Boolean) {
                        if(fromUser) { action(value);renderer.compareOriginal=false;refreshExperimentalStereoPanel();saveVideoSettings() }
                    }
                    override fun onStartTrackingTouch(sb:SeekBar) { stereoPanelInteracting=true;handler.removeCallbacks(hideControls) }
                    override fun onStopTrackingTouch(sb:SeekBar) { stereoPanelInteracting=false;showControls() }
                })
            },LinearLayout.LayoutParams(-1,(48*d).toInt()))
        }
        slider("stereoConvergence",400){renderer.stereoConvergence=(it-200)/10000f}
        slider("stereoDepth",100){renderer.stereoDepth=(it+50)/100f}
        panel.addView(text("", "stereoCompare") { renderer.compareOriginal=!renderer.compareOriginal })
        panel.addView(text("Reset experimental settings") {
            renderer.experimentalStereo=false;renderer.compareOriginal=false
            renderer.stereoConvergence=0f;renderer.stereoDepth=1f
        })
        panel.addView(text("Save for this file") {
            if(!getSharedPreferences("neoxr",MODE_PRIVATE).getBoolean("rememberFiles",true)) {
                sbsOverlay.flash("Enable Remember settings in Settings first")
            } else {
                if(!rememberSettings) { rememberSettings=true;settingsStore.setEnabled(settingsKey,true) }
                saveVideoSettings();refreshSettingsLabels();sbsOverlay.flash("File settings saved")
            }
        })
        panel.addView(text("","stereoStatus"))
        panel.addView(text("Depth 100% is unchanged. Analysis uses rectified stereo pairs; uncertain regions keep their original depth. May cause artifacts or lower frame rate. Off and Original bypass all experimental processing. Existing 3D and picture controls remain active."))
        refreshExperimentalStereoPanel()
    }

    private fun refreshExperimentalStereoPanel() {
        fun label(tag:String,value:String) { sbsOverlay.findViewWithTag<TextView>(tag)?.text=value }
        label("stereoEnable","Experimental processing: "+if(renderer.experimentalStereo)"On"else"Off")
        label("stereoPacking","Source packing: "+if(renderer.fullStereo)"Full SBS / Full OU"else"Half SBS / Half OU (legacy)")
        label("stereoConvergenceLabel",String.format(java.util.Locale.ENGLISH,"3D Convergence: %+.2f%%",renderer.stereoConvergence*100))
        label("stereoDepthLabel","3D Depth: ${(renderer.stereoDepth*100).toInt()}%")
        label("stereoCompare","Compare: "+if(renderer.compareOriginal)"Original"else"Processed")
        sbsOverlay.findViewWithTag<SeekBar>("stereoConvergence")?.progress=kotlin.math.round(renderer.stereoConvergence*10000+200).toInt()
        sbsOverlay.findViewWithTag<SeekBar>("stereoDepth")?.progress=kotlin.math.round(renderer.stereoDepth*100-50).toInt()
    }

    private fun fitEyePanel() {
        val panel = sbsOverlay.findViewById<android.widget.ScrollView>(R.id.eyePanel)
        val lp = panel.layoutParams as FrameLayout.LayoutParams
        val d = resources.displayMetrics.density
        val available = (sbsOverlay.height - lp.bottomMargin - (48 * d).toInt())
            .coerceAtLeast((80 * d).toInt())
        val width = (sbsOverlay.width - lp.marginStart - lp.marginEnd).coerceAtLeast(1)
        panel.getChildAt(0).measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        lp.height = minOf(available, panel.getChildAt(0).measuredHeight)
        panel.layoutParams = lp
    }

    private fun toggleSingle() {
        renderer.monoOutput = !renderer.monoOutput
        applyOutput()
        showControls()
    }

    private fun applyOutput() {
        sbsOverlay.sbs = glassesDisplay == null && !renderer.monoOutput
        subsWrap?.sbs = !renderer.monoOutput && !subStereoSource
        refreshSettingsLabels()
    }

    private fun refreshSettingsLabels() {
        refreshGyroButtons()
        mark(btnSingle, renderer.monoOutput)
        sbsOverlay.findViewById<TextView>(R.id.btnMono).text =
            "Output: " + if (renderer.monoOutput) "single view" else "stereo pair"
        sbsOverlay.findViewById<TextView>(R.id.btnRemember).apply {
            val global = getSharedPreferences("neoxr", MODE_PRIVATE).getBoolean("rememberFiles", true)
            text = "Remember settings: " + if (rememberSettings && global) "on" else "off"
            alpha = if (global) 1f else 0.4f
            setTextColor(uiColor(if (rememberSettings) R.color.primary else R.color.on_surface_variant))
        }
        sbsOverlay.findViewById<TextView>(R.id.btnAmbient).text =
            "Ambient glow: " + AMBIENT_NAMES[ambientStep]
    }

    private fun trackParametersString(): String? = runCatching {
        player?.trackSelectionParameters?.let { parameters ->
        val parcel = android.os.Parcel.obtain()
        try {
            parcel.writeBundle(parameters.toBundle())
            android.util.Base64.encodeToString(parcel.marshall(), android.util.Base64.NO_WRAP)
        } finally { parcel.recycle() }
        }
    }.getOrNull()

    private fun decodeTrackParameters(encoded: String): androidx.media3.common.TrackSelectionParameters? =
        runCatching {
            val bytes = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
            val parcel = android.os.Parcel.obtain()
            try {
                parcel.unmarshall(bytes, 0, bytes.size)
                parcel.setDataPosition(0)
                parcel.readBundle(javaClass.classLoader)?.let {
                    androidx.media3.common.TrackSelectionParameters.fromBundle(it)
                }
            } finally { parcel.recycle() }
        }.getOrNull()

    private fun saveVideoSettings() {
        if (!settingsLoaded || applyingSettings || changingFile || !rememberSettings ||
            !getSharedPreferences("neoxr", MODE_PRIVATE).getBoolean("rememberFiles", true)) return
        val data = org.json.JSONObject()
            .put("angle", screenAngle).put("stereo", stereo).put("auto", formatAuto)
            .put("single", renderer.monoOutput).put("gyro", gyroEnabled)
            .put("head", wantHeadTracking)
            .put("zoom", zoomPct).put("width", widthPct).put("height", heightPct)
            .put("depth", eyeShiftDp).put("swap", renderer.swapEyes)
            .put("experimentalStereo", renderer.experimentalStereo)
            .put("stereoConvergence", renderer.stereoConvergence.toDouble())
            .put("stereoDepth", renderer.stereoDepth.toDouble())
            .put("fullStereo", renderer.fullStereo)
            .put("yaw", dragYaw).put("pitch", dragPitch)
            .put("black", renderer.blackLevel.toDouble())
            .put("brightness", renderer.brightness.toDouble())
            .put("contrast", renderer.contrast.toDouble()).put("gamma", renderer.gamma.toDouble())
            .put("glow", ambientStep).put("glowWidth", renderer.ambientInset.toDouble())
            .put("sensitivity", headSensitivity)
            .put("subSize", subSizeSp).put("subColor", subColor).put("subBold", subBold)
            .put("subStereo", subStereoSource).put("subBottom", subBottomPct)
            .put("subBackground",subBackground).put("subtitleOverride",subtitleOverride)
            .put("subtitleRevision",subtitleRevision)
            .put("qualityCap", qualityCap)
            .put("trackChoices", trackChoices)
        if (sources.isNotEmpty()) data.put("qualityUrl", streamUrl)
        (trackParametersString() ?: settingsStore.load(settingsKey)?.optString("tracks"))
            ?.takeIf { it.isNotEmpty() }?.let { data.put("tracks", it) }
        settingsStore.save(settingsKey, data)
    }

    private fun restoreVideoSettings() {
        if (settingsLoaded) return
        settingsLoaded = true
        defaultSourceUrl = streamUrl
        rememberSettings = settingsStore.isEnabled(settingsKey) &&
            getSharedPreferences("neoxr", MODE_PRIVATE).getBoolean("rememberFiles", true)
        val data = if (rememberSettings) settingsStore.load(settingsKey) ?: org.json.JSONObject() else org.json.JSONObject()
        applyVideoSettings(data)
        if (wantHeadTracking && glassesDisplay != null) handler.post {
            if (!isFinishing && !changingFile && !headMode) toggleHead()
        }
    }

    private fun applyVideoSettings(data: org.json.JSONObject) {
        applyingSettings = true
        try {
            formatAuto = data.optBoolean("auto", true)
            setFormat(data.optInt("angle", defaultAngle), data.optString("stereo", defaultStereo))
            renderer.monoOutput = data.optBoolean("single", false)
            renderer.swapEyes = data.optBoolean("swap", false)
            gyroEnabled = data.optBoolean("gyro", false)
            wantHeadTracking = data.optBoolean("head", false)
            zoomPct = data.optInt("zoom", 100).coerceIn(50, 300)
            widthPct = data.optInt("width", 100).coerceIn(50, 200)
            heightPct = data.optInt("height", 100).coerceIn(50, 200)
            eyeShiftDp = data.optInt("depth", 0).coerceIn(-30, 30)
            renderer.experimentalStereo = data.optBoolean("experimentalStereo", false)
            renderer.stereoConvergence = data.optDouble("stereoConvergence", 0.0).toFloat().let { if(it.isFinite())it.coerceIn(-0.02f,0.02f) else 0f }
            renderer.stereoDepth = data.optDouble("stereoDepth", 1.0).toFloat().let { if(it.isFinite())it.coerceIn(0.5f,1.5f) else 1f }
            renderer.fullStereo = data.optBoolean("fullStereo", false)
            renderer.compareOriginal = false
            refreshExperimentalStereoPanel()
            dragYaw = data.optDouble("yaw", 0.0).toFloat()
            dragPitch = data.optDouble("pitch", 0.0).toFloat()
            renderer.blackLevel = data.optDouble("black", 0.0).toFloat()
            renderer.brightness = data.optDouble("brightness", 0.0).toFloat()
            renderer.contrast = data.optDouble("contrast", 1.0).toFloat()
            renderer.gamma = data.optDouble("gamma", 1.0).toFloat()
            ambientStep = data.optInt("glow", 0).coerceIn(0, AMBIENT_STEPS.lastIndex)
            renderer.ambientLevel = AMBIENT_STEPS[ambientStep]
            renderer.ambientInset = data.optDouble("glowWidth", 0.86).toFloat()
            headSensitivity = data.optInt("sensitivity", 100)
            subtitleRevision=SubtitleDefaults.revision(this)
            subtitleOverride=SubtitleSettings.hasOverride(data,subtitleRevision)
            applySubtitleSettings(SubtitleSettings.forFile(SubtitleDefaults.load(this),data,subtitleRevision))
            qualityCap = data.optInt("qualityCap", 0)
            trackChoices = data.optJSONObject("trackChoices") ?: org.json.JSONObject()
            restoredTrackTypes.clear()
            restoredTrackParameters = data.optString("tracks").takeIf { it.isNotEmpty() }
                ?.let { decodeTrackParameters(it) }
            sources.firstOrNull { it.second == data.optString("qualityUrl") }?.let { streamUrl = it.second }
            renderer.widthScale = widthPct / 100f
            renderer.heightScale = heightPct / 100f
            applyEyeShift()
            applyFov()
            wValue?.text = "W $widthPct"
            hValue?.text = "H $heightPct"
            zValue?.text = "Z $zoomPct"
            sbsOverlay.findViewById<TextView>(R.id.txtW).text = "W $widthPct"
            sbsOverlay.findViewById<TextView>(R.id.txtH).text = "H $heightPct"
            sbsOverlay.findViewById<TextView>(R.id.btnEyeSwap).setTextColor(
                uiColor(if (renderer.swapEyes) R.color.primary else R.color.on_surface))
            listOfNotNull(subtitleView, glassesSubs).forEach { styleSubtitles(it) }
            applyOutput()
            applyView()
            buildQualityList()
        } finally { applyingSettings = false }
    }

    /** Remap saved choices to the new decoder's groups, whose metadata may differ. */
    private fun restoreTrackChoices(tracks: Tracks) {
        val p = player ?: return
        var builder: androidx.media3.common.TrackSelectionParameters.Builder? = null
        for (type in listOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_TEXT)) {
            if (type in restoredTrackTypes) continue
            val choice = trackChoices.optJSONObject(type.toString()) ?: continue
            val groups = tracks.groups.filter { it.type == type }
            if (groups.isEmpty()) continue
            val matches = groups.flatMap { group ->
                (0 until group.length).map { group to it }
            }.filter { (group, index) ->
                val format = group.getTrackFormat(index)
                choice.optString("id").isNotEmpty() && format.id == choice.optString("id") &&
                    (format.language ?: "") == choice.optString("language") &&
                    (format.label ?: "") == choice.optString("label")
            }
            val selected = matches.singleOrNull() ?: groups.getOrNull(choice.optInt("group", -1))
                ?.let { group -> choice.optInt("index", -1).takeIf { it in 0 until group.length }
                    ?.let { group to it } }
            restoredTrackTypes.add(type)
            if (selected != null && selected.first.isTrackSupported(selected.second)) {
                val parameters = builder ?: p.trackSelectionParameters.buildUpon().also { builder = it }
                parameters.setOverrideForType(androidx.media3.common.TrackSelectionOverride(
                    selected.first.mediaTrackGroup, selected.second))
            }
        }
        builder?.let { p.trackSelectionParameters = it.build() }
    }


    private fun resetVideoSettings() {
        if (!settingsLoaded) return
        if (headMode) {
            headMode = false
            headTracker?.stop()
            headTracker = null
            btnHead?.let { mark(it, false) }
        }
        rememberSettings = true
        settingsStore.reset(settingsKey)
        val defaultUrl = defaultSourceUrl
        applyVideoSettings(org.json.JSONObject())
        player?.let { p ->
            p.trackSelectionParameters = androidx.media3.common.TrackSelectionParameters.Builder(this).build()
            audioDisabled = false
            if (defaultUrl != null && defaultUrl != streamUrl) {
                streamUrl = defaultUrl
                updateSourcePath(defaultUrl)
                p.setMediaItem(MediaItem.fromUri(defaultUrl), p.currentPosition)
                p.prepare()
            }
        }
        listOfNotNull(subtitleView, glassesSubs).forEach { it.setCues(emptyList()) }
        trackScroll.visibility = View.GONE
        sbsOverlay.findViewById<View>(R.id.eyePanel).visibility = View.GONE
        showControls()
        sbsOverlay.flash("File settings reset")
    }


    private fun changeFile(url: String) {
        if (changingFile) return
        rememberPosition()
        saveVideoSettings()
        changingFile = true
        if(BackgroundPlayback.owns(player))BackgroundPlayback.stop(this)else player?.release()
        player = null
        // A fresh player resets all per-video state; finishing this one keeps
        // Back pointed at the folder rather than previously played files.
        val next = android.content.Intent(this, PlayerActivity::class.java).apply {
            putExtra("fileQueue", this@PlayerActivity.intent.getStringExtra("fileQueue"))
            putExtra("browserFolder", this@PlayerActivity.intent.getStringExtra("browserFolder"))
            putExtra("browserKind", this@PlayerActivity.intent.getStringExtra("browserKind"))
            putExtra("browserVolume", this@PlayerActivity.intent.getStringExtra("browserVolume"))
            if (Smb.isSmb(url)) putExtra("stream", url)
            else { action = android.content.Intent.ACTION_VIEW; data = android.net.Uri.parse(url) }
        }
        startActivity(next)
        finish()
    }

    private fun updateSourcePath(url:String) {
        val generation=++sourcePathGeneration
        val uri=android.net.Uri.parse(url)
        if(uri.scheme!="content") {
            sourcePath.text=if(uri.scheme=="file")uri.path?:url else PlaybackPath.address(url)
            sourcePath.contentDescription=sourcePath.text
            return
        }
        sourcePath.text=intent.getStringExtra("displayTitle")?:"Loading file path…"
        thread {
            val name=displayName(uri)?:intent.getStringExtra("displayTitle")?:uri.lastPathSegment.orEmpty()
            val diskPath=runCatching {
                contentResolver.query(uri,arrayOf("_data"),null,null,null)?.use { cursor ->
                    if(cursor.moveToFirst())cursor.getString(0)?.takeIf{it.isNotBlank()} else null
                }
            }.getOrNull()
            val resolved=diskPath?:runCatching {
                if(uri.authority=="com.android.externalstorage.documents") {
                    val document=android.provider.DocumentsContract.getDocumentId(uri)
                    val volume=document.substringBefore(':')
                    @Suppress("DEPRECATION")
                    val root=if(volume=="primary")android.os.Environment.getExternalStorageDirectory().absolutePath else "/storage/$volume"
                    PlaybackPath.join(root,document.substringAfter(':'))
                } else null
            }.getOrNull()?:intent.getStringExtra("browserFolder")?.takeIf{it.isNotEmpty()}?.let{folder->
                val volume=intent.getStringExtra("browserVolume")?:"external_primary"
                @Suppress("DEPRECATION")
                val root=if(volume in listOf("external_primary","primary","external"))android.os.Environment.getExternalStorageDirectory().absolutePath else "/storage/$volume"
                PlaybackPath.join(PlaybackPath.join(root,folder),name)
            }?:PlaybackPath.address(url)+" · "+name
            runOnUiThread {
                if(!isDestroyed && !isFinishing && generation==sourcePathGeneration) {
                    resumeSource?.text=resolved
                    sourcePath.text=resolved
                    sourcePath.contentDescription=resolved
                    sourcePath.isSelected=true
                }
            }
        }
    }

    private fun findGlasses(): Display? = Glasses.find(this)

    /** Real file name behind a SAF content:// URI (they are opaque otherwise). */
    private fun displayName(uri: android.net.Uri): String? = try {
        contentResolver.query(
            uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null
        )?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment
    } catch (e: Exception) {
        uri.lastPathSegment
    }

    // Plugging/unplugging mid-play moves the whole pipeline (GL context, surface,
    // player) between screens — a clean recreate is the reliable way; the playback
    // position rides along in the saved state.
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = maybeSwitchOutput()
        override fun onDisplayRemoved(displayId: Int) = maybeSwitchOutput()
        override fun onDisplayChanged(displayId: Int) {
            // the glasses' 3D/SBS menu toggle can move the link to another resolution
            // on the fly: rebuild for it. Whether a full-width SBS mode is offered at
            // all depends on the host's DP stack.
            if (displayId != glassesDisplay?.displayId) return
            val best = glassesDisplay?.let { Glasses.bestMode(it) } ?: return
            if (pickedModeId != 0 && best.modeId != pickedModeId) recreate()
        }
    }
    private var pickedModeId = 0 // display mode this session was built for

    private fun maybeSwitchOutput() {
        android.util.Log.i(
            "NeoXR",
            "display change: now=${findGlasses()?.displayId} was=${glassesDisplay?.displayId}"
        )
        if ((findGlasses() == null) != (glassesDisplay == null)) recreate()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong("pos", player?.currentPosition ?: resumePos)
        outState.putBoolean("resumeChoiceMade",resumeChoiceMade)
    }

    private fun maybeStart() {
        if (changingFile || isFinishing || isDestroyed) return
        android.util.Log.i(
            "NeoXR",
            "maybeStart: surface=${surfaceTexture != null} url=${streamUrl != null} player=${player != null}"
        )
        val st = surfaceTexture ?: return
        if (streamUrl == null || player != null) return
        restoreVideoSettings()
        val url = streamUrl ?: return
        preparePlaybackFavorite(defaultSourceUrl?:url)
        val ongoing=BackgroundPlayback.adopt(this,playbackIdentity)
        if(ongoing!=null){resumeChoiceMade=true;historyRecorded=true}
        if(!resumeChoiceMade) {
            val saved=positions.get(playbackIdentity) ?: positions.get(url)
            if(saved?.canResume==true) {
                if(!resumeChoicePending) {
                    resumeChoicePending=true
                    showResumeChoice(saved)
                }
                return
            }
            resumeChoiceMade=true
            resumePos=0
        }
        videoSurface = Surface(st)
        if(ongoing==null)BackgroundPlayback.stop(this)
        player = (ongoing ?: ExoPlayer.Builder(applicationContext)
            // network shares are read by our own SMB source; everything else goes
            // through media3's default set (http, file, content, asset)
            .setMediaSourceFactory(
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
                    if (Smb.isSmb(url)) Smb.Source.Factory()
                    else androidx.media3.datasource.DefaultDataSource.Factory(applicationContext)
                )
            )
            // prefer the bundled FFmpeg decoders: most phones have no hardware
            // decoder for AC-3, E-AC-3, DTS or TrueHD, which are what film rips use
            .setRenderersFactory(
                androidx.media3.exoplayer.DefaultRenderersFactory(applicationContext)
                    .setExtensionRendererMode(
                        androidx.media3.exoplayer.DefaultRenderersFactory
                            .EXTENSION_RENDERER_MODE_PREFER
                    )
            )
            // proper media-app citizenship: request audio focus (pause when another
            // app plays, duck for notifications) and stop on headphone unplug
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()).apply {
            // local hi-res files often have sparse keyframes (5-10 s GOPs): an exact
            // seek decodes the whole GOP and looks frozen for seconds — snap to the
            // nearest sync frame instead (streams are unaffected, segments align)
            if(ongoing==null)restoredTrackParameters?.let { trackSelectionParameters = it }
            setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
            setVideoSurface(videoSurface)
            // resumePos is set on a recreate (glasses plugged in mid-video); a fresh
            // open falls back to where this video was last left
            val start = resumePos
            if(ongoing==null)setMediaItem(MediaItem.fromUri(url), start)
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state:Int) {
                    if(state==Player.STATE_ENDED)positions.save(playbackIdentity,0,duration.coerceAtLeast(0),true)
                }
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    updateProgress()
                    if (isPlaying && !historyRecorded) {
                        historyRecorded = true
                        val uri = intent.data
                        val title = playbackFavorite?.name ?: intent.getStringExtra("displayTitle")
                            ?: uri?.let { displayName(it) }
                            ?: android.net.Uri.parse(url).lastPathSegment ?: "Video"
                        LibraryStore(this@PlayerActivity).record(intent,title,url)
                    }
                    if (isPlaying && !startupControlsShown && activityResumed) {
                        startupControlsShown = true
                        showControls()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    android.util.Log.e("NeoXR", "player error: $error", error)
                    // A codec the device cannot decode kills the whole playback,
                    // even when only the audio track is at fault (AC-3 and DTS are
                    // the usual ones). Drop audio, keep the video running, and say so.
                    val audioCodec = error.errorCode ==
                            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                            error.message?.contains("AudioRenderer", true) == true
                    if (audioCodec && !audioDisabled) {
                        audioDisabled = true
                        player?.let { p ->
                            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                                .build()
                            p.prepare()
                            p.play()
                        }
                        sbsOverlay.flash("This audio track is not supported — playing without sound")
                        return
                    }
                    // include the error code: the message alone is often a generic
                    // "Source error" and the code is what identifies the real cause
                    sbsOverlay.flash(
                        "Player error: ${error.errorCodeName}\n${error.message}"
                    )
                }

                // subtitles come as cues because the video itself lives in a GL
                // texture — ExoPlayer's own subtitle view has nothing to draw on
                override fun onCues(cues: androidx.media3.common.text.CueGroup) {
                    // whichever surface currently shows the video gets the subtitles
                    val target = glassesSubs ?: subtitleView
                    target?.let {
                        it.setCues(cues.cues)
                        it.visibility = View.VISIBLE
                    }
                }

                override fun onTracksChanged(tracks: Tracks) {
                    restoreTrackChoices(tracks)
                    // the CC button only earns its place when there is a choice:
                    // more than one audio track, or any subtitles at all
                    val audio = tracks.groups.count { it.type == C.TRACK_TYPE_AUDIO }
                    val text = tracks.groups.count { it.type == C.TRACK_TYPE_TEXT }
                    btnTracks?.visibility =
                        if (audio > 1 || text > 0) View.VISIBLE else View.GONE
                    // feed sources win: they are separate URLs, not manifest variants
                    if (sources.isNotEmpty()) return
                    trackHeights = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                        .flatMap { g -> (0 until g.length).map { g.getTrackFormat(it).height } }
                        .filter { it > 0 }.distinct().sortedDescending()
                    buildQualityList()
                }

                override fun onVideoSizeChanged(size: VideoSize) {
                    // the flat screen needs the frame shape to keep its proportions
                    renderer.setVideoSize(size.width, size.height)
                    // metadata-less streams only: refine the URL guess once with the
                    // real frame aspect, then leave the format alone (manual wins)
                    if (size.width == 0 || formatFromFeed) return
                    val name = intent.data?.let { displayName(it) } ?: streamUrl ?: return
                    val (angle, layout) = Deo.guessFormat(name, size.width, size.height)
                    defaultAngle = angle
                    defaultStereo = layout
                    if (!formatAuto) return
                    setFormat(angle, layout)
                    saveVideoSettings()
                }
            }.also{uiPlayerListener=it})
            applyAudioOutput(this)
            if(ongoing==null){prepare();playWhenReady = true}
        }
        if(ongoing!=null)player?.let { p ->
            renderer.setVideoSize(p.videoSize.width,p.videoSize.height)
            uiPlayerListener?.onTracksChanged(p.currentTracks)
            uiPlayerListener?.onCues(p.currentCues)
        }
        if(activityResumed){MiniPlayer.playerResumed(this);syncBackgroundPlayback()}
    }

    /** Applies projection + eye layout to the renderer and highlights the side buttons. */
    private fun setFormat(angle: Int, layout: String) {
        if (!settingsLoaded) { defaultAngle = angle; defaultStereo = layout }
        screenAngle = angle
        stereo = layout
        renderer.configure(angle, layout)
        applyEyeShift()
        player?.videoSize?.let { renderer.setVideoSize(it.width, it.height) }
        for ((a, b) in screenBtns) mark(b, a == angle)
        for ((l, b) in layoutBtns) mark(b, l == layout)
    }

    /** Active format button wears the brand beam on its edge, same as the list rows. */
    private fun mark(b: TextView, on: Boolean) {
        b.setUiBackground(if (on) R.drawable.bg_row_active else R.drawable.bg_input)
        b.setTextColor(uiColor(if (on) R.color.on_surface else R.color.on_surface_variant))
    }

    /**
     * Format buttons: two columns at the layout edges INSIDE the SBS overlay, so the
     * glasses show them to both eyes (drawn twice, like the control bar); anything
     * placed outside the overlay is invisible in stereo. One direct button per mode,
     * no cycling. Raised above the bottom bar so playback controls and the quality
     * list stay reachable.
     */
    private fun buildSidePanels() {
        val d = resources.displayMetrics.density
        // remote mode has the whole phone screen to itself — roomier cells, column
        // captions, medium type. The SBS-overlay path keeps the tight 36dp budget
        // (7 rows must clear the bar on a ~360dp-tall landscape screen).
        val remote = glassesDisplay != null
        fun column(gravity: Int, caption: String) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // bottom-anchored, both columns aligned just above the bar. NOT
            // CENTER_VERTICAL: FrameLayout shifts a centered child up by the FULL
            // bottomMargin (not half of it), which threw the columns off the top.
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                gravity or Gravity.BOTTOM
            ).apply {
                marginStart = ((if (remote) 14 else 8) * d).toInt()
                marginEnd = ((if (remote) 14 else 8) * d).toInt()
                bottomMargin = (92 * d).toInt() // bar is ~60dp deep incl. its margin
            }
            if (remote) {
                addView(TextView(this@PlayerActivity).apply {
                    text = caption
                    textSize = 9f
                    typeface = android.graphics.Typeface.MONOSPACE
                    letterSpacing = 0.22f
                    // setGravity: the column() parameter `gravity` shadows the property
                    setGravity(Gravity.CENTER)
                    setTextColor(uiColor(R.color.on_surface_variant))
                }, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (6 * d).toInt() })
            }
            visibility = View.GONE
            sbsOverlay.addView(this)
        }
        fun button(parent: LinearLayout, label: String, onClick: () -> Unit) =
            TextView(this).apply {
                text = label
                textSize = if (remote) 14f else 12f
                if (remote) typeface = android.graphics.Typeface.create(
                    "sans-serif-medium", android.graphics.Typeface.NORMAL
                )
                gravity = Gravity.CENTER
                setTextColor(uiColor(R.color.on_surface))
                setUiBackground(R.drawable.bg_input)
                layoutParams = LinearLayout.LayoutParams(
                    ((if (remote) 100 else 84) * d).toInt(),
                    ((if (remote) 44 else 36) * d).toInt()
                ).apply { topMargin = ((if (remote) 4 else 3) * d).toInt() }
                setOnClickListener { onClick() }
                parent.addView(this)
            }

        leftPanel = column(Gravity.START, "SCREEN")
        button(leftPanel, "Reset") { resetVideoSettings() }
        btnSingle = button(leftPanel, "Single") { toggleSingle() }
        for ((angle, label) in listOf(0 to "Flat", 90 to "Wide", 180 to "180°", 360 to "360°")) {
            screenBtns[angle] = button(leftPanel, label) {
                formatAuto = false
                setFormat(angle, stereo)
                showControls()
            }
        }
        // Head tracking needs the glasses anyway, so this row only exists in remote
        // mode — the phone-SBS overlay keeps its 4-row budget. It sits under its own
        // caption: testers kept reading it as a fifth projection mode and never
        // found the feature.
        if (glassesDisplay != null) {
            // compact caption: the landscape column budget is tight (5 rows must
            // clear the bar on a ~353dp screen), so this adds ~15dp, not ~26dp
            leftPanel.addView(TextView(this).apply {
                text = "LOOK"
                textSize = 8f
                typeface = android.graphics.Typeface.MONOSPACE
                letterSpacing = 0.22f
                setGravity(Gravity.CENTER)
                setTextColor(uiColor(R.color.on_surface_variant))
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (5 * d).toInt() })
            btnHead = button(leftPanel, "Head") { toggleHead() }
        }
        rightPanel = column(Gravity.END, "LAYOUT")
        for ((layout, label) in listOf("off" to "2D", "sbs" to "SBS", "tb" to "OU")) {
            layoutBtns[layout] = button(rightPanel, label) {
                formatAuto = false
                setFormat(screenAngle, layout)
                showControls()
            }
        }
        if (remote) {
            // steppers instead of four stacked buttons: [−  W 100  +] with a live
            // mono value. Cuts the right column to 5 rows — the same count as the
            // left one, so the SCREEN/LAYOUT captions align and the column fits the
            // ~353dp landscape height (7 rows of 48dp overflow it).
            fun stepper(prefix: String, step: (Int) -> Unit): TextView {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setUiBackground(R.drawable.bg_input)
                }
                fun side(label: String, delta: Int) = TextView(this).apply {
                    text = label
                    textSize = 18f
                    gravity = Gravity.CENTER
                    setTextColor(uiColor(R.color.on_surface_variant))
                    setOnClickListener { step(delta) }
                    row.addView(this, LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.MATCH_PARENT, 1f
                    ))
                }
                side("−", -1)
                val value = TextView(this).apply {
                    text = "$prefix 100"
                    textSize = 12f
                    typeface = android.graphics.Typeface.MONOSPACE
                    gravity = Gravity.CENTER
                    setTextColor(uiColor(R.color.on_surface))
                    row.addView(this, LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.MATCH_PARENT, 1.2f
                    ))
                }
                side("+", +1)
                rightPanel.addView(row, LinearLayout.LayoutParams(
                    (124 * d).toInt(), (44 * d).toInt()
                ).apply { topMargin = (4 * d).toInt() })
                stepperRows.add(row)
                return value
            }
            rightPanel.gravity = Gravity.CENTER_HORIZONTAL
            wValue = stepper("W") { adjustWidth(it * 5) }
            hValue = stepper("H") { adjustHeight(it * 5) }
            zValue = stepper("Z") { adjustZoom(it * 10) }
            wRow = stepperRows[stepperRows.size - 3]
            hRow = stepperRows[stepperRows.size - 2]
        } else {
            button(rightPanel, "W−") { adjustWidth(-5) }
            button(rightPanel, "W+") { adjustWidth(+5) }
            button(rightPanel, "Z−") { adjustZoom(-10) }
            button(rightPanel, "Z+") { adjustZoom(+10) }
        }

        // Close stays at the top; file navigation belongs with the transport controls.
        fileButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, (36 * d).toInt(),
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = (8 * d).toInt() }
            visibility = View.GONE
        }
        val queue = FileQueue.read(this, intent)
        val current = intent.data?.toString() ?: intent.getStringExtra("stream")
        val index = queue.indexOf(current)
        val transport=sbsOverlay.findViewById<LinearLayout>(R.id.rowMain)
        // This runs before onCreate binds btnFf and the other transport fields.
        // Resolve the already-inflated view here instead of reading a lateinit field.
        val forwardButton=transport.findViewById<View>(R.id.btnFf)
        fun fileButton(label: String, description: String, enabled: Boolean,
            parent:LinearLayout=fileButtons,index:Int=-1,action: () -> Unit) =
            TextView(this).apply {
                text = label
                contentDescription = description
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(uiColor(R.color.on_surface_variant))
                setUiBackground(R.drawable.bg_input)
                isEnabled = enabled
                alpha = if (enabled) 1f else 0.3f
                if(parent!==fileButtons) {
                    minWidth=(44*d).toInt();minHeight=(44*d).toInt()
                }
                setOnClickListener { action() }
                parent.addView(this,index, LinearLayout.LayoutParams(
                    ((if(parent===fileButtons)48 else 44) * d).toInt(),
                    if(parent===fileButtons)LinearLayout.LayoutParams.MATCH_PARENT else (44*d).toInt()
                ).apply { marginStart = (2 * d).toInt(); marginEnd = (2 * d).toInt() })
            }
        btnPrevious=fileButton("|◀", "Previous file", index > 0,transport,0) { changeFile(queue[index - 1]) }
        fileButton("✕", "Close file", true) { finish() }
        minimizeButton=fileButton("▣","Minimize video",true){minimizeVideo()}.apply{visibility=if(MiniPlayer.enabled(this@PlayerActivity))View.VISIBLE else View.GONE}
        btnNext=fileButton("▶|", "Next file", index >= 0 && index < queue.lastIndex,transport,transport.indexOfChild(forwardButton)+1) {
            changeFile(queue[index + 1])
        }
        sbsOverlay.addView(fileButtons)
        batteryBadge=TextView(this).apply {
            textSize=11f;gravity=Gravity.CENTER
            background=null
            setTextColor(uiColor(R.color.on_surface))
            layoutParams=FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,(26*d).toInt(),Gravity.TOP or Gravity.END)
                .apply{topMargin=(8*d).toInt();marginEnd=(12*d).toInt()}
            sbsOverlay.addView(this)
        }
        updateBatteryBadge()
        settingsGear=PageSettings.icon(this).apply {
            layoutParams=FrameLayout.LayoutParams((40*d).toInt(),(40*d).toInt(),Gravity.TOP or Gravity.END).apply{
                topMargin=(4*d).toInt();marginEnd=(8*d).toInt()
            }
            sbsOverlay.addView(this)
        }

        // "Screen" switches which display the video renders on — the auto-pick can
        // land on a second built-in panel on dual-screen devices. Only shown when
        // there is somewhere else to go.
        if (glassesDisplay != null && Glasses.candidates(this).size > 1) {
            btnScreen = TextView(this).apply {
                text = "Screen"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(uiColor(R.color.on_surface_variant))
                setUiBackground(R.drawable.bg_input)
                layoutParams = FrameLayout.LayoutParams(
                    (72 * d).toInt(), (36 * d).toInt(), Gravity.TOP or Gravity.START
                ).apply { topMargin = (8 * d).toInt(); marginStart = (12 * d).toInt() }
                visibility = View.GONE
                setOnClickListener { Glasses.cycle(this@PlayerActivity)?.let { recreate() } }
                sbsOverlay.addView(this)
            }
        }
    }

    /**
     * Remote-mode sizes for both orientations, applied at build and on every
     * rotation (configChanges — no recreate). Portrait narrows the side columns
     * (76dp buttons / 112dp steppers vs 100/124 in landscape) so the central
     * look-around pad stays big; the 3D panel and quality list move ABOVE the
     * columns in portrait — side-by-side there is no width left for them.
     */
    private fun phoneTopInset():Int = if(android.os.Build.VERSION.SDK_INT>=28)
        sbsOverlay.rootWindowInsets?.displayCutout?.safeInsetTop?:0 else 0

    private fun positionPhoneHeader() {
        val d=resources.displayMetrics.density
        val top=phoneTopInset()
        val right=if(android.os.Build.VERSION.SDK_INT>=28)sbsOverlay.rootWindowInsets?.displayCutout?.safeInsetRight?:0 else 0
        batteryBadge?.let { badge ->
            (badge.layoutParams as FrameLayout.LayoutParams).apply {
                gravity=Gravity.TOP or Gravity.END;topMargin=top+(8*d).toInt();marginEnd=right+(if(settingsGear!=null)60*d else 12*d).toInt()
            }
            badge.layoutParams=badge.layoutParams
        }
        settingsGear?.let{gear->
            (gear.layoutParams as FrameLayout.LayoutParams).apply{topMargin=top+(4*d).toInt();marginEnd=right+(8*d).toInt()}
            gear.layoutParams=gear.layoutParams
        }
        if(::fileButtons.isInitialized) {
            val portrait=resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_PORTRAIT
            (fileButtons.layoutParams as FrameLayout.LayoutParams).topMargin=top+((if(portrait)42 else 8)*d).toInt()
            fileButtons.layoutParams=fileButtons.layoutParams
        }
    }

    private fun buildPhoneTransport(seek:(Long)->Unit,toggle:()->Unit) {
        if(phoneTransport!=null || glassesDisplay==null)return
        val d=resources.displayMetrics.density
        val row=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER;visibility=View.GONE
        }
        fun button(description:String,action:()->Unit):TextView = TextView(this).apply {
            gravity=Gravity.CENTER;contentDescription=description;textSize=26f
            setTextColor(uiColor(R.color.on_surface));setUiBackground(R.drawable.bg_input)
            setOnClickListener{action()}
            row.addView(this,LinearLayout.LayoutParams((58*d).toInt(),(52*d).toInt()).apply {
                marginStart=(5*d).toInt();marginEnd=(5*d).toInt()
            })
        }
        fun skip(forward:Boolean) {
            val view=button(if(forward)"Forward 10 seconds"else"Back 10 seconds"){seek(if(forward)10000 else -10000)}
            val size=(28*d).toInt()
            val icon=SeekTenDrawable(forward,uiColor(R.color.primary),size).apply{setBounds(0,0,size,size)}
            view.setCompoundDrawables(icon,null,null,null)
            view.setPadding((15*d).toInt(),0,(15*d).toInt(),0)
        }
        skip(false)
        phonePlay=button("Pause",toggle).apply{text="❙❙"}
        skip(true)
        phoneGyro=button("Gyroscope",{toggleGyro(false)}).apply{textSize=12f}
        refreshGyroButtons()
        phoneTransport=row
        sbsOverlay.addView(row,FrameLayout.LayoutParams(-2,(52*d).toInt(),Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        sbsOverlay.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_->
            positionPhoneHeader();positionPhoneTransport();levelView?.invalidate()
        }
        positionPhoneTransport()
    }

    private fun positionPhoneTransport() {
        val row=phoneTransport?:return
        if(sbsOverlay.width<=0 || sbsOverlay.height<=0)return
        val geometry=RemotePlayerLayout.calculate(sbsOverlay.width.toFloat(),sbsOverlay.height.toFloat(),resources.displayMetrics.density,phoneTopInset().toFloat())
        (row.layoutParams as FrameLayout.LayoutParams).apply {
            gravity=Gravity.TOP or Gravity.CENTER_HORIZONTAL;topMargin=geometry.transportTop.toInt()
        }
        row.layoutParams=row.layoutParams
    }

    private fun batteryOnlyRemote() = glassesDisplay!=null && player!=null && resumeDialog==null && controlsBar.visibility!=View.VISIBLE &&
        getSharedPreferences("neoxr",MODE_PRIVATE).getBoolean("batteryOnlyRemote",false)

    private fun updatePhoneTransportVisibility() {
        val batteryOnly=batteryOnlyRemote()
        phoneTransport?.visibility=if(glassesDisplay!=null && player!=null && resumeDialog==null && controlsBar.visibility!=View.VISIBLE && !batteryOnly)View.VISIBLE else View.GONE
        if(glassesDisplay!=null) {
            levelView?.visibility=if(batteryOnly)View.GONE else View.VISIBLE
            phoneRoot?.setBackgroundColor(if(batteryOnly)android.graphics.Color.BLACK else uiColor(R.color.backdrop))
        }
        updateBatteryBadge()
    }

    private fun refreshGyroButtons() {
        for(button in listOfNotNull(btnGyro,phoneGyro)) {
            button.text=if(gyroEnabled)"Gyro On"else"Gyro Off"
            button.isSelected=gyroEnabled
            button.setTextColor(uiColor(if(gyroEnabled)R.color.primary else R.color.on_surface_variant))
            button.contentDescription=if(gyroEnabled)"Gyroscope on. Tap to turn off"else"Gyroscope off. Tap to turn on"
        }
    }

    private fun toggleGyro(revealControls:Boolean) {
        gyroEnabled=!gyroEnabled
        recenter();applyView();refreshGyroButtons();saveVideoSettings()
        if(revealControls)showControls()
    }

    private fun applyRemoteDims() {
        val d = resources.displayMetrics.density
        val portrait = resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_PORTRAIT
        positionPhoneHeader()
        val btnW = ((if (portrait) 76 else 100) * d).toInt()
        val stepW = ((if (portrait) 112 else 124) * d).toInt()
        val txt = if (portrait) 13f else 14f
        for (b in (0 until leftPanel.childCount).map { leftPanel.getChildAt(it) }
            .filterIsInstance<TextView>().filter { it.isClickable } + layoutBtns.values) {
            b.textSize = if (portrait) txt else 12f
            b.layoutParams = (b.layoutParams as LinearLayout.LayoutParams)
                .apply { width = btnW; height = ((if (portrait) 44 else 28) * d).toInt(); topMargin = (3 * d).toInt() }
        }
        for (r in stepperRows) {
            r.layoutParams = (r.layoutParams as LinearLayout.LayoutParams)
                .apply { width = stepW; height = ((if (portrait) 44 else 28) * d).toInt(); topMargin = (3 * d).toInt() }
        }

        // Portrait keeps the seek row full-width, with separate transport and
        // settings rows above it so previous/next never overlap 3D/CC/quality.
        val rowTop = sbsOverlay.findViewById<FrameLayout>(R.id.rowTop)
        val rowMain = sbsOverlay.findViewById<LinearLayout>(R.id.rowMain)
        fun frameLp(gravity: Int) = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, gravity
        )
        fun rowLp() = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        if (portrait && btnPlay.parent === rowMain) {
            listOf(btnPrevious,btnRw, btnPlay, btnFf,btnNext, btn3d, btnQuality).forEach { rowMain.removeView(it) }
            btnTracks?.let { rowMain.removeView(it) }
            val play = playGroup ?: LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                playGroup = this
            }
            val side = sideGroup ?: LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                sideGroup = this
            }
            play.removeAllViews(); side.removeAllViews()
            listOf(btnPrevious,btnRw, btnPlay, btnFf,btnNext).forEach { play.addView(it, rowLp()) }
            btnTracks?.let { side.addView(it, rowLp()) }
            side.addView(btnQuality, rowLp())
            rowTop.removeAllViews()
            // Separate transport and settings rows prevent five playback buttons
            // overlapping 3D/CC/quality on narrow portrait screens.
            rowTop.minimumHeight=(88*d).toInt()
            rowTop.addView(btn3d, frameLp(Gravity.START or Gravity.BOTTOM))
            rowTop.addView(play, frameLp(Gravity.TOP or Gravity.CENTER_HORIZONTAL))
            rowTop.addView(side, frameLp(Gravity.END or Gravity.BOTTOM))
            rowTop.visibility = View.VISIBLE
        } else if (!portrait && btnPlay.parent !== rowMain) {
            playGroup?.removeAllViews(); sideGroup?.removeAllViews()
            rowTop.removeAllViews()
            rowTop.visibility = View.GONE
            rowMain.addView(btnPrevious, 0, rowLp())
            rowMain.addView(btnRw, 1, rowLp())
            rowMain.addView(btnPlay, 2, rowLp())
            rowMain.addView(btnFf, 3, rowLp())
            rowMain.addView(btnNext, 4, rowLp())
            rowMain.addView(btn3d, rowLp())
            btnTracks?.let { rowMain.addView(it, rowLp()) }
            rowMain.addView(btnQuality, rowLp())
        }

        // ✕: top-right in portrait (the front camera sits top-center there);
        // top-center in landscape, where the side columns own the corners
        (fileButtons.layoutParams as FrameLayout.LayoutParams).let {
            it.gravity = Gravity.TOP or
                    (if (portrait) Gravity.END else Gravity.CENTER_HORIZONTAL)
            it.marginEnd = ((if (portrait) 12 else 0) * d).toInt()
        }
        fileButtons.layoutParams = fileButtons.layoutParams
        positionPhoneHeader()
        positionPhoneTransport()

        // W and H live in the right column when there is height for them (portrait)
        // and inside the 3D panel otherwise — the landscape column has no room left
        wRow?.visibility = if (portrait) View.VISIBLE else View.GONE
        hRow?.visibility = if (portrait) View.VISIBLE else View.GONE
        sbsOverlay.findViewById<View>(R.id.panelWidthRow)?.visibility =
            if (portrait && wRow != null) View.GONE else View.VISIBLE
        sbsOverlay.findViewById<View>(R.id.panelHeightRow)?.visibility =
            if (portrait && hRow != null) View.GONE else View.VISIBLE

        // the deeper portrait bar pushes the columns (and the panels above them) up
        val colBottom = if (portrait) 190 else 112
        for (col in listOf(leftPanel, rightPanel)) {
            (col.layoutParams as FrameLayout.LayoutParams).bottomMargin =
                (colBottom * d).toInt()
            col.layoutParams = col.layoutParams
        }
        // columns: caption ~26dp + 5 rows of 48dp above the bar
        val colTop = colBottom + 42 + 7 * 47 + 8
        val eyePanel = sbsOverlay.findViewById<View>(R.id.eyePanel)
        (eyePanel.layoutParams as FrameLayout.LayoutParams).let {
            it.marginStart = ((if (portrait) 24 else 146) * d).toInt()
            it.marginEnd = ((if (portrait) 24 else 146) * d).toInt()
            it.bottomMargin = ((if (portrait) colTop else 100) * d).toInt()
        }
        eyePanel.layoutParams = eyePanel.layoutParams
    }

    /**
     * Shows a popup menu directly above the control bar and raises it above the side
     * columns. Menus used to be placed with fixed margins per orientation, which put
     * them under the buttons whenever the bar changed depth.
     */
    private fun showPopup(popup: View) {
        val d = resources.displayMetrics.density
        (popup.layoutParams as FrameLayout.LayoutParams).let {
            it.gravity = Gravity.BOTTOM or Gravity.END
            it.marginStart = (8 * d).toInt()
            it.marginEnd = (8 * d).toInt()
            it.bottomMargin = controlsBar.height + (14 * d).toInt()
        }
        popup.layoutParams = popup.layoutParams
        popup.visibility = View.VISIBLE
        popup.bringToFront()
        popup.parent?.requestLayout()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        applyRemoteDims()
        sbsOverlay.post { fitEyePanel() }
        fullscreenOverCutout() // insets shift on rotation
    }

    /**
     * Camera zoom in tan space — a true optical magnification, not an image scale:
     * fov = 2·atan(tan(36°)/zoom). VR content is mastered for ~110°-FOV headsets, so
     * on the glasses' ~57° panel it reads "too far" at 100% and needs roughly 130%.
     * Projection stays rectilinear at any zoom (only rectilinear keeps straight lines
     * straight, which matters for room-scale content); zooming in also shrinks the
     * frustum out of the range where rectilinear edge stretch is visible.
     */
    private fun applyFov() {
        val fov = 2 * Math.toDegrees(Math.atan(Math.tan(Math.toRadians(36.0)) / (zoomPct / 100.0)))
        renderer.fovDeg = fov.toFloat().coerceIn(5f, 150f)
    }

    /** Camera zoom; resets per video like the other tweaks. */
    private fun adjustZoom(delta: Int) {
        zoomPct = (zoomPct + delta).coerceIn(50, 300)
        applyFov()
        // remote steppers show the value inline; the SBS overlay has no readout — flash
        zValue?.also { it.text = "Z $zoomPct" } ?: sbsOverlay.flash("Zoom $zoomPct%")
        showControls()
    }

    /**
     * White text with a heavy outline at the user's size. The glasses squeeze each
     * half horizontally, so subtitles need to be much larger than on a phone;
     * setFixedTextSize also stops the view scaling them by system caption settings.
     */
    private fun applySubtitleSettings(settings:SubtitleSettings) {
        subSizeSp=settings.size;subColor=settings.color;subBold=settings.bold
        subBottomPct=settings.bottom;subStereoSource=settings.stereo;subBackground=settings.background
    }
    private fun customizeSubtitles() {
        subtitleOverride=true;subtitleRevision=SubtitleDefaults.revision(this)
        saveVideoSettings()
    }
    private fun styleSubtitles(v: androidx.media3.ui.SubtitleView) {
        v.setStyle(
            androidx.media3.ui.CaptionStyleCompat(
                subColor, if(subBackground)0x99000000.toInt()else 0x00000000, 0x00000000,
                androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                0xFF000000.toInt(),
                if (subBold) android.graphics.Typeface.DEFAULT_BOLD else null
            )
        )
        v.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, subSizeSp.toFloat())
        // how high above the bottom the line sits — in a dome the picture's lower
        // edge is nowhere near the panel's, so the default 8% is often too low
        // 0 = just above the bottom edge, 100 = top of the view; negative pushes the
        // line down into the black bar, which keeps the picture area itself clear
        v.setBottomPaddingFraction((subBottomPct.coerceIn(0, 100)) / 100f)
        val below = if (subBottomPct < 0) -subBottomPct / 100f else 0f
        v.post { v.translationY = v.height * below }
        v.setApplyEmbeddedStyles(false)
        v.setApplyEmbeddedFontSizes(false)
    }

    /** Manual vertical squeeze — for material encoded with the wrong vertical scale. */
    private fun adjustHeight(delta: Int) {
        heightPct = (heightPct + delta).coerceIn(50, 200)
        renderer.heightScale = heightPct / 100f
        sbsOverlay.findViewById<TextView>(R.id.txtH)?.text = "H $heightPct"
        hValue?.text = "H $heightPct"
        showControls()
    }

    /** Manual horizontal squeeze for content the glasses show too wide. */
    private fun adjustWidth(delta: Int) {
        widthPct = (widthPct + delta).coerceIn(50, 200)
        renderer.widthScale = widthPct / 100f
        wValue?.text = "W $widthPct"
        sbsOverlay.findViewById<TextView>(R.id.txtW)?.text = "W $widthPct"
        if (wValue == null && glassesDisplay == null) sbsOverlay.flash("Width $widthPct%")
        showControls()
    }

    /** Manual stereo convergence: shifts each eye's image toward (+) or apart (−). */
    private fun adjustEyeShift(d: Int) {
        if(fixed3dActive()) {
            sbsOverlay.flash("3D value is fixed in main Settings")
            showControls()
            return
        }
        eyeShiftDp = (eyeShiftDp + d).coerceIn(-30, 30)
        applyEyeShift()
        showControls()
    }

    private fun fixed3dActive() = stereo!="off" && getSharedPreferences("neoxr",MODE_PRIVATE).getBoolean("fixed3dEnabled",false)

    private fun applyEyeShift() {
        val fixed=fixed3dActive()
        // Keep eyeShiftDp as the file's own value so disabling the global override restores it.
        val value=if(fixed)getSharedPreferences("neoxr",MODE_PRIVATE).getInt("fixed3dValue",0).coerceIn(-30,30)else eyeShiftDp
        renderer.eyeShiftPx = (value * resources.displayMetrics.density).toInt()
        sbsOverlay.findViewById<TextView>(R.id.txtEye)?.apply {
            text=(if(value==0)"3D"else String.format(java.util.Locale.ENGLISH,"3D%+d",value)) + if(fixed)"*"else""
            contentDescription=if(fixed)"3D $value, fixed for all 3D videos"else"3D $value"
        }
        sbsOverlay.findViewWithTag<TextView>("fixed3dStatus")?.apply {
            text=if(fixed)"* 3D value fixed in main Settings"else""
            visibility=if(fixed)View.VISIBLE else View.GONE
        }
        for(id in intArrayOf(R.id.btnEyeMinus,R.id.btnEyePlus))sbsOverlay.findViewById<View>(id)?.alpha=if(fixed)0.45f else 1f
    }

    private fun preparePlaybackFavorite(url:String) {
        if(playbackFavorite!=null)return
        val uri=android.net.Uri.parse(url)
        val title=intent.getStringExtra("displayTitle")?.takeIf{it.isNotBlank()}
            ?:feedTitle?.takeIf{it.isNotBlank()}
            ?:if(uri.scheme=="content")displayName(uri)?:"Video"else uri.lastPathSegment?.takeIf{it.isNotBlank()}?:"Video"
        playbackFavorite=playbackLibrary.playbackItem(intent,title,url)
        refreshPlaybackFavorite()
    }

    private fun refreshPlaybackFavorite() {
        val button=favoriteButton?:return
        val item=playbackFavorite?:return
        val selected=playbackLibrary.contains(item)
        button.filled=selected;button.isSelected=selected;button.isEnabled=true;button.alpha=1f
        button.contentDescription=if(selected)"Remove current video from favorites"else"Add current video to favorites"
        button.tooltipText=if(selected)"In Favorites videos · tap to remove"else"Add to Favorites videos"
        if(android.os.Build.VERSION.SDK_INT>=30)button.stateDescription=if(selected)"In favorites"else"Not in favorites"
        button.invalidate()
    }

    private fun showControls() {
        if (!controlsLayoutReady) return
        refreshGyroButtons()
        phoneTransport?.visibility=View.GONE
        refreshPlaybackFavorite()
        controlsBar.visibility = View.VISIBLE
        updatePhoneTransportVisibility()
        leftPanel.visibility = View.VISIBLE
        rightPanel.visibility = View.VISIBLE
        fileButtons.visibility = View.VISIBLE
        btnScreen?.visibility = View.VISIBLE
        settingsGear?.visibility=View.VISIBLE
        handler.removeCallbacks(hideControls)
        handler.postDelayed(hideControls, 4000)
        saveVideoSettings()
        updateProgress()
    }

    private fun updateBatteryBadge() {
        val battery=BatteryMonitor.status
        val batteryOnly=::controlsBar.isInitialized && batteryOnlyRemote()
        val value=battery.percent?.let{String.format(java.util.Locale.ENGLISH,if(batteryOnly)"%.0f%%"else"Battery %.0f%%",it)}?:if(batteryOnly)"—"else"Battery —"
        val label=value+if(battery.charging && !batteryOnly)" · Charging"else""
        batteryBadge?.let{
            if(it.text.toString()!=label)it.text=label
            it.setTextColor(if(batteryOnly)android.graphics.Color.WHITE else uiColor(R.color.on_surface))
            if(batteryOnly) {
                val size=(22*resources.displayMetrics.density).toInt()
                val icon=BatteryIconDrawable(battery.percent?.toFloat()).apply{setBounds(0,0,size,size)}
                it.setCompoundDrawables(icon,null,null,null)
                it.compoundDrawablePadding=(6*resources.displayMetrics.density).toInt()
            }else it.setCompoundDrawables(null,null,null,null)
        }
    }
    private fun updateProgress() {
        val p = player ?: return
        phonePlay?.apply {
            val playing=p.playWhenReady && p.playbackState!=Player.STATE_ENDED
            text=if(playing)"❙❙"else"►"
            contentDescription=if(playing)"Pause"else"Play"
        }
        if (controlsBar.visibility != View.VISIBLE) return
        val durSec = (p.duration.coerceAtLeast(0) / 1000).toInt()
        val posSec = (p.currentPosition.coerceAtLeast(0) / 1000).toInt()
        seek.max = durSec
        seek.secondaryProgress = BufferedProgress.progress(p.currentPosition,p.bufferedPosition,p.duration)
        if (!seekDragging) {
            seek.progress = posSec
            timePos.text = Deo.formatDuration(posSec)
        }
        timeDur.text = Deo.formatDuration(durSec)
        // U+2759 bars / U+25BA pointer: glyphs with NO emoji variant at all. U+23F8
        // has one, and some vendor fonts draw the colored emoji form (ignoring
        // textColor) even with the FE0E text-presentation selector appended.
        btnPlay.text = if (p.isPlaying) "❙❙" else "►"
    }

    /**
     * Quality menu from whichever source exists: the feed's separate source URLs, or
     * — for raw intercepted streams — the manifest variants ExoPlayer reported. The
     * button hides when there is genuinely nothing to pick (single-file mp4): a dead
     * "…" that opens an empty list is worse than no button.
     */
    private fun buildQualityList() {
        qualityList.removeAllViews()
        val padH = (16 * resources.displayMetrics.density).toInt()
        val padV = (8 * resources.displayMetrics.density).toInt()
        fun entry(label: String, active: Boolean, onClick: () -> Unit) {
            qualityList.addView(TextView(this).apply {
                text = label
                textSize = 14f
                setPadding(padH, padV, padH, padV)
                setTextColor(uiColor(if (active) R.color.primary else R.color.on_surface))
                setOnClickListener { onClick() }
            })
        }
        if (sources.isNotEmpty()) {
            for ((res, url) in sources) entry("${res}p", url == streamUrl) { switchQuality(url) }
            btnQuality.text =
                sources.firstOrNull { it.second == streamUrl }?.let { "${it.first}p" } ?: "…"
        } else {
            entry("Auto", qualityCap == 0) { capQuality(0) }
            for (h in trackHeights) entry("${h}p", qualityCap == h) { capQuality(h) }
            btnQuality.text = if (qualityCap == 0) "Auto" else "${qualityCap}p"
        }
        // local files have a single encode — nothing to choose, so no button
        val localFile = intent.data != null && streamUrl?.startsWith("http") != true
        btnQuality.visibility =
            if (!localFile && (sources.size > 1 || trackHeights.size > 1)) View.VISIBLE
            else View.GONE
    }

    /**
     * Audio track and subtitle picker, reusing the quality list as the popup. Both
     * live in the media itself (a file with several dubs or subtitle tracks), so the
     * button only appears when there is something to choose.
     */
    /**
     * Picture and comfort settings, saved with the current file.
     */
    private fun buildPictureMenu() {
        popupIsPicture = true
        trackList.removeAllViews()
        val padH = (16 * resources.displayMetrics.density).toInt()
        val padV = (8 * resources.displayMetrics.density).toInt()

        fun header(text: String) {
            trackList.addView(TextView(this).apply {
                this.text = text
                textSize = 9f
                typeface = android.graphics.Typeface.MONOSPACE
                letterSpacing = 0.18f
                setPadding(padH, padV, padH, 2)
                setTextColor(uiColor(R.color.on_surface_variant))
            })
        }

        // −/value/+ row: writes the pref, applies it live, redraws the menu
        fun row(key: String, value: Int, step: Int, range: IntRange, apply: (Int) -> Unit) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun btn(label: String, delta: Int) = TextView(this).apply {
                text = label
                textSize = 20f
                gravity = Gravity.CENTER
                setPadding(padH, padV, padH, padV)
                setTextColor(uiColor(R.color.on_surface))
                setOnClickListener {
                    val next = (value + delta).coerceIn(range.first, range.last)
                    apply(next)
                    saveVideoSettings()
                    buildPictureMenu()
                    showControls()
                }
                line.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            btn("−", -step)
            line.addView(TextView(this).apply {
                text = "$value"
                textSize = 14f
                typeface = android.graphics.Typeface.MONOSPACE
                gravity = Gravity.CENTER
                setTextColor(uiColor(R.color.on_surface_variant))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f))
            btn("+", +step)
            trackList.addView(line)
        }

        header("BLACK LEVEL")
        row("picBlack", (renderer.blackLevel * 100).toInt(), 2, -10..30) {
            renderer.blackLevel = it / 100f
        }
        header("BRIGHTNESS")
        row("picBright", (renderer.brightness * 100).toInt(), 2, -30..30) {
            renderer.brightness = it / 100f
        }
        header("CONTRAST")
        row("picContrast", (renderer.contrast * 100).toInt(), 5, 70..160) {
            renderer.contrast = it / 100f
        }
        header("GAMMA   (below 100 opens shadows)")
        row("picGamma", (renderer.gamma * 100).toInt(), 5, 60..160) {
            renderer.gamma = it / 100f
        }
        header("GLOW WIDTH")
        row("glowWidth", (renderer.ambientInset * 100).toInt(), 2, 70..96) {
            renderer.ambientInset = it / 100f
        }
        header("HEAD / GYRO SENSITIVITY")
        row("headSens", headSensitivity, 5, 25..150) { headSensitivity = it }

        trackList.addView(TextView(this).apply {
            text = "Reset picture"
            textSize = 14f
            setPadding(padH, padV, padH, padV)
            setTextColor(uiColor(R.color.primary))
            setOnClickListener {
                renderer.blackLevel = 0f
                renderer.brightness = 0f
                renderer.contrast = 1f
                renderer.gamma = 1f
                saveVideoSettings()
                buildPictureMenu()
                showControls()
            }
        })
        showPopup(trackScroll)
    }

    private fun buildTrackMenu() {
        popupIsPicture = false
        val p = player ?: return
        trackList.removeAllViews()
        val padH = (16 * resources.displayMetrics.density).toInt()
        val padV = (8 * resources.displayMetrics.density).toInt()

        fun header(text: String) {
            trackList.addView(TextView(this).apply {
                this.text = text
                textSize = 9f
                typeface = android.graphics.Typeface.MONOSPACE
                letterSpacing = 0.18f
                setPadding(padH, padV, padH, 2)
                setTextColor(uiColor(R.color.on_surface_variant))
            })
        }
        fun entry(label: String, active: Boolean, onClick: () -> Unit) {
            trackList.addView(TextView(this).apply {
                text = label
                textSize = 14f
                setPadding(padH, padV, padH, padV)
                setTextColor(uiColor(if (active) R.color.primary else R.color.on_surface))
                setOnClickListener { onClick(); showControls() }
            })
        }
        fun select(group: Tracks.Group, index: Int) {
            if (group.type == C.TRACK_TYPE_AUDIO) audioDisabled = false
            val format = group.getTrackFormat(index)
            trackChoices.put(group.type.toString(), org.json.JSONObject()
                .put("group", p.currentTracks.groups.filter { it.type == group.type }.indexOf(group))
                .put("index", index).put("id", format.id ?: "")
                .put("language", format.language ?: "").put("label", format.label ?: ""))
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setOverrideForType(
                    androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, index)
                )
                .setTrackTypeDisabled(group.type, false)
                .build()
            buildTrackMenu()
        }
        fun describe(f: androidx.media3.common.Format, i: Int): String {
            val lang = f.language?.takeIf { it.isNotBlank() && it != "und" }
            val label = f.label
            return listOfNotNull(label, lang?.uppercase()).joinToString(" · ")
                .ifEmpty { "Track ${i + 1}" }
        }

        for (type in listOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_TEXT)) {
            val groups = p.currentTracks.groups.filter { it.type == type && it.length > 0 }
            if (groups.isEmpty()) continue
            header(if (type == C.TRACK_TYPE_AUDIO) "AUDIO" else "SUBTITLES")
            if (type == C.TRACK_TYPE_TEXT) {
                val off = p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
                entry("Off", off) {
                    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    listOfNotNull(subtitleView, glassesSubs).forEach {
                        it.setCues(emptyList())
                    }
                    buildTrackMenu()
                }
            }
            for (g in groups) {
                for (i in 0 until g.length) {
                    val ok = g.isTrackSupported(i)
                    val label = describe(g.getTrackFormat(i), i) +
                            if (ok) "" else "   (not supported)"
                    entry(label, g.isTrackSelected(i)) {
                        if (ok) select(g, i)
                        else sbsOverlay.flash("This device cannot decode that track")
                    }
                }
            }
        }
        // subtitle size lives with the subtitle list — the only place it matters
        if (p.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT }) {
            // −/value/+ stepper: writes the pref, restyles both views, redraws the menu
            fun stepper(key: String, value: Int, step: Int, range: IntRange, set: (Int) -> Unit) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                fun btn(label: String, delta: Int) = TextView(this).apply {
                    text = label
                    textSize = 20f
                    gravity = Gravity.CENTER
                    setPadding(padH, padV, padH, padV)
                    setTextColor(uiColor(R.color.on_surface))
                    setOnClickListener {
                        set((value + delta).coerceIn(range.first, range.last))
                        customizeSubtitles()
                        listOfNotNull(subtitleView, glassesSubs).forEach { styleSubtitles(it) }
                        buildTrackMenu()
                        showControls()
                    }
                    row.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                }
                btn("−", -step)
                row.addView(TextView(this).apply {
                    text = "$value"
                    textSize = 14f
                    typeface = android.graphics.Typeface.MONOSPACE
                    gravity = Gravity.CENTER
                    setTextColor(uiColor(R.color.on_surface_variant))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f))
                btn("+", +step)
                trackList.addView(row)
            }

            header("SUBTITLE SIZE")
            entry("Use global subtitle settings",!subtitleOverride) {
                subtitleOverride=false;subtitleRevision=SubtitleDefaults.revision(this)
                applySubtitleSettings(SubtitleDefaults.load(this))
                listOfNotNull(subtitleView,glassesSubs).forEach{styleSubtitles(it)}
                subsWrap?.sbs=!subStereoSource && !renderer.monoOutput
                saveVideoSettings();buildTrackMenu()
            }
            stepper("subSize", subSizeSp, 2, 16..120) { subSizeSp = it }

            header("SUBTITLE HEIGHT")
            stepper("subBottom", subBottomPct, 2, -20..100) { subBottomPct = it }

            header("SUBTITLE WEIGHT")
            entry(if (subBold) "Bold" else "Regular", subBold) {
                subBold = !subBold
                customizeSubtitles()
                listOfNotNull(subtitleView, glassesSubs).forEach { styleSubtitles(it) }
                buildTrackMenu()
            }

            header("SUBTITLE COLOUR")
            entry("Dark background: "+if(subBackground)"On"else"Off",subBackground) {
                subBackground=!subBackground;customizeSubtitles()
                listOfNotNull(subtitleView,glassesSubs).forEach{styleSubtitles(it)}
                buildTrackMenu()
            }
            val colours = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((name, argb) in listOf(
                "White" to 0xFFFFFFFF.toInt(),
                "Yellow" to 0xFFFFE44D.toInt(),
                "Cyan" to 0xFF6FE7FF.toInt(),
                "Green" to 0xFF8CFF8C.toInt()
            )) {
                colours.addView(TextView(this).apply {
                    text = if (subColor == argb) "●" else "○"
                    textSize = 20f
                    gravity = Gravity.CENTER
                    setPadding(padH, padV, padH, padV)
                    setTextColor(argb)
                    contentDescription = name
                    setOnClickListener {
                        subColor = argb
                        customizeSubtitles()
                        listOfNotNull(subtitleView, glassesSubs).forEach { styleSubtitles(it) }
                        buildTrackMenu()
                        showControls()
                    }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            trackList.addView(colours)

            // Tracks authored for 3D releases already carry a left/right pair, so
            // duplicating them per eye yields four copies — this turns that off.
            header("SUBTITLE SOURCE")
            entry(
                if (subStereoSource) "Already 3D (no duplication)" else "Normal (one per eye)",
                false
            ) {
                subStereoSource = !subStereoSource
                customizeSubtitles()
                subsWrap?.sbs = !subStereoSource && !renderer.monoOutput
                buildTrackMenu()
            }
        }
        showPopup(trackScroll)
    }

    /** Pins an HLS/DASH stream to a variant height (0 = let ABR choose). */
    private fun capQuality(h: Int) {
        qualityCap = h
        qualityList.visibility = View.GONE
        player?.let {
            it.trackSelectionParameters = it.trackSelectionParameters.buildUpon()
                .setMaxVideoSize(Int.MAX_VALUE, if (h == 0) Int.MAX_VALUE else h)
                .build()
        }
        buildQualityList()
        showControls()
    }

    private fun switchQuality(url: String) {
        qualityList.visibility = View.GONE
        if (url != streamUrl) {
            streamUrl = url
            updateSourcePath(url)
            player?.run {
                setMediaItem(MediaItem.fromUri(url), currentPosition)
                prepare()
                play()
            }
            buildQualityList()
        }
        showControls()
    }

    /**
     * Look source toggle: glasses IMU instead of the phone sensor. Requires, in the
     * glasses' own menu, Stabilizer OFF and Follow mode — their native anchoring
     * composites its own warp on top of ours. Long-press recenter works as usual.
     */
    private fun toggleHead() {
        if (headMode) {
            headMode = false
            headTracker?.stop()
            headTracker = null
            btnHead?.let { mark(it, false) }
            sbsOverlay.flash("Head tracking OFF")
        } else {
            headMode = true
            gyroEnabled = true
            btnHead?.let { mark(it, true) }
            headTracker = HeadTracker(this) { s -> sbsOverlay.flash(s) }.apply {
                onOrientation = { yaw, pitch ->
                    // reader thread; renderer fields are volatile floats — safe
                    sensorYaw = yaw
                    sensorPitch = pitch
                    applyView()
                }
                // tracker died (no network / stream lost): drop back to the phone
                // gyro automatically, otherwise Head mode leaves the view frozen
                onStopped = { stopHeadTracking() }
                start()
            }
        }
        wantHeadTracking = headMode
        showControls()
    }

    private fun applyView() {
        // Sensitivity scales the angle the head (or the phone) has actually turned.
        // 100% is one-to-one with the real world, which is correct but feels fast to
        // some people: the glasses show ~50 degrees of view, so a real 50-degree turn
        // sweeps the whole panel. Below 100 the scene turns less than you do.
        val g = headSensitivity / 100f
        renderer.yawDeg = dragYaw + if (gyroEnabled) wrap(sensorYaw - zeroYaw) * g else 0f
        renderer.pitchDeg =
            (dragPitch + if (gyroEnabled) (sensorPitch - zeroPitch) * g else 0f)
                .coerceIn(-89f, 89f)
        levelView?.postInvalidateOnAnimation()
    }

    /**
     * Remote-mode centerpiece: a crosshair level. Two hairline rails cross at the
     * screen center; an azure bubble rides each — yaw on the horizontal, pitch on
     * the vertical — so the "magic window" orientation is visible on the remote
     * itself. Mono readout below, gesture hints above: the instrument look shared
     * with the menu controller's trackpad.
     */
    private inner class LevelView(ctx: android.content.Context) : View(ctx) {
        private val d = resources.displayMetrics.density
        private val hair = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = uiColor(R.color.surface_stroke)
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 2 * d
            strokeCap = android.graphics.Paint.Cap.ROUND
        }
        private val notch = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = uiColor(R.color.outline)
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 2 * d
        }
        private val bubble = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = uiColor(R.color.primary)
        }
        private val glow = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val mono = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = uiColor(R.color.on_surface_variant)
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 11 * d
            textAlign = android.graphics.Paint.Align.CENTER
        }
        private val primary = uiColor(R.color.primary)

        override fun onDraw(canvas: android.graphics.Canvas) {
            val geometry=RemotePlayerLayout.calculate(width.toFloat(),height.toFloat(),d,phoneTopInset().toFloat())
            val cx = geometry.centerX
            // landscape: raised above center so the readout clears the bottom bar.
            // Portrait: the columns fill the lower half — center the cross in the
            // free zone between the top hints and the column tops.
            val portrait = height > width
            val cy = geometry.centerY
            val half = geometry.half

            // rails with end + center notches
            canvas.drawLine(cx - half, cy, cx + half, cy, hair)
            canvas.drawLine(cx, cy - half, cx, cy + half, hair)
            val n = 5 * d
            canvas.drawLine(cx - half, cy - n, cx - half, cy + n, notch)
            canvas.drawLine(cx + half, cy - n, cx + half, cy + n, notch)
            canvas.drawLine(cx - n, cy - half, cx + n, cy - half, notch)
            canvas.drawLine(cx - n, cy + half, cx + n, cy + half, notch)
            canvas.drawCircle(cx, cy, 3 * d, notch)

            // bubbles: yaw wraps ±90 into the rail, pitch clamps ±89
            val yaw = wrap(renderer.yawDeg)
            val pitch = renderer.pitchDeg
            val bx = cx + (yaw / 90f).coerceIn(-1f, 1f) * half
            val by = cy - (pitch / 90f).coerceIn(-1f, 1f) * half
            for ((x, y) in listOf(bx to cy, cx to by)) {
                glow.shader = android.graphics.RadialGradient(
                    x, y, 16 * d,
                    (primary and 0x00FFFFFF) or (0x50 shl 24), primary and 0x00FFFFFF,
                    android.graphics.Shader.TileMode.CLAMP
                )
                canvas.drawCircle(x, y, 16 * d, glow)
                canvas.drawCircle(x, y, 5 * d, bubble)
            }

            mono.textSize = 11 * d
            canvas.drawText(
                "yaw %+04.0f°   pitch %+04.0f°".format(yaw, pitch),
                cx, geometry.readoutY, mono
            )
            // clears the ✕ button above it (top-center, 36dp tall plus its margin)
            mono.textSize = 10 * d
            canvas.drawText(
                if(portrait)"swipe — look · double tap — recenter"else"swipe — look · double tap — recenter · Gyro button — on/off",
                cx, geometry.hintY, mono
            )
            geometry.secondHintY?.let{canvas.drawText("Gyro button — on/off · hold — recenter",cx,it,mono)}
        }
    }

    private fun recenter() {
        zeroYaw = sensorYaw
        zeroPitch = sensorPitch
        dragYaw = 0f
        dragPitch = 0f
        applyView()
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (headMode) return // the glasses' IMU owns sensorYaw/sensorPitch
        val r = FloatArray(9)
        SensorManager.getRotationMatrixFromVector(r, e.values)
        // "magic window": look where the back of the phone points (-Z device axis in
        // world coords). No Euler angles / remap — no gimbal lock in normal holds.
        // R rows = world east/north/up, columns = device x/y/z; back = -(column z).
        val east = -r[2]
        val north = -r[5]
        val up = -r[8]
        // negated so that turning the phone right pans the view right
        sensorYaw = -Math.toDegrees(Math.atan2(east.toDouble(), north.toDouble())).toFloat()
        sensorPitch = Math.toDegrees(Math.asin(up.coerceIn(-1f, 1f).toDouble())).toFloat()
        // Auto-center YAW ONLY on the first sample: the sensor's yaw reference is
        // arbitrary, so without this every video starts looking sideways. Pitch is
        // NOT zeroed — that would capture whatever pose the phone is in at the first
        // sample, and it needs no zero anyway: it is gravity-referenced and already
        // absolute.
        if (!yawZeroed) {
            yawZeroed = true
            zeroYaw = sensorYaw
        }
        applyView()
    }

    /** Wraps an angle difference to [-180, 180] so recentered yaw never jumps across ±180. */
    private fun wrap(a: Float) = ((a % 360f) + 540f) % 360f - 180f

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun attachVideoSurface(texture:SurfaceTexture) {
        if(isFinishing || isDestroyed)return
        val old=videoSurface
        videoSurface=Surface(texture)
        player?.setVideoSurface(videoSurface)
        old?.release()
    }

    internal fun retainForBrowsing()=syncBackgroundPlayback()

    internal fun openGlobalSettings() {
        saveVideoSettings();rememberPosition()
        MiniPlayer.settingsHold=true
        syncBackgroundPlayback()
        startActivity(Intent(this,MainActivity::class.java).putExtra("settingsOnly",true).putExtra("openSettings",true))
    }

    private fun minimizeVideo():Boolean {
        if(player==null || resumeDialog!=null)return false
        saveVideoSettings();rememberPosition()
        return MiniPlayer.begin(this,renderer,glassesDisplay!=null)
    }

    @Suppress("DEPRECATION") override fun onBackPressed() {
        if(MiniPlayer.enabled(this) && minimizeVideo())return
        super.onBackPressed()
    }

    private fun syncBackgroundPlayback():Boolean {
        val p=player?:return false
        if(!BackgroundPlayback.enabled(this) || isFinishing || changingFile)return false
        return BackgroundPlayback.start(this,p,playbackIdentity,playbackFavorite?.name?:feedTitle?:"NeoXR video")
    }

    /** Called on the main thread when Stop or another video takes ownership. */
    internal fun detachBackgroundPlayer(target:ExoPlayer) {
        if(player!==target)return
        uiPlayerListener?.let{target.removeListener(it)};uiPlayerListener=null
        videoSurface?.let{target.clearVideoSurface(it)}
        player=null
        finish()
    }

    override fun onResume() {
        super.onResume()
        activityResumed=true
        if(appearanceSignature!=UiTheme.signature(this)){saveVideoSettings();recreate();return}
        if(player!=null)MiniPlayer.playerResumed(this)
        minimizeButton?.visibility=if(MiniPlayer.enabled(this))View.VISIBLE else View.GONE
        invertVerticalDrag=getSharedPreferences("neoxr",MODE_PRIVATE).getBoolean("invertVerticalDrag",false)
        applyEyeShift()
        updatePhoneTransportVisibility()
        if(subtitleRevision!=SubtitleDefaults.revision(this)) {
            subtitleRevision=SubtitleDefaults.revision(this);subtitleOverride=false
            applySubtitleSettings(SubtitleDefaults.load(this))
            listOfNotNull(subtitleView,glassesSubs).forEach{styleSubtitles(it)}
            subsWrap?.sbs=!subStereoSource && !renderer.monoOutput
            saveVideoSettings()
        }
        refreshPlaybackFavorite()
        audioOutputMonitor.start()
        glView.onResume()
        videoSurface?.takeIf{it.isValid}?.let{player?.setVideoSurface(it)}
        syncBackgroundPlayback()
        val sm = getSystemService(SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        sensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        handler.post(progressTick)
        fullscreenOverCutout()
        if(controlsLayoutReady && player!=null)showControls()
    }

    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==83)BatteryAlerts.sync(this)
    }

    override fun onPause() {
        super.onPause()
        activityResumed=false
        val keepPlaying=syncBackgroundPlayback()
        audioOutputMonitor.stop()
        stereoPanelInteracting=false
        renderer.compareOriginal=false
        saveVideoSettings()
        rememberPosition()
        handler.removeCallbacks(progressTick)
        handler.removeCallbacks(hideControls)
        (getSystemService(SENSOR_SERVICE) as SensorManager).unregisterListener(this)
        if(!keepPlaying)player?.pause()
        if(!keepPlaying || glassesDisplay==null) {
            if(keepPlaying)videoSurface?.let{player?.clearVideoSurface(it)}
            glView.onPause()
        }
        // leaving: free the glasses now, not in onDestroy — that runs only after the
        // screen underneath has resumed and tried to show its own presentation there
        if (isFinishing) presentation?.dismiss()
    }

    private fun applyAudioOutput(target:ExoPlayer?=player) {
        val p=target?:return
        val devices=AudioOutputs.devices(this)
        val choice=AudioOutputs.choice(this)
        val selected=AudioOutputPolicy.select(choice,AudioOutputs.endpoints(devices),preferredAudioOutputId)
        val device=selected?.let{chosen->devices.firstOrNull{it.id==chosen.id}}
        val message=try {
            p.setPreferredAudioDevice(device)
            preferredAudioOutputId=device?.id
            AudioOutputs.description(choice,selected)
        }catch(e:RuntimeException) {
            android.util.Log.w("NeoXR","Preferred audio output rejected",e)
            runCatching{p.setPreferredAudioDevice(null)}
            preferredAudioOutputId=null
            "Audio output unavailable. Using Android default; selection kept."
        }
        if(choice.group!="auto" && message!=lastAudioOutputMessage && ::sbsOverlay.isInitialized)sbsOverlay.flash(message)
        lastAudioOutputMessage=message
    }

    /** Save a separate checkpoint for each video; completed videos restart. */
    private fun rememberPosition() {
        val p=player?:return
        if(p.isCurrentMediaItemLive)return
        if(p.playbackState==Player.STATE_ENDED) {
            positions.save(playbackIdentity,0,p.duration.coerceAtLeast(0),true)
        }else if(p.isCurrentMediaItemSeekable && p.currentPosition>=0) {
            positions.save(playbackIdentity,p.currentPosition,p.duration.coerceAtLeast(0))
        }
    }

    private fun showResumeChoice(saved:PlaybackPosition) {
        val d=resources.displayMetrics.density
        val overlay=FrameLayout(this).apply {
            setBackgroundColor(if(getSharedPreferences("neoxr",MODE_PRIVATE).getBoolean("dayMode",false))0x99000000.toInt()else 0xE6000000.toInt())
            isClickable=true
        }
        val panel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding((18*d).toInt(),(12*d).toInt(),(18*d).toInt(),(14*d).toInt())
            setUiBackground(R.drawable.bg_input)
        }
        fun label(value:String,size:Float)=TextView(this).apply {
            text=value;textSize=size;setTextColor(uiColor(R.color.on_surface))
            setPadding(0,(6*d).toInt(),0,(6*d).toInt())
        }
        val header=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        header.addView(label("Resume playback?",17f),LinearLayout.LayoutParams(0,-2,1f))
        header.addView(label("✕",16f).apply{gravity=Gravity.CENTER;contentDescription="Cancel opening video";setOnClickListener{finish()}},LinearLayout.LayoutParams((40*d).toInt(),(40*d).toInt()))
        panel.addView(header)
        resumeSource=label(sourcePath.text.toString(),11f).apply{maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.MIDDLE}
        panel.addView(resumeSource)
        val stopped=Deo.formatDuration((saved.position/1000).toInt())
        val total=if(saved.duration>0)" / "+Deo.formatDuration((saved.duration/1000).toInt())else""
        panel.addView(label("Stopped at "+stopped+total,14f))
        val choices=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
        fun choice(title:String,start:Long)=label(title,14f).apply {
            gravity=Gravity.CENTER;setUiBackground(R.drawable.bg_input)
            setOnClickListener {
                if(isFinishing)return@setOnClickListener
                if(start==0L)positions.save(playbackIdentity,0)
                resumePos=start;resumeChoiceMade=true;resumeChoicePending=false
                sbsOverlay.removeView(overlay);resumeDialog=null;resumeSource=null
                maybeStart()
            }
        }
        choices.addView(choice("Start over",0),LinearLayout.LayoutParams(0,(48*d).toInt(),1f).apply{marginEnd=(4*d).toInt()})
        choices.addView(choice("Continue",saved.position),LinearLayout.LayoutParams(0,(48*d).toInt(),1f).apply{marginStart=(4*d).toInt()})
        panel.addView(choices)
        val scroll=android.widget.ScrollView(this).apply{addView(panel)}
        overlay.addView(scroll,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER).apply{setMargins((24*d).toInt(),(12*d).toInt(),(24*d).toInt(),(12*d).toInt())})
        sbsOverlay.addView(overlay,FrameLayout.LayoutParams(-1,-1));overlay.bringToFront()
        resumeDialog=overlay
    }

    override fun onStop() {
        super.onStop()
        // release the glasses' IMU socket while off screen: it accepts one client,
        // and holding it here would deny head tracking to the next player opened
        if (headMode && !(BackgroundPlayback.owns(player) && BackgroundPlayback.enabled(this) && glassesDisplay!=null && !isFinishing)) {
            headMode = false
            headTracker?.stop()
            headTracker = null
            btnHead?.let { mark(it, false) }
        }
    }

    companion object {
        /** Ambient glow dim factors; index 0 is off. Testers asked for brighter than one fixed level. */
        private val AMBIENT_STEPS = floatArrayOf(0f, 0.45f, 0.8f, 1.2f)
        private val AMBIENT_NAMES = arrayOf("off", "soft", "medium", "bright")
    }

    override fun onDestroy() {
        super.onDestroy()
        getSharedPreferences("neoxr",MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(globalSettingsListener)
        (getSystemService(DISPLAY_SERVICE) as DisplayManager)
            .unregisterDisplayListener(displayListener)
        headTracker?.stop()
        presentation?.dismiss()
        val current=player
        uiPlayerListener?.let{current?.removeListener(it)};uiPlayerListener=null
        videoSurface?.let{current?.clearVideoSurface(it)}
        if(BackgroundPlayback.owns(current)) {
            if(isFinishing)BackgroundPlayback.stop(this)
        }else current?.release()
        player=null
        videoSurface?.release()
        surfaceTexture?.release()
    }
}
