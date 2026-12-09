package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.icu.util.IslamicCalendar
import android.net.Uri
import android.os.*
import android.view.*
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE) }

    private var currentMode = 0
    private var isBn = true
    private var lastSmartCopiedText = ""
    private var lastBackPressTime = 0L
    private var barsHidden = false
    private val clockHandler = Handler(Looper.getMainLooper())

    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null

    data class BrowserTab(val webView: WebView, val incognito: Boolean, var isHomeVisible: Boolean = true)
    private val browserTabs = mutableListOf<BrowserTab>()
    private var activeBrowserTab = -1

    data class WebAppItem(val name: String, val url: String, val webView: WebView, var isDesktop: Boolean)
    private val activeWebApps = mutableListOf<WebAppItem>()
    private var currentWebAppIndex = -1

    private lateinit var bgWallpaper: ImageView
    private lateinit var themeTintOverlay: View
    private lateinit var browserTopBar: LinearLayout
    private lateinit var tvEngineBadge: TextView
    private lateinit var etBrowserUrl: EditText
    private lateinit var btnBrowserReload: TextView
    private lateinit var pageProgressBar: ProgressBar
    private lateinit var browserSection: LinearLayout
    private lateinit var browserWebContainer: FrameLayout
    private lateinit var browserHomeView: FrameLayout
    private lateinit var draggableHomeWidget: LinearLayout
    private lateinit var tvBrowserClock: TextView
    private lateinit var tvBrowserDateAll: TextView
    private lateinit var tvHomeEngineBadge: TextView
    private lateinit var etHomeCenterSearch: EditText

    private lateinit var webAppSection: FrameLayout
    private lateinit var webAppTabStrip: LinearLayout
    private lateinit var webAppWebContainer: FrameLayout
    private lateinit var webAppCreatorView: ScrollView
    private lateinit var savedWebAppsGrid: GridLayout
    private lateinit var chipSmartPaste: TextView

    private lateinit var smartNoteSection: FrameLayout
    private lateinit var smartNoteWebView: WebView

    private lateinit var fixedBottomNavBar: LinearLayout
    private lateinit var navBtn1: ImageView
    private lateinit var navBtn2: ImageView
    private lateinit var navBtn3: ImageView
    private lateinit var navBtnCenterAction: TextView
    private lateinit var navBtnWebDesktopToggle: TextView
    private lateinit var navBtn4Switch: ImageView
    private lateinit var navBtn5Tabs: TextView
    private lateinit var navBtn6Menu: ImageView
    private val pickWallpaperLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) saveImageLocally(uri, "pro_wall.jpg")?.let { applyThemeAndWallpaper() }
    }

    private val webFileChooserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uris = if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val d = res.data!!
            if (d.clipData != null) {
                Array(d.clipData!!.itemCount) { i -> d.clipData!!.getItemAt(i).uri }
            } else if (d.data != null) {
                arrayOf(d.data!!)
            } else null
        } else null
        fileUploadCallback?.onReceiveValue(uris)
        fileUploadCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
                window.statusBarColor = Color.parseColor("#121316")
        window.navigationBarColor = Color.parseColor("#121316")
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            val perms = arrayOf(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO)
            if (perms.any { ContextCompat.checkSelfPermission(this, it) != android.content.pm.PackageManager.PERMISSION_GRANTED }) {
                requestPermissions(perms, 102)
            }
        }

        isBn = prefs.getString("lang", "bn") == "bn"
        SmartProFeatures.currentThemeIndex = prefs.getInt("theme_idx", 0)
        SmartProFeatures.currentSearchEngine = prefs.getInt("search_idx", 0)

        bindViews()
        applyThemeAndWallpaper()
        applyGlobalLanguage()
        startLiveClockAndDates()
        setupDraggableHomeWidget()
        setupBrowserControls()
        setupWebAppControls()
        setupHtmlSmartNote()
        setupBottomNavigation()
        setupBackHandler()

        createNewBrowserTab(null, false)
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun bindViews() {
        bgWallpaper = findViewById(R.id.bgWallpaper)
        themeTintOverlay = findViewById(R.id.themeTintOverlay)
        browserTopBar = findViewById(R.id.browserTopBar)
        tvEngineBadge = findViewById(R.id.tvEngineBadge)
        etBrowserUrl = findViewById(R.id.etBrowserUrl)
        btnBrowserReload = findViewById(R.id.btnBrowserReload)
        pageProgressBar = findViewById(R.id.pageProgressBar)
        browserSection = findViewById(R.id.browserSection)
        browserWebContainer = findViewById(R.id.browserWebContainer)
        browserHomeView = findViewById(R.id.browserHomeView)
        draggableHomeWidget = findViewById(R.id.draggableHomeWidget)
        tvBrowserClock = findViewById(R.id.tvBrowserClock)
        tvBrowserDateAll = findViewById(R.id.tvBrowserDateAll)
        tvHomeEngineBadge = findViewById(R.id.tvHomeEngineBadge)
        etHomeCenterSearch = findViewById(R.id.etHomeCenterSearch)

        webAppSection = findViewById(R.id.webAppSection)
        webAppTabStrip = findViewById(R.id.webAppTabStrip)
        webAppWebContainer = findViewById(R.id.webAppWebContainer)
        webAppCreatorView = findViewById(R.id.webAppCreatorView)
        savedWebAppsGrid = findViewById(R.id.savedWebAppsGrid)
        chipSmartPaste = findViewById(R.id.chipSmartPaste)

        smartNoteSection = findViewById(R.id.smartNoteSection)
        smartNoteWebView = findViewById(R.id.smartNoteWebView)

        fixedBottomNavBar = findViewById(R.id.fixedBottomNavBar)
        navBtn1 = findViewById(R.id.navBtn1)
        navBtn2 = findViewById(R.id.navBtn2)
        navBtn3 = findViewById(R.id.navBtn3)
        navBtnCenterAction = findViewById(R.id.navBtnCenterAction)
        navBtnWebDesktopToggle = findViewById(R.id.navBtnWebDesktopToggle)
        navBtn4Switch = findViewById(R.id.navBtn4Switch)
        navBtn5Tabs = findViewById(R.id.navBtn5Tabs)
        navBtn6Menu = findViewById(R.id.navBtn6Menu)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDraggableHomeWidget() {
        val savedY = prefs.getFloat("home_widget_ty", 0f)
        draggableHomeWidget.translationY = savedY
        var dY = 0f
        var startY = 0f
        draggableHomeWidget.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.rawY
                    dY = v.translationY - event.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(event.rawY - startY) > 12f) {
                        val newY = (event.rawY + dY).coerceIn(-520f, 520f)
                        v.translationY = newY
                        true
                    } else false
                }
                MotionEvent.ACTION_UP -> {
                    prefs.edit().putFloat("home_widget_ty", v.translationY).apply()
                    false
                }
                else -> false
            }
        }
    }

    private fun startLiveClockAndDates() {
        val ticker = object : Runnable {
            override fun run() {
                val now = Calendar.getInstance()
                tvBrowserClock.text = SimpleDateFormat("hh:mm a", Locale.US).format(now.time)
                val engDate = SimpleDateFormat("EEEE, d MMM yyyy", Locale.US).format(now.time)
                val bnDate = getBanglaDateString(now)
                val hijriDate = getHijriDateString()
                tvBrowserDateAll.text = "$engDate\n$bnDate  •  $hijriDate"
                clockHandler.postDelayed(this, 10000)
            }
        }
        clockHandler.post(ticker)
    }

    private fun getBanglaDateString(cal: Calendar): String {
        val bnMonths = arrayOf("বৈশাখ", "জ্যৈষ্ঠ", "আষাঢ়", "শ্রাবণ", "ভাদ্র", "আশ্বিন", "কার্তিক", "অগ্রহায়ণ", "পৌষ", "মাঘ", "ফাল্গুন", "চৈত্র")
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val banglaYear = cal.get(Calendar.YEAR) - if (dayOfYear < 104) 594 else 593
        val shifted = if (dayOfYear >= 104) dayOfYear - 104 else dayOfYear + 261
        val monthIdx = (shifted / 30).coerceIn(0, 11)
        val day = (shifted % 30) + 1
        return "$day ${bnMonths[monthIdx]} $banglaYear বঙ্গাব্দ"
    }

    private fun getHijriDateString(): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val ic = IslamicCalendar()
                val hMonths = arrayOf("মুহাররম", "সফর", "রবিউল আউয়াল", "রবিউস সানি", "জমাদিউল আউয়াল", "জমাদিউস সানি", "রজব", "শাবান", "রমজান", "শাওয়াল", "জিলকদ", "জিলহজ")
                val d = ic.get(IslamicCalendar.DAY_OF_MONTH)
                val m = ic.get(IslamicCalendar.MONTH).coerceIn(0, 11)
                val y = ic.get(IslamicCalendar.YEAR)
                "$d ${hMonths[m]} $y হিজরি"
            } else ""
        } catch (_: Exception) { "" }
    }

        fun loadHighResFavicon(siteUrl: String, imageView: ImageView) {
        val host = (Uri.parse(siteUrl).host ?: siteUrl).removePrefix("www.").removePrefix("m.").removePrefix("web.")
        val (bgHex, letter) = when {
            host.contains("facebook") -> Pair("#1877F2", "f")
            host.contains("messenger") -> Pair("#00B2FF", "M")
            host.contains("youtube") -> Pair("#FF0000", "▶")
            host.contains("whatsapp") -> Pair("#25D366", "W")
            host.contains("telegram") -> Pair("#26A5E4", "✈")
            host.contains("tiktok") -> Pair("#111111", "♪")
            host.contains("instagram") -> Pair("#E4405F", "◎")
            host.contains("x.com") || host.contains("twitter") -> Pair("#0F1419", "𝕏")
            host.contains("google") -> Pair("#4285F4", "G")
            else -> Pair("#2563EB", host.take(1).uppercase())
        }
        val bmp = android.graphics.Bitmap.createBitmap(120, 120, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(bgHex) }
        canvas.drawRoundRect(0f, 0f, 120f, 120f, 32f, 32f, paint)
        val txtPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 56f; textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        canvas.drawText(letter, 60f, 78f, txtPaint)
        imageView.setImageBitmap(bmp)

        val iconUrl = "https://google.com"
        thread {
            try {
                val conn = URL(iconUrl).openConnection().apply {
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                    connectTimeout = 5000
                }
                val netBmp = BitmapFactory.decodeStream(conn.getInputStream())
                if (netBmp != null && netBmp.width > 16) imageView.post { imageView.setImageBitmap(netBmp) }
            } catch (_: Exception) {}
        }
    }


    fun toggleGlobalLanguageFromSettings() {
        isBn = !isBn
        applyGlobalLanguage()
    }

    private fun applyThemeAndWallpaper() {
        val (_, bgHex, accentHex) = SmartProFeatures.themes[SmartProFeatures.currentThemeIndex]
        findViewById<FrameLayout>(R.id.rootContainer).setBackgroundColor(Color.parseColor(bgHex))
        fixedBottomNavBar.setBackgroundColor(Color.parseColor(bgHex))
        val wallFile = File(filesDir, "pro_wall.jpg")
        if (wallFile.exists()) {
            bgWallpaper.setImageBitmap(BitmapFactory.decodeFile(wallFile.absolutePath))
            themeTintOverlay.setBackgroundColor(Color.parseColor("#55121316"))
        } else {
            bgWallpaper.setImageDrawable(null)
            themeTintOverlay.setBackgroundColor(Color.TRANSPARENT)
        }
        val badge = SmartProFeatures.searchEngines[SmartProFeatures.currentSearchEngine].second
        tvEngineBadge.text = badge
        tvEngineBadge.setTextColor(Color.parseColor(accentHex))
        tvHomeEngineBadge.text = badge
        tvHomeEngineBadge.setTextColor(Color.parseColor(accentHex))
        prefs.edit().putInt("theme_idx", SmartProFeatures.currentThemeIndex)
            .putInt("search_idx", SmartProFeatures.currentSearchEngine).apply()
    }

    private fun applyGlobalLanguage() {
        prefs.edit().putString("lang", if (isBn) "bn" else "en").apply()
        val sHint = if (isBn) "সার্চ করুন বা ওয়েবসাইট লিংক দিন..." else "Search or type URL..."
        etBrowserUrl.hint = sHint
        etHomeCenterSearch.hint = sHint
        findViewById<EditText>(R.id.etWebAppName).hint = if (isBn) "অ্যাপের নাম (যেমন: ChatGPT)" else "App Name (e.g. ChatGPT)"
        findViewById<EditText>(R.id.etWebAppUrl).hint = if (isBn) "ওয়েবসাইট লিংক পেস্ট করুন..." else "Paste website URL..."
        findViewById<Button>(R.id.btnLaunchWebApp).text = if (isBn) "Standalone WebApp খুলুন" else "Open as Standalone App"
        updateBottomBarForMode()
    }
    private fun switchMode(mode: Int) {
        currentMode = mode
        barsHidden = false
        browserTopBar.translationY = 0f
        fixedBottomNavBar.translationY = 0f
        browserTopBar.visibility = if (mode == 0 && browserTabs.getOrNull(activeBrowserTab)?.isHomeVisible == false) View.VISIBLE else View.GONE
        browserSection.visibility = if (mode == 0) View.VISIBLE else View.GONE
        webAppSection.visibility = if (mode == 1) View.VISIBLE else View.GONE
        smartNoteSection.visibility = if (mode == 2) View.VISIBLE else View.GONE
        fixedBottomNavBar.visibility = View.VISIBLE
        updateBottomBarForMode()
    }

    private fun updateBottomBarForMode() {
        when (currentMode) {
            0 -> {
                navBtn1.visibility = View.VISIBLE
                navBtn2.visibility = View.VISIBLE
                navBtn3.visibility = View.VISIBLE
                navBtnCenterAction.visibility = View.GONE
                navBtnWebDesktopToggle.visibility = View.GONE
                navBtn4Switch.visibility = View.VISIBLE
                navBtn5Tabs.visibility = View.VISIBLE
                navBtn6Menu.visibility = View.VISIBLE
                navBtn5Tabs.text = "[ ${browserTabs.size} ]"
                updateForwardArrowState()
            }
            1 -> {
                navBtn1.visibility = View.VISIBLE
                navBtn2.visibility = View.GONE
                navBtn3.visibility = View.VISIBLE
                navBtnCenterAction.visibility = View.VISIBLE
                navBtnCenterAction.text = if (isBn) "মিনি নোট" else "Mini Note"
                val activeApp = activeWebApps.getOrNull(currentWebAppIndex)
                navBtnWebDesktopToggle.visibility = if (activeApp != null) View.VISIBLE else View.GONE
                                navBtnWebDesktopToggle.text = if (activeApp?.isDesktop == true) "Desktop" else "Mobile"

                navBtn4Switch.visibility = View.VISIBLE
                                navBtn5Tabs.visibility = View.VISIBLE
                navBtn5Tabs.text = "[ ${activeWebApps.size} ]"

                navBtn6Menu.visibility = View.GONE
            }
            2 -> {
                navBtn1.visibility = View.VISIBLE
                navBtn2.visibility = View.GONE
                navBtn3.visibility = View.VISIBLE
                navBtnCenterAction.visibility = View.GONE
                navBtnWebDesktopToggle.visibility = View.GONE
                navBtn4Switch.visibility = View.VISIBLE
                navBtn5Tabs.visibility = View.GONE
                navBtn6Menu.visibility = View.GONE
            }
        }
    }

    private fun updateForwardArrowState() {
        val tab = browserTabs.getOrNull(activeBrowserTab)
        val canGoFwd = tab != null && ((tab.isHomeVisible && !tab.webView.url.isNullOrEmpty() && tab.webView.url != "about:blank") || tab.webView.canGoForward())
        navBtn2.alpha = if (canGoFwd) 1.0f else 0.35f
    }

    private fun openViaBrowserMenu() {
        SmartProFeatures.showViaMinimalMenu(
            activity = this,
            isBn = isBn,
            activeWebView = browserTabs.getOrNull(activeBrowserTab)?.webView,
            onNewTab = { incog -> createNewBrowserTab(null, incog) },
            onShowBookmarks = { showBookmarksSheet() },
            onAddBookmark = { addCurrentPageBookmark() },
            onShowHistory = { showGroupedHistorySheet() },
            onShowDownloads = { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) },
            onPickWallpaper = { pickWallpaperLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onThemeOrLangChanged = { applyThemeAndWallpaper() },
            onSwitchMode = { m -> switchMode(m) },
            onReload = { browserTabs.getOrNull(activeBrowserTab)?.webView?.reload() },
            onExitApp = { finishAffinity() }
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupBottomNavigation() {
        var navDownY = 0f
        fixedBottomNavBar.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { navDownY = ev.rawY; false }
                MotionEvent.ACTION_UP -> {
                    if (navDownY - ev.rawY > 55f && currentMode == 0) {
                        openViaBrowserMenu()
                        true
                    } else false
                }
                else -> false
            }
        }

        navBtn1.setOnClickListener { handleSmartBack() }
        navBtn2.setOnClickListener {
            val tab = browserTabs.getOrNull(activeBrowserTab) ?: return@setOnClickListener
            if (currentMode == 0) {
                if (tab.isHomeVisible && !tab.webView.url.isNullOrEmpty() && tab.webView.url != "about:blank") {
                    tab.isHomeVisible = false
                    browserHomeView.visibility = View.GONE
                    browserWebContainer.visibility = View.VISIBLE
                    browserTopBar.visibility = View.VISIBLE
                } else if (tab.webView.canGoForward()) {
                    tab.webView.goForward()
                }
                updateForwardArrowState()
            }
        }
        navBtn3.setOnClickListener {
            when (currentMode) {
                0 -> {
                    val tab = browserTabs.getOrNull(activeBrowserTab)
                    if (tab != null) {
                        tab.isHomeVisible = true
                        browserWebContainer.visibility = View.GONE
                        browserTopBar.visibility = View.GONE
                        browserHomeView.visibility = View.VISIBLE
                        updateForwardArrowState()
                    }
                }
                1 -> selectWebAppTab(-1)
                2 -> smartNoteWebView.evaluateJavascript("if(typeof closeFolder==='function')closeFolder();", null)
            }
        }
                navBtnWebDesktopToggle.setOnClickListener {
            val app = activeWebApps.getOrNull(currentWebAppIndex) ?: return@setOnClickListener
            app.isDesktop = !app.isDesktop
            val curUrl = app.webView.url ?: app.url
            val isMessenger = curUrl.contains("messenger.com") || app.name.equals("Messenger", ignoreCase = true)

            app.webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            app.webView.settings.apply {
                userAgentString = if (app.isDesktop)
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
                else null
                            useWideViewPort = app.isDesktop
            loadWithOverviewMode = app.isDesktop
            mediaPlaybackRequiresUserGesture = false
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }

        val targetUrl = when {
            curUrl.contains("whatsapp.com") -> "https://whatsapp.com"
            curUrl.contains("telegram.org") -> "https://telegram.org"
            curUrl.contains("facebook.com") -> if (app.isDesktop) "https://facebook.com" else "https://facebook.com"
            curUrl.contains("messenger.com") -> "https://messenger.com"
            else -> curUrl
        }

            app.webView.loadUrl(targetUrl)
            updateBottomBarForMode()
        }

        navBtn4Switch.setOnClickListener { showQuickModeSwitchSheet() }
                navBtn5Tabs.setOnClickListener {
            if (currentMode == 0) showPremiumTabsSheet()
            else if (currentMode == 1) showRecentWebAppsSheet()
        }

        navBtn6Menu.setOnClickListener { if (currentMode == 0) openViaBrowserMenu() }
    }
    private fun showQuickModeSwitchSheet() {
        val dialog = BottomSheetDialog(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#141518"))
            setPadding(32, 28, 32, 32)
        }
        listOf(
            Pair("Pro Browser", 0),
            Pair("Standalone WebApps", 1),
            Pair("Smart Note (Cloud)", 2)
        ).forEach { (title, mode) ->
            box.addView(TextView(this).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 14.5f
                background = SmartProFeatures.makeMinimalCard("#20232A", 12f)
                setPadding(32, 24, 32, 24)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                setOnClickListener { dialog.dismiss(); switchMode(mode) }
            })
        }
        dialog.setContentView(box)
        dialog.show()
    }

    private fun setupBrowserControls() {
        val cycleEngine = View.OnClickListener {
            SmartProFeatures.currentSearchEngine = (SmartProFeatures.currentSearchEngine + 1) % SmartProFeatures.searchEngines.size
            applyThemeAndWallpaper()
            Toast.makeText(this, SmartProFeatures.searchEngines[SmartProFeatures.currentSearchEngine].first, Toast.LENGTH_SHORT).show()
        }
        tvEngineBadge.setOnClickListener(cycleEngine)
        tvHomeEngineBadge.setOnClickListener(cycleEngine)

        val pasteAndSearch = View.OnClickListener {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cb.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
            if (!clip.isNullOrEmpty()) loadInBrowser(clip)
        }
        findViewById<TextView>(R.id.btnBrowserPasteGo).setOnClickListener(pasteAndSearch)
        findViewById<TextView>(R.id.btnHomePasteSearch).setOnClickListener(pasteAndSearch)

        btnBrowserReload.setOnClickListener {
            val wv = browserTabs.getOrNull(activeBrowserTab)?.webView ?: return@setOnClickListener
            if (btnBrowserReload.text == "✕") wv.stopLoading() else wv.reload()
        }

        etBrowserUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                loadInBrowser(etBrowserUrl.text.toString().trim())
                true
            } else false
        }
        etHomeCenterSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                val q = etHomeCenterSearch.text.toString().trim()
                etHomeCenterSearch.setText("")
                loadInBrowser(q)
                true
            } else false
        }
    }

    private fun loadInBrowser(input: String) {
        if (input.isEmpty()) return
        val domain = SmartProFeatures.searchEngines[SmartProFeatures.currentSearchEngine].third
            .removePrefix("https://").removePrefix("http://").trimEnd('/')
        val path = if (SmartProFeatures.currentSearchEngine == 1) "/?q=" else "/search?q="
        val url = when {
            input.startsWith("http://") || input.startsWith("https://") -> input
            input.contains(".") && !input.contains(" ") -> "https://$input"
            else -> "https://$domain$path${Uri.encode(input)}"
        }
        val tab = browserTabs.getOrNull(activeBrowserTab) ?: return
        tab.isHomeVisible = false
        barsHidden = false
        browserTopBar.translationY = 0f
        fixedBottomNavBar.translationY = 0f
        browserHomeView.visibility = View.GONE
        browserWebContainer.visibility = View.VISIBLE
        browserTopBar.visibility = View.VISIBLE
        fixedBottomNavBar.visibility = View.VISIBLE
        tab.webView.loadUrl(url)
    }
    inner class SmartWebBridge {
        @JavascriptInterface
        fun onInputFocused(copiedText: String) {
            runOnUiThread {
                if (currentMode == 1 && copiedText.isNotEmpty()) {
                    chipSmartPaste.text = if (isBn) "পেস্ট করুন: ${copiedText.take(16)}" else "Paste: ${copiedText.take(16)}"
                    chipSmartPaste.visibility = View.VISIBLE
                    chipSmartPaste.setOnClickListener {
                        SmartProFeatures.pasteIntoFocusedWebInput(activeWebApps.getOrNull(currentWebAppIndex)?.webView, copiedText)
                        chipSmartPaste.visibility = View.GONE
                    }
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createProWebView(isWebApp: Boolean, incognito: Boolean, forceDesktop: Boolean = false): WebView {
        return WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isScrollbarFadingEnabled = true

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = !incognito
                databaseEnabled = !incognito
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                allowFileAccess = true
                allowContentAccess = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                if (forceDesktop || (!isWebApp && SmartProFeatures.isDesktopMode)) {
                    userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                }
            }
            addJavascriptInterface(SmartWebBridge(), "SmartBridge")
            CookieManager.getInstance().setAcceptCookie(!incognito)

                        setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                if (!isWebApp && currentMode == 0 && browserWebContainer.visibility == View.VISIBLE) {
                    val dy = scrollY - oldScrollY
                    if (dy > 25 && scrollY > 160 && !barsHidden) {
                        barsHidden = true
                        browserTopBar.animate().translationY(-browserTopBar.height.toFloat()).setDuration(180).withEndAction {
                            if (barsHidden) browserTopBar.visibility = View.GONE
                        }.start()
                        fixedBottomNavBar.animate().translationY(fixedBottomNavBar.height.toFloat()).setDuration(180).withEndAction {
                            if (barsHidden) fixedBottomNavBar.visibility = View.GONE
                        }.start()
                    } else if ((dy < -25 || scrollY <= 40) && barsHidden) {
                        barsHidden = false
                        browserTopBar.visibility = View.VISIBLE
                        fixedBottomNavBar.visibility = View.VISIBLE
                        browserTopBar.animate().translationY(0f).setDuration(180).start()
                        fixedBottomNavBar.animate().translationY(0f).setDuration(180).start()
                    }
                }
            }


            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                try {
                    val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                    val req = DownloadManager.Request(Uri.parse(url)).apply {
                        setMimeType(mimeType)
                        addRequestHeader("User-Agent", userAgent)
                        setTitle(fileName)
                        setDescription(if (isBn) "ফাইল ডাউনলোড হচ্ছে..." else "Downloading file...")
                        setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                    }
                    val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                    dm.enqueue(req)
                    Toast.makeText(this@MainActivity, if (isBn) "ডাউনলোড শুরু হয়েছে: $fileName" else "Downloading: $fileName", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this@MainActivity, "Download failed", Toast.LENGTH_SHORT).show()
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    if (!isWebApp) {
                        btnBrowserReload.text = "✕"
                        btnBrowserReload.setTextColor(Color.parseColor("#F87171"))
                    }
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val req = request?.url?.toString() ?: return false
                    if (req.startsWith("http://") || req.startsWith("https://")) view?.loadUrl(req)
                    return true
                }

                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val host = request?.url?.host
                    if (SmartProFeatures.shouldBlockAd(host)) return SmartProFeatures.emptyResponse()
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val desk = forceDesktop || (!isWebApp && SmartProFeatures.isDesktopMode)
                    SmartProFeatures.injectSmartWebScripts(view, isWebApp, desk, lastSmartCopiedText)
                    if (!isWebApp && url != null && url != "about:blank") {
                        btnBrowserReload.text = "↻"
                        btnBrowserReload.setTextColor(Color.parseColor("#E2E8F0"))
                        etBrowserUrl.setText(url)
                        updateForwardArrowState()
                        if (!incognito) saveBrowserHistory(view?.title ?: url, url)
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    pageProgressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
                    pageProgressBar.progress = newProgress
                    if (newProgress >= 100 && !isWebApp) {
                        btnBrowserReload.text = "↻"
                        btnBrowserReload.setTextColor(Color.parseColor("#E2E8F0"))
                    }
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    fileUploadCallback?.onReceiveValue(null)
                    fileUploadCallback = filePathCallback
                    return try {
                        val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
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
            }
        }
    }

    override fun onActionModeStarted(mode: ActionMode?) {
        super.onActionModeStarted(mode)
        mode?.menu?.add(0, 9911, 0, if (isBn) "Smart Note-এ সেভ" else "Send to Smart Note")
            ?.setOnMenuItemClickListener {
                val activeWv = if (currentMode == 1) activeWebApps.getOrNull(currentWebAppIndex)?.webView
                else browserTabs.getOrNull(activeBrowserTab)?.webView
                activeWv?.evaluateJavascript("(function(){return window.getSelection().toString();})()") { sel ->
                    val cleaned = sel?.trim('"')?.replace("\\n", "\n")?.trim() ?: ""
                    if (cleaned.isNotEmpty()) {
                        val safe = cleaned.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n")
                        smartNoteWebView.evaluateJavascript("if(typeof appendLinesToFolder==='function')appendLinesToFolder('$safe');", null)
                        Toast.makeText(this, if (isBn) "Smart Note-এ সেভ হয়েছে!" else "Saved to Smart Note!", Toast.LENGTH_SHORT).show()
                    }
                }
                mode.finish()
                true
            }
    }

    private fun createNewBrowserTab(url: String?, incognito: Boolean) {
        val wv = createProWebView(false, incognito)
        browserTabs.add(BrowserTab(wv, incognito, url.isNullOrEmpty()))
        switchBrowserTab(browserTabs.size - 1)
        if (!url.isNullOrEmpty()) loadInBrowser(url)
    }

    private fun switchBrowserTab(index: Int) {
        if (index !in browserTabs.indices) return
        activeBrowserTab = index
        browserWebContainer.removeAllViews()
        val tab = browserTabs[index]
        browserWebContainer.addView(tab.webView)
        navBtn5Tabs.text = "[ ${browserTabs.size} ]"
        browserWebContainer.visibility = if (tab.isHomeVisible) View.GONE else View.VISIBLE
        browserTopBar.visibility = if (tab.isHomeVisible) View.GONE else View.VISIBLE
        browserHomeView.visibility = if (tab.isHomeVisible) View.VISIBLE else View.GONE
        etBrowserUrl.setText(if (tab.isHomeVisible) "" else (tab.webView.url ?: ""))
        updateForwardArrowState()
    }

    private fun showPremiumTabsSheet() {
        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#141518"))
            setPadding(28, 22, 28, 24)
        }
        val topHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 0, 4, 14)
        }
        topHeader.addView(TextView(this).apply {
            text = if (isBn) "ট্যাব (${browserTabs.size})" else "Tabs (${browserTabs.size})"
            setTextColor(Color.WHITE); textSize = 15.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        topHeader.addView(TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#94A3B8")); textSize = 17f; setPadding(16, 4, 8, 4)
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(topHeader)

        browserTabs.forEachIndexed { idx, tab ->
            val isSel = idx == activeBrowserTab
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = SmartProFeatures.makeMinimalCard(if (isSel) "#243046" else "#1E2026", 11f)
                setPadding(22, 16, 16, 16)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                setOnClickListener { dialog.dismiss(); switchBrowserTab(idx) }
            }
            val rawTitle = tab.webView.title?.takeIf { it.isNotBlank() && it != "about:blank" }
                ?: (if (isBn) "হোম পেজ" else "Home Page")
            val badge = if (tab.incognito) "[Private] " else ""
            row.addView(TextView(this).apply {
                text = "$badge$rawTitle"
                setTextColor(if (isSel) Color.parseColor("#60A5FA") else Color.WHITE)
                textSize = 13f; maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (browserTabs.size > 1) {
                row.addView(TextView(this).apply {
                    text = "✕"; setTextColor(Color.parseColor("#F87171")); textSize = 14f; setPadding(16, 4, 8, 4)
                    setOnClickListener {
                        dialog.dismiss()
                        tab.webView.destroy()
                        browserTabs.removeAt(idx)
                        switchBrowserTab((idx - 1).coerceAtLeast(0))
                    }
                })
            }
            root.addView(row)
        }

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 6, 0, 0) }
        fun slimPill(label: String, bgHex: String, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = label; setTextColor(Color.WHITE); textSize = 12.5f; gravity = Gravity.CENTER
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_pill)?.mutate()?.apply { setTint(Color.parseColor(bgHex)) }
                setPadding(16, 18, 16, 18)
                setOnClickListener { dialog.dismiss(); onClick() }
            }
        }
        btnRow.addView(slimPill(if (isBn) "+ নতুন ট্যাব" else "+ New Tab", "#2563EB") { createNewBrowserTab(null, false) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 10 })
        btnRow.addView(slimPill(if (isBn) "+ প্রাইভেট" else "+ Incognito", "#2A2E37") { createNewBrowserTab(null, true) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(btnRow)
        dialog.setContentView(root)
        dialog.show()
    }
        private fun showRecentWebAppsSheet() {
        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#141518"))
            setPadding(28, 22, 28, 24)
        }
        val topHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 0, 4, 14)
        }
        topHeader.addView(TextView(this).apply {
            text = if (isBn) "রিসেন্ট ওয়েবঅ্যাপস (${activeWebApps.size})" else "Recent WebApps (${activeWebApps.size})"
            setTextColor(Color.WHITE); textSize = 15.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        topHeader.addView(TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#94A3B8")); textSize = 17f; setPadding(16, 4, 8, 4)
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(topHeader)

        if (activeWebApps.isEmpty()) {
            root.addView(TextView(this).apply {
                text = if (isBn) "এখনো কোনো ওয়েবঅ্যাপ চালু নেই" else "No active WebApps running"
                setTextColor(Color.parseColor("#94A3B8")); textSize = 13f
                setPadding(8, 12, 8, 20)
            })
        } else {
            activeWebApps.forEachIndexed { idx, app ->
                val isSel = idx == currentWebAppIndex
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = SmartProFeatures.makeMinimalCard(if (isSel) "#243046" else "#1E2026", 11f)
                    setPadding(22, 16, 16, 16)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                    setOnClickListener { dialog.dismiss(); selectWebAppTab(idx) }
                }
                row.addView(TextView(this).apply {
                    text = app.name + if (isSel) "  •  Active" else ""
                    setTextColor(if (isSel) Color.parseColor("#60A5FA") else Color.WHITE)
                    textSize = 13.5f; maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(TextView(this).apply {
                    text = "✕"; setTextColor(Color.parseColor("#F87171")); textSize = 15f; setPadding(18, 6, 10, 6)
                    setOnClickListener {
                        dialog.dismiss()
                        app.webView.destroy()
                        activeWebApps.removeAt(idx)
                        selectWebAppTab((idx - 1).coerceAtLeast(-1))
                    }
                })
                root.addView(row)
            }
        }

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 6, 0, 0) }
        fun slimPill(label: String, bgHex: String, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = label; setTextColor(Color.WHITE); textSize = 12.5f; gravity = Gravity.CENTER
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_pill)?.mutate()?.apply { setTint(Color.parseColor(bgHex)) }
                setPadding(16, 18, 16, 18)
                setOnClickListener { dialog.dismiss(); onClick() }
            }
        }
        btnRow.addView(slimPill(if (isBn) "+ নতুন অ্যাপ" else "+ New App", "#2563EB") { selectWebAppTab(-1) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 10 })
        btnRow.addView(slimPill(if (isBn) "Social Media" else "Social Media", "#2A2E37") {
            SmartProFeatures.showSocialMediaManagerDialog(this, isBn) { name, url, isDesk ->
                openWebAppInTab(name, url, isDesk)
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(btnRow)
        dialog.setContentView(root)
        dialog.show()
    }

    private fun setupWebAppControls() {
        findViewById<TextView>(R.id.btnOpenSocialMediaDrawer).setOnClickListener {
            SmartProFeatures.showSocialMediaManagerDialog(this, isBn) { name, url, isDesk ->
                openWebAppInTab(name, url, isDesk)
            }
        }
        findViewById<Button>(R.id.btnLaunchWebApp).setOnClickListener {
            var url = findViewById<EditText>(R.id.etWebAppUrl).text.toString().trim()
            if (url.isEmpty()) return@setOnClickListener
            if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
            val name = findViewById<EditText>(R.id.etWebAppName).text.toString().trim().ifEmpty { Uri.parse(url).host ?: "WebApp" }
            saveWebAppRecord(name, url)
            findViewById<EditText>(R.id.etWebAppName).setText("")
            findViewById<EditText>(R.id.etWebAppUrl).setText("")
            openWebAppInTab(name, url, false)
        }
        renderSavedWebApps()
        renderWebAppTabStrip()
    }

        private fun openWebAppInTab(name: String, url: String, forceDesktop: Boolean) {
        val exist = activeWebApps.indexOfFirst { it.url == url }
        if (exist != -1) { selectWebAppTab(exist); return }
        val isMessenger = url.contains("messenger.com") || name.equals("Messenger", ignoreCase = true)
        val useDesk = if (isMessenger) true else forceDesktop
        val wv = createProWebView(true, false, useDesk)
        wv.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        wv.settings.apply {
            useWideViewPort = if (isMessenger) false else useDesk
            loadWithOverviewMode = if (isMessenger) false else useDesk
            mediaPlaybackRequiresUserGesture = false
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }
        wv.loadUrl(url)
        activeWebApps.add(WebAppItem(name, url, wv, useDesk))
        selectWebAppTab(activeWebApps.size - 1)
    }


    private fun selectWebAppTab(idx: Int) {
        currentWebAppIndex = idx
        chipSmartPaste.visibility = View.GONE
        renderWebAppTabStrip()
        updateBottomBarForMode()
        if (idx == -1) {
            webAppCreatorView.visibility = View.VISIBLE; webAppWebContainer.visibility = View.GONE; renderSavedWebApps()
        } else if (idx in activeWebApps.indices) {
            webAppCreatorView.visibility = View.GONE; webAppWebContainer.visibility = View.VISIBLE
            webAppWebContainer.removeAllViews(); webAppWebContainer.addView(activeWebApps[idx].webView)
        }
    }

        private fun renderWebAppTabStrip() {
        webAppTabStrip.removeAllViews()
        fun pill(label: String, sel: Boolean, onClose: (() -> Unit)?, onClick: () -> Unit): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_pill)?.mutate()?.apply {
                    if (sel) setTint(Color.parseColor("#2563EB"))
                }
                setPadding(26, 14, 22, 14)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = 10 }
                setOnClickListener { onClick() }
                addView(TextView(this@MainActivity).apply {
                    text = label; setTextColor(Color.WHITE); textSize = 12.5f
                    setOnClickListener { onClick() }
                })
                if (onClose != null) {
                    addView(TextView(this@MainActivity).apply {
                        text = "  ✕"; setTextColor(Color.parseColor("#FCA5A5")); textSize = 13f
                        setPadding(8, 0, 4, 0)
                        setOnClickListener { onClose() }
                    })
                }
            }
        }
        webAppTabStrip.addView(pill("+ Apps", currentWebAppIndex == -1, null) { selectWebAppTab(-1) })
        activeWebApps.forEachIndexed { idx, app ->
            webAppTabStrip.addView(pill(app.name, currentWebAppIndex == idx, {
                app.webView.destroy(); activeWebApps.removeAt(idx); selectWebAppTab((idx - 1).coerceAtLeast(-1))
            }) { selectWebAppTab(idx) })
        }
    }


    private fun saveWebAppRecord(name: String, url: String) {
        val arr = JSONArray(prefs.getString("pro_webapps", "[]"))
        for (i in 0 until arr.length()) if (arr.getJSONObject(i).getString("url") == url) return
        arr.put(JSONObject().put("name", name).put("url", url))
        prefs.edit().putString("pro_webapps", arr.toString()).apply()
    }

    private fun renderSavedWebApps() {
        savedWebAppsGrid.removeAllViews()
        val arr = JSONArray(prefs.getString("pro_webapps", "[]"))
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.getString("name"); val url = obj.getString("url")
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(8, 12, 8, 12)
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0; height = ViewGroup.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
                setOnClickListener { openWebAppInTab(name, url, false) }
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity).setTitle(name)
                        .setMessage(if (isBn) "এই শর্টকাটটি মুছে ফেলবেন?" else "Remove this shortcut?")
                        .setPositiveButton("Delete") { _, _ ->
                            arr.remove(i); prefs.edit().putString("pro_webapps", arr.toString()).apply(); renderSavedWebApps()
                        }.setNegativeButton("Cancel", null).show()
                    true
                }
            }
            val iconFrame = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(120, 120)
                background = SmartProFeatures.makeMinimalCard("#20232A", 18f)
                setPadding(22, 22, 22, 22)
            }
            val img = ImageView(this).apply {
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            loadHighResFavicon(url, img)
            iconFrame.addView(img)
            cell.addView(iconFrame)
            cell.addView(TextView(this).apply {
                text = name; setTextColor(Color.WHITE); textSize = 11.5f; gravity = Gravity.CENTER; maxLines = 1; setPadding(0, 6, 0, 0)
            })
            savedWebAppsGrid.addView(cell)
        }
    }

    inner class AndroidNoteBridge {
        @JavascriptInterface
        fun onTextCopied(txt: String) {
            runOnUiThread {
                lastSmartCopiedText = txt
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("SmartNote", txt))
                val activeApp = activeWebApps.getOrNull(currentWebAppIndex)
                SmartProFeatures.injectSmartWebScripts(activeApp?.webView, true, activeApp?.isDesktop == true, txt)
            }
        }

        @JavascriptInterface
        fun getClipboardText(): String {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            return cb.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupHtmlSmartNote() {
        smartNoteWebView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
        }
        smartNoteWebView.addJavascriptInterface(AndroidNoteBridge(), "AndroidNoteBridge")
        smartNoteWebView.loadUrl("file:///android_asset/smart_note.html")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openWebAppMiniNotePopup() {
        val dialog = BottomSheetDialog(this)
        val wv = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 920)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            addJavascriptInterface(AndroidNoteBridge(), "AndroidNoteBridge")
            loadUrl("file:///android_asset/smart_note.html")
        }
        dialog.setContentView(wv)
        dialog.show()
    }
    private fun saveBrowserHistory(title: String, url: String) {
        if (url == "about:blank") return
        val domain = Uri.parse(url).host?.removePrefix("www.") ?: "Other"
        val arr = JSONArray(prefs.getString("pro_history_v2", "[]"))
        val next = JSONArray().put(JSONObject().put("title", title).put("url", url).put("domain", domain))
        for (i in 0 until arr.length().coerceAtMost(60)) next.put(arr.getJSONObject(i))
        prefs.edit().putString("pro_history_v2", next.toString()).apply()
    }

    private fun showGroupedHistorySheet() {
        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#141518")); setPadding(28, 24, 28, 28) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, 14) }
        top.addView(TextView(this).apply { text = if (isBn) "হিস্ট্রি (গ্রুপ অনুযায়ী)" else "Grouped History"; setTextColor(Color.WHITE); textSize = 16f; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        top.addView(TextView(this).apply {
            text = if (isBn) "সব মুছুন" else "Clear All"; setTextColor(Color.parseColor("#F87171")); textSize = 12.5f; setPadding(16, 6, 16, 6)
            setOnClickListener { prefs.edit().putString("pro_history_v2", "[]").apply(); dialog.dismiss() }
        })
        top.addView(TextView(this).apply { text = "✕"; setTextColor(Color.WHITE); textSize = 18f; setPadding(12, 4, 4, 4); setOnClickListener { dialog.dismiss() } })
        root.addView(top)

        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val arr = JSONArray(prefs.getString("pro_history_v2", "[]"))
        val grouped = LinkedHashMap<String, MutableList<Pair<Int, JSONObject>>>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val dom = obj.optString("domain", "Other")
            grouped.getOrPut(dom) { mutableListOf() }.add(Pair(i, obj))
        }
        grouped.forEach { (dom, entries) ->
            listBox.addView(TextView(this).apply { text = "$dom (${entries.size})"; setTextColor(Color.parseColor("#60A5FA")); textSize = 12f; setPadding(6, 12, 6, 6) })
            entries.forEach { (origIdx, obj) ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = SmartProFeatures.makeMinimalCard("#20232A", 10f); setPadding(20, 14, 14, 14)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 8 }
                    setOnClickListener { dialog.dismiss(); loadInBrowser(obj.getString("url")) }
                }
                row.addView(TextView(this).apply { text = obj.getString("title"); setTextColor(Color.WHITE); textSize = 13f; maxLines = 1; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
                row.addView(TextView(this).apply {
                    text = "✕"; setTextColor(Color.parseColor("#94A3B8")); setPadding(14, 4, 8, 4)
                    setOnClickListener { arr.remove(origIdx); prefs.edit().putString("pro_history_v2", arr.toString()).apply(); dialog.dismiss(); showGroupedHistorySheet() }
                })
                listBox.addView(row)
            }
        }
        root.addView(ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 680); addView(listBox) })
        dialog.setContentView(root); dialog.show()
    }

    private fun addCurrentPageBookmark() {
        val tab = browserTabs.getOrNull(activeBrowserTab) ?: return
        val u = tab.webView.url ?: return
        if (u == "about:blank") return
        val arr = JSONArray(prefs.getString("pro_bookmarks", "[]"))
        arr.put(JSONObject().put("title", tab.webView.title ?: u).put("url", u))
        prefs.edit().putString("pro_bookmarks", arr.toString()).apply()
        Toast.makeText(this, if (isBn) "বুকমার্ক সেভ হয়েছে" else "Bookmarked!", Toast.LENGTH_SHORT).show()
    }

    private fun showBookmarksSheet() {
        val arr = JSONArray(prefs.getString("pro_bookmarks", "[]"))
        val titles = Array(arr.length()) { i -> arr.getJSONObject(i).getString("title") }
        AlertDialog.Builder(this).setTitle("Bookmarks").setItems(titles) { _, w -> loadInBrowser(arr.getJSONObject(w).getString("url")) }.show()
    }

    private fun saveImageLocally(uri: Uri, name: String): File? = try {
        val f = File(filesDir, name); contentResolver.openInputStream(uri)?.use { i -> FileOutputStream(f).use { o -> i.copyTo(o) } }; f
    } catch (_: Exception) { null }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) intent.dataString?.let { switchMode(0); createNewBrowserTab(it, false) }
    }

    private fun handleSmartBack() {
        when (currentMode) {
            0 -> {
                val tab = browserTabs.getOrNull(activeBrowserTab)
                if (tab != null && !tab.isHomeVisible && tab.webView.canGoBack()) tab.webView.goBack()
                else if (tab != null && !tab.isHomeVisible) {
                    tab.isHomeVisible = true; browserWebContainer.visibility = View.GONE; browserTopBar.visibility = View.GONE; browserHomeView.visibility = View.VISIBLE; updateForwardArrowState()
                }
            }
            1 -> {
                val wv = activeWebApps.getOrNull(currentWebAppIndex)?.webView
                if (wv != null && wv.canGoBack()) wv.goBack() else if (currentWebAppIndex != -1) selectWebAppTab(-1)
            }
            2 -> smartNoteWebView.evaluateJavascript("if(typeof closeFolder==='function')closeFolder();", null)
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val tab = browserTabs.getOrNull(activeBrowserTab)
                if (currentMode == 0 && tab != null && !tab.isHomeVisible && tab.webView.canGoBack()) {
                    tab.webView.goBack()
                } else if (currentMode == 1 && activeWebApps.getOrNull(currentWebAppIndex)?.webView?.canGoBack() == true) {
                    activeWebApps[currentWebAppIndex].webView.goBack()
                } else if (currentMode == 1 && currentWebAppIndex != -1) {
                    selectWebAppTab(-1)
                } else if (currentMode == 2 && smartNoteWebView.canGoBack()) {
                    smartNoteWebView.goBack()
                } else {
                    val now = System.currentTimeMillis()
                    if (now - lastBackPressTime < 2000) {
                        finishAffinity()
                    } else {
                        lastBackPressTime = now
                        Toast.makeText(this@MainActivity, if (isBn) "অ্যাপ বন্ধ করতে আবার ব্যাক চাপুন" else "Press back again to exit", Toast.LENGTH_SHORT).show()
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
