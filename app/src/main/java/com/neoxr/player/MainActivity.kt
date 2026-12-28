package com.neoxr.player

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private val settingsOnly get()=intent.getBooleanExtra("settingsOnly",false)
    private val prefs by lazy { getSharedPreferences("neoxr", MODE_PRIVATE) }
    private val library by lazy { LibraryStore(this) }
    private lateinit var wrap: SbsFrameLayout
    private lateinit var root: FrameLayout
    private var browser: LinearLayout? = null
    private var dialog: View? = null
    private var batteryPageOpen = false
    private var audioOutputPageOpen=false
    private var subtitlesPageOpen=false
    private var downloadPageOpen=false
    private var downloadText:TextView?=null
    private var downloadProgress:ProgressBar?=null
    private var downloadCancel:TextView?=null
    private var downloadOpen:TextView?=null
    private val downloadTick=object:Runnable {
        override fun run(){if(downloadPageOpen){refreshDownloadUi();batteryHandler.postDelayed(this,300)}}
    }
    private var audioOutputOptions:LinearLayout?=null
    private var audioOutputSettingButton:TextView?=null
    private val audioOutputMonitor by lazy { AudioOutputMonitor(this) { refreshAudioOutputUi() } }
    private var batteryPageText:TextView? = null
    private var batteryHeader:TextView? = null
    private val batteryHandler=android.os.Handler(android.os.Looper.getMainLooper())
    private val batteryTick=object:Runnable {
        override fun run(){refreshBatteryUi();batteryHandler.postDelayed(this,30000)}
    }
    private var settingsOpen = false
    private var settingsScroll: ScrollView? = null
    private var restoredSettingsScroll = 0
    private var location: LibraryItem? = null
    private var pendingLocation: LibraryItem? = null
    private var browsing = false
    private var items = emptyList<LibraryItem>()
    private var localVideos = emptyList<LibraryItem>()
    private var mediaLoaded = false
    private var loading = false
    private var generation = 0
    private val io = Executors.newSingleThreadExecutor()
    private var gridMode = false
    private var scale = 100
    private var lan: LanDiscovery? = null
    private var selectedPalette = -1
    private var playbackRequest = 0
    private val fileActions by lazy { LocalFileActions(this) }
    private var pendingObject: LibraryItem? = null
    private var pendingOperation = ""
    private val folderDates = java.util.concurrent.ConcurrentHashMap<String,Pair<Long,Long>>()
    private var sortMethod = 0
    private var sortDescending = false
    private fun dp(value: Number) = (value.toFloat() * resources.displayMetrics.density).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun text(value: String, size: Float = 12f, muted: Boolean = false) = TextView(this).apply {
        text=value; textSize=size; setTextColor(uiColor(if (muted) R.color.on_surface_variant else R.color.on_surface))
        maxLines=2; ellipsize=android.text.TextUtils.TruncateAt.END
    }
    private fun icon(kind: String, description: String, filled: Boolean = false, action: () -> Unit): UiIcon =
        UiIcon(this,kind,filled).apply {
            contentDescription=description; setUiBackground(R.drawable.bg_input)
            layoutParams=LinearLayout.LayoutParams(dp(36),dp(36)).apply { marginStart=dp(4) }
            setOnClickListener { action() }
        }
    private fun button(label: String, action: () -> Unit) = text(label,12f).apply {
        gravity=Gravity.CENTER; setPadding(dp(12),0,dp(12),0); setUiBackground(R.drawable.bg_input)
        layoutParams=LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,dp(36)).apply { marginStart=dp(6) }
        setOnClickListener { action() }
    }
    private fun line(parent: LinearLayout) { parent.addView(View(this).apply {
        setBackgroundColor(uiColor(R.color.surface_stroke))
    },LinearLayout.LayoutParams(-1,dp(1)).apply { topMargin=dp(12); bottomMargin=dp(10) }) }
    private fun heading(parent: LinearLayout, title: String, clear: (() -> Unit)? = null) {
        line(parent)
        parent.addView(row().apply {
            addView(text(title,15f).apply { setTypeface(typeface,android.graphics.Typeface.BOLD) },LinearLayout.LayoutParams(0,dp(36),1f))
            clear?.let { addView(icon("close","Clear history") { it() }) }
        })
    }
    private fun sites(): List<String> = runCatching { val a=JSONArray(prefs.getString("sites","[]")); List(a.length()){a.getString(it)} }.getOrDefault(emptyList())
    private fun saveSites(values: List<String>) { prefs.edit().putString("sites",JSONArray(values).toString()).apply(); renderHome() }
    private fun display(url: String) = if(Smb.isSmb(url)) "smb://"+Smb.display(url) else url
    private fun sourceName(url: String) = library.alias(url,if(Smb.isSmb(url)) Smb.display(url).trimEnd('/').substringAfterLast('/') else android.net.Uri.parse(url).host ?: url)
    private fun permission() = if(android.os.Build.VERSION.SDK_INT >=33) android.Manifest.permission.READ_MEDIA_VIDEO else android.Manifest.permission.READ_EXTERNAL_STORAGE

    override fun onCreate(savedInstanceState: Bundle?) {
        UiTheme.apply(this); super.onCreate(savedInstanceState)
        selectedPalette=UiTheme.signature(this)
        wrap=SbsFrameLayout.attach(this,R.layout.activity_main,keepOnPhone=true)
        wrap.onLongPressToggle=null
        root=wrap.findViewById(R.id.mainRoot)
        library.migrate()
        sortMethod=prefs.getInt("browserSort",0).coerceIn(0,3)
        sortDescending=prefs.getBoolean("browserDescending",false)
        pendingObject=savedInstanceState?.getString("pendingObject")?.let { runCatching { LibraryItem.from(org.json.JSONObject(it)) }.getOrNull() }
        pendingOperation=savedInstanceState?.getString("pendingOperation") ?: ""
        gridMode=prefs.getBoolean("browserGrid",true); scale=prefs.getInt("browserScale",100).coerceIn(70,180)
        restoredSettingsScroll=savedInstanceState?.getInt("settingsScroll",0)?:0
        val reopenSettings=savedInstanceState?.getBoolean("settingsOpen",false)==true || intent.getBooleanExtra("openSettings",false)
        intent.removeExtra("openSettings")
        renderHome()
        if(savedInstanceState?.getBoolean("batteryPageOpen",false)==true)batteryPage()
        else if(intent.getBooleanExtra("openBatterySettings",false)){intent.removeExtra("openBatterySettings");batteryPage()}
        else if(savedInstanceState?.getBoolean("subtitlesPageOpen",false)==true)subtitlesPage()
        else if(savedInstanceState?.getBoolean("audioOutputPageOpen",false)==true)audioOutputPage()
        else if(reopenSettings || settingsOnly)settings()
        if(savedInstanceState?.getBoolean("downloadPageOpen",false)==true || intent.getBooleanExtra("showDownload",false)) {
            intent.removeExtra("showDownload");showDownload()
        }
        else savedInstanceState?.getString("location")?.let { serialized ->
            runCatching { LibraryItem.from(org.json.JSONObject(serialized)) }.getOrNull()?.let { navigate(it) }
        }
    }
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean("batteryPageOpen",batteryPageOpen)
        out.putBoolean("audioOutputPageOpen",audioOutputPageOpen)
        out.putBoolean("subtitlesPageOpen",subtitlesPageOpen)
        out.putBoolean("downloadPageOpen",downloadPageOpen)
        out.putBoolean("settingsOpen",settingsOpen)
        out.putInt("settingsScroll",settingsScroll?.scrollY?:restoredSettingsScroll)
        pendingObject?.let{out.putString("pendingObject",it.json().toString())};out.putString("pendingOperation",pendingOperation)
        if(browsing) location?.let { out.putString("location",it.json().toString()) }
    }
    override fun onResume() {
        super.onResume()
        if(downloadPageOpen){batteryHandler.removeCallbacks(downloadTick);batteryHandler.post(downloadTick)}
        audioOutputMonitor.start()
        batteryHandler.removeCallbacks(batteryTick);batteryHandler.post(batteryTick)
        if(::wrap.isInitialized && Glasses.find(this)!=null)wrap.sbs=false
        if(selectedPalette != UiTheme.signature(this)) { recreate(); return }
        if(::root.isInitialized && dialog==null) {
            if(!browsing)renderHome() else if(!loading)renderBrowser()
        }
    }
    private fun renderHome() {
        if(!::root.isInitialized) return
        val home=column().apply { setPadding(dp(16),dp(12),dp(16),0); setBackgroundColor(uiColor(R.color.backdrop)) }
        root.removeAllViews(); root.addView(home,FrameLayout.LayoutParams(-1,-1))
        browser=null; dialog=null
        home.addView(row().apply {
            addView(column().apply {
                addView(text("NeoXR",19f).apply { setTypeface(typeface,android.graphics.Typeface.BOLD) })
                addView(text("v"+packageManager.getPackageInfo(packageName,0).versionName,8f,true))
            },LinearLayout.LayoutParams(0,-2,1f))
            batteryHeader=text(BatteryMonitor.status.percent?.let{"%.0f%%".format(java.util.Locale.ENGLISH,it)}?:"—",10f,true)
            addView(batteryHeader,LinearLayout.LayoutParams(dp(34),-2))
            addView(icon("folder","Open local files") { navigate(localRoot()) })
            addView(icon("sbs","Side by side",wrap.sbs) {
                wrap.sbs=!wrap.sbs; prefs.edit().putBoolean("menuSbs",wrap.sbs).apply(); renderHome()
            })
            addView(icon("gear","Settings") { settings() })
        })
        line(home)
        home.addView(text("Network",15f))
        home.addView(row().apply {
            val input=EditText(this@MainActivity).apply {
                hint="Site URL or smb://server/share"; textSize=11f; setSingleLine()
                setTextColor(uiColor(R.color.on_surface)); setHintTextColor(uiColor(R.color.on_surface_variant))
                setPadding(dp(12),0,dp(12),0); setUiBackground(R.drawable.bg_input)
                inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
                imeOptions=android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            }
            fun add() { runCatching {
                val url=Deo.normalizeSiteUrl(input.text.toString())
                saveSites((sites()+url).distinct())
                (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(input.windowToken,0)
            }.onFailure { wrap.flash("Enter a site URL or smb://server/share") } }
            addView(input,LinearLayout.LayoutParams(0,dp(36),1f))
            addView(button("Add") { add() })
            addView(icon("folder","Browse SMB servers on local network") { networkBrowser() })
            input.setOnEditorActionListener { _,action,_ -> if(action==android.view.inputmethod.EditorInfo.IME_ACTION_DONE) { add(); true } else false }
        },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })
        val scroll=ScrollView(this).apply { isFillViewport=false }
        val body=column().apply { setPadding(0,dp(8),0,dp(20)) }
        home.addView(scroll,LinearLayout.LayoutParams(-1,0,1f)); scroll.addView(body)
        for(url in sites()) {
            val entry=LibraryItem(url,url,sourceName(url),if(Smb.isSmb(url)) "smbFolder" else "site")
            homeItem(body,entry,if(Smb.isSmb(url)) ({ rename(entry) }) else null,"close",{
                confirm("Remove this source?",{ saveSites(sites().filter { it!=url }) })
            }) { if(Smb.isSmb(url)) navigate(entry) else startActivity(Intent(this,VideoListActivity::class.java).putExtra("url",url)) }
        }
        heading(body,"Favorites folders")
        val folders=library.list("folder_favorites")
        if(folders.isEmpty()) body.addView(text("Open a folder and tap ☆ to add it here.",10f,true))
        for(item in folders) homeItem(body,item,if(item.kind=="smbFolder") ({rename(item)}) else null,"close",{toggleFavorite(item)}) { navigate(item) }
        heading(body,"Favorites videos")
        val videos=library.list("video_favorites")
        if(videos.isEmpty()) body.addView(text("Tap ☆ beside a video to add it here.",10f,true))
        for(item in videos) homeItem(body,item,null,"close",{toggleFavorite(item)}) {
            if(item.folder.isEmpty() && item.launch.isNotEmpty())runCatching {
                startActivity(Intent.parseUri(item.launch,0).setClass(this,PlayerActivity::class.java))
            }.onFailure { play(item) }else play(item)
        }
        heading(body,"History") { historyOptions() }
        val history=library.list("history")
        if(history.isEmpty()) body.addView(text("No playback history yet.",10f,true))
        for(item in history) homeItem(body,item,null,"minus",{
            library.write("history",library.list("history").filter { it.key!=item.key }); renderHome()
        }) { if(item.folder.isNotEmpty()) play(item) else if(item.launch.isNotEmpty()) runCatching { startActivity(Intent.parseUri(item.launch,0).setClass(this,PlayerActivity::class.java)) }.onFailure { play(item) } else play(item) }
    }
    private fun homeItem(parent: LinearLayout,item: LibraryItem,edit:(()->Unit)?,removeIcon:String,remove:()->Unit,open:()->Unit) {
        val r=row().apply { minimumHeight=dp(50) }
        r.addView(UiIcon(this,if(item.isFolder) "folder" else "video").apply { setOnClickListener { open() } },LinearLayout.LayoutParams(dp(30),dp(36)))
        r.addView(column().apply {
            setPadding(dp(8),dp(5),dp(4),dp(5))
            addView(text(library.alias(item.key,item.name),12f))
            addView(text(if(item.kind=="localFolder") item.url else if(item.kind=="localBucket") "On this device" else display(item.url),9f,true))
            setOnClickListener { open() }
        },LinearLayout.LayoutParams(0,-2,1f))
        if(edit!=null) r.addView(icon("edit","Rename shortcut") { edit() })
        r.addView(icon(removeIcon,if(removeIcon=="minus") "Remove from history" else "Remove shortcut") { remove() })
        if(item.isFolder || LocalVideoRules.isLocalFile(item) || Smb.isSmb(item.url)) {
            fun bind(view:View) {
                view.setOnClickListener{open()}
                view.setOnLongClickListener{contextMenu(item);true}
                if(view is ViewGroup)for(i in 0 until view.childCount)bind(view.getChildAt(i))
            }
            r.setOnClickListener{open()}
            r.setOnLongClickListener{contextMenu(item);true}
            bind(r.getChildAt(0));bind(r.getChildAt(1))
        }
        parent.addView(r)
    }
    private fun localRoot()=LibraryItem("local:","","Local videos","localFolder",volume="")
    private fun migrateBuckets() {
        val old=library.list("folder_favorites")
        val migrated=old.map { item -> if(item.kind=="localBucket") {
            localVideos.firstOrNull { it.key.substringAfterLast('|')==item.url }?.let {
                localFolder(it.folder,it.volume)
            } ?: item
        } else if(item.kind=="localFolder")localFolder(item.url,item.volume) else item }.distinctBy { it.key }
        if(migrated!=old) library.write("folder_favorites",migrated)
        for(collection in listOf("video_favorites","history")) {
            val records=library.list(collection)
            val updated=records.map{record->
                val match=localVideos.firstOrNull{(it.url==record.url || it.folder==record.folder && it.name==record.name && it.volume==record.volume)}
                if(match==null || !record.url.startsWith("content:"))record
                else {
                    if(record.url!=match.url)PlaybackPositions.open(this).copy(record.url,match.url)
                    record.copy(key=if(collection=="history")match.url else match.key,url=match.url,name=match.name,
                    volume=match.volume,folder=match.folder,size=match.size,created=match.created,modified=match.modified,
                    launch=Intent(this,PlayerActivity::class.java).setAction(Intent.ACTION_VIEW).setData(android.net.Uri.parse(match.url)).toUri(0))
                }
            }
            if(updated!=records)library.write(collection,updated)
        }
    }
    private fun localFolder(path:String,volume:String="external_primary")=LibraryRules.folder(path,volume)
    private fun navigate(target: LibraryItem) {
        lan?.stop(); lan=null
        browsing=true; location=target; loading=true; items=emptyList(); renderBrowser()
        val token=++generation
        if(target.kind.startsWith("local")) {
            if(checkSelfPermission(permission())!=PackageManager.PERMISSION_GRANTED) {
                pendingLocation=target; requestPermissions(arrayOf(permission()),8); return
            }
            io.execute {
                val result=runCatching {
                    val videos=loadLocal()
                    val resolved=if(target.kind=="localBucket") videos.firstOrNull{it.key.substringAfterLast('|')==target.url}
                        ?.let{localFolder(it.folder,it.volume)}?:localRoot() else if(target.url.isNotEmpty())localFolder(target.url,target.volume) else localRoot()
                    val listed=if(resolved.url.isNotEmpty() && fileActions.resolve(resolved,false)!=null)
                        fileActions.listFolder(resolved,videos) else LibraryRules.localChildren(videos,resolved.url,resolved.volume)
                    Triple(videos,resolved,listed)
                }
                runOnUiThread {
                    if(token!=generation || isDestroyed) return@runOnUiThread
                    result.onSuccess { (videos,resolved,listed) ->
                        localVideos=videos;mediaLoaded=true;migrateBuckets();location=resolved;items=listed.map{entry->if(entry.isFolder)folderDates["${entry.volume}:${entry.url}"]?.let{entry.copy(created=it.first,modified=it.second)}?:entry else entry}
                    }.onFailure { wrap.flash("Cannot read videos: ${it.message}") }
                    loading=false; renderBrowser()
                }
            }
        } else {
            io.execute {
                val result=runCatching { Smb.list(target.url) }
                runOnUiThread {
                    if(token!=generation || isDestroyed) return@runOnUiThread
                    items=result.getOrDefault(emptyList()).map { entry ->
                        val url=Smb.child(target.url,entry.name)
                        LibraryItem(url,url,entry.name,if(entry.isDir) "smbFolder" else "smbVideo",target.url,
                            size=if(entry.isDir)-1 else entry.size,created=entry.created,modified=entry.modified)
                    }
                    loading=false; renderBrowser()
                    result.exceptionOrNull()?.let { wrap.flash(Smb.explain(it),5000) }
                }
            }
        }
    }
    private fun loadLocal(): List<LibraryItem> {
        val modern=android.os.Build.VERSION.SDK_INT>=29
        val found=mutableListOf<LibraryItem>()
        folderDates.clear()
        contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Video.Media._ID,MediaStore.Video.Media.DISPLAY_NAME,
                if(modern) "relative_path" else "_data",MediaStore.Video.Media.BUCKET_ID,
                MediaStore.Video.Media.SIZE,MediaStore.Video.Media.DATE_MODIFIED,
                "_data",if(modern) "volume_name" else MediaStore.Video.Media.BUCKET_ID),
            null,null,MediaStore.Video.Media.DISPLAY_NAME+" COLLATE NOCASE ASC")?.use { cursor ->
            while(cursor.moveToNext()) {
                val uri=android.content.ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,cursor.getLong(0)).toString()
                val raw=cursor.getString(2) ?: "Other/"
                val diskPath=cursor.getString(6) ?: ""
                val volume=if(modern) cursor.getString(7) ?: "external_primary" else
                    if(diskPath.startsWith("/storage/emulated/")) "external_primary" else diskPath.removePrefix("/storage/").substringBefore('/')
                val path=if(modern) raw else raw.substringBeforeLast('/').removePrefix(
                    if(volume=="external_primary") "/storage/emulated/0/" else "/storage/$volume/").trim('/')+"/"
                val created=if(diskPath.isEmpty())0L else runCatching { java.nio.file.Files.readAttributes(java.nio.file.Paths.get(diskPath),
                    java.nio.file.attribute.BasicFileAttributes::class.java).creationTime().toMillis() }.getOrDefault(0L)
                var directory=path
                val basePath=diskPath.takeIf{it.isNotEmpty()}?.substringBeforeLast('/')?.removeSuffix(path.trimEnd('/'))
                while(directory.isNotEmpty() && basePath!=null) {
                    val key="$volume:$directory"
                    if(!folderDates.containsKey(key))folderDates[key]=runCatching{
                        val attributes=java.nio.file.Files.readAttributes(java.nio.file.Paths.get(basePath+directory),java.nio.file.attribute.BasicFileAttributes::class.java)
                        attributes.creationTime().toMillis() to attributes.lastModifiedTime().toMillis()
                    }.getOrDefault(0L to 0L)
                    directory=directory.trimEnd('/').substringBeforeLast('/',"").let{if(it.isEmpty())""else "$it/"}
                }
                found.add(LibraryItem(uri+"|"+cursor.getString(3),uri,cursor.getString(1) ?:"Video","localVideo",path,
                    size=cursor.getLong(4),created=created,modified=cursor.getLong(5)*1000,volume=volume))
            }
        }
        val positions=PlaybackPositions.open(this)
        for(video in found) {
            val pending="pending:${video.volume}:${video.folder}${video.name}"
            positions.copy(pending,video.url);positions.forget(pending)
        }
        val settings=getSharedPreferences("video_settings",MODE_PRIVATE)
        for(video in found)settings.getString("pending:${video.volume}:${video.folder}${video.name}",null)?.let{snapshot->
            settings.edit().putString(videoSettingsKey(video.url),snapshot)
                .remove("pending:${video.volume}:${video.folder}${video.name}").apply()
        }
        return found
    }
    private fun localChildren(path:String) = LibraryRules.localChildren(localVideos,path,location?.volume)
    private fun goBack() {
        val current=location ?: return
        if(current.kind.startsWith("local")) {
            if(current.url.isEmpty()) return
            val path=current.url.trimEnd('/').substringBeforeLast('/',"").let { if(it.isEmpty()) "" else "$it/" }
            navigate(if(path.isEmpty())localRoot() else localFolder(path,current.volume))
        } else Smb.parent(current.url)?.let { navigate(LibraryItem(it,it,Smb.display(it),"smbFolder")) } ?: networkBrowser()
    }
    private fun home() {
        generation++; lan?.stop(); lan=null; browsing=false; location=null; loading=false; renderHome()
    }
    private fun renderBrowser() {
        if(!browsing || !::root.isInitialized) return
        val oldGrid = browser?.findViewWithTag<GridView>("browserItems")
        val keepPosition = if (browser?.tag == location?.key) oldGrid?.firstVisiblePosition ?: 0 else 0
        browser?.let { root.removeView(it) }
        val panel=column().apply { setPadding(dp(12),dp(12),dp(12),0); setBackgroundColor(uiColor(R.color.backdrop)) }
        browser=panel; panel.tag=location?.key; root.addView(panel,FrameLayout.LayoutParams(-1,-1))
        dialog?.bringToFront()
        val current=location ?:localRoot()
        items=BrowserSorting.sort(items,sortMethod,sortDescending,library.list("history"))
        panel.addView(row().apply {

            addView(icon("back","Parent folder") { goBack() }.apply { isEnabled=current.url.isNotEmpty(); alpha=if(isEnabled) 1f else .3f })
            addView(column().apply {
                addView(text(if(current.kind.startsWith("smb"))display(current.url) else current.url.ifEmpty{"Local videos"},11f,true))
                if(current.kind.startsWith("smb"))android.net.Uri.parse(current.url).host?.let{host->
                    val name=text(ServerNames.cached(this@MainActivity,host)?:"Resolving name…",9f,true);addView(name)
                    ServerNames.lookup(applicationContext,host){resolved->runOnUiThread{if(!isDestroyed)name.text=resolved?:"Name unavailable"}}
                }
            },LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(8) })
            addView(icon("sort","Sort files") { sortingMenu() })
            addView(icon(if(gridMode) "list" else "grid","Switch list / tiles") {
                gridMode=!gridMode; prefs.edit().putBoolean("browserGrid",gridMode).apply(); renderBrowser()
            })
            addView(icon("star","Toggle folder favorite",library.contains(current)) { if(current.url.isNotEmpty()) toggleFavorite(current) }.apply { isEnabled=current.url.isNotEmpty(); alpha=if(isEnabled) 1f else .3f; background=null })
            addView(icon("close","Main menu") { home() })
            addView(icon("gear","Settings") { settings() })
        })
        panel.addView(text("Sort: "+BrowserSorting.names[sortMethod]+" · "+BrowserSorting.orderName(sortMethod,sortDescending),9f,true).apply{
            setPadding(dp(6),dp(5),dp(6),0)
        })
        if(loading) panel.addView(text("Loading…",12f,true).apply { setPadding(dp(8),dp(16),0,0) })
        else if(items.isEmpty()) panel.addView(text("No accessible videos or folders here.",12f,true).apply { setPadding(dp(8),dp(16),0,0) })
        val grid=GridView(this).apply {
            tag="browserItems"
            verticalSpacing=dp(6); horizontalSpacing=dp(6); stretchMode=GridView.STRETCH_COLUMN_WIDTH
            clipToPadding=false; setPadding(0,dp(8),0,dp(8))
            adapter=BrowserAdapter()
        }
        panel.addView(grid,LinearLayout.LayoutParams(-1,0,1f))
        fun columns() {
            val available=if(grid.width>0) grid.width else resources.displayMetrics.widthPixels-dp(24)
            grid.numColumns=if(gridMode) maxOf(1,available/dp(120f*scale/100)) else 1
        }
        grid.post { columns(); if(keepPosition>0) grid.setSelection(keepPosition) }
        val footer=row()
        footer.addView(text("−",14f),LinearLayout.LayoutParams(dp(22),dp(36)))
        val zoomLabel=text("$scale%",10f,true)
        footer.addView(SeekBar(this).apply {
            max=110; progress=scale-70; contentDescription="Browser interface scale"
            progressTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary))
            thumbTintList=progressTintList
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(view:SeekBar,value:Int,user:Boolean) {
                    if(!user)return; scale=value+70; zoomLabel.text="$scale%"; columns(); (grid.adapter as BaseAdapter).notifyDataSetChanged()
                }
                override fun onStartTrackingTouch(view:SeekBar){}
                override fun onStopTrackingTouch(view:SeekBar){prefs.edit().putInt("browserScale",scale).apply()}
            })
        },LinearLayout.LayoutParams(0,dp(40),1f))
        footer.addView(text("+",14f),LinearLayout.LayoutParams(dp(22),dp(36))); footer.addView(zoomLabel)
        panel.addView(footer)
    }
    private fun sortingMenu() {
        val panel=modal("Sort by")
        fun refresh() {
            prefs.edit().putInt("browserSort",sortMethod).putBoolean("browserDescending",sortDescending).apply()
            renderBrowser()
            sortingMenu()
        }
        panel.addView(text("Order",13f))
        panel.addView(row().apply {
            for(descending in listOf(false,true))addView(button((if(sortDescending==descending)"● "else"○ ")+BrowserSorting.orderName(sortMethod,descending)) {
                sortDescending=descending;refresh()
            },LinearLayout.LayoutParams(0,dp(48),1f).apply{setMargins(dp(2),dp(4),dp(2),dp(4))})
        })
        line(panel)
        for(index in BrowserSorting.names.indices) panel.addView(button((if(sortMethod==index)"● " else "○ ")+BrowserSorting.names[index]) {
            sortMethod=index;refresh()
        },LinearLayout.LayoutParams(-1,dp(40)))
        panel.addView(text("Folders first. Unavailable dates or sizes are placed last.",10f,true))
        panel.addView(button("Done"){closeDialog()},LinearLayout.LayoutParams(-1,dp(40)))
    }
    private fun contextMenu(item:LibraryItem) {
        if(LocalVideoRules.isLocalFile(item)) {
            val panel=modal("File actions")
            panel.addView(text("Reading file information…",12f))
            val waiting=dialog
            io.execute {
                val resolved=LocalMediaInfo.enrich(this,item)
                runOnUiThread{if(!isDestroyed && !isFinishing && dialog===waiting)showContextMenu(resolved)}
            }
        }else showContextMenu(item)
    }
    private fun showContextMenu(item:LibraryItem) {
        val panel=modal(item.name)
        fun action(label:String,run:()->Unit){panel.addView(button(label){closeDialog();run()},LinearLayout.LayoutParams(-1,dp(40)))}
        val local=item.kind.startsWith("local") || LocalVideoRules.isLocalFile(item)
        if(local) {
            action("Rename"){localAction(item,"rename")}
            action("Move"){localAction(item,"move")}
            action("Copy"){localAction(item,"copy")}
            action("Share"){localAction(item,"share")}
        } else action("Share link"){shareUri(display(item.url),null)}
        if(!item.isFolder && Smb.isSmb(item.url))action("Download"){chooseDownload(item)}
        action(if(library.contains(item))"Remove from favorites" else "Add to favorites"){toggleFavorite(item)}
        action("File information"){information(item)}
        if(local)action("Delete"){confirm("Delete ${item.name}? This removes the actual object.",{localAction(item,"delete")})}
    }
    private fun information(item:LibraryItem) {
        val panel=modal("File information")
        fun date(value:Long)=if(value>0)java.text.DateFormat.getDateTimeInstance().format(java.util.Date(value)) else "Not available"
        val last=library.list("history").filter{it.url==item.url || (item.isFolder && it.volume==item.volume && it.folder.startsWith(item.url))}.maxOfOrNull{it.time}?:0L
        panel.addView(text("Name: ${item.name}\nType: ${if(item.isFolder)"Folder" else "Video"}\nPath: ${if(item.kind=="smbFolder" || item.kind=="smbVideo")display(item.url) else item.folder.ifEmpty{item.url}}\nSize: ${formatFileSize(item.size)}\nCreated: ${date(item.created)}\nModified: ${date(item.modified)}\nLast viewed: ${if(last==0L)"Never" else date(last)}",12f).apply{maxLines=Int.MAX_VALUE;setLineSpacing(0f,1.3f)})
    }
    private fun shareUri(value:String,mime:String?) {
        val intent=Intent(Intent.ACTION_SEND).apply {
            if(mime==null){type="text/plain";putExtra(Intent.EXTRA_TEXT,value)}
            else {type=mime;putExtra(Intent.EXTRA_STREAM,android.net.Uri.parse(value));addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData=android.content.ClipData.newRawUri("Shared file",android.net.Uri.parse(value))}
        }
        runCatching{startActivity(Intent.createChooser(intent,"Share"))}.onFailure { error->
            modal("Cannot share file").addView(text(error.message?:"File access is unavailable.",12f))
        }
    }
    private fun localAction(item:LibraryItem,operation:String) {
        pendingObject=item;pendingOperation=operation
        if(fileActions.resolve(item,operation !in listOf("copy","share"))==null) {
            val panel=modal("Folder access required")
            panel.addView(text(if(item.isFolder)"Choose the containing folder on the next screen. Access can be revoked in system settings." else "Select this exact file under Internal storage or the SD card on the next screen to grant access.",12f))
            panel.addView(button(if(item.isFolder)"Choose folder"else"Choose file") {
                closeDialog()
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(if(item.isFolder)Intent.ACTION_OPEN_DOCUMENT_TREE else Intent.ACTION_OPEN_DOCUMENT).apply{
                    if(!item.isFolder){type="*/*";addCategory(Intent.CATEGORY_OPENABLE)}
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                    putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,if(item.isFolder)fileActions.initial(item)else fileActions.sourceInitial(item))
                },if(item.isFolder)71 else 74)
            })
            return
        }
        performLocalAction(item,operation)
    }
    private fun runFileAction(item:LibraryItem,operation:()->android.net.Uri?,done:(android.net.Uri?)->Unit={}) {
        val panel=modal("Working…")
        panel.addView(text("Please wait for the file operation to finish.",12f))
        io.execute {
            val result=runCatching{operation()}
            runOnUiThread {
                if(isDestroyed)return@runOnUiThread
                closeDialog()
                result.onSuccess{uri->done(uri);if(browsing)location?.let{navigate(it)}else renderHome()}
                    .onFailure{error->val message=modal("Operation failed");message.addView(text(error.message?:"The object could not be changed.",12f))}
            }
        }
    }
    private fun performLocalAction(item:LibraryItem,operation:String) {
        when(operation) {
            "rename" -> {
                val panel=modal("Rename")
                val input=EditText(this).apply{setText(item.name);setSingleLine();setTextColor(uiColor(R.color.on_surface))}
                panel.addView(input,LinearLayout.LayoutParams(-1,dp(46)))
                panel.addView(button("Rename"){
                    val name=input.text.toString().trim()
                    if(name.isNotEmpty()) {closeDialog();runFileAction(item,{fileActions.rename(item,name)}){uri->
                        updateLocalReferences(item,requireNotNull(uri),name,"rename")
                    }}
                })
            }
            "copy","move" -> {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                    putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,fileActions.initial(item))
                },if(operation=="copy")72 else 73)
            }
            "share" -> if(item.isFolder)runFileAction(item,{fileActions.shareFolder(item)}){uri->shareUri(requireNotNull(uri).toString(),"application/zip")}
                else {
                    val uri=requireNotNull(fileActions.resolve(item,false))
                    val mime=runCatching{contentResolver.getType(uri)}.getOrNull()?:"application/octet-stream"
                    shareUri(uri.toString(),mime)
                }
            "delete" -> runFileAction(item,{fileActions.delete(item);null}){updateLocalReferences(item,null,"","delete")}
        }
    }
    private fun videoSettingsKey(value:String)=java.security.MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString(""){"%02x".format(it)}
    private fun updateLocalReferences(item:LibraryItem,newUri:android.net.Uri?,newName:String,operation:String) {
        val documentId=newUri?.let{runCatching{android.provider.DocumentsContract.getDocumentId(it)}.getOrNull()}
        val newPath=documentId?.substringAfter(':')
        val newVolume=documentId?.substringBefore(':')?.let{if(it=="primary")"external_primary" else it.lowercase()}?:item.volume
        val sourcePath=if(item.isFolder)item.url else item.folder+item.name
        val playbackPositions=PlaybackPositions.open(this)
        if(operation=="delete") {
            val deleted=if(item.isFolder)localVideos.filter{it.volume==item.volume && it.folder.startsWith(item.url)}else listOf(item)
            for(video in deleted)playbackPositions.forget(video.url)
        }
        if(newPath!=null) {
            val settings=getSharedPreferences("video_settings",MODE_PRIVATE)
            val videos=if(item.isFolder)localVideos.filter{it.volume==item.volume && it.folder.startsWith(item.url)} else listOf(item)
            for(video in videos) {
                val original=video.folder+video.name
                val target=newPath.trimEnd('/')+if(item.isFolder)"/"+original.removePrefix(item.url).trimStart('/') else ""
                playbackPositions.copy(video.url,"pending:$newVolume:$target")
                settings.getString(videoSettingsKey(video.url),null)?.let{snapshot->
                    settings.edit().putString("pending:$newVolume:$target",snapshot).apply()
                }
            }
        }
        for(collection in listOf("folder_favorites","video_favorites","history")) {
            val records=library.list(collection).mapNotNull{record->
                val path=if(record.isFolder)record.url else record.folder+record.name
                val same=record.key==item.key || record.url==item.url ||
                    record.volume==item.volume && record.kind.startsWith("local") &&
                    (path==sourcePath || item.isFolder && path.startsWith(sourcePath.trimEnd('/')+"/"))
                if(!same)record
                else if(operation=="delete"){playbackPositions.forget(record.url);null}
                else if(newPath!=null) {
                    val suffix=path.removePrefix(sourcePath.trimEnd('/')).trimStart('/')
                    val target=newPath.trimEnd('/')+if(suffix.isEmpty())"" else "/$suffix"
                    val targetId=documentId!!.substringBefore(':')+":"+target
                    val url=(if(android.provider.DocumentsContract.isTreeUri(requireNotNull(newUri)))android.provider.DocumentsContract.buildDocumentUriUsingTree(newUri,targetId)
                        else android.provider.DocumentsContract.buildDocumentUri(newUri.authority,targetId)).toString()
                    val updated=if(record.isFolder) LibraryRules.folder(target.trimEnd('/')+"/",newVolume).copy(name=target.substringAfterLast('/'))
                        else record.copy(key=url,url=url,name=target.substringAfterLast('/'),
                            folder=target.substringBeforeLast('/',"").let{if(it.isEmpty())""else "$it/"},volume=newVolume,
                            launch=Intent(this,PlayerActivity::class.java).setAction(Intent.ACTION_VIEW).setData(android.net.Uri.parse(url)).toUri(0))
                    if(!record.isFolder){
                        playbackPositions.copy(record.url,url)
                        val settings=getSharedPreferences("video_settings",MODE_PRIVATE)
                        fun hash(value:String)=java.security.MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString(""){"%02x".format(it)}
                        settings.getString(hash(record.url),null)?.let{settings.edit().putString(hash(url),it).apply()}
                    }
                    updated
                }else record
            }
            library.write(collection,records)
        }
        if(item.isFolder && operation=="rename" && location?.url?.startsWith(item.url)==true && newPath!=null)
            location=LibraryRules.folder(newPath.trimEnd('/')+"/",newVolume)
        mediaLoaded=false
    }
    @Deprecated("Activity result compatibility")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==77) {
            if(resultCode!=RESULT_OK)return
            @Suppress("DEPRECATION")
            val tone=if(android.os.Build.VERSION.SDK_INT>=33)data?.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI,android.net.Uri::class.java)
                else data?.getParcelableExtra<android.net.Uri>(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            tone?.let{uri->runCatching{contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
            BatteryAlerts.save(this,BatteryAlerts.config(this).copy(tone=tone?.toString()?:""))
            if(batteryPageOpen)batteryPage()
            return
        }
        if(requestCode==76) {
            val item=pendingObject;pendingObject=null;pendingOperation=""
            val destination=data?.data
            if(resultCode!=RESULT_OK || destination==null || item==null)return
            runCatching {
                runCatching {
                    val read=data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION!=0
                    val write=data.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION!=0
                    when {
                        read && write->contentResolver.takePersistableUriPermission(destination,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                        read->contentResolver.takePersistableUriPermission(destination,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        write->contentResolver.takePersistableUriPermission(destination,Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    }
                }
                SmbDownloadService.start(this,item.url,item.name,destination)
                if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                    runCatching{requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),82)}
                showDownload()
            }.onFailure { error->
                io.execute{runCatching{android.provider.DocumentsContract.deleteDocument(contentResolver,destination)}}
                modal("Download failed").addView(text(error.message?:"Could not start the download",12f))
            }
            return
        }
        if(requestCode !in 71..74 || resultCode!=RESULT_OK)return
        val uri=data?.data?:return;val item=pendingObject?:return
        runCatching{
            if(requestCode==74) {
                fileActions.rememberFile(item,uri,data.flags)
                performLocalAction(item,pendingOperation)
            }else if(requestCode==71) {
                fileActions.remember(uri,data.flags)
                require(fileActions.resolve(item,pendingOperation !in listOf("copy","share"))!=null){"Choose the containing folder on the same storage volume."}
                performLocalAction(item,pendingOperation)
            }else {
                require(uri.authority=="com.android.externalstorage.documents"){"Choose a destination under Internal storage or an SD card."}
                fileActions.remember(uri,data.flags)
                runFileAction(item,{fileActions.transfer(item,uri,requestCode==73)}){newUri->
                    if(requestCode==73)updateLocalReferences(item,newUri,item.name,"move")
                }
            }
        }.onFailure { val panel=modal("Folder access");panel.addView(text(it.message?:"Cannot access this folder.",12f)) }
    }

    private fun formatFileSize(bytes:Long):String {
        if(bytes<0)return "Size unavailable"
        val units=arrayOf("B","KB","MB","GB","TB","PB","EB")
        var size=bytes.toDouble();var unit=0
        while(size>=1000 && unit<units.lastIndex){size/=1000;unit++}
        if(unit==0)return "$bytes B"
        // Promote a value that would round to 1000 in the smaller unit.
        if(size>=999.95 && unit<units.lastIndex){size/=1000;unit++}
        val number=String.format(java.util.Locale.ENGLISH,"%.1f",size).removeSuffix(".0")
        return "$number ${units[unit]}"
    }

    private fun sortingDetail(item:LibraryItem,history:List<LibraryItem>):String? {
        fun date(value:Long)=java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",java.util.Locale.ENGLISH).format(java.util.Date(value))
        return when(sortMethod) {
            1 -> formatFileSize(item.size)
            2 -> if(item.created>0)date(item.created)else"Date unavailable"
            3 -> BrowserSorting.lastViewed(item,history).let{if(it>0)date(it)else"Never viewed"}
            else -> null
        }
    }
    private inner class BrowserAdapter:BaseAdapter() {
        private val history=library.list("history")
        override fun getCount()=items.size
        override fun getItem(position:Int)=items[position]
        override fun getItemId(position:Int)=position.toLong()
        override fun getView(position:Int,convert:View?,parent:ViewGroup):View {
            val item=items[position]; val factor=scale/100f
            val container=if(gridMode) column() else row()
            container.setUiBackground(R.drawable.bg_input)
            container.setPadding(dp(5),dp(4),dp(5),dp(4))
            val star=icon("star","Favorite "+item.name,library.contains(item)) { toggleFavorite(item) }
            star.background=null
            star.layoutParams=LinearLayout.LayoutParams(dp(30f*factor),dp(34f*factor))
            fun open() { if(item.isFolder) navigate(item) else play(item,items.filter { !it.isFolder }) }
            container.setOnClickListener { open() }
            val preview=FrameLayout(this@MainActivity).apply {
                addView(UiIcon(this@MainActivity,if(item.isFolder)"folder" else "video"),FrameLayout.LayoutParams(-1,-1))
                if(!item.isFolder) {
                    val image=ImageView(this@MainActivity).apply { scaleType=ImageView.ScaleType.CENTER_CROP }
                    addView(image,FrameLayout.LayoutParams(-1,-1)); VideoPreviews.load(applicationContext,item.url,image)
                }
                setUiBackground(R.drawable.bg_thumb);clipToOutline=true
                setOnClickListener { open() }
            }
            val displayName=library.alias(item.key,item.name)+(if(item.isFolder && location?.url.isNullOrEmpty())"\n"+if(item.volume=="external_primary")"Internal storage"else"SD card: ${item.volume}" else "")
            val name=text(displayName,11f*factor).apply { maxLines=2; gravity=Gravity.CENTER_VERTICAL; setOnClickListener {open()} }
            val detail=sortingDetail(item,history)
            val labelGroup=column().apply {
                gravity=Gravity.CENTER_VERTICAL
                addView(name,LinearLayout.LayoutParams(-1,-2))
                if(detail!=null)addView(text(detail,9f*factor,true).apply{maxLines=2},LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(1)})
                setOnClickListener{open()}
            }
            if(gridMode) {
                container.addView(row().apply { addView(star); addView(labelGroup,LinearLayout.LayoutParams(0,dp((if(detail==null)38f else 56f)*factor),1f)) })
                container.addView(preview,LinearLayout.LayoutParams(-1,dp(76f*factor)))
            } else {
                container.addView(star); container.addView(labelGroup,LinearLayout.LayoutParams(0,dp((if(detail==null)52f else 64f)*factor),1f))
                container.addView(preview,LinearLayout.LayoutParams(dp(80f*factor),dp(48f*factor)))
            }
            for(view in listOf(container,name,labelGroup,preview,star)) view.setOnLongClickListener { contextMenu(item); true }
            return container
        }
    }
    private fun play(item:LibraryItem, queue:List<LibraryItem> = emptyList()) {
        val request = ++playbackRequest
        if (queue.isEmpty() && item.folder.isNotEmpty()) {
            wrap.flash("Opening video…")
            io.execute {
                val siblings = runCatching {
                    if (Smb.isSmb(item.url)) Smb.list(item.folder).filter { !it.isDir }.map {
                        val url = Smb.child(item.folder,it.name)
                        LibraryItem(url,url,it.name,"smbVideo",item.folder)
                    } else loadLocal().filter { it.folder == item.folder }
                }.getOrDefault(emptyList())
                runOnUiThread { if (!isDestroyed && request == playbackRequest) startVideo(item,siblings) }
            }
        } else startVideo(item,queue)
    }
    private fun startVideo(item:LibraryItem, queue:List<LibraryItem>) {
        val intent=Intent(this,PlayerActivity::class.java).putExtra("displayTitle",item.name)
            .putExtra("browserFolder",item.folder).putExtra("browserKind",item.kind).putExtra("browserVolume",item.volume)
        if(Smb.isSmb(item.url) || item.url.startsWith("http")) intent.putExtra("stream",item.url)
        else intent.setAction(Intent.ACTION_VIEW).setData(android.net.Uri.parse(item.url))
        startActivity(if(queue.isEmpty()) intent else FileQueue.attach(this,intent,queue.map {it.url}))
    }
    private fun toggleFavorite(item:LibraryItem) {
        val remove=library.contains(item)
        val action={ library.toggle(item); if(browsing) renderBrowser() else renderHome() }
        if(remove && item.isFolder) confirm("Remove this folder from favorites?",action) else action()
    }
    private fun rename(item:LibraryItem) {
        val panel=modal("Rename shortcut")
        panel.addView(text("Only the displayed name changes. The network folder is not renamed.",11f,true))
        val input=EditText(this).apply { setText(library.alias(item.key,item.name)); textSize=14f; setTextColor(uiColor(R.color.on_surface)); setSingleLine() }
        panel.addView(input,LinearLayout.LayoutParams(-1,dp(48)))
        panel.addView(button("Save") { library.rename(item.key,input.text.toString()); closeDialog(); if(browsing)renderBrowser() else renderHome() })
    }
    private fun closeDialog(){
        downloadPageOpen=false;downloadText=null;downloadProgress=null;downloadCancel=null;downloadOpen=null
        batteryHandler.removeCallbacks(downloadTick)
        batteryPageOpen=false;batteryPageText=null
        audioOutputPageOpen=false;audioOutputOptions=null;audioOutputSettingButton=null
        subtitlesPageOpen=false
        if(settingsOpen)restoredSettingsScroll=settingsScroll?.scrollY?:restoredSettingsScroll
        settingsOpen=false;settingsScroll=null
        lan?.stop();lan=null;dialog?.let{root.removeView(it)};dialog=null
    }
    private fun modal(title:String):LinearLayout {
        closeDialog()
        val overlay=FrameLayout(this).apply {
            setBackgroundColor(if(prefs.getBoolean("dayMode",false)) 0x66000000 else 0xE6000000.toInt())
            isClickable=true
        }
        val box=column().apply { setPadding(dp(18),dp(12),dp(18),dp(14)); setUiBackground(R.drawable.bg_input) }
        box.addView(row().apply {
            addView(text(title,16f),LinearLayout.LayoutParams(0,dp(40),1f))
            addView(icon("close","Close dialog") {
                if(settingsOnly){if(title=="Settings")finish()else settings()}
                else if(batteryPageOpen || audioOutputPageOpen || subtitlesPageOpen){closeDialog();settings()}else closeDialog()
            })
            if(title!="Settings")addView(icon("gear","Settings"){settings()})
        })
        val scroll=ScrollView(this); scroll.addView(box)
        overlay.addView(scroll,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER).apply { leftMargin=dp(24);rightMargin=dp(24);topMargin=dp(16);bottomMargin=dp(16) })
        root.addView(overlay,FrameLayout.LayoutParams(-1,-1));dialog=overlay
        UiAppearance.apply(overlay)
        return box
    }
    private fun confirm(message:String,action:()->Unit) {
        val panel=modal(message)
        panel.addView(row().apply { addView(button("Cancel"){if(settingsOnly)settings()else closeDialog()});addView(button("Confirm"){closeDialog();action()}) })
    }
    private fun settings() {
        val panel=modal("Settings")
        settingsOpen=true
        settingsScroll=panel.parent as? ScrollView
        settingsScroll?.let { scroll ->
            scroll.viewTreeObserver.addOnPreDrawListener(object:android.view.ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw():Boolean {
                    scroll.viewTreeObserver.removeOnPreDrawListener(this)
                    scroll.scrollTo(0,restoredSettingsScroll)
                    return true
                }
            })
        }
        panel.addView(text("Appearance",13f))
        val day=prefs.getBoolean("dayMode",false)
        panel.addView(row().apply {
            for((name,value) in listOf("Day" to true,"Night" to false)) {
                addView(button((if(day==value) "● " else "○ ")+name) {
                    if(day!=value) {
                        prefs.edit().putBoolean("dayMode",value).apply()
                        intent.putExtra("openSettings",true);recreate()
                    }
                },LinearLayout.LayoutParams(0,dp(40),1f).apply{setMargins(dp(2),dp(4),dp(2),dp(10))})
            }
        })
        panel.addView(text("Color scheme",13f))
        val current=prefs.getInt("palette",0).coerceIn(0,UiTheme.names.lastIndex)
        // Expand in the same layout: native popup windows are invisible in SBS/glasses.
        val options=object : ScrollView(this) {
            override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
                parent?.requestDisallowInterceptTouchEvent(
                    event.actionMasked != android.view.MotionEvent.ACTION_UP &&
                        event.actionMasked != android.view.MotionEvent.ACTION_CANCEL)
                return super.dispatchTouchEvent(event)
            }
        }.apply { visibility=View.GONE;setUiBackground(R.drawable.bg_input) }
        val choices=column();options.addView(choices)
        val selector=button(UiTheme.names[current]+"  ▾") {}
        selector.contentDescription="Color scheme: "+UiTheme.names[current]
        selector.layoutParams=LinearLayout.LayoutParams(-1,dp(42)).apply{topMargin=dp(6);bottomMargin=dp(4)}
        selector.setOnClickListener {
            val expanded=options.visibility!=View.VISIBLE
            options.visibility=if(expanded)View.VISIBLE else View.GONE
            selector.text=UiTheme.names[current]+if(expanded)"  ▴" else "  ▾"
        }
        panel.addView(selector)
        for(index in UiTheme.names.indices) {
            choices.addView(button((if(index==current)"● " else "○ ")+UiTheme.names[index]) {
                options.visibility=View.GONE
                if(index!=current) {
                    prefs.edit().putInt("palette",index).apply()
                    intent.putExtra("openSettings",true);recreate()
                } else selector.text=UiTheme.names[current]+"  ▾"
            },LinearLayout.LayoutParams(-1,dp(38)))
        }
        panel.addView(options,LinearLayout.LayoutParams(-1,dp(190)))
        val previewSurface=text("Preview",12f).apply{gravity=Gravity.CENTER;setUiBackground(R.drawable.bg_input)}
        val previewAccent=text("Selected",12f).apply{gravity=Gravity.CENTER;setUiBackground(R.drawable.bg_input)}
        fun rawThemeColor(id:Int):Int {
            val value=android.util.TypedValue()
            return if(theme.resolveAttribute(UiTheme.attributes.getValue(id),value,true))value.data else getColor(id)
        }
        fun updateSaturationPreview(amount:Int) {
            fun color(id:Int)=SaturationColors.scale(rawThemeColor(id),amount)
            previewSurface.setTextColor(color(R.color.on_surface))
            (previewSurface.background as? android.graphics.drawable.GradientDrawable)?.apply {
                setColor(color(R.color.surface_container));setStroke(dp(1).coerceAtLeast(1),color(R.color.surface_stroke))
            }
            previewAccent.setTextColor(color(R.color.on_primary))
            (previewAccent.background as? android.graphics.drawable.GradientDrawable)?.apply {
                setColor(color(R.color.primary));setStroke(dp(1).coerceAtLeast(1),color(R.color.primary))
            }
        }
        fun slider(title:String,key:String,maximum:Int,default:Int,suffix:String) {
            fun caption(amount:Int)=title+": "+amount.coerceIn(0,maximum).toString()+suffix+
                if(key=="saturation")when(amount){0->" · Grayscale";100->" · Vivid";else->""}else""
            val value=text(caption(prefs.getInt(key,default)),12f)
            panel.addView(value)
            panel.addView(SeekBar(this).apply {
                max=maximum;progress=prefs.getInt(key,default).coerceIn(0,maximum)
                contentDescription=title
                progressTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary));thumbTintList=progressTintList
                setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(view:SeekBar,amount:Int,user:Boolean) {
                        if(!user)return
                        value.text=caption(amount)
                        if(key=="saturation")updateSaturationPreview(amount)
                        if(key=="cornerRadius") {prefs.edit().putInt(key,amount).apply();UiAppearance.apply(root)}
                    }
                    override fun onStartTrackingTouch(view:SeekBar){}
                    override fun onStopTrackingTouch(view:SeekBar) {
                        prefs.edit().putInt(key,view.progress).apply()
                        if(key=="saturation") {intent.putExtra("openSettings",true);recreate()}
                    }
                })
            },LinearLayout.LayoutParams(-1,dp(40)))
        }
        slider("Saturation","saturation",100,100,"%")
        panel.addView(row().apply {
            addView(previewSurface,LinearLayout.LayoutParams(0,dp(42),1f).apply{marginEnd=dp(4)})
            addView(previewAccent,LinearLayout.LayoutParams(0,dp(42),1f).apply{marginStart=dp(4)})
        })
        updateSaturationPreview(prefs.getInt("saturation",100))
        panel.addView(text("0%: Grayscale · 100%: Vivid color. Preview updates while dragging.",10f,true))
        slider("Corner radius","cornerRadius",CornerRounding.MAX,8," px")
        panel.addView(Switch(this).apply {
            text="Remember settings for each file";textSize=12f;setTextColor(uiColor(R.color.on_surface))
            thumbTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary))
            trackTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.surface_stroke))
            isChecked=prefs.getBoolean("rememberFiles",true)
            setOnCheckedChangeListener { _,checked->prefs.edit().putBoolean("rememberFiles",checked).apply() }
        },LinearLayout.LayoutParams(-1,dp(54)))
        panel.addView(Switch(this).apply {
            text="Invert vertical touch movement";textSize=12f;setTextColor(uiColor(R.color.on_surface))
            thumbTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary))
            trackTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.surface_stroke))
            isChecked=prefs.getBoolean("invertVerticalDrag",false)
            setOnCheckedChangeListener { _,checked->prefs.edit().putBoolean("invertVerticalDrag",checked).apply() }
        },LinearLayout.LayoutParams(-1,dp(54)))
        panel.addView(text("Reverses up/down swipes when looking around a VR video. Applies to all videos; gyroscope and horizontal movement stay the same.",11f,true).apply{maxLines=Int.MAX_VALUE})
        panel.addView(Switch(this).apply {
            text="Use fixed 3D value for all 3D videos";textSize=12f;setTextColor(uiColor(R.color.on_surface))
            thumbTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary))
            trackTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.surface_stroke))
            isChecked=prefs.getBoolean("fixed3dEnabled",false)
            setOnCheckedChangeListener { _,checked->prefs.edit().putBoolean("fixed3dEnabled",checked).apply() }
        },LinearLayout.LayoutParams(-1,dp(54)))
        val fixed3dLabel=text("Fixed 3D value: "+String.format(java.util.Locale.ENGLISH,"%+d",prefs.getInt("fixed3dValue",0).coerceIn(-30,30)),12f)
        panel.addView(fixed3dLabel)
        panel.addView(SeekBar(this).apply {
            max=60;progress=prefs.getInt("fixed3dValue",0).coerceIn(-30,30)+30
            contentDescription="Fixed 3D value, minus 30 to plus 30"
            progressTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary));thumbTintList=progressTintList
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(view:SeekBar,value:Int,user:Boolean) {
                    if(user) {
                        fixed3dLabel.text="Fixed 3D value: "+String.format(java.util.Locale.ENGLISH,"%+d",value-30)
                        prefs.edit().putInt("fixed3dValue",value-30).apply()
                    }
                }
                override fun onStartTrackingTouch(view:SeekBar){}
                override fun onStopTrackingTouch(view:SeekBar){}
            })
        },LinearLayout.LayoutParams(-1,dp(44)))
        panel.addView(text("Overrides the regular 3D adjustment for every SBS / OU video, including previously saved files. Turn off to restore each file's own value. Experimental 3D Convergence and 3D Depth are separate controls.",11f,true).apply{maxLines=Int.MAX_VALUE})
        panel.addView(Switch(this).apply {
            text="Battery-only phone screen";textSize=12f;setTextColor(uiColor(R.color.on_surface))
            thumbTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary))
            trackTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.surface_stroke))
            isChecked=prefs.getBoolean("batteryOnlyRemote",false)
            setOnCheckedChangeListener { _,checked->prefs.edit().putBoolean("batteryOnlyRemote",checked).apply() }
        },LinearLayout.LayoutParams(-1,dp(54)))
        panel.addView(text("With a separate XR display, hiding the main controls leaves a black phone screen with only the battery icon and charge percentage. Tap to show controls again. The display stays on; video continues in the glasses.",11f,true).apply{maxLines=Int.MAX_VALUE})
        panel.addView(Switch(this).apply {
            text="Background playback";textSize=12f;setTextColor(uiColor(R.color.on_surface))
            thumbTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary))
            trackTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.surface_stroke))
            isChecked=prefs.getBoolean("backgroundPlayback",false)
            setOnCheckedChangeListener { _,checked->prefs.edit().putBoolean("backgroundPlayback",checked).apply() }
        },LinearLayout.LayoutParams(-1,dp(54)))
        panel.addView(text("Keep playing when NeoXR is minimized or the phone is locked. Control playback from the media notification. Phone-only playback continues as audio. Video in glasses depends on Android keeping the external display active. Closing the file, Stop, or removing NeoXR from recent apps ends playback. Off by default.",11f,true).apply{maxLines=Int.MAX_VALUE})
        panel.addView(Switch(this).apply {
            text="Mini player when going back";textSize=12f;setTextColor(uiColor(R.color.on_surface))
            thumbTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary))
            trackTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.surface_stroke))
            isChecked=prefs.getBoolean("miniPlayer",false)
            setOnCheckedChangeListener { _,checked->
                prefs.edit().putBoolean("miniPlayer",checked).apply()
                if(!checked && MiniPlayer.minimized)BackgroundPlayback.stop(this@MainActivity)
            }
        },LinearLayout.LayoutParams(-1,dp(54)))
        panel.addView(text("Back from a playing video opens a movable mini window over NeoXR pages. Tap the picture or Expand to return; X closes the video completely. With XR glasses, the full video stays in the glasses and a single-eye preview appears on the phone. Experimental; off by default. Disabling closes an active mini player. Background playback separately controls playback outside NeoXR.",11f,true).apply{maxLines=Int.MAX_VALUE})
        panel.addView(button("Reset settings for all files") {
            confirm("Reset settings for all files?",{getSharedPreferences("video_settings",MODE_PRIVATE).edit().clear().apply();settings()})
        })
        line(panel)
        audioOutputSettingButton=button("Audio output: "+AudioOutputs.title(AudioOutputs.choice(this))) { audioOutputPage() }
        panel.addView(audioOutputSettingButton,LinearLayout.LayoutParams(-1,dp(48)))
        panel.addView(button("Subtitles") {subtitlesPage()},LinearLayout.LayoutParams(-1,dp(44)))
        if(SmbDownloadService.status!=null)panel.addView(button("Downloads"){showDownload()},LinearLayout.LayoutParams(-1,dp(44)))
        panel.addView(button("Battery") {batteryPage()},LinearLayout.LayoutParams(-1,dp(40)))
        panel.addView(button("Quick guide") {
            val guide=modal("Quick guide")
            guide.addView(text(assets.open("quick-guide.txt").bufferedReader().use{it.readText()},12f).apply {maxLines=Int.MAX_VALUE;setLineSpacing(0f,1.25f)})
        })
    }
    private fun chooseDownload(item:LibraryItem) {
        if(SmbDownloadService.status?.running==true){showDownload();return}
        pendingObject=item;pendingOperation="smbDownload"
        val name=item.name.replace('/','_').replace('\\','_').filter{it>=' '}.ifBlank{"video"}
        val mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.',"").lowercase())?:"application/octet-stream"
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE);type=mime
            putExtra(Intent.EXTRA_TITLE,name);putExtra(Intent.EXTRA_LOCAL_ONLY,true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        },76)
    }
    private fun showDownload() {
        val panel=modal("Download")
        downloadPageOpen=true
        downloadText=text("Starting…",12f).apply{maxLines=Int.MAX_VALUE};panel.addView(downloadText)
        downloadProgress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100}
        panel.addView(downloadProgress,LinearLayout.LayoutParams(-1,dp(24)))
        downloadCancel=button("Cancel download") {
            if(SmbDownloadService.status?.running==true)startService(Intent(this,SmbDownloadService::class.java).setAction(SmbDownloadService.CANCEL))
        };panel.addView(downloadCancel,LinearLayout.LayoutParams(-1,dp(44)))
        downloadOpen=button("Open downloaded file") {
            SmbDownloadService.status?.takeIf{it.state=="complete"}?.let{state->
                val uri=android.net.Uri.parse(state.destination)
                startActivity(Intent(this,PlayerActivity::class.java).setAction(Intent.ACTION_VIEW).setData(uri)
                    .putExtra("displayTitle",state.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }
        };panel.addView(downloadOpen,LinearLayout.LayoutParams(-1,dp(44)))
        panel.addView(button("Close"){closeDialog()},LinearLayout.LayoutParams(-1,dp(44)))
        refreshDownloadUi();batteryHandler.postDelayed(downloadTick,300)
    }
    private fun refreshDownloadUi() {
        val state=SmbDownloadService.status
        fun amount(value:Long)=String.format(java.util.Locale.ENGLISH,"%.1f MiB",value/1048576.0)
        downloadText?.text=if(state==null)"No active download"else state.name+"\n"+when(state.state) {
            "complete"->"Saved to the selected location"
            "cancelled"->"Download cancelled"+if(state.error.isBlank())""else"\n"+state.error
            "failed"->"Download failed: "+state.error
            "cancelling"->"Cancelling…"
            else->amount(state.copied)+(if(state.total>=0)" / "+amount(state.total)else"")
        }
        downloadProgress?.apply {
            isIndeterminate=state?.running==true && state.total<=0
            progress=if(state!=null && state.total>0)(state.copied.toDouble()/state.total*100).toInt().coerceIn(0,100)else 0
        }
        downloadCancel?.visibility=if(state?.running==true)View.VISIBLE else View.GONE
        downloadCancel?.isEnabled=state?.state!="cancelling"
        downloadOpen?.visibility=if(state?.state=="complete")View.VISIBLE else View.GONE
        if(state?.state=="complete")mediaLoaded=false
    }
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        if(intent.getBooleanExtra("openBatterySettings",false))batteryPage()
        if(intent.getBooleanExtra("showDownload",false))showDownload()
    }

    private fun subtitlesPage() {
        val panel=modal("Subtitles")
        subtitlesPageOpen=true
        var current=SubtitleDefaults.load(this)
        val preview=text("Subtitle preview",24f).apply {
            gravity=Gravity.CENTER;maxLines=2;setPadding(dp(8),dp(12),dp(8),dp(12))
            setBackgroundColor(0xFF202020.toInt())
            setShadowLayer(dp(2).toFloat(),0f,0f,0xFF000000.toInt())
        }
        panel.addView(preview,LinearLayout.LayoutParams(-1,-2))
        fun updatePreview() {
            preview.textSize=current.size.coerceAtMost(48).toFloat()
            preview.setTextColor(current.color)
            preview.setTypeface(null,if(current.bold)android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            preview.setBackgroundColor(if(current.background)0xFF000000.toInt()else 0xFF202020.toInt())
        }
        fun save() { SubtitleDefaults.save(this,current);updatePreview() }
        panel.addView(text("Text preview is capped at 48 sp to fit this page. Playback uses the selected size.",10f,true))
        fun slider(title:String,minimum:Int,maximum:Int,initial:Int,suffix:String,change:(Int)->Unit) {
            val label=text("$title: $initial$suffix",12f);panel.addView(label)
            panel.addView(SeekBar(this).apply {
                max=maximum-minimum;progress=initial-minimum;contentDescription=title
                progressTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary));thumbTintList=progressTintList
                setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(view:SeekBar,value:Int,user:Boolean) {
                        if(user){val selected=value+minimum;label.text="$title: $selected$suffix";change(selected);updatePreview()}
                    }
                    override fun onStartTrackingTouch(view:SeekBar){}
                    override fun onStopTrackingTouch(view:SeekBar){save()}
                })
            },LinearLayout.LayoutParams(-1,dp(44)))
        }
        slider("Text size",16,120,current.size," sp"){current=current.copy(size=it)}
        slider("Vertical position",-20,100,current.bottom,"%"){current=current.copy(bottom=it)}
        panel.addView(text("0%: bottom · Higher: move up · Negative: move below the frame. Authored cue positions may override this fallback.",10f,true).apply{maxLines=Int.MAX_VALUE})
        fun toggle(title:String,initial:Boolean,change:(Boolean)->Unit) {
            panel.addView(Switch(this).apply {
                text=title;textSize=12f;setTextColor(uiColor(R.color.on_surface));isChecked=initial
                thumbTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary))
                trackTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.surface_stroke))
                setOnCheckedChangeListener{_,checked->change(checked);save()}
            },LinearLayout.LayoutParams(-1,dp(48)))
        }
        toggle("Bold text",current.bold){current=current.copy(bold=it)}
        toggle("Dark background",current.background){current=current.copy(background=it)}
        toggle("Subtitle track is already a stereo pair",current.stereo){current=current.copy(stereo=it)}
        panel.addView(text("Color",12f))
        val colors=column();panel.addView(colors)
        fun refreshColors() {
            colors.removeAllViews()
            for((name,color)in SubtitleSettings.colors)colors.addView(button((if(current.color==color)"● "else"○ ")+name) {
                current=current.copy(color=color);save()
                for(i in 0 until colors.childCount)(colors.getChildAt(i) as TextView).text=(if(SubtitleSettings.colors[i].second==current.color)"● "else"○ ")+SubtitleSettings.colors[i].first
            },LinearLayout.LayoutParams(-1,dp(40)))
        }
        refreshColors();updatePreview()
        panel.addView(text("Global changes apply to all videos. Later adjustments in CC override them for that file until global settings change again. Choose a subtitle track in CC during playback. Size, color and background apply to text tracks; bitmap subtitles and text burned into the video cannot be resized with these text settings.",11f,true).apply{maxLines=Int.MAX_VALUE})
        panel.addView(button("Reset subtitle defaults") {SubtitleDefaults.save(this,SubtitleSettings());subtitlesPage()})
        panel.addView(button("Back to settings"){closeDialog();settings()},LinearLayout.LayoutParams(-1,dp(44)))
    }

    private fun audioOutputPage() {
        val panel=modal("Audio output")
        audioOutputPageOpen=true
        audioOutputOptions=column().also{panel.addView(it)}
        panel.addView(text("Select the preferred output for NeoXR videos. Android may override routing. Pair Bluetooth devices in Android settings first. USB audio devices are listed with HDMI / XR glasses.",11f,true).apply{maxLines=Int.MAX_VALUE})
        panel.addView(button("Back to settings"){closeDialog();settings()},LinearLayout.LayoutParams(-1,dp(44)))
        refreshAudioOutputUi()
    }
    private fun refreshAudioOutputUi() {
        val choice=AudioOutputs.choice(this)
        audioOutputSettingButton?.text="Audio output: "+AudioOutputs.title(choice)
        val panel=audioOutputOptions?:return
        val outputs=AudioOutputs.endpoints(AudioOutputs.devices(this))
        val selected=AudioOutputPolicy.select(choice,outputs)
        panel.removeAllViews()
        panel.addView(text(AudioOutputs.description(choice,selected),12f).apply{maxLines=Int.MAX_VALUE})
        for(group in listOf("auto","phone","bluetooth","xr")) {
            val active=choice.group==group && (choice.type==0 || group=="phone")
            panel.addView(button((if(active)"● "else"○ ")+AudioOutputs.groupName(group)) {
                AudioOutputs.save(this,AudioOutputChoice(group));refreshAudioOutputUi()
            },LinearLayout.LayoutParams(-1,dp(46)).apply{topMargin=dp(6)})
            if(group=="auto")continue
            val devices=outputs.filter{it.group==group}
            if(devices.isEmpty())panel.addView(text(if(group=="phone")"Speaker unavailable"else"No connected audio output",10f,true))
            if(group=="phone")continue
            for(device in devices) {
                val checked=choice.group==group && choice.type!=0 && selected?.id==device.id
                panel.addView(button((if(checked)"● "else"○ ")+device.name+" · "+device.transport) {
                    AudioOutputs.save(this,device.choice());refreshAudioOutputUi()
                },LinearLayout.LayoutParams(-1,dp(44)).apply{marginStart=dp(12)})
            }
        }
        UiAppearance.apply(panel)
    }

    private fun batteryPage() {
        val panel=modal("Battery")
        batteryPageOpen=true
        batteryAlertSettings(panel)
        line(panel)
        batteryPageText=text("",13f).apply{maxLines=Int.MAX_VALUE;setLineSpacing(0f,1.3f)}
        panel.addView(batteryPageText)
        line(panel)
        panel.addView(text("Phone-wide usage includes the display, glasses and other apps. Estimates are approximate and reflect recent observed load. At least 3 minutes are needed; some phones need a 2% battery drop. Measurements pause when NeoXR is in the background.",11f,true).apply{maxLines=Int.MAX_VALUE})
        panel.addView(button("Back to settings"){closeDialog();settings()},LinearLayout.LayoutParams(-1,dp(40)))
        refreshBatteryUi()
    }
    private fun batteryAlertSettings(panel:LinearLayout) {
        var current=BatteryAlerts.config(this)
        panel.addView(text("Low battery alert",15f))
        panel.addView(Switch(this).apply {
            text="Enable low battery alert";textSize=12f;isChecked=current.enabled;setTextColor(uiColor(R.color.on_surface))
            thumbTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary))
            trackTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.surface_stroke))
            setOnCheckedChangeListener{_,checked->current=current.copy(enabled=checked);BatteryAlerts.save(this@MainActivity,current)}
        },LinearLayout.LayoutParams(-1,dp(48)))
        panel.addView(row().apply {
            addView(button("Test (5 s)") {
                if(!BatteryAlerts.notificationsAllowed(this@MainActivity))BatteryAlerts.requestNotifications(this@MainActivity)
                else BatteryAlerts.test(this@MainActivity)
            },LinearLayout.LayoutParams(0,dp(44),1f))
            addView(button("Stop alarm"){BatteryAlerts.dismiss(this@MainActivity)},LinearLayout.LayoutParams(0,dp(44),1f))
        })
        val threshold=text("Warn at: ${current.threshold}%",12f);panel.addView(threshold)
        panel.addView(SeekBar(this).apply {
            max=99;progress=current.threshold-1;contentDescription="Low battery warning threshold"
            progressTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary));thumbTintList=progressTintList
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(view:SeekBar,value:Int,user:Boolean){if(user){current=current.copy(threshold=value+1);threshold.text="Warn at: ${value+1}%"}}
                override fun onStartTrackingTouch(view:SeekBar){}
                override fun onStopTrackingTouch(view:SeekBar){BatteryAlerts.save(this@MainActivity,current)}
            })
        },LinearLayout.LayoutParams(-1,dp(44)))
        fun typeName()=BatteryAlertConfig.modes.first{it.first==current.mode}.second
        val choices=column().apply{visibility=View.GONE}
        val selector=button("Alert type: "+typeName()+" ▾"){}
        selector.setOnClickListener{choices.visibility=if(choices.visibility==View.VISIBLE)View.GONE else View.VISIBLE}
        panel.addView(selector,LinearLayout.LayoutParams(-1,dp(44)))
        for((mode,name)in BatteryAlertConfig.modes)choices.addView(button(name){
            current=current.copy(mode=mode);BatteryAlerts.save(this,current)
            selector.text="Alert type: $name ▾";choices.visibility=View.GONE
        },LinearLayout.LayoutParams(-1,dp(40)))
        panel.addView(choices)
        val duration=text("Alarm duration: ${current.duration} s",12f);panel.addView(duration)
        panel.addView(SeekBar(this).apply {
            max=115;progress=current.duration-5;contentDescription="Battery alarm duration"
            progressTintList=android.content.res.ColorStateList.valueOf(uiColor(R.color.primary));thumbTintList=progressTintList
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(view:SeekBar,value:Int,user:Boolean){if(user){current=current.copy(duration=value+5);duration.text="Alarm duration: ${value+5} s"}}
                override fun onStartTrackingTouch(view:SeekBar){}
                override fun onStopTrackingTouch(view:SeekBar){BatteryAlerts.save(this@MainActivity,current)}
            })
        },LinearLayout.LayoutParams(-1,dp(44)))
        val tone=if(current.tone.isBlank())"System alarm"else runCatching{
            android.media.RingtoneManager.getRingtone(this,android.net.Uri.parse(current.tone))?.getTitle(this)
        }.getOrNull()?:"Selected alarm tone"
        panel.addView(button("Alarm sound: $tone") {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE,android.media.RingtoneManager.TYPE_ALARM)
                putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT,true)
                putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,false)
                putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,android.net.Uri.parse(current.tone.ifBlank{android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM).toString()}))
            },77)
        },LinearLayout.LayoutParams(-1,dp(44)))
        panel.addView(button("Notification permissions"){BatteryAlerts.requestNotifications(this)},LinearLayout.LayoutParams(-1,dp(40)))
        panel.addView(text("Uses Android alarm volume and requests the phone speaker. Test with your glasses connected; sound routing and Do Not Disturb depend on Android. Monitoring continues after leaving the player while a presentation display stays attached. It does not turn off DeX or cut USB power. If the battery is already below the selected threshold, the alert starts immediately when monitoring is active. Charging suppresses alerts. One alert per discharge interval; Stop alarm acknowledges it.",11f,true).apply{maxLines=Int.MAX_VALUE})
    }
    private fun refreshBatteryUi() {
        val battery=BatteryMonitor.status
        fun percent(value:Double)=String.format(java.util.Locale.ENGLISH,"%.0f%%",value)
        batteryHeader?.text=battery.percent?.let{percent(it)}?:"—"
        if(!batteryPageOpen)return
        fun rate(value:Double)=String.format(java.util.Locale.ENGLISH,"%.1f%% / hour",value)
        fun remaining(value:Long):String {
            val minutes=(value/60000).coerceAtLeast(0)
            return if(minutes<1)"Less than 1 min"else if(minutes<60)"About $minutes min"else"About ${minutes/60} h ${minutes%60} min"
        }
        val level=battery.percent
        val estimate=battery.estimate
        val forecast=if(battery.charging)"Not estimated while charging"else level?.let{estimate.remainingMs(it)}?.let{remaining(it)}?:"Collecting observations…"
        val lines=mutableListOf("Charge: "+(level?.let{percent(it)}?:"Unavailable"),"State: "+battery.state,
            "Current load: "+battery.mode,"Observed: ${estimate.observedMs/60000} min (${estimate.samples} samples)",
            "Discharge rate: "+(estimate.percentPerHour?.let{rate(it)}?:estimate.method),"Remaining at current load: "+forecast)
        lines.add("Battery alerts: "+when {
            !BatteryAlerts.config(this).enabled->"Off"
            !BatteryAlerts.notificationsAllowed(this)->"Allow notifications"
            BatteryAlerts.service!=null->"Monitoring"
            else->"Waiting for playback or external display"
        })
        BatteryAlerts.problem?.let{lines.add(it)}
        if(!battery.charging && level!=null && estimate.percentPerHour!=null)lines.add("In one hour: "+percent((level-estimate.percentPerHour).coerceAtLeast(0.0)))
        battery.temperature?.let{lines.add(String.format(java.util.Locale.ENGLISH,"Temperature: %.1f °C",it))}
        battery.voltage?.let{lines.add(String.format(java.util.Locale.ENGLISH,"Voltage: %.2f V",it))}
        if(battery.playbackRate!=null && System.currentTimeMillis()-battery.playbackTime in 0..86400000) {
            lines.add("");lines.add("Recent playback load")
            lines.add("Discharge rate: "+rate(battery.playbackRate))
            lines.add("Last observed: "+java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT,java.util.Locale.ENGLISH).format(java.util.Date(battery.playbackTime)))
            if(!battery.charging && level!=null)lines.add("Remaining at that load: "+remaining((level/battery.playbackRate*3600000).toLong()))
        }
        batteryPageText?.text=lines.joinToString("\n")
    }
    override fun onPause(){audioOutputMonitor.stop();batteryHandler.removeCallbacks(downloadTick);batteryHandler.removeCallbacks(batteryTick);super.onPause()}

    private fun historyOptions() {
        val panel=modal("Clear history")
        for((title,hours) in listOf("Last hour" to 1L,"Last 24 hours" to 24L,"Last week" to 168L,"All time" to 0L)) {
            panel.addView(button(title) {
                confirm("Clear history: $title?",{
                    library.clearHistorySince(if(hours==0L)0L else System.currentTimeMillis()-hours*3600000)
                    renderHome()
                })
            })
        }
    }
    private fun networkBrowser() {
        generation++; browsing=false; location=null;lan?.stop();renderHome()
        val panel=modal("SMB · Local network")
        panel.addView(text("Searching Wi-Fi / Ethernet servers…\nYou can also enter a server address manually.",11f,true))
        val input=EditText(this).apply { hint="smb://server or IP address";textSize=12f;setTextColor(uiColor(R.color.on_surface));setSingleLine() }
        panel.addView(input,LinearLayout.LayoutParams(-1,dp(44)))
        panel.addView(button("Open server") {
            val value=input.text.toString().trim();if(value.isNotEmpty()) {
                val url=if(Smb.isSmb(value))value else "smb://$value/"
                closeDialog();navigate(LibraryItem(url,url,sourceName(url),"smbFolder"))
            }
        })
        val serverRows=column();panel.addView(serverRows)
        val labels=mutableMapOf<String,TextView>()
        fun server(url:String,name:String?=null) {
            if(dialog==null)return
            val host=android.net.Uri.parse(url).host?:return
            if(labels.containsKey(host)){labels[host]?.text=name?:ServerNames.cached(this,host)?:"Name unavailable";return}
            val item=column().apply{setPadding(dp(10),dp(8),dp(10),dp(8));setUiBackground(R.drawable.bg_input)}
            item.addView(text(host,13f))
            val label=text(name?:ServerNames.cached(this,host)?:"Resolving name…",10f,true)
            labels[host]=label;item.addView(label)
            item.setOnClickListener{closeDialog();navigate(LibraryItem(url,url,sourceName(url),"smbFolder"))}
            serverRows.addView(item,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
            ServerNames.lookup(applicationContext,host,name){resolved->runOnUiThread{if(!isDestroyed)label.text=resolved?:"Name unavailable"}}
        }
        sites().filter{Smb.isSmb(it)}.forEach { server(it) }
        lan=LanDiscovery(this,{url,name->runOnUiThread{if(!isDestroyed)server(url,name)}},{runOnUiThread{
            if(!isDestroyed && dialog!=null)serverRows.addView(text("Search complete. Undiscovered servers can be opened by address.",10f,true))
        }}).also{it.start()}
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==83){BatteryAlerts.sync(this);if(batteryPageOpen)batteryPage();return}
        if(code!=8)return
        val pending=pendingLocation;pendingLocation=null
        if(results.firstOrNull()==PackageManager.PERMISSION_GRANTED)navigate(pending?:localRoot())
        else {home();wrap.flash("Video access is required to browse local folders.")}
    }
    @Suppress("DEPRECATION") override fun onBackPressed() {
        if(settingsOnly) {
            if(settingsOpen || dialog==null)finish()else settings()
            return
        }
        when {batteryPageOpen || audioOutputPageOpen || subtitlesPageOpen ->{closeDialog();settings()};dialog!=null ->closeDialog();browsing ->if(location?.url.isNullOrEmpty())home()else goBack();MiniPlayer.minimized->moveTaskToBack(true);else->super.onBackPressed()}
    }
    override fun onDestroy(){batteryHandler.removeCallbacks(downloadTick);batteryHandler.removeCallbacks(batteryTick);generation++;playbackRequest++;lan?.stop();io.shutdownNow();super.onDestroy()}
}
