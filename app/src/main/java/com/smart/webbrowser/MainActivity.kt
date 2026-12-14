package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.*
import android.content.pm.ActivityInfo
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.*
import android.text.Editable
import android.text.TextWatcher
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
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null

    private val pickWallpaperLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            contentResolver.openInputStream(uri)?.use { i -> FileOutputStream(File(filesDir, "pro_wall.jpg")).use { o -> i.copyTo(o) } }
            applyThemeAndWallpaper()
        }
    }

    private val webFileChooserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uris = if (res.resultCode == RESULT_OK && res.data != null) {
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
            val padLp = laptopTrackpadBox.layoutParams as FrameLayout.LayoutParams
            padLp.bottomMargin = maxOf((48 * d).toInt(), ime.bottom + (8 * d).toInt())
            laptopTrackpadBox.layoutParams = padLp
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
    @SuppressLint("ClickableViewAccessibility")
    private fun setupWebAppLauncher() {
        btnQuick1111Vpn.setOnClickListener {
            SmartVpnHelper.toggle1111VpnInvisible(this, isBn) { updateVpnStatusLabel() }
        }
        findViewById<TextView>(R.id.btnSavedAppsFolder).setOnClickListener { showFullAppDrawer() }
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
        var swipeStartY = 0f
        webAppCreatorView.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { swipeStartY = ev.rawY; false }
                MotionEvent.ACTION_UP -> {
                    if (swipeStartY - ev.rawY > 180f) { showFullAppDrawer(); true } else false
                }
                else -> false
            }
        }
    }

    private fun saveWebAppRecord(name: String, url: String) {
        val arr = JSONArray(prefs.getString("pro_webapps", "[]"))
        for (i in 0 until arr.length()) if (arr.getJSONObject(i).getString("url") == url) return
        arr.put(JSONObject().put("name", name).put("url", url).put("pinned", false))
        prefs.edit().putString("pro_webapps", arr.toString()).apply()
    }
    private fun showFullAppDrawer() {
        val dlg = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.parseColor("#E6090D16")))
        val d = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#E6090D16"))
            setPadding((16 * d).toInt(), (42 * d).toInt(), (16 * d).toInt(), (24 * d).toInt())
        }
        val hdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val searchBox = EditText(this).apply {
            hint = "Search WebApps..."
            setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#94A3B8"))
            background = SmartProFeatures.makeMinimalCard("#19202E", 14f)
            setPadding((14 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setSingleLine(true)
        }
        val closeBtn = TextView(this).apply {
            text = "Close"; setTextColor(Color.parseColor("#38BDF8")); textSize = 13.5f
            setPadding((14 * d).toInt(), (8 * d).toInt(), (6 * d).toInt(), (8 * d).toInt())
            setOnClickListener { dlg.dismiss() }
        }
        hdr.addView(searchBox); hdr.addView(closeBtn)
        root.addView(hdr)

        val grid = GridLayout(this).apply { columnCount = 4; setPadding(0, (18 * d).toInt(), 0, 0) }
        fun populate(query: String) {
            grid.removeAllViews()
            val raw = JSONArray(prefs.getString("pro_webapps", "[]"))
            val items = MutableList(raw.length()) { i -> raw.getJSONObject(i) }
            items.sortByDescending { it.optBoolean("pinned", false) }
            val q = query.trim().lowercase()
            val cellW = (resources.displayMetrics.widthPixels - (32 * d).toInt()) / 4
            items.filter { q.isEmpty() || it.getString("name").lowercase().contains(q) }.forEach { obj ->
                val name = obj.getString("name"); val url = obj.getString("url"); val pinned = obj.optBoolean("pinned", false)
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    setPadding(6, 12, 6, 14)
                    layoutParams = GridLayout.LayoutParams().apply { width = cellW; height = ViewGroup.LayoutParams.WRAP_CONTENT }
                    setOnClickListener { dlg.dismiss(); openWebAppInTab(name, url, SmartProFeatures.isDesktopMode, false) }
                    setOnLongClickListener {
                        val acts = listOf("Open 2nd Account", "Desktop Mode", if (pinned) "Unpin App" else "Pin App", "Remove App")
                        SmartProFeatures.showDarkOptionSheet(this@MainActivity, name, acts, -1) { a ->
                            when (a) {
                                0 -> { dlg.dismiss(); openWebAppInTab("$name (2)", url, false, true) }
                                1 -> { dlg.dismiss(); openWebAppInTab(name, url, true, false) }
                                2 -> {
                                    obj.put("pinned", !pinned)
                                    val nx = JSONArray(); items.forEach { nx.put(it) }
                                    prefs.edit().putString("pro_webapps", nx.toString()).apply()
                                    populate(searchBox.text.toString())
                                }
                                3 -> {
                                    items.remove(obj)
                                    val nx = JSONArray(); items.forEach { nx.put(it) }
                                    prefs.edit().putString("pro_webapps", nx.toString()).apply()
                                    populate(searchBox.text.toString())
                                }
                            }
                        }
                        true
                    }
                }
                cell.addView(TextView(this).apply {
                    text = name.take(1).uppercase()
                    setTextColor(Color.WHITE); textSize = 18f; gravity = Gravity.CENTER
                    background = SmartProFeatures.makeMinimalCard(if (pinned) "#1E3A8A" else "#1B2230", 16f, if (pinned) "#38BDF8" else null)
                    layoutParams = LinearLayout.LayoutParams((52 * d).toInt(), (52 * d).toInt())
                })
                cell.addView(TextView(this).apply {
                    text = if (pinned) "* $name" else name
                    setTextColor(Color.WHITE); textSize = 11f; gravity = Gravity.CENTER; maxLines = 1
                    setPadding(0, 6, 0, 0)
                })
                grid.addView(cell)
            }
        }
        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { populate(s?.toString() ?: "") }
            override fun afterTextChanged(s: Editable?) {}
        })
        populate("")
        root.addView(ScrollView(this).apply { addView(grid) })
        dlg.setContentView(root); dlg.show()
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
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = !incognito
                databaseEnabled = !incognito
                useWideViewPort = isDesktop
                loadWithOverviewMode = isDesktop
                mediaPlaybackRequiresUserGesture = false
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                allowFileAccess = true
                allowContentAccess = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                if (isDesktop) userAgentString = SmartProFeatures.WINDOWS_11_UA
            }
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(!incognito)
            cm.setAcceptThirdPartyCookies(this, !incognito)
            setDownloadListener { url, _, cd, mime, _ ->
                SmartDownloadManager.startInAppDownload(this@MainActivity, isBn, url, cd, mime)
            }
            setOnLongClickListener {
                val res = hitTestResult
                val target = res.extra ?: return@setOnLongClickListener false
                if (!target.startsWith("http")) return@setOnLongClickListener false
                val isImg = res.type == WebView.HitTestResult.IMAGE_TYPE ||
                    res.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                val opts = mutableListOf("Open in New Tab", "Open 2nd Account", "Copy URL")
                if (isImg) opts.add("Download Image")
                SmartProFeatures.showDarkOptionSheet(this@MainActivity, target.take(40), opts, -1) { w ->
                    when (w) {
                        0 -> openWebAppInTab(Uri.parse(target).host ?: "Tab", target, isDesktop, false)
                        1 -> openWebAppInTab("Clone", target, isDesktop, true)
                        2 -> (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(ClipData.newPlainText("URL", target))
                        3 -> SmartDownloadManager.startInAppDownload(this@MainActivity, isBn, target, "", "image/jpeg")
                    }
                }
                true
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val req = request?.url?.toString() ?: return false
                    if (req.startsWith("http://") || req.startsWith("https://")) view?.loadUrl(req)
                    return true
                }
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? =
                    if (SmartProFeatures.shouldBlockAd(request?.url?.host)) SmartProFeatures.emptyResponse()
                    else super.shouldInterceptRequest(view, request)
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    CookieManager.getInstance().flush()
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    CookieManager.getInstance().flush()
                    SmartProFeatures.injectSmartWebScripts(view, true, isDesktop, "")
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest?) {
                    runOnUiThread { request?.grant(request.resources) }
                }
                override fun onShowFileChooser(
                    wv: WebView?,
                    cb: ValueCallback<Array<Uri>>?,
                    params: FileChooserParams?
                ): Boolean {
                    fileUploadCallback?.onReceiveValue(null)
                    fileUploadCallback = cb
                    return try {
                        val intent = params?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }
                        webFileChooserLauncher.launch(intent)
                        true
                    } catch (_: Exception) {
                        fileUploadCallback = null
                        false
                    }
                }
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
        val root = findViewById<FrameLayout>(R.id.rootContainer)
        SmartTrackpadOverlay.attachToBox(
            activity = this, isBn = isBn, rootContainer = root,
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
        val hdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        hdr.addView(TextView(this).apply {
            text = "Running Apps (${activeWebApps.size})"
            setTextColor(Color.WHITE)
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        hdr.addView(TextView(this).apply {
            text = "Close Unpinned"
            setTextColor(Color.parseColor("#F87171"))
            textSize = 12.5f
            setOnClickListener {
                activeWebApps.filter { !it.pinned }.forEach { it.webView.destroy() }
                activeWebApps.removeAll { !it.pinned }
                selectWebAppTab(activeWebApps.size - 1)
                dlg.dismiss()
            }
        })
        root.addView(hdr)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 18, 0, 8)
        }
        activeWebApps.sortedByDescending { it.pinned }.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = SmartProFeatures.makeMinimalCard("#1B2230", 14f)
                setPadding(12, 12, 12, 12)
                layoutParams = LinearLayout.LayoutParams(300, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = 14
                }
                setOnClickListener {
                    dlg.dismiss()
                    selectWebAppTab(activeWebApps.indexOf(item))
                }
            }
            val thumb = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 240)
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            if (item.webView.width > 0 && item.webView.height > 0) {
                val bmp = Bitmap.createBitmap(item.webView.width, item.webView.height, Bitmap.Config.ARGB_8888)
                item.webView.draw(Canvas(bmp))
                thumb.setImageBitmap(bmp)
            }
            card.addView(thumb)
            val foot = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 8, 0, 0)
            }
            foot.addView(TextView(this).apply {
                text = (if (item.pinned) "[PIN] " else "") + item.name
                setTextColor(Color.WHITE)
                textSize = 12f
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            foot.addView(TextView(this).apply {
                text = "Pin"
                setTextColor(Color.parseColor("#38BDF8"))
                textSize = 11.5f
                setPadding(8, 2, 8, 2)
                setOnClickListener {
                    item.pinned = !item.pinned
                    dlg.dismiss()
                    showLiveRecentsSheet()
                }
            })
            card.addView(foot)
            row.addView(card)
        }
        root.addView(HorizontalScrollView(this).apply { addView(row) })
        dlg.setContentView(root)
        dlg.show()
    }
    private fun showMasterAppMenu() {
        val active = activeWebApps.getOrNull(currentWebAppIndex)
        val root = findViewById<FrameLayout>(R.id.rootContainer)
        val opts = mutableListOf(
            "Toggle Cursor Trackpad",
            "Trackpad Settings",
            "Auto-Paste List",
            "Toggle 1.1.1.1 VPN",
            if (currentMode == 1) "Switch to WebApp Hub" else "Switch to Smart Note",
            "Wallpaper",
            "Cloud Backup",
            "App Settings"
        )
        if (currentMode == 0 && active != null) {
            opts.add(1, if (active.isDesktop) "Switch to Mobile View" else "Switch to Desktop View")
            opts.add(2, "Reload Current WebApp")
            opts.add(3, "Close Current WebApp")
        }
        SmartProFeatures.showDarkOptionSheet(this, "Smart App Menu", opts, -1) { w ->
            when (opts[w]) {
                "Toggle Cursor Trackpad" -> {
                    if (laptopTrackpadBox.visibility == View.VISIBLE) {
                        laptopTrackpadBox.visibility = View.GONE
                        virtualMousePointer.visibility = View.GONE
                    } else {
                        SmartTrackpadOverlay.showActivePadMode(root, laptopTrackpadBox, virtualMousePointer)
                    }
                }
                "Trackpad Settings" -> SmartTrackpadOverlay.openTrackpadSettingsSheet(
                    this, root, laptopTrackpadBox, virtualMousePointer
                ) {
                    if (currentMode == 1) smartNoteWebView
                    else activeWebApps.getOrNull(currentWebAppIndex)?.webView
                }
                "Switch to Desktop View", "Switch to Mobile View" -> active?.let {
                    it.isDesktop = !it.isDesktop
                    it.webView.settings.userAgentString = if (it.isDesktop) SmartProFeatures.WINDOWS_11_UA else null
                    it.webView.settings.useWideViewPort = it.isDesktop
                    it.webView.settings.loadWithOverviewMode = it.isDesktop
                    it.webView.reload()
                }
                "Reload Current WebApp" -> active?.webView?.reload()
                "Close Current WebApp" -> {
                    active?.webView?.destroy()
                    if (currentWebAppIndex in activeWebApps.indices) activeWebApps.removeAt(currentWebAppIndex)
                    selectWebAppTab(activeWebApps.size - 1)
                }
                "Auto-Paste List" -> SmartTrackpadOverlay.showPasteQueueSetupDialog(this, isBn)
                "Toggle 1.1.1.1 VPN" -> SmartVpnHelper.toggle1111VpnInvisible(this, isBn) { updateVpnStatusLabel() }
                "Switch to WebApp Hub", "Switch to Smart Note" -> switchMode(if (currentMode == 1) 0 else 1)
                "Wallpaper" -> pickWallpaperLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                "Cloud Backup" -> SmartCloudBackup.showCloudBackupSheet(this, isBn) { applyThemeAndWallpaper() }
                "App Settings" -> SmartProFeatures.showGlobalHomeSettings(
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
        val rx = cx - loc[0] + (SmartTrackpadOverlay.clickAreaRadiusPx * 0.25f)
        val ry = cy - loc[1] + (SmartTrackpadOverlay.clickAreaRadiusPx * 0.25f)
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

    inner class AndroidNoteBridge {
        @JavascriptInterface
        fun onTextCopied(txt: String) {
            runOnUiThread {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("SmartNote", txt))
            }
        }

        @JavascriptInterface
        fun getClipboardText(): String =
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .primaryClip?.getItemAt(0)?.text?.toString() ?: ""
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
        smartNoteWebView.addJavascriptInterface(AndroidNoteBridge(), "AndroidNoteBridge")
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

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }
}
