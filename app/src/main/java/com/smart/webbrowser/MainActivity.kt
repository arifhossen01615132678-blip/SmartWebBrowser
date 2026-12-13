package com.smart.webbrowser

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import android.os.*
import android.view.*
import android.webkit.*
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE) }
    private var currentMode = 0 // 0 = WebApp Hub, 1 = Smart Note
    private var isBn = true
    private var lastBackPressTime = 0L
    private val clockHandler = Handler(Looper.getMainLooper())
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var customVideoView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    data class WebAppItem(val name: String, val url: String, val webView: WebView, var isDesktop: Boolean)
    private val activeWebApps = mutableListOf<WebAppItem>()
    private var currentWebAppIndex = -1

    private lateinit var bgWallpaper: ImageView
    private lateinit var themeTintOverlay: View
    private lateinit var webAppSection: FrameLayout
    private lateinit var webAppWebContainer: FrameLayout
    private lateinit var webAppCreatorView: ScrollView
    private lateinit var tvMinimalClock: TextView
    private lateinit var tvMinimalDate: TextView
    private lateinit var btnQuick1111Vpn: TextView
    private lateinit var savedWebAppsGrid: GridLayout
    private lateinit var smartNoteSection: FrameLayout
    private lateinit var smartNoteWebView: WebView
    private lateinit var fullscreenVideoContainer: FrameLayout
    private lateinit var laptopTrackpadBox: LinearLayout
    private lateinit var virtualMousePointer: ImageView
    private lateinit var androidSystemNavBar: LinearLayout
    private lateinit var navCornerOrb: TextView
    private val pickWallpaperLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) saveImageLocally(uri, "pro_wall.jpg")?.let { applyThemeAndWallpaper() }
    }

    private val webFileChooserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uris = if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val d = res.data!!
            if (d.clipData != null) Array(d.clipData!!.itemCount) { i -> d.clipData!!.getItemAt(i).uri }
            else if (d.data != null) arrayOf(d.data!!) else null
        } else null
        fileUploadCallback?.onReceiveValue(uris)
        fileUploadCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        isBn = prefs.getString("lang", "bn") == "bn"
        SmartProFeatures.currentThemeIndex = prefs.getInt("theme_idx", 0)
        SmartProFeatures.appFontStyleIndex = prefs.getInt("app_font_style", 0)
        SmartProFeatures.isAppLockEnabled = prefs.getBoolean("app_lock", false)

        bindViews()
        setupGaplessStatusBarInsets()
        applyThemeAndWallpaper()
        startMinimalEnglishClock()
        setupWebAppLauncher()
        setupHtmlSmartNote()
        setupTrackpadAndMenuNav()
        setupBackHandler()
        requestRuntimeMediaPermissions()

        if (SmartProFeatures.isAppLockEnabled) {
            SmartProFeatures.authenticateAppLock(this, isBn) { switchMode(0) }
        } else switchMode(0)
    }

    private fun bindViews() {
        bgWallpaper = findViewById(R.id.bgWallpaper)
        themeTintOverlay = findViewById(R.id.themeTintOverlay)
        webAppSection = findViewById(R.id.webAppSection)
        webAppWebContainer = findViewById(R.id.webAppWebContainer)
        webAppCreatorView = findViewById(R.id.webAppCreatorView)
        tvMinimalClock = findViewById(R.id.tvMinimalClock)
        tvMinimalDate = findViewById(R.id.tvMinimalDate)
        btnQuick1111Vpn = findViewById(R.id.btnQuick1111Vpn)
        savedWebAppsGrid = findViewById(R.id.savedWebAppsGrid)
        smartNoteSection = findViewById(R.id.smartNoteSection)
        smartNoteWebView = findViewById(R.id.smartNoteWebView)
        fullscreenVideoContainer = findViewById(R.id.fullscreenVideoContainer)
        laptopTrackpadBox = findViewById(R.id.laptopTrackpadBox)
        virtualMousePointer = findViewById(R.id.virtualMousePointer)
        androidSystemNavBar = findViewById(R.id.androidSystemNavBar)
        navCornerOrb = findViewById(R.id.navCornerOrb)
    }

    private fun setupGaplessStatusBarInsets() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        val root = findViewById<FrameLayout>(R.id.rootContainer)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            webAppSection.setPadding(0, sysBars.top, 0, 0)
            smartNoteSection.setPadding(0, sysBars.top, 0, 0)
            androidSystemNavBar.layoutParams.height = (38 * resources.displayMetrics.density).toInt() + sysBars.bottom
            androidSystemNavBar.setPadding(0, 0, 0, sysBars.bottom)
            insets
        }
    }

    private fun startMinimalEnglishClock() {
        val ticker = object : Runnable {
            override fun run() {
                val now = Date()
                tvMinimalClock.text = SimpleDateFormat("hh:mm", Locale.US).format(now)
                tvMinimalDate.text = SimpleDateFormat("EEE, MMMM d", Locale.US).format(now)
                clockHandler.postDelayed(this, 10000)
            }
        }
        clockHandler.post(ticker)
    }
    private fun setupWebAppLauncher() {
        btnQuick1111Vpn.setOnClickListener { SmartVpnHelper.toggle1111VpnInvisible(this, isBn) }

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
        renderSavedWebApps()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createStandaloneWebView(incognito: Boolean, isDesktop: Boolean): WebView {
        return WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = !incognito
                databaseEnabled = !incognito
                useWideViewPort = true
                loadWithOverviewMode = true
                mediaPlaybackRequiresUserGesture = false
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                allowFileAccess = true
                allowContentAccess = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                if (isDesktop) userAgentString = SmartProFeatures.WINDOWS_11_UA
            }
            CookieManager.getInstance().setAcceptCookie(!incognito)
            setDownloadListener { url, _, cd, mime, _ -> SmartDownloadManager.startInAppDownload(this@MainActivity, isBn, url, cd, mime) }

            setOnLongClickListener {
                val res = hitTestResult
                val url = res.extra ?: return@setOnLongClickListener false
                val isImg = res.type == WebView.HitTestResult.IMAGE_TYPE || res.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                SmartProFeatures.showSoulBrowserContextMenu(
                    activity = this@MainActivity, isBn = isBn, targetUrl = url, isImage = isImg,
                    onOpenNewTab = { u, inc -> openWebAppInTab(Uri.parse(u).host ?: "Tab", u, isDesktop, inc) },
                    onPreviewUrl = { u -> openWebAppInTab("Preview", u, isDesktop, true) }
                )
                true
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val req = request?.url?.toString() ?: return false
                    if (req.startsWith("http://") || req.startsWith("https://")) view?.loadUrl(req)
                    return true
                }
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    if (SmartProFeatures.shouldBlockAd(request?.url?.host)) return SmartProFeatures.emptyResponse()
                    return super.shouldInterceptRequest(view, request)
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    SmartProFeatures.injectSmartWebScripts(view, true, isDesktop, "")
                }
            }

            // YouTube ও ওয়েব ভিডিও ফুল-স্ক্রিন সাপোর্ট
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    if (customVideoView != null) { callback?.onCustomViewHidden(); return }
                    customVideoView = view
                    customViewCallback = callback
                    fullscreenVideoContainer.removeAllViews()
                    fullscreenVideoContainer.addView(view)
                    fullscreenVideoContainer.visibility = View.VISIBLE
                    androidSystemNavBar.visibility = View.GONE
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
                }
                override fun onHideCustomView() {
                    fullscreenVideoContainer.visibility = View.GONE
                    fullscreenVideoContainer.removeAllViews()
                    customVideoView = null
                    customViewCallback?.onCustomViewHidden()
                    androidSystemNavBar.visibility = View.VISIBLE
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
                }
                override fun onPermissionRequest(request: PermissionRequest?) {
                    runOnUiThread { request?.grant(request.resources) }
                }
                override fun onShowFileChooser(wv: WebView?, cb: ValueCallback<Array<Uri>>?, params: FileChooserParams?): Boolean {
                    fileUploadCallback?.onReceiveValue(null); fileUploadCallback = cb
                    return try {
                        webFileChooserLauncher.launch(params?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" })
                        true
                    } catch (_: Exception) { fileUploadCallback = null; false }
                }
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
            renderSavedWebApps()
        } else if (idx in activeWebApps.indices) {
            bgWallpaper.visibility = View.GONE; themeTintOverlay.visibility = View.GONE
            webAppCreatorView.visibility = View.GONE; webAppWebContainer.visibility = View.VISIBLE
            webAppWebContainer.removeAllViews(); webAppWebContainer.addView(activeWebApps[idx].webView)
        }
    }

    private fun saveWebAppRecord(name: String, url: String) {
        val arr = JSONArray(prefs.getString("pro_webapps", "[]"))
        for (i in 0 until arr.length()) if (arr.getJSONObject(i).getString("url") == url) return
        arr.put(JSONObject().put("name", name).put("url", url))
        prefs.edit().putString("pro_webapps", arr.toString()).apply()
        SmartCloudBackup.syncSelectedToFirebase(this, isBn, false)
    }

    private fun renderSavedWebApps() {
        savedWebAppsGrid.removeAllViews()
        val arr = JSONArray(prefs.getString("pro_webapps", "[]"))
        val colWidth = (resources.displayMetrics.widthPixels - 72) / 4
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i); val name = obj.getString("name"); val url = obj.getString("url")
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(6, 12, 6, 12)
                layoutParams = GridLayout.LayoutParams().apply { width = colWidth; height = ViewGroup.LayoutParams.WRAP_CONTENT }
                setOnClickListener { openWebAppInTab(name, url, SmartProFeatures.isDesktopMode, false) }
                setOnLongClickListener {
                    val opts = listOf("Open 2nd Account (Clone)", "Open in Desktop Mode", "Remove App")
                    SmartProFeatures.showDarkOptionSheet(this@MainActivity, name, opts, -1) { w ->
                        when (w) {
                            0 -> openWebAppInTab("$name (2)", url, false, true)
                            1 -> openWebAppInTab(name, url, true, false)
                            2 -> { arr.remove(i); prefs.edit().putString("pro_webapps", arr.toString()).apply(); renderSavedWebApps() }
                        }
                    }
                    true
                }
            }
            val iconFrame = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(108, 108); background = SmartProFeatures.makeMinimalCard("#1B202C", 18f); setPadding(18, 18, 18, 18) }
            val img = ImageView(this).apply { layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
            loadHighResFavicon(url, img); iconFrame.addView(img); cell.addView(iconFrame)
            cell.addView(TextView(this).apply { text = name; setTextColor(Color.WHITE); textSize = 11.5f; gravity = Gravity.CENTER; maxLines = 1; setPadding(0, 6, 0, 0) })
            savedWebAppsGrid.addView(cell)
        }
    }

    fun showDualWallpaperPicker() {
        val opts = listOf(
            if (isBn) "🖼 ফোন গ্যালারি থেকে ছবি (Local Gallery)" else "🖼 Pick from Local Gallery",
            if (isBn) "🌌 অনলাইন HD ওয়ালপেপার (Online Presets)" else "🌌 Online HD Dark Wallpapers",
            if (isBn) "🔗 অনলাইন ছবির লিংক দিন (Custom Image URL)" else "🔗 Paste Online Image URL",
            if (isBn) "✕ ওয়ালপেপার মুছে ফেলুন" else "✕ Remove Wallpaper"
        )
        SmartProFeatures.showDarkOptionSheet(this, if (isBn) "ওয়ালপেপার সেট করুন" else "Set Wallpaper", opts, -1) { w ->
            when (w) {
                0 -> pickWallpaperLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                1 -> {
                    val presets = listOf(
                        Pair("Midnight Mountains", "https://unsplash.com"),
                        Pair("Deep Space Nebula", "https://unsplash.com"),
                        Pair("Minimal Dark Waves", "https://unsplash.com"),
                        Pair("Cyber Neon City", "https://unsplash.com")
                    )
                    SmartProFeatures.showDarkOptionSheet(this, "Online Wallpapers", presets.map { it.first }, -1) { pIdx ->
                        downloadOnlineWallpaper(presets[pIdx].second)
                    }
                }
                2 -> {
                    val et = EditText(this).apply { hint = "https://...jpg" }
                    AlertDialog.Builder(this).setTitle("Online Image URL").setView(et).setPositiveButton("Set") { _, _ ->
                        val u = et.text.toString().trim(); if (u.startsWith("http")) downloadOnlineWallpaper(u)
                    }.show()
                }
                3 -> { File(filesDir, "pro_wall.jpg").delete(); applyThemeAndWallpaper() }
            }
        }
    }

    private fun downloadOnlineWallpaper(imgUrl: String) {
        Toast.makeText(this, if (isBn) "ওয়ালপেপার ডাউনলোড হচ্ছে..." else "Downloading wallpaper...", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val f = File(filesDir, "pro_wall.jpg")
                URL(imgUrl).openStream().use { input -> FileOutputStream(f).use { output -> input.copyTo(output) } }
                runOnUiThread { applyThemeAndWallpaper() }
            } catch (_: Exception) {
                runOnUiThread { Toast.makeText(this, "Download failed", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }
    @SuppressLint("ClickableViewAccessibility")
    private fun setupTrackpadAndMenuNav() {
        SmartTrackpadOverlay.attachToBox(
            activity = this, isBn = isBn, rootContainer = findViewById(R.id.rootContainer),
            trackpadBox = laptopTrackpadBox, pointerView = virtualMousePointer,
            getActiveWebView = { if (currentMode == 1) smartNoteWebView else activeWebApps.getOrNull(currentWebAppIndex)?.webView },
            onDispatchClick = { cx, cy, isRight -> dispatchCursorClick(cx, cy, isRight) }
        )

        val btnMenu = findViewById<TextView>(R.id.sysBtnMenu)
        val btnHome = findViewById<TextView>(R.id.sysBtnHome)
        val btnNote = findViewById<TextView>(R.id.sysBtnNote)
        val btnHide = findViewById<TextView>(R.id.sysBtnHideNav)

        btnMenu.setOnClickListener { showMasterAppMenu() }
        btnHome.setOnClickListener {
            if (currentMode == 0 && currentWebAppIndex != -1) selectWebAppTab(-1)
            else switchMode(0)
        }
        btnNote.setOnClickListener { switchMode(if (currentMode == 1) 0 else 1) }

        btnHide.setOnClickListener {
            androidSystemNavBar.visibility = View.GONE
            navCornerOrb.visibility = View.VISIBLE
        }
        navCornerOrb.setOnClickListener {
            androidSystemNavBar.visibility = View.VISIBLE
            navCornerOrb.visibility = View.GONE
        }
    }

    private fun showMasterAppMenu() {
        val activeApp = activeWebApps.getOrNull(currentWebAppIndex)
        val opts = mutableListOf(
            if (laptopTrackpadBox.visibility == View.VISIBLE) "🖱 Hide Cursor Trackpad" else "🖱 Show Cursor Trackpad + Auto-Paster",
            "⚡ Set 50-Line Auto-Paste Queue",
            "🛡 Toggle 1.1.1.1 WARP VPN (Invisible)",
            if (currentMode == 1) "❖ Switch to WebApp Hub" else "✎ Switch to Smart Note Pro",
            "🖼 Wallpaper (Online & Local Gallery)",
            "☁️ Selective Cloud Backup (Firebase)",
            "⚙ App Settings (Theme, Font, Lock)"
        )
        if (currentMode == 0 && activeApp != null) {
            opts.add(1, if (activeApp.isDesktop) "📱 Switch WebApp to Mobile View" else "🖥 Switch WebApp to Desktop View")
            opts.add(2, "↻ Reload Current WebApp")
            opts.add(3, "✕ Close Current WebApp (${activeApp.name})")
        }

        SmartProFeatures.showDarkOptionSheet(this, if (isBn) "স্মার্ট অ্যাপ মেনু" else "Smart App Menu", opts, -1) { w ->
            val label = opts[w]
            when {
                label.contains("Trackpad") -> {
                    val show = laptopTrackpadBox.visibility != View.VISIBLE
                    laptopTrackpadBox.visibility = if (show) View.VISIBLE else View.GONE
                    virtualMousePointer.visibility = if (show) View.VISIBLE else View.GONE
                    if (show) {
                        virtualMousePointer.x = (resources.displayMetrics.widthPixels / 2f)
                        virtualMousePointer.y = (resources.displayMetrics.heightPixels / 3f)
                    }
                }
                label.contains("Auto-Paste Queue") -> SmartTrackpadOverlay.showPasteQueueSetupDialog(this, isBn)
                label.contains("1.1.1.1") -> SmartVpnHelper.toggle1111VpnInvisible(this, isBn)
                label.contains("Switch to") -> switchMode(if (currentMode == 1) 0 else 1)
                label.contains("Desktop View") || label.contains("Mobile View") -> {
                    activeApp?.let {
                        it.isDesktop = !it.isDesktop
                        it.webView.settings.userAgentString = if (it.isDesktop) SmartProFeatures.WINDOWS_11_UA else null
                        it.webView.reload()
                    }
                }
                label.contains("Reload") -> activeApp?.webView?.reload()
                label.contains("Close Current") -> {
                    activeApp?.webView?.destroy()
                    if (currentWebAppIndex in activeWebApps.indices) activeWebApps.removeAt(currentWebAppIndex)
                    selectWebAppTab(activeWebApps.size - 1)
                }
                label.contains("Wallpaper") -> showDualWallpaperPicker()
                label.contains("Cloud Backup") -> SmartCloudBackup.showCloudBackupSheet(this, isBn) { applyThemeAndWallpaper(); renderSavedWebApps() }
                label.contains("App Settings") -> SmartProFeatures.showGlobalHomeSettings(this, isBn, { showDualWallpaperPicker() }) { applyThemeAndWallpaper(); renderSavedWebApps() }
            }
        }
    }

    private fun dispatchCursorClick(cx: Float, cy: Float, isRightClick: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (cy > androidSystemNavBar.top && androidSystemNavBar.visibility == View.VISIBLE) {
            val rx = cx - androidSystemNavBar.left; val ry = cy - androidSystemNavBar.top
            androidSystemNavBar.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, rx, ry, 0))
            androidSystemNavBar.dispatchTouchEvent(MotionEvent.obtain(now, now + 30, MotionEvent.ACTION_UP, rx, ry, 0))
            return
        }
        val targetView: View = if (currentMode == 1) smartNoteWebView
        else if (currentWebAppIndex in activeWebApps.indices) activeWebApps[currentWebAppIndex].webView
        else webAppCreatorView

        val rx = cx - targetView.left; val ry = cy - targetView.top
        targetView.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, rx, ry, 0))
        val delay = if (isRightClick) 650L else 35L
        clockHandler.postDelayed({
            targetView.dispatchTouchEvent(MotionEvent.obtain(now, now + delay, MotionEvent.ACTION_UP, rx, ry, 0))
        }, delay)
    }
    private fun switchMode(mode: Int) {
        currentMode = mode
        webAppSection.visibility = if (mode == 0) View.VISIBLE else View.GONE
        smartNoteSection.visibility = if (mode == 1) View.VISIBLE else View.GONE
        val showWall = (mode == 0 && currentWebAppIndex == -1)
        bgWallpaper.visibility = if (showWall) View.VISIBLE else View.GONE
        themeTintOverlay.visibility = if (showWall) View.VISIBLE else View.GONE
    }

    inner class AndroidNoteBridge {
        @JavascriptInterface
        fun onTextCopied(txt: String) {
            runOnUiThread {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("SmartNote", txt))
            }
        }
        @JavascriptInterface
        fun getClipboardText(): String = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString() ?: ""
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupHtmlSmartNote() {
        smartNoteWebView.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; databaseEnabled = true; allowFileAccess = true }
        smartNoteWebView.addJavascriptInterface(AndroidNoteBridge(), "AndroidNoteBridge")
        smartNoteWebView.loadUrl("file:///android_asset/smart_note.html")
    }

    fun toggleGlobalLanguageFromSettings() { isBn = !isBn; prefs.edit().putString("lang", if (isBn) "bn" else "en").apply() }
    fun saveAppLockState(enabled: Boolean) { prefs.edit().putBoolean("app_lock", enabled).apply() }
    fun saveHomeModeState(useGoogle: Boolean) { prefs.edit().putBoolean("google_home", useGoogle).apply() }
    fun saveFontStyleState(idx: Int) { prefs.edit().putInt("app_font_style", idx).apply() }

    private fun applyThemeAndWallpaper() {
        val (_, bgHex, _) = SmartProFeatures.themes[SmartProFeatures.currentThemeIndex]
        findViewById<FrameLayout>(R.id.rootContainer).setBackgroundColor(Color.parseColor(bgHex))
        val wallFile = File(filesDir, "pro_wall.jpg")
        if (wallFile.exists()) {
            bgWallpaper.setImageBitmap(BitmapFactory.decodeFile(wallFile.absolutePath))
            themeTintOverlay.setBackgroundColor(Color.parseColor("#330D0F14"))
        } else {
            bgWallpaper.setImageDrawable(null)
            themeTintOverlay.setBackgroundColor(Color.TRANSPARENT)
        }
        prefs.edit().putInt("theme_idx", SmartProFeatures.currentThemeIndex).apply()
    }

    fun loadHighResFavicon(siteUrl: String, imageView: ImageView) {
        val lower = siteUrl.lowercase()
        val (bgHex, letter) = when {
            lower.contains("messenger") -> Pair("#00B2FF", "M")
            lower.contains("facebook") -> Pair("#1877F2", "f")
            lower.contains("youtube") -> Pair("#FF0000", "▶")
            lower.contains("whatsapp") -> Pair("#25D366", "W")
            lower.contains("telegram") -> Pair("#26A5E4", "✈")
            lower.contains("instagram") -> Pair("#E4405F", "◎")
            lower.contains("chatgpt") -> Pair("#10A37F", "✦")
            lower.contains("google") -> Pair("#4285F4", "G")
            else -> Pair("#2563EB", (Uri.parse(siteUrl).host ?: siteUrl).removePrefix("www.").take(1).uppercase())
        }
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(bgHex) }
        canvas.drawRoundRect(0f, 0f, 120f, 120f, 32f, 32f, paint)
        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 54f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
        canvas.drawText(letter, 60f, 76f, txtPaint)
        imageView.setImageBitmap(bmp)
    }

    private fun saveImageLocally(uri: Uri, name: String): File? = try {
        val f = File(filesDir, name); contentResolver.openInputStream(uri)?.use { i -> FileOutputStream(f).use { o -> i.copyTo(o) } }; f
    } catch (_: Exception) { null }

    private fun requestRuntimeMediaPermissions() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        } else {
            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        if (perms.any { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }) {
            ActivityCompat.requestPermissions(this, perms, 101)
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customVideoView != null) { (activeWebApps.getOrNull(currentWebAppIndex)?.webView?.webChromeClient)?.onHideCustomView(); return }
                if (currentMode == 1) {
                    if (smartNoteWebView.canGoBack()) smartNoteWebView.goBack() else switchMode(0)
                } else {
                    val wv = activeWebApps.getOrNull(currentWebAppIndex)?.webView
                    if (wv != null && wv.canGoBack()) wv.goBack()
                    else if (currentWebAppIndex != -1) selectWebAppTab(-1)
                    else {
                        val now = System.currentTimeMillis()
                        if (now - lastBackPressTime < 2000) finishAffinity()
                        else { lastBackPressTime = now; Toast.makeText(this@MainActivity, if (isBn) "অ্যাপ বন্ধ করতে আবার ব্যাক চাপুন" else "Press back again to exit", Toast.LENGTH_SHORT).show() }
                    }
                }
            }
        })
    }

    override fun onPause() { super.onPause(); CookieManager.getInstance().flush() }
    override fun onDestroy() { clockHandler.removeCallbacksAndMessages(null); super.onDestroy() }
}
