package com.smart.webbrowser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.media.AudioManager
import android.media.ThumbnailUtils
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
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
    private var currentVideoUrl = ""
    private var currentTitle = "Smart Video"
    private var isFloatingMode = false
    private var isTouchLocked = false
    private var isLandscape = false
    private var currentSpeed = 1.0f
    private var resizeModeIdx = 0
    private var seekStepSeconds = prefs.getInt("player_seek_sec", 10)
    private var hubTabIndex = 0
    private var selectedFolder: String? = null

    private val uiHandler = Handler(Looper.getMainLooper())
    private var tvTimeOverlay: TextView? = null
    private var seekBarOverlay: SeekBar? = null
    private var btnPlayPauseOverlay: TextView? = null
    private var tvGestureBadge: TextView? = null
    private var lastHandledClipText = ""

    data class LocalVideo(val id: Long, val title: String, val folder: String, val uri: Uri, val durationMs: Long, val sizeBytes: Long)

    fun onNewClipboardLinkCopied(rawClip: String?) {
        val url = rawClip?.trim() ?: return
        if (url.isEmpty() || url == lastHandledClipText) return
        lastHandledClipText = url
        if (!url.startsWith("http://") && !url.startsWith("https://")) return

        floatingContainer.removeAllViews()
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartProFeatures.makeMinimalCard("#161922", 18f)
            setPadding(28, 22, 28, 22)
            elevation = 20f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply { setMargins(20, 0, 20, 20) }
        }

        val top = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextView(activity).apply {
            text = if (isBn) "নতুন ভিডিও / ওয়েব লিংক পাওয়া গেছে" else "New Video / Stream Link Copied"
            setTextColor(Color.parseColor("#38BDF8")); textSize = 13.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        top.addView(TextView(activity).apply {
            text = "✕"; setTextColor(Color.parseColor("#94A3B8")); textSize = 16f; setPadding(16, 4, 4, 4)
            setOnClickListener { floatingContainer.removeAllViews() }
        })
        card.addView(top)

        card.addView(TextView(activity).apply {
            text = url.take(54) + if (url.length > 54) "..." else ""
            setTextColor(Color.parseColor("#CBD5E1")); textSize = 11.5f; setPadding(0, 6, 0, 14)
        })

        val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val btnFull = TextView(activity).apply {
            text = "▶  Full Screen"; setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard("#2563EB", 12f); setPadding(12, 16, 12, 16)
            setOnClickListener { floatingContainer.removeAllViews(); smartResolveAndPlay(url, false) }
        }
        val btnPip = TextView(activity).apply {
            text = "⧉  Floating PiP"; setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard("#059669", 12f); setPadding(12, 16, 12, 16)
            setOnClickListener { floatingContainer.removeAllViews(); smartResolveAndPlay(url, true) }
        }
        btnRow.addView(btnFull, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 10 })
        btnRow.addView(btnPip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(btnRow)
        floatingContainer.addView(card)
    }

    fun openPlayerHub() {
        setImmersiveFullscreen(false)
        onSwitchToFullMode()
        fullContainer.removeAllViews()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0D12"))
            setPadding(24, 18, 24, 12)
        }

        val topBar = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (selectedFolder != null) {
            topBar.addView(TextView(activity).apply {
                text = "←"; setTextColor(Color.WHITE); textSize = 20f; setPadding(4, 4, 18, 4)
                setOnClickListener { selectedFolder = null; openPlayerHub() }
            })
        }
        topBar.addView(TextView(activity).apply {
            text = selectedFolder ?: (if (isBn) "স্মার্ট ভিডিও প্লেয়ার" else "Smart Video Player")
            setTextColor(Color.WHITE); textSize = 18.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        topBar.addView(TextView(activity).apply {
            text = "🌐"; setTextColor(Color.parseColor("#38BDF8")); textSize = 18f; setPadding(14, 6, 14, 6)
            setOnClickListener { showPremiumStreamDialog(false) }
        })
        topBar.addView(TextView(activity).apply {
            text = "⋮"; setTextColor(Color.WHITE); textSize = 22f; setPadding(14, 6, 6, 6)
            setOnClickListener { showHubThreeDotMenu() }
        })
        root.addView(topBar)

        if (selectedFolder == null) {
            val tabRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 16, 0, 14) }
            fun tabBtn(label: String, idx: Int) = TextView(activity).apply {
                val active = hubTabIndex == idx
                text = label; setTextColor(if (active) Color.WHITE else Color.parseColor("#94A3B8"))
                textSize = 13f; gravity = Gravity.CENTER
                background = SmartProFeatures.makeMinimalCard(if (active) "#2563EB" else "#161A22", 12f)
                setPadding(16, 14, 16, 14)
                setOnClickListener { hubTabIndex = idx; openPlayerHub() }
            }
            tabRow.addView(tabBtn(if (isBn) "ফোল্ডারসমূহ (Folders)" else "Folders", 0), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 10 })
            tabRow.addView(tabBtn(if (isBn) "সব ভিডিও (All Videos)" else "All Videos", 1), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            root.addView(tabRow)
        }

        val listBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(activity).apply { addView(listBox) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        fullContainer.addView(root)

        val videos = scanDeviceVideos()
        if (videos.isEmpty()) {
            listBox.addView(TextView(activity).apply {
                text = if (isBn) "ফোনে কোনো ভিডিও পাওয়া যায়নি অথবা স্টোরেজ পারমিশন দিন" else "No videos found on device"
                setTextColor(Color.parseColor("#94A3B8")); textSize = 13.5f; setPadding(12, 48, 12, 12)
            })
            return
        }
        renderVideoOrFolderList(listBox, videos)
    }

    private fun scanDeviceVideos(): List<LocalVideo> {
        val list = mutableListOf<LocalVideo>()
        val proj = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE
        )
        try {
            activity.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val folderCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    list.add(LocalVideo(id, c.getString(nameCol) ?: "Video", c.getString(folderCol) ?: "Internal", uri, c.getLong(durCol), c.getLong(sizeCol)))
                }
            }
        } catch (_: Exception) {}
        return list
    }

    private fun renderVideoOrFolderList(box: LinearLayout, videos: List<LocalVideo>) {
        if (hubTabIndex == 0 && selectedFolder == null) {
            val grouped = videos.groupBy { it.folder }
            grouped.forEach { (folder, items) ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = SmartProFeatures.makeMinimalCard("#161A23", 14f); setPadding(22, 20, 22, 20)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                    setOnClickListener { selectedFolder = folder; openPlayerHub() }
                }
                val icon = ImageView(activity).apply { setImageResource(R.drawable.ic_video_player); layoutParams = LinearLayout.LayoutParams(68, 68) }
                row.addView(icon)
                val info = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 0, 0, 0) }
                info.addView(TextView(activity).apply { text = folder; setTextColor(Color.WHITE); textSize = 15f })
                info.addView(TextView(activity).apply { text = "${items.size} videos"; setTextColor(Color.parseColor("#94A3B8")); textSize = 12f })
                row.addView(info)
                box.addView(row)
            }
        } else {
            val filtered = if (selectedFolder != null) videos.filter { it.folder == selectedFolder } else videos
            filtered.forEach { vid ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = SmartProFeatures.makeMinimalCard("#161A23", 14f); setPadding(16, 14, 16, 14)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                    setOnClickListener { currentTitle = vid.title; startExoPlayback(vid.uri.toString(), false) }
                }
                val thumb = ImageView(activity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = SmartProFeatures.makeMinimalCard("#0B0D12", 10f)
                    layoutParams = LinearLayout.LayoutParams(150, 96)
                }
                loadVideoThumbAsync(vid.uri, thumb)
                row.addView(thumb)
                val info = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(18, 0, 0, 0); layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
                info.addView(TextView(activity).apply { text = vid.title; setTextColor(Color.WHITE); textSize = 13.5f; maxLines = 2 })
                val mb = String.format(Locale.US, "%.1f MB", vid.sizeBytes / (1024.0 * 1024.0))
                info.addView(TextView(activity).apply { text = "${formatMs(vid.durationMs)} • $mb"; setTextColor(Color.parseColor("#38BDF8")); textSize = 11.5f; setPadding(0, 4, 0, 0) })
                row.addView(info)
                box.addView(row)
            }
        }
    }

    private fun loadVideoThumbAsync(uri: Uri, iv: ImageView) {
        Thread {
            try {
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    activity.contentResolver.loadThumbnail(uri, Size(240, 160), null)
                } else null
                if (bmp != null) uiHandler.post { iv.setImageBitmap(bmp) }
            } catch (_: Exception) {}
        }.start()
    }
    private fun showHubThreeDotMenu() {
        val opts = listOf(
            if (isBn) "🌐 যেকোনো লিংক স্ট্রিম করুন (Stream URL)" else "🌐 Stream Network URL",
            if (isBn) "⏱ রিসেন্ট স্ট্রিম লিংকসমূহ" else "⏱ Recent Stream Links",
            if (isBn) "⏩ ডাবল-ট্যাপ স্কিপ সময় (${seekStepSeconds}s)" else "⏩ Double-Tap Seek (${seekStepSeconds}s)"
        )
        SmartProFeatures.showDarkOptionSheet(activity, if (isBn) "প্লেয়ার মেনু" else "Player Menu", opts, -1) { idx ->
            when (idx) {
                0 -> showPremiumStreamDialog(false)
                1 -> showRecentStreamsSheet()
                2 -> showSeekStepDialog()
            }
        }
    }

    private fun showSeekStepDialog() {
        val steps = listOf(5, 10, 15, 30)
        SmartProFeatures.showDarkOptionSheet(activity, "Double-Tap Seek Time", steps.map { "$it Seconds" }, steps.indexOf(seekStepSeconds)) { w ->
            seekStepSeconds = steps[w]
            prefs.edit().putInt("player_seek_sec", seekStepSeconds).apply()
        }
    }

    private fun showRecentStreamsSheet() {
        val arr = JSONArray(prefs.getString("recent_streams_v1", "[]"))
        if (arr.length() == 0) {
            Toast.makeText(activity, if (isBn) "কোনো রিসেন্ট স্ট্রিম নেই" else "No recent streams", Toast.LENGTH_SHORT).show()
            return
        }
        val titles = List(arr.length()) { i -> arr.getJSONObject(i).getString("url") }
        SmartProFeatures.showDarkOptionSheet(activity, "Recent Streams", titles, -1) { w ->
            smartResolveAndPlay(arr.getJSONObject(w).getString("url"), isFloatingMode)
        }
    }

    fun showPremiumStreamDialog(startInFloating: Boolean) {
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#14171F"))
            setPadding(30, 28, 30, 32)
        }
        root.addView(TextView(activity).apply {
            text = if (isBn) "যেকোনো ভিডিও বা ওয়েব লিংক স্ট্রিম করুন" else "Stream Video or Website URL"
            setTextColor(Color.WHITE); textSize = 16.5f; setPadding(0, 0, 0, 16)
        })

        val inputRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = SmartProFeatures.makeMinimalCard("#1E232E", 14f); setPadding(18, 6, 12, 6)
        }
        val etUrl = EditText(activity).apply {
            hint = "https://..."
            setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#64748B")); textSize = 13.5f
            background = null; setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, 96, 1f)
        }
        val btnClear = TextView(activity).apply {
            text = "✕"; setTextColor(Color.parseColor("#F87171")); textSize = 16f; setPadding(14, 10, 14, 10)
            visibility = View.GONE
            setOnClickListener { etUrl.setText("") }
        }
        val btnPaste = TextView(activity).apply {
            text = if (isBn) "Paste" else "Paste"; setTextColor(Color.parseColor("#38BDF8")); textSize = 13f; setPadding(12, 10, 12, 10)
            setOnClickListener {
                val cb = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = cb.primaryClip?.getItemAt(0)?.text?.toString()?.trim() ?: ""
                if (clip.isNotEmpty()) etUrl.setText(clip)
            }
        }
        etUrl.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { btnClear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE }
            override fun afterTextChanged(s: Editable?) {}
        })
        val cb = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val initialClip = cb.primaryClip?.getItemAt(0)?.text?.toString()?.trim() ?: ""
        if (initialClip.startsWith("http")) etUrl.setText(initialClip)

        inputRow.addView(etUrl); inputRow.addView(btnClear); inputRow.addView(btnPaste)
        root.addView(inputRow)

        val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 20, 0, 0) }
        val btnFull = TextView(activity).apply {
            text = "▶  Full Screen"; setTextColor(Color.WHITE); textSize = 13.5f; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard("#2563EB", 12f); setPadding(16, 22, 16, 22)
            setOnClickListener {
                val u = etUrl.text.toString().trim()
                if (u.isNotEmpty()) { dialog.dismiss(); smartResolveAndPlay(u, false) }
            }
        }
        val btnPip = TextView(activity).apply {
            text = "⧉  Floating PiP"; setTextColor(Color.WHITE); textSize = 13.5f; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard("#059669", 12f); setPadding(16, 22, 16, 22)
            setOnClickListener {
                val u = etUrl.text.toString().trim()
                if (u.isNotEmpty()) { dialog.dismiss(); smartResolveAndPlay(u, true) }
            }
        }
        btnRow.addView(btnFull, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 12 })
        btnRow.addView(btnPip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(btnRow)
        dialog.setContentView(root)
        dialog.show()
    }
    @SuppressLint("SetJavaScriptEnabled")
    fun smartResolveAndPlay(rawUrl: String, asFloating: Boolean) {
        var target = rawUrl.trim()
        if (!target.startsWith("http://") && !target.startsWith("https://") && !target.startsWith("content://") && !target.startsWith("file://")) {
            target = "https://$target"
        }
        saveRecentStream(target)
        val lower = target.lowercase()
        val isDirect = lower.endsWith(".mp4") || lower.endsWith(".m3u8") || lower.endsWith(".mpd") ||
                lower.endsWith(".mkv") || lower.endsWith(".webm") || lower.contains(".m3u8?") ||
                lower.contains(".mp4?") || target.startsWith("content://") || target.startsWith("file://")

        if (isDirect) {
            startExoPlayback(target, asFloating)
            return
        }

        Toast.makeText(activity, if (isBn) "ভিডিও স্ট্রিম খোঁজা হচ্ছে..." else "Resolving stream...", Toast.LENGTH_SHORT).show()
        var resolved = false
        val snifferWv = WebView(activity).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.userAgentString = SmartProFeatures.WINDOWS_11_UA
        }
        val fallbackTimer = Runnable {
            if (!resolved) {
                resolved = true
                snifferWv.stopLoading(); snifferWv.destroy()
                startExoPlayback(target, asFloating)
            }
        }
        uiHandler.postDelayed(fallbackTimer, 6500)

        snifferWv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                view?.evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(v){v.muted=true;v.pause();});", null)
            }
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): android.webkit.WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return null
                val l = reqUrl.lowercase()
                if (!resolved && (l.contains(".m3u8") || l.contains(".mpd") || l.contains(".mp4") || l.contains("https://googlevideo.com"))) {
                    resolved = true
                    uiHandler.removeCallbacks(fallbackTimer)
                    uiHandler.post {
                        snifferWv.stopLoading(); snifferWv.destroy()
                        startExoPlayback(reqUrl, asFloating)
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }
        }
        snifferWv.loadUrl(target)
    }

    private fun saveRecentStream(url: String) {
        if (!url.startsWith("http")) return
        val arr = JSONArray(prefs.getString("recent_streams_v1", "[]"))
        val next = JSONArray().put(JSONObject().put("url", url))
        for (i in 0 until arr.length().coerceAtMost(20)) {
            if (arr.getJSONObject(i).getString("url") != url) next.put(arr.getJSONObject(i))
        }
        prefs.edit().putString("recent_streams_v1", next.toString()).apply()
    }

    fun startExoPlayback(url: String, asFloating: Boolean) {
        currentVideoUrl = url
        if (currentTitle == "Smart Video") {
            currentTitle = Uri.parse(url).lastPathSegment?.take(28) ?: "Stream Video"
        }
        exoPlayer?.release()
        exoPlayer = ExoPlayer.Builder(activity).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
        attachPlayerUi(asFloating)
    }

    private fun setImmersiveFullscreen(enable: Boolean) {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (enable) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            activity.findViewById<android.view.View>(R.id.androidSystemNavBar)?.visibility = View.GONE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            activity.findViewById<android.view.View>(R.id.androidSystemNavBar)?.visibility = View.VISIBLE
            if (isLandscape) {
                isLandscape = false
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachPlayerUi(asFloating: Boolean) {
        val player = exoPlayer ?: return
        isFloatingMode = asFloating
        fullContainer.removeAllViews()
        floatingContainer.removeAllViews()

        if (!asFloating) {
            onSwitchToFullMode()
            setImmersiveFullscreen(true)
        } else {
            setImmersiveFullscreen(false)
            onExitFullMode()
        }

        val wrapper = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            if (asFloating) {
                elevation = 24f
                layoutParams = FrameLayout.LayoutParams(640, 390, Gravity.TOP or Gravity.END).apply { setMargins(16, 120, 16, 16) }
            } else {
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
        }

        playerView = PlayerView(activity).apply {
            this.player = player
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        wrapper.addView(playerView)

        tvGestureBadge = TextView(activity).apply {
            setTextColor(Color.WHITE); textSize = 16f
            background = SmartProFeatures.makeMinimalCard("#B30F172A", 14f)
            setPadding(28, 16, 28, 16)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        }

        val overlay = buildModernControls(wrapper, asFloating)
        wrapper.addView(overlay)
        wrapper.addView(tvGestureBadge)

        if (asFloating) {
            var dX = 0f; var dY = 0f
            wrapper.setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> { dX = v.x - ev.rawX; dY = v.y - ev.rawY; true }
                    MotionEvent.ACTION_MOVE -> {
                        v.x = (ev.rawX + dX).coerceIn(0f, (floatingContainer.width - v.width).toFloat().coerceAtLeast(0f))
                        v.y = (ev.rawY + dY).coerceIn(0f, (floatingContainer.height - v.height).toFloat().coerceAtLeast(0f))
                        true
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

    @SuppressLint("ClickableViewAccessibility")
    private fun attachFullScreenGestures(wrapper: FrameLayout, overlay: LinearLayout) {
        val audioMgr = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        var startX = 0f; var startY = 0f; var isScrolling = false

        val detector = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                overlay.visibility = if (overlay.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                return true
            }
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
                MotionEvent.ACTION_DOWN -> { startX = ev.x; startY = ev.y; isScrolling = false }
                MotionEvent.ACTION_MOVE -> {
                    val dy = startY - ev.y
                    if (kotlin.math.abs(dy) > 28f) {
                        isScrolling = true
                        val percentDelta = (dy / wrapper.height.coerceAtLeast(400))
                        if (startX < wrapper.width / 2f) {
                            val lp = activity.window.attributes
                            val curB = if (lp.screenBrightness < 0) 0.5f else lp.screenBrightness
                            val nextB = (curB + percentDelta * 0.15f).coerceIn(0.05f, 1.0f)
                            lp.screenBrightness = nextB
                            activity.window.attributes = lp
                            showGestureFeedback("☀ Brightness: ${(nextB * 100).toInt()}%")
                        } else {
                            val curV = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC)
                            val step = if (dy > 0) 1 else -1
                            val nextV = (curV + step).coerceIn(0, maxVol)
                            audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, nextV, 0)
                            showGestureFeedback("🔊 Volume: ${(nextV * 100) / maxVol.coerceAtLeast(1)}%")
                        }
                        startY = ev.y
                    }
                }
            }
            true
        }
    }

    private fun showGestureFeedback(msg: String) {
        tvGestureBadge?.text = msg
        tvGestureBadge?.visibility = View.VISIBLE
        uiHandler.removeCallbacks(hideGestureRunnable)
        uiHandler.postDelayed(hideGestureRunnable, 900)
    }
    private val hideGestureRunnable = Runnable { tvGestureBadge?.visibility = View.GONE }
    private fun buildModernControls(wrapper: FrameLayout, asFloating: Boolean): LinearLayout {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#66000000"))
            setPadding(if (asFloating) 14 else 28, if (asFloating) 10 else 20, if (asFloating) 14 else 28, if (asFloating) 10 else 20)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val topBar = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        topBar.addView(TextView(activity).apply {
            text = if (asFloating) "⤢" else "←"
            setTextColor(Color.WHITE); textSize = if (asFloating) 16f else 21f; setPadding(6, 4, 14, 4)
            setOnClickListener {
                if (asFloating) attachPlayerUi(asFloating = false)
                else stopPlaybackAndReturnToHub()
            }
        })
        topBar.addView(TextView(activity).apply {
            text = currentTitle; setTextColor(Color.WHITE); textSize = if (asFloating) 11f else 14.5f; maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (!asFloating) {
            topBar.addView(TextView(activity).apply {
                text = "🔒"; setTextColor(Color.WHITE); textSize = 15f; setPadding(12, 4, 12, 4)
                setOnClickListener {
                    isTouchLocked = !isTouchLocked
                    Toast.makeText(activity, if (isTouchLocked) "Screen Locked" else "Screen Unlocked", Toast.LENGTH_SHORT).show()
                }
            })
            topBar.addView(TextView(activity).apply {
                text = "⟳"; setTextColor(Color.parseColor("#38BDF8")); textSize = 19f; setPadding(12, 4, 12, 4)
                setOnClickListener {
                    isLandscape = !isLandscape
                    activity.requestedOrientation = if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
            })
            topBar.addView(TextView(activity).apply {
                text = "⧉"; setTextColor(Color.parseColor("#34D399")); textSize = 17f; setPadding(12, 4, 12, 4)
                setOnClickListener { attachPlayerUi(asFloating = true) }
            })
        } else {
            topBar.addView(TextView(activity).apply {
                text = "✕"; setTextColor(Color.parseColor("#F87171")); textSize = 15f; setPadding(12, 4, 6, 4)
                setOnClickListener { releasePlayer() }
            })
        }
        topBar.addView(TextView(activity).apply {
            text = "⋮"; setTextColor(Color.WHITE); textSize = if (asFloating) 17f else 21f; setPadding(12, 4, 4, 4)
            setOnClickListener { showInPlayerMenu(wrapper, asFloating) }
        })
        root.addView(topBar)

        val mid = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        mid.addView(TextView(activity).apply {
            text = "↺ ${seekStepSeconds}s"; setTextColor(Color.WHITE); textSize = if (asFloating) 11f else 14f; setPadding(18, 10, 18, 10)
            setOnClickListener { exoPlayer?.let { it.seekTo((it.currentPosition - seekStepSeconds * 1000L).coerceAtLeast(0)) } }
        })
        btnPlayPauseOverlay = TextView(activity).apply {
            text = "❚❚"; setTextColor(Color.WHITE); textSize = if (asFloating) 19f else 28f; setPadding(26, 10, 26, 10)
            setOnClickListener { exoPlayer?.let { if (it.isPlaying) { it.pause(); text = "▶" } else { it.play(); text = "❚❚" } } }
        }
        mid.addView(btnPlayPauseOverlay)
        mid.addView(TextView(activity).apply {
            text = "${seekStepSeconds}s ↻"; setTextColor(Color.WHITE); textSize = if (asFloating) 11f else 14f; setPadding(18, 10, 18, 10)
            setOnClickListener { exoPlayer?.let { it.seekTo(it.currentPosition + seekStepSeconds * 1000L) } }
        })
        root.addView(mid)

        val bottom = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        tvTimeOverlay = TextView(activity).apply {
            text = "00:00 / 00:00"; setTextColor(Color.parseColor("#E2E8F0")); textSize = if (asFloating) 10f else 12f
        }
        seekBarOverlay = SeekBar(activity).apply {
            max = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) exoPlayer?.duration?.takeIf { it > 0 }?.let { exoPlayer?.seekTo((it * p) / 1000L) }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        bottom.addView(tvTimeOverlay); bottom.addView(seekBarOverlay)
        root.addView(bottom)
        return root
    }
    private fun showInPlayerMenu(wrapper: FrameLayout, asFloating: Boolean) {
        val opts = mutableListOf(
            if (isBn) "নতুন লিংক স্ট্রিম করুন (Stream URL)" else "Stream New URL",
            if (isBn) "ভিডিও কোয়ালিটি (All Free Qualities)" else "Video Quality",
            if (isBn) "প্লেব্যাক স্পিড (${currentSpeed}x)" else "Playback Speed (${currentSpeed}x)",
            if (isBn) "স্ক্রিন ফিট / জুম পরিবর্তন" else "Resize / Zoom Mode",
            if (isBn) "ব্যাকগ্রাউন্ড অডিও মোড" else "Background Audio Only",
            if (isBn) "ইন-অ্যাপ ডাউনলোড করুন" else "In-App Download Video"
        )
        if (asFloating) opts.add(if (isBn) "ফ্লোটিং উইন্ডো ছোট/বড় করুন" else "Resize Floating Window")

        SmartProFeatures.showDarkOptionSheet(activity, if (isBn) "প্লেয়ার সেটিংস" else "Player Options", opts, -1) { idx ->
            when (idx) {
                0 -> showPremiumStreamDialog(asFloating)
                1 -> showQualityDialog()
                2 -> {
                    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f)
                    SmartProFeatures.showDarkOptionSheet(activity, "Speed", speeds.map { "${it}x" }, speeds.indexOf(currentSpeed)) { w ->
                        currentSpeed = speeds[w]; exoPlayer?.playbackParameters = PlaybackParameters(currentSpeed)
                    }
                }
                3 -> {
                    val modes = listOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_FILL, AspectRatioFrameLayout.RESIZE_MODE_ZOOM)
                    resizeModeIdx = (resizeModeIdx + 1) % modes.size; playerView?.resizeMode = modes[resizeModeIdx]
                }
                4 -> {
                    fullContainer.removeAllViews(); floatingContainer.removeAllViews(); setImmersiveFullscreen(false); onExitFullMode()
                    Toast.makeText(activity, if (isBn) "ব্যাকগ্রাউন্ড অডিও চালু" else "Background audio active", Toast.LENGTH_SHORT).show()
                }
                5 -> if (currentVideoUrl.startsWith("http")) SmartDownloadManager.startInAppDownload(activity, isBn, currentVideoUrl, null, "video/mp4")
                6 -> {
                    val lp = wrapper.layoutParams as? FrameLayout.LayoutParams ?: return@showDarkOptionSheet
                    if (lp.width < 700) { lp.width = 860; lp.height = 520 } else if (lp.width < 900) { lp.width = 480; lp.height = 300 } else { lp.width = 640; lp.height = 390 }
                    wrapper.layoutParams = lp
                }
            }
        }
    }

    private fun showQualityDialog() {
        val player = exoPlayer ?: return
        val list = mutableListOf<Pair<String, TrackSelectionOverride?>>(Pair("Auto (Best Free)", null))
        for (g in player.currentTracks.groups) {
            if (g.type == C.TRACK_TYPE_VIDEO) {
                for (i in 0 until g.length) if (g.isTrackSupported(i)) {
                    val f = g.getTrackFormat(i)
                    list.add(Pair("${f.height}p (${f.bitrate / 1000} kbps)", TrackSelectionOverride(g.mediaTrackGroup, listOf(i))))
                }
            }
        }
        SmartProFeatures.showDarkOptionSheet(activity, "Video Quality", list.map { it.first }, 0) { w ->
            val ov = list[w].second
            player.trackSelectionParameters = if (ov == null) player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
            else player.trackSelectionParameters.buildUpon().setOverrideForType(ov).build()
        }
    }

    private fun startSeekbarUpdater() {
        uiHandler.removeCallbacksAndMessages(null)
        uiHandler.post(object : Runnable {
            override fun run() {
                exoPlayer?.let { p ->
                    val dur = p.duration.coerceAtLeast(0L); val pos = p.currentPosition.coerceAtLeast(0L)
                    if (dur > 0) { seekBarOverlay?.progress = ((pos * 1000L) / dur).toInt(); tvTimeOverlay?.text = "${formatMs(pos)} / ${formatMs(dur)}" }
                    else tvTimeOverlay?.text = "${formatMs(pos)} / LIVE"
                    btnPlayPauseOverlay?.text = if (p.isPlaying) "❚❚" else "▶"
                }
                uiHandler.postDelayed(this, 600)
            }
        })
    }

    private fun formatMs(ms: Long): String {
        val s = ms / 1000; return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }

    fun isPlayingFullScreen(): Boolean = exoPlayer != null && !isFloatingMode && fullContainer.childCount > 0
    fun minimizeToFloating() { if (exoPlayer != null) attachPlayerUi(asFloating = true) }

    fun stopPlaybackAndReturnToHub() {
        uiHandler.removeCallbacksAndMessages(null)
        exoPlayer?.release(); exoPlayer = null; currentVideoUrl = ""; currentTitle = "Smart Video"
        openPlayerHub()
    }

    fun releasePlayer() {
        uiHandler.removeCallbacksAndMessages(null)
        exoPlayer?.release(); exoPlayer = null; currentVideoUrl = ""
        fullContainer.removeAllViews(); floatingContainer.removeAllViews()
        setImmersiveFullscreen(false); onExitFullMode()
    }
}
