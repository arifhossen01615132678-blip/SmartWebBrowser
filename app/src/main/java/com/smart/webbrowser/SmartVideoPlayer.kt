package com.smart.webbrowser

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.media.AudioManager
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.util.Size
import android.view.*
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.core.graphics.PathParser
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class SmartVideoPlayer(
    private val activity: MainActivity,
    private val isBn: Boolean,
    private val fullContainer: FrameLayout,
    private val floatingContainer: FrameLayout,
    private val onSwitchToFullMode: () -> Unit,
    private val onExitFullMode: () -> Unit
) {
    private val prefs by lazy { activity.getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE) }
    private var exoPlayer: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var equalizer: Equalizer? = null
    private var currentVideoUrl = ""
    var currentReferer = ""
    private var currentTitle = "Smart Video"
    private var isFloatingMode = false
    private var isTouchLocked = false
    private var isLandscape = false
    private var currentSpeed = 1.0f
    private var resizeModeIdx = 0
    private var repeatModeIdx = 0
    private var pointAMs = -1L
    private var pointBMs = -1L
    private var seekStepSeconds = prefs.getInt("player_seek_sec", 10)
    private var autoRotateSensor = prefs.getBoolean("player_auto_rotate", true)
    private var autoHideNavRotate = prefs.getBoolean("player_hide_nav_rot", true)
    private var hubTabIndex = 0
    private var selectedFolder: String? = null

    private val uiHandler = Handler(Looper.getMainLooper())
    private var tvTimeOverlay: TextView? = null
    private var seekBarOverlay: SeekBar? = null
    private var btnPlayPauseOverlay: ImageView? = null
    private var tvGestureBadge: TextView? = null
    private var playlistDrawerView: LinearLayout? = null
    private var isDrawerOpen = false

    data class LocalVideo(val id: Long, val title: String, val folder: String, val uri: Uri, val durationMs: Long, val sizeBytes: Long)
    data class ExtractedStream(val title: String, val url: String, val quality: String)
    private val extractedPlaylist = mutableListOf<ExtractedStream>()
    private fun makeVectorIcon(pathData: String, colorHex: String = "#FFFFFF", sizeDp: Int = 26): ImageView {
        val px = (sizeDp * activity.resources.displayMetrics.density).toInt().coerceAtLeast(48)
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(px / 24f, px / 24f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(colorHex); style = Paint.Style.FILL }
        try { canvas.drawPath(PathParser.createPathFromPathData(pathData), paint) } catch (_: Exception) {}
        return ImageView(activity).apply {
            setImageDrawable(BitmapDrawable(activity.resources, bmp))
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(px, px)
        }
    }

    fun onNewClipboardLinkCopied(rawClip: String?) {
        val url = rawClip?.trim() ?: return
        val lastSaved = prefs.getString("last_seen_clip_url", "") ?: ""
        if (url.isEmpty() || url == lastSaved) return
        prefs.edit().putString("last_seen_clip_url", url).apply()
        if (!url.startsWith("http://") && !url.startsWith("https://")) return

        floatingContainer.removeAllViews()
        val pill = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = SmartProFeatures.makeMinimalCard("#E6161922", 20f)
            setPadding(16, 12, 16, 12); elevation = 18f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.CENTER_VERTICAL
            ).apply { marginEnd = 12 }
        }
        pill.addView(TextView(activity).apply {
            text = "▶ Play"; setTextColor(Color.parseColor("#FF9800")); textSize = 12f; setPadding(8, 4, 12, 4)
            setOnClickListener { floatingContainer.removeAllViews(); smartResolveAndPlay(url, false) }
        })
        pill.addView(TextView(activity).apply {
            text = "⧉ PiP"; setTextColor(Color.parseColor("#38BDF8")); textSize = 12f; setPadding(8, 4, 12, 4)
            setOnClickListener { floatingContainer.removeAllViews(); smartResolveAndPlay(url, true) }
        })
        pill.addView(TextView(activity).apply {
            text = "✕"; setTextColor(Color.parseColor("#94A3B8")); textSize = 13f; setPadding(6, 4, 6, 4)
            setOnClickListener { floatingContainer.removeAllViews() }
        })
        floatingContainer.addView(pill)
        uiHandler.postDelayed({ if (!isFloatingMode) floatingContainer.removeAllViews() }, 4500)
    }
    fun openPlayerHub() {
        resetWindowBrightness()
        setImmersiveFullscreen(false)
        onSwitchToFullMode()
        fullContainer.removeAllViews()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0D12"))
            setPadding(24, 14, 24, 12)
        }

        val topBar = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, 12) }
        if (selectedFolder != null) {
            topBar.addView(TextView(activity).apply {
                text = "←"; setTextColor(Color.WHITE); textSize = 20f; setPadding(4, 4, 18, 4)
                setOnClickListener { selectedFolder = null; openPlayerHub() }
            })
        }
        topBar.addView(TextView(activity).apply {
            text = selectedFolder ?: (if (isBn) "VLC স্মার্ট ভিডিও প্লেয়ার" else "VLC Smart Player")
            setTextColor(Color.WHITE); textSize = 18.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        topBar.addView(TextView(activity).apply {
            text = "+ Stream"; setTextColor(Color.parseColor("#FF9800")); textSize = 13f
            background = SmartProFeatures.makeMinimalCard("#1F1A14", 12f); setPadding(18, 10, 18, 10)
            setOnClickListener { showPremiumStreamDialog(false) }
        })
        root.addView(topBar)

        val listBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(activity).apply { addView(listBox) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bottomHubBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard("#151922", 16f); setPadding(8, 12, 8, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8 }
        }
        fun hubItem(path: String, label: String, active: Boolean, onClick: () -> Unit) = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
            addView(makeVectorIcon(path, if (active) "#FF9800" else "#94A3B8", 22))
            addView(TextView(activity).apply { text = label; textSize = 10.5f; gravity = Gravity.CENTER; setPadding(0, 4, 0, 0); setTextColor(if (active) Color.parseColor("#FF9800") else Color.parseColor("#94A3B8")) })
        }
        bottomHubBar.addView(hubItem("M10,4H4c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V8c0,-1.1 -0.9,-2 -2,-2h-8l-2,-2z", "Folders", hubTabIndex == 0 && selectedFolder == null) { selectedFolder = null; hubTabIndex = 0; openPlayerHub() })
        bottomHubBar.addView(hubItem("M18,4l2,4h-3l-2,-4h-2l2,4h-3l-2,-4H8l2,4H7L5,4H4c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V4h-4z", "Videos", hubTabIndex == 1) { selectedFolder = null; hubTabIndex = 1; openPlayerHub() })
        bottomHubBar.addView(hubItem("M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zm-1,17.93c-3.95,-0.49 -7,-3.85 -7,-7.93 0,-0.62 0.08,-1.21 0.21,-1.79L9,15v1c0,1.1 0.9,2 2,2v1.93z", "Stream", false) { showPremiumStreamDialog(false) })
        bottomHubBar.addView(hubItem("M13,3c-4.97,0 -9,4.03 -9,9H1l3.89,3.89 0.07,0.14L9,12H6c0,-3.87 3.13,-7 7,-7s7,3.13 7,7 -3.13,7 -7,7c-1.93,0 -3.68,-0.79 -4.94,-2.06l-1.42,1.42C8.27,19.99 10.51,21 13,21c4.97,0 9,-4.03 9,-9s-4.03,-9 -9,-9z", "Recent", false) { showRecentStreamsSheet() })
        bottomHubBar.addView(hubItem("M19.14,12.94c0.04,-0.3 0.06,-0.61 0.06,-0.94 0,-0.32 -0.02,-0.64 -0.07,-0.94l2.03,-1.58c0.18,-0.14 0.23,-0.41 0.12,-0.61l-1.92,-3.32c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22l-2.39,0.96c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94L14.4,2.81c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41h-3.84c-0.24,0 -0.43,0.17 -0.47,0.41L9.25,5.35C8.66,5.59 8.12,5.92 7.63,6.29L5.24,5.33c-0.22,-0.08 -0.47,0 -0.59,0.22L2.74,8.87C2.62,9.08 2.66,9.34 2.86,9.48l2.03,1.58C4.84,11.36 4.8,11.69 4.8,12s0.02,0.64 0.07,0.94l-2.03,1.58c-0.18,0.14 -0.23,0.41 -0.12,0.61l1.92,3.32c0.12,0.22 0.37,0.29 0.59,0.22l2.39,-0.96c0.5,0.38 1.03,0.7 1.62,0.94l0.36,2.54c0.05,0.24 0.24,0.41 0.48,0.41h3.84c0.24,0 0.44,-0.17 0.47,-0.41l0.36,-2.54c0.59,-0.24 1.13,-0.56 1.62,-0.94l2.39,0.96c0.22,0.08 0.47,0 0.59,-0.22l1.92,-3.32c0.12,-0.22 0.07,-0.47 -0.12,-0.61l-2.01,-1.58zM12,15.6c-1.98,0 -3.6,-1.62 -3.6,-3.6s1.62,-3.6 3.6,-3.6 3.6,1.62 3.6,3.6 -1.62,3.6 -3.6,3.6z", "Settings", false) { showFullPlayerSettingsSheet() })
        root.addView(bottomHubBar)

        fullContainer.addView(root)
        val videos = scanDeviceVideos()
        if (videos.isEmpty()) {
            listBox.addView(TextView(activity).apply {
                text = if (isBn) "ফোনে কোনো ভিডিও পাওয়া যায়নি" else "No local videos found"
                setTextColor(Color.parseColor("#94A3B8")); textSize = 13.5f; setPadding(12, 48, 12, 12)
            })
            return
        }
        renderVideoOrFolderList(listBox, videos)
    }
    private fun scanDeviceVideos(): List<LocalVideo> {
        val list = mutableListOf<LocalVideo>()
        val proj = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.BUCKET_DISPLAY_NAME, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE)
        try {
            activity.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val folderCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    list.add(LocalVideo(id, c.getString(nameCol) ?: "Video", c.getString(folderCol) ?: "Internal", ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id), c.getLong(durCol), c.getLong(sizeCol)))
                }
            }
        } catch (_: Exception) {}
        return list
    }

    private fun renderVideoOrFolderList(box: LinearLayout, videos: List<LocalVideo>) {
        if (hubTabIndex == 0 && selectedFolder == null) {
            videos.groupBy { it.folder }.forEach { (folder, items) ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = SmartProFeatures.makeMinimalCard("#161A23", 14f); setPadding(22, 20, 22, 20)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                    setOnClickListener { selectedFolder = folder; openPlayerHub() }
                }
                row.addView(makeVectorIcon("M10,4H4c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V8c0,-1.1 -0.9,-2 -2,-2h-8l-2,-2z", "#FF9800", 28))
                val info = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 0, 0, 0) }
                info.addView(TextView(activity).apply { text = folder; setTextColor(Color.WHITE); textSize = 15f })
                info.addView(TextView(activity).apply { text = "${items.size} videos"; setTextColor(Color.parseColor("#94A3B8")); textSize = 12f })
                row.addView(info); box.addView(row)
            }
        } else {
            val filtered = if (selectedFolder != null) videos.filter { it.folder == selectedFolder } else videos
            filtered.forEach { vid ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = SmartProFeatures.makeMinimalCard("#161A23", 14f); setPadding(16, 14, 16, 14)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                    setOnClickListener { extractedPlaylist.clear(); currentTitle = vid.title; startExoPlayback(vid.uri.toString(), false) }
                }
                val thumb = ImageView(activity).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = SmartProFeatures.makeMinimalCard("#0B0D12", 10f); layoutParams = LinearLayout.LayoutParams(145, 92) }
                Thread {
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val bmp = activity.contentResolver.loadThumbnail(vid.uri, Size(240, 160), null)
                            uiHandler.post { thumb.setImageBitmap(bmp) }
                        }
                    } catch (_: Exception) {}
                }.start()
                row.addView(thumb)
                val info = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(18, 0, 0, 0); layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
                info.addView(TextView(activity).apply { text = vid.title; setTextColor(Color.WHITE); textSize = 13.5f; maxLines = 2 })
                val mb = String.format(Locale.US, "%.1f MB", vid.sizeBytes / (1024.0 * 1024.0))
                info.addView(TextView(activity).apply { text = "${formatMs(vid.durationMs)} • $mb"; setTextColor(Color.parseColor("#FF9800")); textSize = 11.5f; setPadding(0, 4, 0, 0) })
                row.addView(info); box.addView(row)
            }
        }
    }

    private fun showFullPlayerSettingsSheet() {
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#111318")); setPadding(28, 28, 28, 34) }
        root.addView(TextView(activity).apply { text = if (isBn) "VLC প্লেয়ার প্রো সেটিংস" else "VLC Player Pro Settings"; setTextColor(Color.WHITE); textSize = 18f; setPadding(4, 0, 0, 18) })

        fun addSettingCard(title: String, sub: String, onClick: () -> Unit) {
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; background = SmartProFeatures.makeMinimalCard("#191D26", 14f); setPadding(24, 20, 24, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                setOnClickListener { dialog.dismiss(); onClick() }
            }
            card.addView(TextView(activity).apply { text = title; setTextColor(Color.WHITE); textSize = 15f })
            card.addView(TextView(activity).apply { text = sub; setTextColor(Color.parseColor("#FF9800")); textSize = 12.5f; setPadding(0, 4, 0, 0) })
            root.addView(card)
        }

        addSettingCard(if (isBn) "অটো-রোটেট সেন্সর" else "Auto-Rotate Screen Sensor", if (autoRotateSensor) "ON" else "OFF") {
            autoRotateSensor = !autoRotateSensor; prefs.edit().putBoolean("player_auto_rotate", autoRotateSensor).apply(); showFullPlayerSettingsSheet()
        }
        addSettingCard(if (isBn) "রোটেট করলে নেভিগেশন বার অটো-হাইড" else "Auto-Hide Nav Bar on Rotate", if (autoHideNavRotate) "ON" else "OFF") {
            autoHideNavRotate = !autoHideNavRotate; prefs.edit().putBoolean("player_hide_nav_rot", autoHideNavRotate).apply(); showFullPlayerSettingsSheet()
        }
        addSettingCard(if (isBn) "ডাবল-ট্যাপ স্কিপ সেকেন্ড" else "Double-Tap Seek Duration", "$seekStepSeconds Seconds") {
            val steps = listOf(5, 10, 15, 30)
            SmartProFeatures.showDarkOptionSheet(activity, "Seek Step", steps.map { "$it Seconds" }, steps.indexOf(seekStepSeconds)) { w ->
                seekStepSeconds = steps[w]; prefs.edit().putInt("player_seek_sec", seekStepSeconds).apply(); showFullPlayerSettingsSheet()
            }
        }
        dialog.setContentView(root); dialog.show()
    }

    private fun showRecentStreamsSheet() {
        val arr = JSONArray(prefs.getString("recent_streams_v1", "[]"))
        if (arr.length() == 0) { Toast.makeText(activity, if (isBn) "কোনো রিসেন্ট স্ট্রিম নেই" else "No recent streams", Toast.LENGTH_SHORT).show(); return }
        SmartProFeatures.showDarkOptionSheet(activity, "Recent Streams", List(arr.length()) { i -> arr.getJSONObject(i).getString("url") }, -1) { w ->
            smartResolveAndPlay(arr.getJSONObject(w).getString("url"), isFloatingMode)
        }
    }
    fun showPremiumStreamDialog(startInFloating: Boolean) {
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#14171F")); setPadding(30, 28, 30, 32) }
        root.addView(TextView(activity).apply { text = if (isBn) "যেকোনো ভিডিও বা মুভি সাইট লিংক দিন" else "Stream Video or Website URL"; setTextColor(Color.WHITE); textSize = 16.5f; setPadding(0, 0, 0, 16) })

        val inputRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = SmartProFeatures.makeMinimalCard("#1E232E", 14f); setPadding(18, 6, 12, 6) }
        val etUrl = EditText(activity).apply { hint = "https://..."; setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#64748B")); textSize = 13.5f; background = null; setSingleLine(true); layoutParams = LinearLayout.LayoutParams(0, 96, 1f) }
        val btnClear = TextView(activity).apply { text = "✕"; setTextColor(Color.parseColor("#F87171")); textSize = 16f; setPadding(14, 10, 14, 10); visibility = View.GONE; setOnClickListener { etUrl.setText("") } }
        val btnPaste = TextView(activity).apply {
            text = "Paste"; setTextColor(Color.parseColor("#FF9800")); textSize = 13f; setPadding(12, 10, 12, 10)
            setOnClickListener {
                val cb = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.primaryClip?.getItemAt(0)?.text?.toString()?.trim()?.let { if (it.isNotEmpty()) etUrl.setText(it) }
            }
        }
        etUrl.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { btnClear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE }
            override fun afterTextChanged(s: Editable?) {}
        })
        inputRow.addView(etUrl); inputRow.addView(btnClear); inputRow.addView(btnPaste); root.addView(inputRow)

        val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 20, 0, 0) }
        val btnFull = TextView(activity).apply {
            text = "▶  Full Screen"; setTextColor(Color.WHITE); textSize = 13.5f; gravity = Gravity.CENTER; background = SmartProFeatures.makeMinimalCard("#FF6F00", 12f); setPadding(16, 22, 16, 22)
            setOnClickListener { val u = etUrl.text.toString().trim(); if (u.isNotEmpty()) { dialog.dismiss(); smartResolveAndPlay(u, false) } }
        }
        val btnPip = TextView(activity).apply {
            text = "⧉  Floating PiP"; setTextColor(Color.WHITE); textSize = 13.5f; gravity = Gravity.CENTER; background = SmartProFeatures.makeMinimalCard("#2563EB", 12f); setPadding(16, 22, 16, 22)
            setOnClickListener { val u = etUrl.text.toString().trim(); if (u.isNotEmpty()) { dialog.dismiss(); smartResolveAndPlay(u, true) } }
        }
        btnRow.addView(btnFull, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 12 })
        btnRow.addView(btnPip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(btnRow); dialog.setContentView(root); dialog.show()
    }

        @SuppressLint("SetJavaScriptEnabled")
    fun smartResolveAndPlay(rawUrl: String, asFloating: Boolean) {
        var target = rawUrl.trim()
        if (!target.startsWith("http://") && !target.startsWith("https://") && !target.startsWith("content://") && !target.startsWith("file://")) target = "https://$target"
        saveRecentStream(target)
        currentReferer = target
        extractedPlaylist.clear()

        val ytId = extractYouTubeId(target)
        if (ytId != null) {
            val ytEmbed = Uri.Builder().scheme("https").authority("youtube-nocookie.com").appendPath("embed").appendPath(ytId).appendQueryParameter("autoplay", "1").appendQueryParameter("playsinline", "1").build().toString()
            playHybridWebEmbed(ytEmbed, "YouTube Video", asFloating)
            return
        }

        val lower = target.lowercase()
        if (lower.endsWith(".mp4") || lower.endsWith(".m3u8") || lower.endsWith(".mpd") || lower.endsWith(".mkv") ||
            lower.contains(".m3u8?") || lower.contains(".mp4?") || target.startsWith("content://") || target.startsWith("file://")) {
            startExoPlayback(target, asFloating)
            return
        }

        Toast.makeText(activity, if (isBn) "আসল ভিডিও স্ট্রিম খোঁজা হচ্ছে..." else "Extracting video stream...", Toast.LENGTH_SHORT).show()
        var firstStarted = false
        val snifferWv = WebView(activity).apply {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.userAgentString = SmartProFeatures.WINDOWS_11_UA
        }
        val finishTimer = Runnable {
            snifferWv.stopLoading(); snifferWv.destroy()
            if (!firstStarted) {
                android.app.AlertDialog.Builder(activity)
                    .setTitle(if (isBn) "ডাইরেক্ট স্ট্রিম পাওয়া যায়নি" else "Direct Stream Protected")
                    .setMessage(if (isBn) "এই সাইটটি সরাসরি লিংক হাইড করে রেখেছে। ব্রাউজারে পেজটি ওপেন করে প্লে বাটনে চাপলেই নিচের কমলা স্নিফার বাটনে ভিডিওটি চলে আসবে!" else "Open in browser and tap play to capture via the floating sniffer button.")
                    .setPositiveButton(if (isBn) "ব্রাউজারে খুলুন" else "Open in Browser") { _, _ ->
                        activity.openUrlInMainBrowserFromPlayer(target)
                    }
                    .setNegativeButton(if (isBn) "বন্ধ করুন" else "Close", null)
                    .show()
            }
        }
        uiHandler.postDelayed(finishTimer, 12000)

        snifferWv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                val js = """
                    (function(){
                        document.querySelectorAll('video,audio').forEach(function(v){v.muted=true;});
                        document.querySelectorAll('button,.play,.btn-play,[class*="play"],iframe').forEach(function(b){try{if(b.tagName!=='IFRAME')b.click();}catch(e){}});
                        var html = document.documentElement.innerHTML;
                        var m = html.match(/https?:\/\/[^"'\s\\]+\.(mp4|m3u8)[^"'\s\\]*/gi) || [];
                        document.querySelectorAll('video,source').forEach(function(el){if(el.src && el.src.startsWith('http')) m.push(el.src);});
                        return JSON.stringify(m);
                    })();
                """.trimIndent()
                view?.evaluateJavascript(js) { res ->
                    try {
                        val cleanJson = res?.trim('"')?.replace("\\\"", "\"")?.replace("\\\\/", "/") ?: "[]"
                        val arr = JSONArray(cleanJson)
                        for (i in 0 until arr.length()) {
                            val u = arr.getString(i)
                            if (u.startsWith("http") && extractedPlaylist.none { it.url == u }) {
                                val qual = if (u.contains("1080")) "1080p" else if (u.contains("720") || u.contains("hd")) "HD" else "Stream"
                                extractedPlaylist.add(ExtractedStream("Video ${extractedPlaylist.size + 1}", u, qual))
                            }
                        }
                        if (extractedPlaylist.isNotEmpty() && !firstStarted) {
                            firstStarted = true; currentTitle = extractedPlaylist[0].title
                            uiHandler.removeCallbacks(finishTimer)
                            startExoPlayback(extractedPlaylist[0].url, asFloating)
                        }
                    } catch (_: Exception) {}
                }
            }
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): android.webkit.WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return null
                val l = reqUrl.lowercase()
                if ((l.contains(".m3u8") || l.contains(".mpd") || l.contains(".mp4")) && !l.contains("bytestart=")) {
                    uiHandler.post {
                        if (extractedPlaylist.none { it.url == reqUrl }) {
                            val qual = if (l.contains("1080")) "1080p" else if (l.contains("720")) "720p" else "HD"
                            extractedPlaylist.add(ExtractedStream("Stream ${extractedPlaylist.size + 1}", reqUrl, qual))
                            refreshPlaylistDrawerItems()
                        }
                        if (!firstStarted) {
                            firstStarted = true; currentTitle = extractedPlaylist[0].title
                            uiHandler.removeCallbacks(finishTimer)
                            startExoPlayback(extractedPlaylist[0].url, asFloating)
                        }
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }
        }
        snifferWv.loadUrl(target)
    }


    private fun extractYouTubeId(url: String): String? {
        val m = Regex("""(?:youtube\.com/watch\?v=|youtu\.be/|youtube\.com/embed/|youtube\.com/shorts/)([a-zA-Z0-9_-]{11})""").find(url)
        return m?.groupValues?.get(1)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun playHybridWebEmbed(finalUrl: String, title: String, asFloating: Boolean) {
        exoPlayer?.release(); exoPlayer = null
        isFloatingMode = asFloating
        fullContainer.removeAllViews(); floatingContainer.removeAllViews()
        if (!asFloating) { onSwitchToFullMode(); setImmersiveFullscreen(true) }
        else { setImmersiveFullscreen(false); onExitFullMode() }

        val box = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = if (asFloating) FrameLayout.LayoutParams(680, 410, Gravity.TOP or Gravity.END).apply { setMargins(16, 120, 16, 16) }
            else FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val wv = WebView(activity).apply {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.userAgentString = SmartProFeatures.WINDOWS_11_UA
            webViewClient = WebViewClient()
            loadUrl(finalUrl)
        }
        box.addView(wv)
        val closeBtn = TextView(activity).apply {
            text = "✕"; setTextColor(Color.WHITE); textSize = 16f
            background = SmartProFeatures.makeMinimalCard("#B31E293B", 12f); setPadding(20, 10, 20, 10)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply { setMargins(14, 14, 14, 14) }
            setOnClickListener { wv.destroy(); if (asFloating) floatingContainer.removeAllViews() else stopPlaybackAndReturnToHub() }
        }
        box.addView(closeBtn)
        if (asFloating) floatingContainer.addView(box) else fullContainer.addView(box)
    }

    private fun saveRecentStream(url: String) {
        if (!url.startsWith("http")) return
        val arr = JSONArray(prefs.getString("recent_streams_v1", "[]"))
        val next = JSONArray().put(JSONObject().put("url", url))
        for (i in 0 until arr.length().coerceAtMost(20)) if (arr.getJSONObject(i).getString("url") != url) next.put(arr.getJSONObject(i))
        prefs.edit().putString("recent_streams_v1", next.toString()).apply()
    }

    fun startExoPlayback(url: String, asFloating: Boolean) {
        currentVideoUrl = url
        if (currentTitle == "Smart Video") currentTitle = Uri.parse(url).lastPathSegment?.take(28) ?: "Stream Video"
        exoPlayer?.release()

        val headers = mutableMapOf("User-Agent" to SmartProFeatures.WINDOWS_11_UA)
        if (currentReferer.startsWith("http")) headers["Referer"] = currentReferer
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(SmartProFeatures.WINDOWS_11_UA)
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)
        val dataSourceFactory = DefaultDataSource.Factory(activity, httpFactory)

        // ০.১ সেকেন্ডে ইনস্ট্যান্ট প্লেব্যাকের জন্য DefaultLoadControl
        val fastLoadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1500, 15000, 100, 300)
            .build()

        exoPlayer = ExoPlayer.Builder(activity)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(fastLoadControl)
            .build().apply {
                setMediaItem(MediaItem.fromUri(url))
                prepare()
                playWhenReady = true
            }
        attachPlayerUi(asFloating)
    }

    private fun resetWindowBrightness() {
        val lp = activity.window.attributes
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        activity.window.attributes = lp
    }

    private fun setImmersiveFullscreen(enable: Boolean) {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (enable) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (autoHideNavRotate) activity.findViewById<View>(R.id.androidSystemNavBar)?.visibility = View.GONE
            if (autoRotateSensor) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            activity.findViewById<View>(R.id.androidSystemNavBar)?.visibility = View.VISIBLE
            isLandscape = false
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachPlayerUi(asFloating: Boolean) {
        val player = exoPlayer ?: return
        isFloatingMode = asFloating
        fullContainer.removeAllViews(); floatingContainer.removeAllViews()
        if (!asFloating) { onSwitchToFullMode(); setImmersiveFullscreen(true) }
        else { setImmersiveFullscreen(false); onExitFullMode() }

        val wrapper = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = if (asFloating) FrameLayout.LayoutParams(640, 390, Gravity.TOP or Gravity.END).apply { setMargins(16, 120, 16, 16) }
            else FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        playerView = PlayerView(activity).apply {
            this.player = player; useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        wrapper.addView(playerView)

        tvGestureBadge = TextView(activity).apply {
            setTextColor(Color.WHITE); textSize = 16f; background = SmartProFeatures.makeMinimalCard("#B30F172A", 14f)
            setPadding(28, 16, 28, 16); visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        }

        val overlay = buildVlcModernControls(wrapper, asFloating)
        wrapper.addView(overlay)
        wrapper.addView(tvGestureBadge)

        if (!asFloating && extractedPlaylist.size > 1) buildAutoSlidePlaylistDrawer(wrapper)

        if (asFloating) {
            var dX = 0f; var dY = 0f
            wrapper.setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> { dX = v.x - ev.rawX; dY = v.y - ev.rawY; true }
                    MotionEvent.ACTION_MOVE -> {
                        v.x = (ev.rawX + dX).coerceIn(0f, (floatingContainer.width - v.width).toFloat().coerceAtLeast(0f))
                        v.y = (ev.rawY + dY).coerceIn(0f, (floatingContainer.height - v.height).toFloat().coerceAtLeast(0f)); true
                    }
                    MotionEvent.ACTION_UP -> { overlay.visibility = if (overlay.visibility == View.VISIBLE) View.GONE else View.VISIBLE; true }
                    else -> false
                }
            }
            floatingContainer.addView(wrapper)
        } else {
            attachFullScreenGestures(wrapper, overlay)
            fullContainer.addView(wrapper)
        }
        startSeekbarUpdater()
    }

    private fun buildAutoSlidePlaylistDrawer(wrapper: FrameLayout) {
        playlistDrawerView = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = SmartProFeatures.makeMinimalCard("#E612151E", 14f); setPadding(16, 16, 16, 16)
            layoutParams = FrameLayout.LayoutParams(340, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END).apply { setMargins(0, 70, 12, 70) }
        }
        refreshPlaylistDrawerItems()
        wrapper.addView(playlistDrawerView)
        isDrawerOpen = true
        uiHandler.postDelayed({ playlistDrawerView?.animate()?.translationX(380f)?.setDuration(320)?.start(); isDrawerOpen = false }, 3000)

        val toggleBtn = TextView(activity).apply {
            text = "◫"; setTextColor(Color.WHITE); textSize = 18f; background = SmartProFeatures.makeMinimalCard("#CCFF6F00", 14f); setPadding(18, 12, 18, 12)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = 8 }
            setOnClickListener { isDrawerOpen = !isDrawerOpen; playlistDrawerView?.animate()?.translationX(if (isDrawerOpen) 0f else 380f)?.setDuration(280)?.start() }
        }
        wrapper.addView(toggleBtn)
    }

    private fun refreshPlaylistDrawerItems() {
        val box = playlistDrawerView ?: return
        box.removeAllViews()
        val scroll = ScrollView(activity)
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        extractedPlaylist.forEach { item ->
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; background = SmartProFeatures.makeMinimalCard(if (item.url == currentVideoUrl) "#431407" else "#1C212E", 10f); setPadding(14, 12, 14, 12)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                setOnClickListener { currentTitle = item.title; startExoPlayback(item.url, isFloatingMode) }
            }
            card.addView(TextView(activity).apply { text = "▶  ${item.quality}"; setTextColor(Color.parseColor("#FF9800")); textSize = 11f })
            card.addView(TextView(activity).apply { text = item.title; setTextColor(Color.WHITE); textSize = 12.5f; maxLines = 1; setPadding(0, 4, 0, 0) })
            list.addView(card)
        }
        scroll.addView(list); box.addView(scroll)
    }
    @SuppressLint("ClickableViewAccessibility")
    private fun attachFullScreenGestures(wrapper: FrameLayout, overlay: LinearLayout) {
        val audioMgr = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        var startX = 0f; var startY = 0f

        val detector = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean { overlay.visibility = if (overlay.visibility == View.VISIBLE) View.GONE else View.VISIBLE; return true }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (isTouchLocked) return true
                val p = exoPlayer ?: return true
                val isRight = e.x > wrapper.width / 2f
                val delta = if (isRight) seekStepSeconds * 1000L else -seekStepSeconds * 1000L
                p.seekTo((p.currentPosition + delta).coerceIn(0L, p.duration.coerceAtLeast(0L)))
                showGestureFeedback(if (isRight) "+${seekStepSeconds}s ⏩" else "⏪ -${seekStepSeconds}s")
                return true
            }
        })

        wrapper.setOnTouchListener { _, ev ->
            detector.onTouchEvent(ev)
            if (isTouchLocked) return@setOnTouchListener true
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { startX = ev.x; startY = ev.y }
                MotionEvent.ACTION_MOVE -> {
                    val dy = startY - ev.y
                    if (kotlin.math.abs(dy) > 28f) {
                        val delta = dy / wrapper.height.coerceAtLeast(400)
                        if (startX < wrapper.width / 2f) {
                            val lp = activity.window.attributes
                            val curB = if (lp.screenBrightness < 0) 0.5f else lp.screenBrightness
                            val nextB = (curB + delta * 0.15f).coerceIn(0.05f, 1.0f)
                            lp.screenBrightness = nextB; activity.window.attributes = lp
                            showGestureFeedback("Brightness: ${(nextB * 100).toInt()}%")
                        } else {
                            val curV = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC)
                            val nextV = (curV + if (dy > 0) 1 else -1).coerceIn(0, maxVol)
                            audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, nextV, 0)
                            showGestureFeedback("Volume: ${(nextV * 100) / maxVol.coerceAtLeast(1)}%")
                        }
                        startY = ev.y
                    }
                }
            }
            true
        }
    }

    private fun showGestureFeedback(msg: String) {
        tvGestureBadge?.text = msg; tvGestureBadge?.visibility = View.VISIBLE
        uiHandler.removeCallbacks(hideGestureRunnable); uiHandler.postDelayed(hideGestureRunnable, 900)
    }
    private val hideGestureRunnable = Runnable { tvGestureBadge?.visibility = View.GONE }

    private fun buildVlcModernControls(wrapper: FrameLayout, asFloating: Boolean): LinearLayout {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#66000000"))
            setPadding(if (asFloating) 14 else 28, if (asFloating) 10 else 20, if (asFloating) 14 else 28, if (asFloating) 10 else 20)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val topBar = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        topBar.addView(TextView(activity).apply {
            text = if (asFloating) "⤢" else "←"; setTextColor(Color.WHITE); textSize = if (asFloating) 18f else 24f; setPadding(6, 4, 16, 4)
            setOnClickListener { if (asFloating) attachPlayerUi(false) else stopPlaybackAndReturnToHub() }
        })
        topBar.addView(TextView(activity).apply { text = currentTitle; setTextColor(Color.WHITE); textSize = if (asFloating) 12f else 15.5f; maxLines = 1; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        if (!asFloating) {
            val m = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = 20 }
            val btnLock = makeVectorIcon("M18,8h-1V6c0,-2.76 -2.24,-5 -5,-5S7,3.24 7,6v2H6c-1.1,0 -2,0.9 -2,2v10c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V10c0,-1.1 -0.9,-2 -2,-2zM12,17c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2z", "#FFFFFF", 25).apply {
                layoutParams = m; setOnClickListener { isTouchLocked = !isTouchLocked; Toast.makeText(activity, if (isTouchLocked) "Locked" else "Unlocked", Toast.LENGTH_SHORT).show() }
            }
            val btnRot = makeVectorIcon("M16.48,2.52c3.27,1.55 5.61,4.72 5.97,8.48h1.5C23.44,4.84 18.29,0 12,0l-0.66,0.03 3.81,3.81 1.33,-1.32zM7.52,21.48C4.25,19.94 1.91,16.76 1.55,13H0.05C0.56,19.16 5.71,24 12,24l0.66,-0.03 -3.81,-3.81 -1.33,1.32z", "#FF9800", 25).apply {
                layoutParams = m; setOnClickListener { isLandscape = !isLandscape; activity.requestedOrientation = if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            }
            val btnPip = makeVectorIcon("M19,11h-8v6h8v-6zM23,19V4.98C23,3.88 22.1,3 21,3H3c-1.1,0 -2,0.88 -2,1.98V19c0,1.1 0.9,2 2,2h18c1.1,0 2,-0.9 2,-2zM21,19.02H3V4.97h18v14.05z", "#38BDF8", 25).apply {
                layoutParams = m; setOnClickListener { attachPlayerUi(true) }
            }
            topBar.addView(btnLock); topBar.addView(btnRot); topBar.addView(btnPip)
        } else {
            topBar.addView(TextView(activity).apply { text = "✕"; setTextColor(Color.parseColor("#F87171")); textSize = 17f; setPadding(12, 4, 6, 4); setOnClickListener { releasePlayer() } })
        }
        topBar.addView(TextView(activity).apply { text = "⋮"; setTextColor(Color.WHITE); textSize = if (asFloating) 19f else 25f; setPadding(10, 4, 6, 4); setOnClickListener { showVlcStyleMenu(wrapper, asFloating) } })
        root.addView(topBar)

        val mid = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f) }
        val btnRew = makeVectorIcon("M11,18V6l-8.5,6 8.5,6zm0.5,-6l8.5,6V6l-8.5,6z", "#FFFFFF", 34).apply {
            setOnClickListener { exoPlayer?.let { it.seekTo((it.currentPosition - seekStepSeconds * 1000L).coerceAtLeast(0)) } }
        }
        btnPlayPauseOverlay = makeVectorIcon("M6,19h4V5H6v14zm8,-14v14h4V5h-4z", "#FF9800", 46).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = 44; marginEnd = 44 }
            setOnClickListener { exoPlayer?.let { if (it.isPlaying) it.pause() else it.play() } }
        }
        val btnFwd = makeVectorIcon("M4,18l8.5,-6L4,6v12zm9,-12v12l8.5,-6L13,6z", "#FFFFFF", 34).apply {
            setOnClickListener { exoPlayer?.let { it.seekTo(it.currentPosition + seekStepSeconds * 1000L) } }
        }
        mid.addView(btnRew); mid.addView(btnPlayPauseOverlay); mid.addView(btnFwd)
        root.addView(mid)

        val bottom = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        tvTimeOverlay = TextView(activity).apply { text = "00:00 / 00:00"; setTextColor(Color.parseColor("#FF9800")); textSize = if (asFloating) 10.5f else 13f }
        seekBarOverlay = SeekBar(activity).apply {
            max = 1000
            progressDrawable.setColorFilter(Color.parseColor("#FF9800"), PorterDuff.Mode.SRC_IN)
            thumb.setColorFilter(Color.parseColor("#FF9800"), PorterDuff.Mode.SRC_IN)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) exoPlayer?.duration?.takeIf { it > 0 }?.let { exoPlayer?.seekTo((it * p) / 1000L) } }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        bottom.addView(tvTimeOverlay); bottom.addView(seekBarOverlay)
        root.addView(bottom)
        return root
    }
    private fun showVlcStyleMenu(wrapper: FrameLayout, asFloating: Boolean) {
        val opts = listOf(
            "🌐 Stream New URL (লিংক পেস্ট করুন)",
            "Lock Screen", "Sleep Timer", "Playback Speed (${currentSpeed}x)", "Jump to Time",
            "Equalizer (Bass Boost)", "Play as Audio", "Pop-Up Player", "Aspect Ratio / Crop",
            "Repeat Mode", "A-B Repeat Loop", "Video Information", "Player Settings"
        )
        SmartProFeatures.showDarkOptionSheet(activity, "VLC Pro Menu", opts, -1) { idx ->
            when (idx) {
                0 -> showPremiumStreamDialog(asFloating)
                1 -> isTouchLocked = true
                2 -> SmartProFeatures.showDarkOptionSheet(activity, "Sleep Timer", listOf("Off", "10 Minutes", "20 Minutes", "30 Minutes", "60 Minutes"), -1) { w ->
                    if (w > 0) { val mins = listOf(0, 10, 20, 30, 60)[w]; uiHandler.postDelayed({ exoPlayer?.pause() }, mins * 60_000L) }
                }
                3 -> {
                    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)
                    SmartProFeatures.showDarkOptionSheet(activity, "Playback Speed", speeds.map { "${it}x" }, speeds.indexOf(currentSpeed)) { w -> currentSpeed = speeds[w]; exoPlayer?.playbackParameters = PlaybackParameters(currentSpeed) }
                }
                4 -> {
                    val et = EditText(activity).apply { hint = "Minutes (e.g. 15)" }
                    android.app.AlertDialog.Builder(activity).setTitle("Jump to Minute").setView(et).setPositiveButton("Go") { _, _ ->
                        val m = et.text.toString().toLongOrNull() ?: 0L; exoPlayer?.seekTo(m * 60_000L)
                    }.show()
                }
                5 -> {
                    try {
                        val sid = exoPlayer?.audioSessionId ?: 0
                        if (sid > 0) { equalizer?.release(); equalizer = Equalizer(0, sid).apply { enabled = true; setBandLevel(0, 800) }; Toast.makeText(activity, "Bass Boost Equalizer ON", Toast.LENGTH_SHORT).show() }
                    } catch (_: Exception) {}
                }
                6 -> { fullContainer.removeAllViews(); floatingContainer.removeAllViews(); setImmersiveFullscreen(false); resetWindowBrightness(); onExitFullMode() }
                7 -> attachPlayerUi(true)
                8 -> {
                    val modes = listOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_FILL, AspectRatioFrameLayout.RESIZE_MODE_ZOOM)
                    resizeModeIdx = (resizeModeIdx + 1) % modes.size; playerView?.resizeMode = modes[resizeModeIdx]
                }
                9 -> {
                    repeatModeIdx = (repeatModeIdx + 1) % 2
                    exoPlayer?.repeatMode = if (repeatModeIdx == 1) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                    Toast.makeText(activity, if (repeatModeIdx == 1) "Repeat One ON" else "Repeat OFF", Toast.LENGTH_SHORT).show()
                }
                10 -> {
                    val pos = exoPlayer?.currentPosition ?: 0L
                    if (pointAMs < 0) { pointAMs = pos; Toast.makeText(activity, "Point A Set", Toast.LENGTH_SHORT).show() }
                    else if (pointBMs < 0) { pointBMs = pos; Toast.makeText(activity, "Point B Set (Looping)", Toast.LENGTH_SHORT).show() }
                    else { pointAMs = -1L; pointBMs = -1L; Toast.makeText(activity, "A-B Loop Cleared", Toast.LENGTH_SHORT).show() }
                }
                11 -> {
                    val f = exoPlayer?.videoFormat
                    android.app.AlertDialog.Builder(activity).setTitle("Video Info").setMessage("Title: $currentTitle\nResolution: ${f?.width ?: 0}x${f?.height ?: 0}\nURL: $currentVideoUrl").setPositiveButton("OK", null).show()
                }
                12 -> showFullPlayerSettingsSheet()
            }
        }
    }

    private fun startSeekbarUpdater() {
        uiHandler.removeCallbacksAndMessages(null)
        uiHandler.post(object : Runnable {
            override fun run() {
                exoPlayer?.let { p ->
                    val dur = p.duration.coerceAtLeast(0L); val pos = p.currentPosition.coerceAtLeast(0L)
                    if (pointAMs >= 0 && pointBMs > pointAMs && pos >= pointBMs) p.seekTo(pointAMs)
                    if (dur > 0) { seekBarOverlay?.progress = ((pos * 1000L) / dur).toInt(); tvTimeOverlay?.text = "${formatMs(pos)} / ${formatMs(dur)}" }
                    else tvTimeOverlay?.text = "${formatMs(pos)} / LIVE"
                }
                uiHandler.postDelayed(this, 600)
            }
        })
    }

    private fun formatMs(ms: Long): String { val s = ms / 1000; return String.format(Locale.US, "%02d:%02d", s / 60, s % 60) }
    fun isPlayingFullScreen(): Boolean = exoPlayer != null && !isFloatingMode && fullContainer.childCount > 0
    fun minimizeToFloating() { resetWindowBrightness(); if (exoPlayer != null) attachPlayerUi(true) }

    fun stopPlaybackAndReturnToHub() {
        resetWindowBrightness(); uiHandler.removeCallbacksAndMessages(null)
        exoPlayer?.release(); exoPlayer = null; currentVideoUrl = ""; currentTitle = "Smart Video"
        openPlayerHub()
    }

    fun releasePlayer() {
        resetWindowBrightness(); uiHandler.removeCallbacksAndMessages(null)
        exoPlayer?.release(); exoPlayer = null; currentVideoUrl = ""
        fullContainer.removeAllViews(); floatingContainer.removeAllViews()
        setImmersiveFullscreen(false); onExitFullMode()
    }
}
