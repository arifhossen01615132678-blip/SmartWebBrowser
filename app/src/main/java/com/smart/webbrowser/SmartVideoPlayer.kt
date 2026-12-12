package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.*
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.util.Locale

class SmartVideoPlayer(
    private val activity: MainActivity,
    private val isBn: Boolean,
    private val fullContainer: FrameLayout,
    private val floatingContainer: FrameLayout,
    private val onSwitchToFullMode: () -> Unit,
    private val onExitFullMode: () -> Unit
) {
    private var exoPlayer: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var currentVideoUrl = ""
    private var currentTitle = "Smart Video"
    private var isFloatingMode = false
    private var isTouchLocked = false
    private var isBackgroundAudio = false
    private var currentSpeed = 1.0f
    private var resizeModeIdx = 0

    private val uiHandler = Handler(Looper.getMainLooper())
    private var tvTimeOverlay: TextView? = null
    private var seekBarOverlay: SeekBar? = null
    private var btnPlayPauseOverlay: TextView? = null
    private var controlsOverlay: LinearLayout? = null
    private var lastPromptedClip = ""

    fun checkClipboardForVideoLink(rawClip: String?) {
        val url = rawClip?.trim() ?: return
        if (url == lastPromptedClip || (!url.startsWith("http://") && !url.startsWith("https://"))) return
        lastPromptedClip = url
        floatingContainer.removeAllViews()

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartProFeatures.makeMinimalCard("#181B22", 16f)
            setPadding(28, 22, 28, 22)
            elevation = 16f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply { setMargins(24, 0, 24, 24) }
        }

        val top = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextView(activity).apply {
            text = if (isBn) "ভিডিও লিংক পাওয়া গেছে" else "Video / Stream Link Detected"
            setTextColor(Color.parseColor("#60A5FA"))
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        top.addView(TextView(activity).apply {
            text = "✕"; setTextColor(Color.parseColor("#94A3B8")); textSize = 15f; setPadding(16, 4, 4, 4)
            setOnClickListener { floatingContainer.removeAllViews() }
        })
        card.addView(top)

        card.addView(TextView(activity).apply {
            text = url.take(55) + if (url.length > 55) "..." else ""
            setTextColor(Color.parseColor("#E2E8F0")); textSize = 11.5f; setPadding(0, 6, 0, 14)
        })

        val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val btnFull = TextView(activity).apply {
            text = if (isBn) "▶ Full Screen" else "▶ Full Screen"
            setTextColor(Color.WHITE); textSize = 12.5f; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard("#2563EB", 10f); setPadding(12, 16, 12, 16)
            setOnClickListener { floatingContainer.removeAllViews(); smartResolveAndPlay(url, false) }
        }
        val btnPip = TextView(activity).apply {
            text = if (isBn) "⧉ Floating PiP" else "⧉ Floating PiP"
            setTextColor(Color.WHITE); textSize = 12.5f; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard("#10B981", 10f); setPadding(12, 16, 12, 16)
            setOnClickListener { floatingContainer.removeAllViews(); smartResolveAndPlay(url, true) }
        }
        btnRow.addView(btnFull, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 10 })
        btnRow.addView(btnPip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(btnRow)
        floatingContainer.addView(card)
    }

    fun openPlayerHub() {
        onSwitchToFullMode()
        if (exoPlayer != null && currentVideoUrl.isNotEmpty()) {
            attachPlayerUi(asFloating = false)
            return
        }
        fullContainer.removeAllViews()
        val hub = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0D0F14"))
            setPadding(36, 36, 36, 36)
        }
        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        topBar.addView(TextView(activity).apply {
            text = if (isBn) "সুপার ভিডিও প্লেয়ার" else "Super Video Player"
            setTextColor(Color.WHITE); textSize = 18f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        topBar.addView(TextView(activity).apply {
            text = "⋮"; setTextColor(Color.WHITE); textSize = 22f; setPadding(20, 8, 8, 8)
            setOnClickListener { showStreamUrlDialog(isFloatingMode) }
        })
        hub.addView(topBar)

        hub.addView(TextView(activity).apply {
            text = if (isBn) "যেকোনো ওয়েবসাইট বা ডাইরেক্ট ভিডিও লিংক পেস্ট করুন (MP4, M3U8, Live TV, Web Page)"
                   else "Paste any website or direct video link (MP4, M3U8, Live TV, Web Page)"
            setTextColor(Color.parseColor("#94A3B8")); textSize = 13f; setPadding(0, 32, 0, 24)
        })

        val btnStream = TextView(activity).apply {
            text = if (isBn) "🌐  যেকোনো লিংক স্ট্রিম করুন (Paste URL)" else "🌐  Stream Any Link (Paste URL)"
            setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard("#2563EB", 14f); setPadding(24, 26, 24, 26)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
            setOnClickListener { showStreamUrlDialog(false) }
        }
        val btnLocal = TextView(activity).apply {
            text = if (isBn) "📁  ফোন স্টোরেজ থেকে ভিডিও চালান" else "📁  Open Local Video File"
            setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard("#1E222B", 14f); setPadding(24, 26, 24, 26)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnClickListener { activity.launchLocalVideoPicker() }
        }
        hub.addView(btnStream)
        hub.addView(btnLocal)
        fullContainer.addView(hub)
    }

    fun showStreamUrlDialog(startInFloating: Boolean) {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 32, 44, 16)
        }
        val input = EditText(activity).apply {
            hint = "https://..."
            setSingleLine(true)
            val cb = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cb.primaryClip?.getItemAt(0)?.text?.toString()?.trim() ?: ""
            if (clip.startsWith("http")) setText(clip)
        }
        box.addView(input)

        AlertDialog.Builder(activity)
            .setTitle(if (isBn) "লিংক স্ট্রিম করুন" else "Stream Video / Web URL")
            .setView(box)
            .setPositiveButton(if (isBn) "Full Screen" else "Full Screen") { _, _ ->
                val u = input.text.toString().trim()
                if (u.isNotEmpty()) smartResolveAndPlay(u, false)
            }
            .setNeutralButton(if (isBn) "Floating PiP" else "Floating PiP") { _, _ ->
                val u = input.text.toString().trim()
                if (u.isNotEmpty()) smartResolveAndPlay(u, true)
            }
            .setNegativeButton(if (isBn) "বাতিল" else "Cancel", null)
            .show()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun smartResolveAndPlay(rawUrl: String, asFloating: Boolean) {
        var target = rawUrl.trim()
        if (!target.startsWith("http://") && !target.startsWith("https://") && !target.startsWith("content://") && !target.startsWith("file://")) {
            target = "https://$target"
        }
        val lower = target.lowercase()
        val isDirect = lower.endsWith(".mp4") || lower.endsWith(".m3u8") || lower.endsWith(".mpd") ||
                lower.endsWith(".mkv") || lower.endsWith(".webm") || lower.contains(".m3u8?") ||
                lower.contains(".mp4?") || target.startsWith("content://") || target.startsWith("file://")

        if (isDirect) {
            startExoPlayback(target, asFloating)
            return
        }

        Toast.makeText(activity, if (isBn) "ওয়েবসাইট থেকে ভিডিও খোঁজা হচ্ছে..." else "Sniffing video stream from page...", Toast.LENGTH_SHORT).show()
        var resolved = false
        val snifferWv = WebView(activity).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.userAgentString = SmartProFeatures.WINDOWS_11_UA
        }
        val fallbackTimer = Runnable {
            if (!resolved) {
                resolved = true
                snifferWv.destroy()
                startExoPlayback(target, asFloating)
            }
        }
        uiHandler.postDelayed(fallbackTimer, 7500)

        snifferWv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): android.webkit.WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return null
                val l = reqUrl.lowercase()
                if (!resolved && (l.contains(".m3u8") || l.contains(".mpd") || l.contains(".mp4") || l.contains("https://googlevideo.com"))) {
                    resolved = true
                    uiHandler.removeCallbacks(fallbackTimer)
                    uiHandler.post {
                        snifferWv.destroy()
                        startExoPlayback(reqUrl, asFloating)
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }
        }
        snifferWv.loadUrl(target)
    }

    fun startExoPlayback(url: String, asFloating: Boolean) {
        currentVideoUrl = url
        currentTitle = Uri.parse(url).lastPathSegment ?: "Stream Video"
        if (exoPlayer == null) {
            exoPlayer = ExoPlayer.Builder(activity).build()
        }
        exoPlayer?.apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
        attachPlayerUi(asFloating)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachPlayerUi(asFloating: Boolean) {
        val player = exoPlayer ?: return
        isFloatingMode = asFloating
        fullContainer.removeAllViews()
        floatingContainer.removeAllViews()

        if (!asFloating) {
            onSwitchToFullMode()
        } else {
            onExitFullMode()
        }

        val wrapper = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            if (asFloating) {
                elevation = 24f
                layoutParams = FrameLayout.LayoutParams(640, 400, Gravity.TOP or Gravity.END).apply {
                    setMargins(16, 140, 16, 16)
                }
            } else {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        }

        playerView = PlayerView(activity).apply {
            this.player = player
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        wrapper.addView(playerView)

        val overlay = buildFullFeaturedControls(wrapper, asFloating)
        controlsOverlay = overlay
        wrapper.addView(overlay)

        if (asFloating) {
            var dX = 0f
            var dY = 0f
            wrapper.setOnTouchListener { v, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        dX = v.x - event.rawX
                        dY = v.y - event.rawY
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        v.x = (event.rawX + dX).coerceIn(0f, (floatingContainer.width - v.width).toFloat().coerceAtLeast(0f))
                        v.y = (event.rawY + dY).coerceIn(0f, (floatingContainer.height - v.height).toFloat().coerceAtLeast(0f))
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        overlay.visibility = if (overlay.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                        true
                    }
                    else -> false
                }
            }
            floatingContainer.addView(wrapper)
        } else {
            wrapper.setOnClickListener {
                if (!isTouchLocked) {
                    overlay.visibility = if (overlay.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                }
            }
            fullContainer.addView(wrapper)
        }
        startSeekbarUpdater()
    }

    private fun buildFullFeaturedControls(wrapper: FrameLayout, asFloating: Boolean): LinearLayout {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#66000000"))
            setPadding(if (asFloating) 14 else 28, if (asFloating) 10 else 24, if (asFloating) 14 else 28, if (asFloating) 10 else 24)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val topBar = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        topBar.addView(TextView(activity).apply {
            text = if (asFloating) "⤢" else "✕"
            setTextColor(Color.WHITE); textSize = if (asFloating) 15f else 18f; setPadding(8, 4, 14, 4)
            setOnClickListener {
                if (asFloating) attachPlayerUi(asFloating = false)
                else releasePlayer()
            }
        })
        topBar.addView(TextView(activity).apply {
            text = currentTitle
            setTextColor(Color.WHITE); textSize = if (asFloating) 11f else 14f; maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (!asFloating) {
            topBar.addView(TextView(activity).apply {
                text = "⧉ PiP"
                setTextColor(Color.parseColor("#60A5FA")); textSize = 13f; setPadding(14, 4, 14, 4)
                setOnClickListener { attachPlayerUi(asFloating = true) }
            })
        } else {
            topBar.addView(TextView(activity).apply {
                text = "✕"
                setTextColor(Color.parseColor("#F87171")); textSize = 15f; setPadding(12, 4, 8, 4)
                setOnClickListener { releasePlayer() }
            })
        }
        topBar.addView(TextView(activity).apply {
            text = "⋮"
            setTextColor(Color.WHITE); textSize = if (asFloating) 17f else 20f; setPadding(14, 4, 6, 4)
            setOnClickListener { showPlayerThreeDotMenu(wrapper, asFloating) }
        })
        root.addView(topBar)

        val midSpace = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val btnRew = TextView(activity).apply {
            text = "↺ 10s"; setTextColor(Color.WHITE); textSize = if (asFloating) 11f else 14f; setPadding(18, 10, 18, 10)
            setOnClickListener { exoPlayer?.let { it.seekTo((it.currentPosition - 10000).coerceAtLeast(0)) } }
        }
        btnPlayPauseOverlay = TextView(activity).apply {
            text = "❚❚"; setTextColor(Color.WHITE); textSize = if (asFloating) 18f else 26f; setPadding(24, 10, 24, 10)
            setOnClickListener {
                exoPlayer?.let {
                    if (it.isPlaying) { it.pause(); text = "▶" } else { it.play(); text = "❚❚" }
                }
            }
        }
        val btnFwd = TextView(activity).apply {
            text = "10s ↻"; setTextColor(Color.WHITE); textSize = if (asFloating) 11f else 14f; setPadding(18, 10, 18, 10)
            setOnClickListener { exoPlayer?.let { it.seekTo(it.currentPosition + 10000) } }
        }
        midSpace.addView(btnRew)
        midSpace.addView(btnPlayPauseOverlay)
        midSpace.addView(btnFwd)
        root.addView(midSpace)

        val bottomBar = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        tvTimeOverlay = TextView(activity).apply {
            text = "00:00 / 00:00"
            setTextColor(Color.parseColor("#E2E8F0")); textSize = if (asFloating) 10f else 12f
        }
        seekBarOverlay = SeekBar(activity).apply {
            max = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val dur = exoPlayer?.duration ?: 0L
                        if (dur > 0) exoPlayer?.seekTo((dur * progress) / 1000L)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        bottomBar.addView(tvTimeOverlay)
        bottomBar.addView(seekBarOverlay)
        root.addView(bottomBar)
        return root
    }


    private fun showPlayerThreeDotMenu(wrapper: FrameLayout, asFloating: Boolean) {
        val options = mutableListOf(
            if (isBn) "🌐 নতুন লিংক স্ট্রিম করুন (Stream URL)" else "🌐 Stream New URL",
            if (isBn) "⚙ ভিডিও কোয়ালিটি (All Free Qualities)" else "⚙ Video Quality",
            if (isBn) "⏩ প্লেব্যাক স্পিড (${currentSpeed}x)" else "⏩ Playback Speed (${currentSpeed}x)",
            if (isBn) "🖼 স্ক্রিন ফিট / জুম পরিবর্তন" else "🖼 Resize / Zoom Mode",
            if (isBn) "🎧 ব্যাকগ্রাউন্ড অডিও মোড" else "🎧 Background Audio Only",
            if (isBn) "⬇ ভিডিওটি ডাউনলোড করুন" else "⬇ Download Video"
        )
        if (asFloating) {
            options.add(if (isBn) "📐 ফ্লোটিং উইন্ডো ছোট/বড় করুন" else "📐 Resize Floating Window")
        }

        SmartProFeatures.showDarkOptionSheet(
            activity = activity,
            title = if (isBn) "প্লেয়ার কন্ট্রোল" else "Player Options",
            items = options,
            selectedIdx = -1
        ) { idx ->
            when (idx) {
                0 -> showStreamUrlDialog(asFloating)
                1 -> showQualitySelectorDialog()
                2 -> showSpeedSelectorDialog()
                3 -> cycleAspectRatio()
                4 -> enableBackgroundAudioMode()
                5 -> downloadCurrentVideo()
                6 -> cycleFloatingWindowSize(wrapper)
            }
        }
    }

    private fun showQualitySelectorDialog() {
        val player = exoPlayer ?: return
        val tracks = player.currentTracks
        val qualities = mutableListOf<Pair<String, TrackSelectionOverride?>>()
        qualities.add(Pair(if (isBn) "Auto (সর্বোচ্চ ফ্রি কোয়ালিটি)" else "Auto (Best Available)", null))

        for (group in tracks.groups) {
            if (group.type == C.TRACK_TYPE_VIDEO) {
                for (i in 0 until group.length) {
                    if (group.isTrackSupported(i)) {
                        val fmt = group.getTrackFormat(i)
                        val label = "${fmt.height}p (${fmt.bitrate / 1000} kbps)"
                        val override = TrackSelectionOverride(group.mediaTrackGroup, listOf(i))
                        qualities.add(Pair(label, override))
                    }
                }
            }
        }
        SmartProFeatures.showDarkOptionSheet(activity, "Video Quality", qualities.map { it.first }, 0) { w ->
            val sel = qualities[w].second
            player.trackSelectionParameters = if (sel == null) {
                player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
            } else {
                player.trackSelectionParameters.buildUpon().setOverrideForType(sel).build()
            }
        }
    }

    private fun showSpeedSelectorDialog() {
        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f)
        val labels = speeds.map { "${it}x" }
        SmartProFeatures.showDarkOptionSheet(activity, "Playback Speed", labels, speeds.indexOf(currentSpeed)) { w ->
            currentSpeed = speeds[w]
            exoPlayer?.playbackParameters = PlaybackParameters(currentSpeed)
        }
    }

    private fun cycleAspectRatio() {
        val modes = listOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_FILL,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        )
        resizeModeIdx = (resizeModeIdx + 1) % modes.size
        playerView?.resizeMode = modes[resizeModeIdx]
    }

    private fun cycleFloatingWindowSize(wrapper: FrameLayout) {
        val lp = wrapper.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.width < 700) {
            lp.width = 860
            lp.height = 540
        } else if (lp.width < 900) {
            lp.width = 480
            lp.height = 300
        } else {
            lp.width = 640
            lp.height = 400
        }
        wrapper.layoutParams = lp
    }

    private fun enableBackgroundAudioMode() {
        isBackgroundAudio = true
        fullContainer.removeAllViews()
        floatingContainer.removeAllViews()
        onExitFullMode()
        Toast.makeText(activity, if (isBn) "ব্যাকগ্রাউন্ড অডিও চালু আছে" else "Playing audio in background", Toast.LENGTH_SHORT).show()
    }

    private fun downloadCurrentVideo() {
        if (!currentVideoUrl.startsWith("http")) return
        try {
            val req = DownloadManager.Request(Uri.parse(currentVideoUrl)).apply {
                setTitle("SmartVideo_${System.currentTimeMillis()}.mp4")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "SmartVideo_${System.currentTimeMillis()}.mp4")
            }
            (activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            Toast.makeText(activity, if (isBn) "ভিডিও ডাউনলোড শুরু হয়েছে" else "Downloading video...", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {}
    }

    private fun startSeekbarUpdater() {
        uiHandler.removeCallbacksAndMessages(null)
        uiHandler.post(object : Runnable {
            override fun run() {
                val p = exoPlayer
                if (p != null) {
                    val dur = p.duration.coerceAtLeast(0L)
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    if (dur > 0) {
                        seekBarOverlay?.progress = ((pos * 1000L) / dur).toInt()
                        tvTimeOverlay?.text = "${formatMs(pos)} / ${formatMs(dur)}"
                    } else {
                        tvTimeOverlay?.text = "${formatMs(pos)} / LIVE"
                    }
                    btnPlayPauseOverlay?.text = if (p.isPlaying) "❚❚" else "▶"
                }
                uiHandler.postDelayed(this, 600)
            }
        })
    }

    private fun formatMs(ms: Long): String {
        val totalSec = ms / 1000
        val m = totalSec / 60
        val s = totalSec % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun isPlayingFullScreen(): Boolean = exoPlayer != null && !isFloatingMode && fullContainer.childCount > 0

    fun minimizeToFloating() {
        if (exoPlayer != null) attachPlayerUi(asFloating = true)
    }

    fun releasePlayer() {
        uiHandler.removeCallbacksAndMessages(null)
        exoPlayer?.release()
        exoPlayer = null
        currentVideoUrl = ""
        fullContainer.removeAllViews()
        floatingContainer.removeAllViews()
        onExitFullMode()
    }
}
