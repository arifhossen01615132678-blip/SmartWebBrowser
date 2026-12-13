package com.smart.webbrowser

import android.annotation.SuppressLint
import android.content.*
import android.content.pm.ActivityInfo
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.*
import android.view.*
import android.webkit.*
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.PathParser
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {
    private val prefs by lazy { getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE) }
    private var currentMode = 0
    private var isBn = false
    private var lastBackPressTime = 0L
    private val clockHandler = Handler(Looper.getMainLooper())
    private var customVideoView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    data class WebAppItem(val name: String, val url: String, val webView: WebView, var isDesktop: Boolean, var pinned: Boolean = false)
    private val activeWebApps = mutableListOf<WebAppItem>()
    private var currentWebAppIndex = -1
    private lateinit var bgWallpaper: ImageView
    private lateinit var themeTintOverlay: View
    private lateinit var webAppSection: FrameLayout
    private lateinit var webAppWebContainer: FrameLayout
    private lateinit var webAppCreatorView: LinearLayout
    private lateinit var tvMinimalClock: TextView
    private lateinit var tvMinimalDate: TextView
    private lateinit var btnQuick1111Vpn: TextView
    private lateinit var smartNoteSection: FrameLayout
    private lateinit var smartNoteWebView: WebView
    private lateinit var fullscreenVideoContainer: FrameLayout
    private lateinit var laptopTrackpadBox: LinearLayout
    private lateinit var virtualMousePointer: ImageView
    private lateinit var androidSystemNavBar: LinearLayout
    private lateinit var navCornerOrb: TextView
    private lateinit var splashOverlayView: LinearLayout
    private var selectionBar: LinearLayout? = null

    private val pickWallpaperLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            contentResolver.openInputStream(uri)?.use { i -> FileOutputStream(File(filesDir, "pro_wall.jpg")).use { o -> i.copyTo(o) } }
            applyThemeAndWallpaper()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        isBn = prefs.getString("lang", "en") == "bn"
        SmartProFeatures.currentThemeIndex = prefs.getInt("theme_idx", 0)
        bgWallpaper = findViewById(R.id.bgWallpaper)
        themeTintOverlay = findViewById(R.id.themeTintOverlay)
        webAppSection = findViewById(R.id.webAppSection)
        webAppWebContainer = findViewById(R.id.webAppWebContainer)
        webAppCreatorView = findViewById(R.id.webAppCreatorView)
        tvMinimalClock = findViewById(R.id.tvMinimalClock)
        tvMinimalDate = findViewById(R.id.tvMinimalDate)
        btnQuick1111Vpn = findViewById(R.id.btnQuick1111Vpn)
        smartNoteSection = findViewById(R.id.smartNoteSection)
        smartNoteWebView = findViewById(R.id.smartNoteWebView)
        fullscreenVideoContainer = findViewById(R.id.fullscreenVideoContainer)
        laptopTrackpadBox = findViewById(R.id.laptopTrackpadBox)
        virtualMousePointer = findViewById(R.id.virtualMousePointer)
        androidSystemNavBar = findViewById(R.id.androidSystemNavBar)
        navCornerOrb = findViewById(R.id.navCornerOrb)
        splashOverlayView = findViewById(R.id.splashOverlayView)

        setupInsetsAndIme()
        applyThemeAndWallpaper()
        startMinimalClock()
        setupWebAppLauncher()
        setupHtmlSmartNote()
        setupVectorNavAndTrackpad()
        setupBackHandler()
        updateVpnStatusLabel()

        clockHandler.postDelayed({
            splashOverlayView.animate().alpha(0f).setDuration(300).withEndAction {
                splashOverlayView.visibility = View.GONE
                SmartProFeatures.requireSpecialCodeOnLaunch(this, isBn) { switchMode(0) }
            }.start()
        }, 2000)
    }
    private fun updateVpnStatusLabel() {
        val active = SmartVpnHelper.isVpnActive(this)
        btnQuick1111Vpn.text = if (active) "1.1.1.1 ON" else "1.1.1.1 OFF"
        btnQuick1111Vpn.setTextColor(Color.parseColor(if (active) "#10B981" else "#94A3B8"))
    }

    private fun setupInsetsAndIme() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        val root = findViewById<FrameLayout>(R.id.rootContainer)
        val d = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            webAppSection.setPadding(0, sys.top, 0, 0)
            smartNoteSection.setPadding(0, sys.top, 0, 0)
            val bottomPad = maxOf((52 * d).toInt(), ime.bottom + (10 * d).toInt())
            webAppCreatorView.setPadding((16 * d).toInt(), 0, (16 * d).toInt(), bottomPad)
            androidSystemNavBar.layoutParams.height = (40 * d).toInt() + sys.bottom
            androidSystemNavBar.setPadding(0, 0, 0, sys.bottom)
            insets
        }
    }

    private fun startMinimalClock() {
        val tick = object : Runnable {
            override fun run() {
                val now = Date()
                tvMinimalClock.text = SimpleDateFormat("hh:mm", Locale.US).format(now)
                tvMinimalDate.text = SimpleDateFormat("EEE, MMMM d", Locale.US).format(now)
                updateVpnStatusLabel()
                clockHandler.postDelayed(this, 4000)
            }
        }
        clockHandler.post(tick)
    }
    private fun setupWebAppLauncher() {
        btnQuick1111Vpn.setOnClickListener {
            SmartVpnHelper.toggle1111VpnInvisible(this, isBn) { updateVpnStatusLabel() }
        }
        findViewById<TextView>(R.id.btnSavedAppsFolder).setOnClickListener { showSavedAppsFolderSheet() }
        findViewById<Button>(R.id.btnLaunchWebApp).setOnClickListener {
            var url = findViewById<EditText>(R.id.etWebAppUrl).text.toString().trim()
            if (url.isEmpty()) return@setOnClickListener
            if (!url.startsWith("http")) url = "https://$url"
            val name = findViewById<EditText>(R.id.etWebAppName).text.toString().trim().ifEmpty { Uri.parse(url).host ?: "WebApp" }
            saveWebAppRecord(name, url)
            findViewById<EditText>(R.id.etWebAppName).setText("")
            findViewById<EditText>(R.id.etWebAppUrl).setText("")
            openWebAppInTab(name, url, SmartProFeatures.isDesktopMode, false)
        }
    }

    private fun saveWebAppRecord(name: String, url: String) {
        val arr = JSONArray(prefs.getString("pro_webapps", "[]"))
        for (i in 0 until arr.length()) if (arr.getJSONObject(i).getString("url") == url) return
        arr.put(JSONObject().put("name", name).put("url", url).put("pinned", false))
        prefs.edit().putString("pro_webapps", arr.toString()).apply()
    }

    private fun showSavedAppsFolderSheet() {
        val raw = JSONArray(prefs.getString("pro_webapps", "[]"))
        val items = MutableList(raw.length()) { i -> raw.getJSONObject(i) }
        items.sortByDescending { it.optBoolean("pinned", false) }
        val labels = items.map { (if (it.optBoolean("pinned", false)) "[PIN] " else "") + it.getString("name") }
        if (labels.isEmpty()) { Toast.makeText(this, "No saved apps yet", Toast.LENGTH_SHORT).show(); return }
        SmartProFeatures.showDarkOptionSheet(this, "Saved Apps", labels, -1) { idx ->
            val obj = items[idx]
            val n = obj.getString("name"); val u = obj.getString("url"); val p = obj.optBoolean("pinned", false)
            val actions = listOf("Open App", "Open 2nd Account", if (p) "Unpin App" else "Pin App", "Remove App")
            SmartProFeatures.showDarkOptionSheet(this, n, actions, -1) { a ->
                when (a) {
                    0 -> openWebAppInTab(n, u, SmartProFeatures.isDesktopMode, false)
                    1 -> openWebAppInTab("$n (2)", u, false, true)
                    2 -> { obj.put("pinned", !p); val nx = JSONArray(); items.forEach { nx.put(it) }; prefs.edit().putString("pro_webapps", nx.toString()).apply() }
                    3 -> { items.removeAt(idx); val nx = JSONArray(); items.forEach { nx.put(it) }; prefs.edit().putString("pro_webapps", nx.toString()).apply() }
                }
            }
        }
    }
    @SuppressLint("SetJavaScriptEnabled")
    private fun createStandaloneWebView(incognito: Boolean, isDesktop: Boolean): WebView =
        object : WebView(this) {
            override fun onWindowVisibilityChanged(visibility: Int) {
                if (visibility != View.GONE && visibility != View.INVISIBLE) {
                    super.onWindowVisibilityChanged(visibility)
                }
            }
        }.apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.apply {
                javaScriptEnabled = true; domStorageEnabled = !incognito; databaseEnabled = !incognito
                useWideViewPort = true; loadWithOverviewMode = true; mediaPlaybackRequiresUserGesture = false
                setSupportZoom(true); builtInZoomControls = true; displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                if (isDesktop) userAgentString = SmartProFeatures.WINDOWS_11_UA
            }
            setDownloadListener { url, _, cd, mime, _ -> SmartDownloadManager.startInAppDownload(this@MainActivity, isBn, url, cd, mime) }
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? =
                    if (SmartProFeatures.shouldBlockAd(request?.url?.host)) SmartProFeatures.emptyResponse() else super.shouldInterceptRequest(view, request)
                override fun onPageFinished(view: WebView?, url: String?) = SmartProFeatures.injectSmartWebScripts(view, true, isDesktop, "")
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    if (customVideoView != null) { callback?.onCustomViewHidden(); return }
                    customVideoView = view; customViewCallback = callback
                    fullscreenVideoContainer.removeAllViews(); fullscreenVideoContainer.addView(view)
                    fullscreenVideoContainer.visibility = View.VISIBLE; androidSystemNavBar.visibility = View.GONE
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
                }
                override fun onHideCustomView() {
                    fullscreenVideoContainer.visibility = View.GONE; fullscreenVideoContainer.removeAllViews()
                    customVideoView = null; customViewCallback?.onCustomViewHidden()
                    androidSystemNavBar.visibility = View.VISIBLE
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    private fun openWebAppInTab(name: String, url: String, isDesktop: Boolean, isClone: Boolean) {
        val exist = activeWebApps.indexOfFirst { it.name == name && it.url == url && !isClone }
        if (exist != -1) { selectWebAppTab(exist); return }
        val wv = createStandaloneWebView(isClone, isDesktop)
        wv.loadUrl(url)
        activeWebApps.add(WebAppItem(name, url, wv, isDesktop))
        selectWebAppTab(activeWebApps.size - 1)
    }

    private fun selectWebAppTab(idx: Int) {
        currentWebAppIndex = idx
        switchMode(0)
        if (idx == -1) {
            bgWallpaper.visibility = View.VISIBLE; themeTintOverlay.visibility = View.VISIBLE
            webAppCreatorView.visibility = View.VISIBLE; webAppWebContainer.visibility = View.GONE
        } else if (idx in activeWebApps.indices) {
            bgWallpaper.visibility = View.GONE; themeTintOverlay.visibility = View.GONE
            webAppCreatorView.visibility = View.GONE; webAppWebContainer.visibility = View.VISIBLE
            webAppWebContainer.removeAllViews(); webAppWebContainer.addView(activeWebApps[idx].webView)
        }
    }

    private fun setVectorIcon(img: ImageView, path: String, hex: String = "#F8FAFC") {
        val bmp = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawCircle(36f, 36f, 30f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#660F172A") })
        c.translate(15f, 15f); c.scale(1.75f, 1.75f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(hex) }
        try { c.drawPath(PathParser.createPathFromPathData(path), p) } catch (_: Exception) {}
        img.setImageDrawable(BitmapDrawable(resources, bmp))
    }

    private fun setupVectorNavAndTrackpad() {
        SmartTrackpadOverlay.attachToBox(
            activity = this, isBn = isBn, rootContainer = findViewById(R.id.rootContainer),
            trackpadBox = laptopTrackpadBox, pointerView = virtualMousePointer,
            getActiveWebView = { if (currentMode == 1) smartNoteWebView else activeWebApps.getOrNull(currentWebAppIndex)?.webView },
            onDispatchClick = { cx, cy, isRight -> dispatchCursorClick(cx, cy, isRight) }
        )
        val bMenu = findViewById<ImageView>(R.id.sysBtnMenu)
        val bHome = findViewById<ImageView>(R.id.sysBtnHome)
        val bRec = findViewById<ImageView>(R.id.sysBtnRecents)
        val bNote = findViewById<ImageView>(R.id.sysBtnNote)
        val bHide = findViewById<ImageView>(R.id.sysBtnHideNav)
        setVectorIcon(bMenu, "M3,6h18v2H3V6zm0,5h18v2H3v-2zm0,5h18v2H3v-2z")
        setVectorIcon(bHome, "M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z")
        setVectorIcon(bRec, "M4,4h16v16H4V4zm2,2v12h12V6H6z")
        setVectorIcon(bNote, "M3,17.25V21h3.75L17.81,9.94l-3.75,-3.75L3,17.25zM20.71,7.04c0.39,-0.39 0.39,-1.02 0,-1.41l-2.34,-2.34c-0.39,-0.39 -1.02,-0.39 -1.41,0l-1.83,1.83 3.75,3.75 1.83,-1.83z")
        setVectorIcon(bHide, "M7.41,8.59L12,13.17l4.59,-4.58L18,10l-6,6 -6,-6 1.41,-1.41z", "#CBD5E1")
        bMenu.setOnClickListener { showMasterAppMenu() }
        bHome.setOnClickListener { if (currentMode == 0 && currentWebAppIndex != -1) selectWebAppTab(-1) else switchMode(0) }
        bRec.setOnClickListener { showLiveRecentsSheet() }
        bNote.setOnClickListener { switchMode(if (currentMode == 1) 0 else 1) }
        bHide.setOnClickListener { androidSystemNavBar.visibility = View.GONE; navCornerOrb.visibility = View.VISIBLE }
        navCornerOrb.setOnClickListener { androidSystemNavBar.visibility = View.VISIBLE; navCornerOrb.visibility = View.GONE }
    }
    private fun showLiveRecentsSheet() {
        val dlg = BottomSheetDialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111622"))
            setPadding(24, 24, 24, 30)
        }
        val hdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        hdr.addView(TextView(this).apply {
            text = "Running Apps (${activeWebApps.size})"
            setTextColor(Color.WHITE); textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        hdr.addView(TextView(this).apply {
            text = "Close Unpinned"; setTextColor(Color.parseColor("#F87171")); textSize = 12.5f
            setOnClickListener {
                activeWebApps.filter { !it.pinned }.forEach { it.webView.destroy() }
                activeWebApps.removeAll { !it.pinned }
                selectWebAppTab(activeWebApps.size - 1); dlg.dismiss()
            }
        })
        root.addView(hdr)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 18, 0, 8) }
        activeWebApps.sortedByDescending { it.pinned }.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = SmartProFeatures.makeMinimalCard("#1B2230", 14f)
                setPadding(12, 12, 12, 12)
                layoutParams = LinearLayout.LayoutParams(300, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = 14 }
                setOnClickListener { dlg.dismiss(); selectWebAppTab(activeWebApps.indexOf(item)) }
            }
            val thumb = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 240)
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            if (item.webView.width > 0 && item.webView.height > 0) {
                val bmp = Bitmap.createBitmap(item.webView.width, item.webView.height, Bitmap.Config.ARGB_8888)
                item.webView.draw(Canvas(bmp)); thumb.setImageBitmap(bmp)
            }
            card.addView(thumb)
            val foot = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 8, 0, 0) }
            foot.addView(TextView(this).apply {
                text = (if (item.pinned) "[PIN] " else "") + item.name
                setTextColor(Color.WHITE); textSize = 12f; maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            foot.addView(TextView(this).apply {
                text = "Pin"; setTextColor(Color.parseColor("#38BDF8")); textSize = 11.5f
                setPadding(8, 2, 8, 2)
                setOnClickListener { item.pinned = !item.pinned; dlg.dismiss(); showLiveRecentsSheet() }
            })
            card.addView(foot); row.addView(card)
        }
        root.addView(HorizontalScrollView(this).apply { addView(row) })
        dlg.setContentView(root); dlg.show()
    }
    private fun showMasterAppMenu() {
        val opts = listOf(
            "Toggle Cursor Trackpad",
            "Auto-Paste List",
            "Toggle 1.1.1.1 VPN",
            if (currentMode == 1) "Switch to WebApp Hub" else "Switch to Smart Note",
            "Wallpaper",
            "App Settings"
        )
        SmartProFeatures.showDarkOptionSheet(this, "Smart App Menu", opts, -1) { w ->
            when (w) {
                0 -> {
                    val show = laptopTrackpadBox.visibility != View.VISIBLE
                    laptopTrackpadBox.visibility = if (show) View.VISIBLE else View.GONE
                    virtualMousePointer.visibility = if (show) View.VISIBLE else View.GONE
                }
                1 -> SmartTrackpadOverlay.showPasteQueueSetupDialog(this, isBn)
                2 -> SmartVpnHelper.toggle1111VpnInvisible(this, isBn) { updateVpnStatusLabel() }
                3 -> switchMode(if (currentMode == 1) 0 else 1)
                4 -> pickWallpaperLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                5 -> SmartProFeatures.showGlobalHomeSettings(
                    this, isBn,
                    { pickWallpaperLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    { applyThemeAndWallpaper() }
                )
            }
        }
    }

    private fun hideSelectionBar() {
        selectionBar?.let { (it.parent as? ViewGroup)?.removeView(it) }
        selectionBar = null
    }

    private fun dispatchCursorClick(cx: Float, cy: Float, isRightClick: Boolean) {
        if (!isRightClick) hideSelectionBar()
        val target: View = if (currentMode == 1) smartNoteWebView
        else activeWebApps.getOrNull(currentWebAppIndex)?.webView ?: webAppCreatorView
        val loc = IntArray(2); target.getLocationOnScreen(loc)
        val rx = cx - loc[0]; val ry = cy - loc[1]
        val now = SystemClock.uptimeMillis()
        target.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, rx, ry, 0))
        val delay = if (isRightClick) 650L else 35L
        clockHandler.postDelayed({
            target.dispatchTouchEvent(MotionEvent.obtain(now, now + delay, MotionEvent.ACTION_UP, rx, ry, 0))
        }, delay)
        if (isRightClick && target is WebView) showSelectionActionBar(target)
    }

    private fun showSelectionActionBar(wv: WebView) {
        hideSelectionBar()
        val root = findViewById<FrameLayout>(R.id.rootContainer)
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = SmartProFeatures.makeMinimalCard("#E60F172A", 14f, "#38BDF8")
            setPadding(18, 10, 18, 10)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = 110 }
        }
        bar.addView(TextView(this).apply {
            text = "Copy"; setTextColor(Color.parseColor("#38BDF8")); textSize = 13f; setPadding(14, 6, 14, 6)
            setOnClickListener {
                wv.evaluateJavascript("window.getSelection().toString();") { res ->
                    val txt = res?.trim('"') ?: ""
                    if (txt.isNotEmpty()) {
                        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(ClipData.newPlainText("Sel", txt))
                    }
                }
                hideSelectionBar()
            }
        })
        bar.addView(TextView(this).apply {
            text = "Select All"; setTextColor(Color.WHITE); textSize = 13f; setPadding(14, 6, 14, 6)
            setOnClickListener { wv.evaluateJavascript("document.execCommand('selectAll');", null) }
        })
        bar.addView(TextView(this).apply {
            text = "Clear"; setTextColor(Color.parseColor("#F87171")); textSize = 13f; setPadding(14, 6, 14, 6)
            setOnClickListener {
                wv.evaluateJavascript("window.getSelection().removeAllRanges();", null)
                hideSelectionBar()
            }
        })
        selectionBar = bar
        root.addView(bar)
    }

    private fun switchMode(mode: Int) {
        currentMode = mode
        webAppSection.visibility = if (mode == 0) View.VISIBLE else View.GONE
        smartNoteSection.visibility = if (mode == 1) View.VISIBLE else View.GONE
        val showWall = (mode == 0 && currentWebAppIndex == -1)
        bgWallpaper.visibility = if (showWall) View.VISIBLE else View.GONE
        themeTintOverlay.visibility = if (showWall) View.VISIBLE else View.GONE
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupHtmlSmartNote() {
        smartNoteWebView.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; databaseEnabled = true; allowFileAccess = true
        }
        smartNoteWebView.loadUrl("file:///android_asset/smart_note.html")
    }

    fun toggleGlobalLanguageFromSettings() {
        isBn = !isBn
        prefs.edit().putString("lang", if (isBn) "bn" else "en").apply()
    }

    private fun applyThemeAndWallpaper() {
        val wallFile = File(filesDir, "pro_wall.jpg")
        if (wallFile.exists()) {
            bgWallpaper.setImageBitmap(BitmapFactory.decodeFile(wallFile.absolutePath))
            themeTintOverlay.setBackgroundColor(Color.parseColor("#1A0D0F14"))
        } else {
            bgWallpaper.setImageDrawable(null)
            themeTintOverlay.setBackgroundColor(Color.TRANSPARENT)
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customVideoView != null) {
                    activeWebApps.getOrNull(currentWebAppIndex)?.webView?.webChromeClient?.onHideCustomView()
                    return
                }
                if (currentMode == 1) {
                    if (smartNoteWebView.canGoBack()) smartNoteWebView.goBack() else switchMode(0)
                } else {
                    val wv = activeWebApps.getOrNull(currentWebAppIndex)?.webView
                    if (wv != null && wv.canGoBack()) wv.goBack()
                    else if (currentWebAppIndex != -1) selectWebAppTab(-1)
                    else {
                        val now = System.currentTimeMillis()
                        if (now - lastBackPressTime < 2000) finishAffinity() else lastBackPressTime = now
                    }
                }
            }
        })
    }
}
