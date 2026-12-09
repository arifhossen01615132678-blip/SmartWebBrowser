package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.*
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
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private val fbUrl = "https://smart-note-e5e60-default-rtdb.asia-southeast1.firebasedatabase.app"
    private val prefs by lazy { getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE) }

    private var currentMode = 0 // 0=Browser, 1=WebApps, 2=Smart Note
    private var isBn = true
    private var lastSmartCopiedText = ""
    private val clockHandler = Handler(Looper.getMainLooper())

    data class BrowserTab(val webView: WebView, val incognito: Boolean, var isHomeVisible: Boolean = true)
    private val browserTabs = mutableListOf<BrowserTab>()
    private var activeBrowserTab = -1

    data class WebAppItem(val name: String, val url: String, val webView: WebView, var isDesktop: Boolean)
    private val activeWebApps = mutableListOf<WebAppItem>()
    private var currentWebAppIndex = -1

    private var notesArray = JSONArray()
    private var activeFolderId: String? = null
    private var showHiddenFolders = false
    private var noteFilter = "all"
    private var lastCopiedItemIndex = -1
    private var activeMiniNoteFolderId: String? = null

    private lateinit var bgWallpaper: ImageView
    private lateinit var themeTintOverlay: View
    private lateinit var browserTopBar: LinearLayout
    private lateinit var tvEngineBadge: TextView
    private lateinit var etBrowserUrl: EditText
    private lateinit var pageProgressBar: ProgressBar
    private lateinit var browserSection: FrameLayout
    private lateinit var browserWebContainer: FrameLayout
    private lateinit var browserHomeView: LinearLayout
    private lateinit var tvBrowserClock: TextView
    private lateinit var tvBrowserDateAll: TextView
    private lateinit var tvHomeEngineBadge: TextView
    private lateinit var etHomeCenterSearch: EditText

    private lateinit var webAppSection: FrameLayout
    private lateinit var webAppTabStrip: LinearLayout
    private lateinit var webAppWebContainer: FrameLayout
    private lateinit var webAppCreatorView: ScrollView
    private lateinit var savedWebAppsList: LinearLayout
    private lateinit var chipSmartPaste: TextView

    private lateinit var smartNoteSection: FrameLayout
    private lateinit var noteAuthBox: LinearLayout
    private lateinit var noteWorkspace: LinearLayout
    private lateinit var noteFoldersView: LinearLayout
    private lateinit var noteItemsView: LinearLayout
    private lateinit var foldersListContainer: LinearLayout
    private lateinit var noteItemsContainer: LinearLayout
    private lateinit var tvNoteHeaderTitle: TextView
    private lateinit var tvNoteStats: TextView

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

    private val pickOcrPhotoLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) processPhotoWithOcr(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        isBn = prefs.getString("lang", "bn") == "bn"
        SmartProFeatures.currentThemeIndex = prefs.getInt("theme_idx", 0)
        SmartProFeatures.currentSearchEngine = prefs.getInt("search_idx", 0)

        bindViews()
        loadLocalNotes()
        applyThemeAndWallpaper()
        applyGlobalLanguage()
        startLiveClockAndDates()
        setupBrowserControls()
        setupWebAppControls()
        setupSmartNoteControls()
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
        pageProgressBar = findViewById(R.id.pageProgressBar)
        browserSection = findViewById(R.id.browserSection)
        browserWebContainer = findViewById(R.id.browserWebContainer)
        browserHomeView = findViewById(R.id.browserHomeView)
        tvBrowserClock = findViewById(R.id.tvBrowserClock)
        tvBrowserDateAll = findViewById(R.id.tvBrowserDateAll)
        tvHomeEngineBadge = findViewById(R.id.tvHomeEngineBadge)
        etHomeCenterSearch = findViewById(R.id.etHomeCenterSearch)

        webAppSection = findViewById(R.id.webAppSection)
        webAppTabStrip = findViewById(R.id.webAppTabStrip)
        webAppWebContainer = findViewById(R.id.webAppWebContainer)
        webAppCreatorView = findViewById(R.id.webAppCreatorView)
        savedWebAppsList = findViewById(R.id.savedWebAppsList)
        chipSmartPaste = findViewById(R.id.chipSmartPaste)

        smartNoteSection = findViewById(R.id.smartNoteSection)
        noteAuthBox = findViewById(R.id.noteAuthBox)
        noteWorkspace = findViewById(R.id.noteWorkspace)
        noteFoldersView = findViewById(R.id.noteFoldersView)
        noteItemsView = findViewById(R.id.noteItemsView)
        foldersListContainer = findViewById(R.id.foldersListContainer)
        noteItemsContainer = findViewById(R.id.noteItemsContainer)
        tvNoteHeaderTitle = findViewById(R.id.tvNoteHeaderTitle)
        tvNoteStats = findViewById(R.id.tvNoteStats)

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
        findViewById<EditText>(R.id.etNewFolderName).hint = if (isBn) "নতুন ফোল্ডারের নাম..." else "New folder name..."
        findViewById<Button>(R.id.btnCreateFolder).text = if (isBn) "+ তৈরি" else "+ Create"
        findViewById<EditText>(R.id.etNoteGlobalSearch).hint = if (isBn) "সব ফোল্ডারে খুঁজুন..." else "Search all folders..."
        findViewById<EditText>(R.id.etQuickNoteLine).hint = if (isBn) "নতুন লাইন লিখুন বা পেস্ট করুন..." else "Write or paste new lines..."
        updateBottomBarForMode()
        if (currentMode == 2) {
            if (activeFolderId == null) renderFolders() else renderFolderItems()
        }
    }    private fun switchMode(mode: Int) {
        currentMode = mode
        browserTopBar.visibility = if (mode == 0 && browserTabs.getOrNull(activeBrowserTab)?.isHomeVisible == false) View.VISIBLE else View.GONE
        browserSection.visibility = if (mode == 0) View.VISIBLE else View.GONE
        webAppSection.visibility = if (mode == 1) View.VISIBLE else View.GONE
        smartNoteSection.visibility = if (mode == 2) View.VISIBLE else View.GONE
        fixedBottomNavBar.visibility = View.VISIBLE

        if (mode == 2) checkCloudAndLockState()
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
                navBtnCenterAction.background = ContextCompat.getDrawable(this, R.drawable.bg_glass_pill)?.mutate()?.apply {
                    setTint(Color.parseColor("#38BDF8"))
                }
                navBtnCenterAction.text = if (isBn) "মিনি নোট" else "Mini Note"
                val activeApp = activeWebApps.getOrNull(currentWebAppIndex)
                navBtnWebDesktopToggle.visibility = if (activeApp != null) View.VISIBLE else View.GONE
                navBtnWebDesktopToggle.text = if (activeApp?.isDesktop == true) "Desktop" else "Mobile"
                navBtn4Switch.visibility = View.VISIBLE
                navBtn5Tabs.visibility = View.GONE
                navBtn6Menu.visibility = View.GONE
            }
            2 -> {
                navBtn1.visibility = View.VISIBLE
                navBtn2.visibility = View.GONE
                navBtn3.visibility = View.VISIBLE
                navBtnCenterAction.visibility = if (activeFolderId != null) View.VISIBLE else View.GONE
                navBtnCenterAction.background = ContextCompat.getDrawable(this, R.drawable.bg_glass_pill)?.mutate()?.apply {
                    setTint(Color.parseColor("#FF9800"))
                }
                updateCopyNextLabel()
                navBtnWebDesktopToggle.visibility = View.GONE
                navBtn4Switch.visibility = View.GONE
                navBtn5Tabs.visibility = View.GONE
                navBtn6Menu.visibility = View.VISIBLE
            }
        }
    }

    private fun updateForwardArrowState() {
        val tab = browserTabs.getOrNull(activeBrowserTab)
        val canGoFwd = tab != null && ((tab.isHomeVisible && !tab.webView.url.isNullOrEmpty() && tab.webView.url != "about:blank") || tab.webView.canGoForward())
        navBtn2.alpha = if (canGoFwd) 1.0f else 0.35f
    }

    private fun setupBottomNavigation() {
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
                2 -> {
                    activeFolderId = null
                    showNoteFoldersView()
                }
            }
        }
        navBtnCenterAction.setOnClickListener {
            if (currentMode == 1) openWebAppMiniNotePopup()
            else if (currentMode == 2) copyNextUnmarkedLine(false)
        }
        navBtnWebDesktopToggle.setOnClickListener {
            val app = activeWebApps.getOrNull(currentWebAppIndex) ?: return@setOnClickListener
            app.isDesktop = !app.isDesktop
            app.webView.settings.userAgentString = if (app.isDesktop)
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            else null
            app.webView.reload()
            updateBottomBarForMode()
        }
        navBtn4Switch.setOnClickListener { showQuickModeSwitchSheet() }
        navBtn5Tabs.setOnClickListener { if (currentMode == 0) showPremiumTabsSheet() }
        navBtn6Menu.setOnClickListener {
            if (currentMode == 0) {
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
            } else if (currentMode == 2) {
                showSmartNoteBottomMenu()
            }
        }
    }
    private fun showQuickModeSwitchSheet() {
        val dialog = BottomSheetDialog(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#18191D"))
            setPadding(32, 28, 32, 32)
        }
        val items = listOf(
            Pair("Pro Browser", 0),
            Pair("Standalone WebApps", 1),
            Pair("Smart Note (Cloud)", 2)
        )
        items.forEach { (title, mode) ->
            box.addView(TextView(this).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 14.5f
                background = SmartProFeatures.makeMinimalCard("#22242A", 12f)
                setPadding(32, 26, 32, 26)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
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

        findViewById<TextView>(R.id.btnBrowserReload).setOnClickListener {
            browserTabs.getOrNull(activeBrowserTab)?.webView?.reload()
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
        val host = when (SmartProFeatures.currentSearchEngine) {
            1 -> "https://duckduckgo.com"
            2 -> "https://bing.com"
            3 -> "https://brave.com"
            else -> "https://google.com"
        }
        val url = when {
            input.startsWith("http://") || input.startsWith("https://") -> input
            input.contains(".") && !input.contains(" ") -> "https://$input"
            else -> "https://$host?q=${Uri.encode(input)}"
        }
        val tab = browserTabs.getOrNull(activeBrowserTab) ?: return
        tab.isHomeVisible = false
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
                    if (dy > 18 && scrollY > 120) {
                        browserTopBar.visibility = View.GONE
                        fixedBottomNavBar.visibility = View.GONE
                    } else if (dy < -18 || scrollY <= 40) {
                        browserTopBar.visibility = View.VISIBLE
                        fixedBottomNavBar.visibility = View.VISIBLE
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
                    if (cleaned.isNotEmpty()) saveHighlightToDefaultNote(cleaned)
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
            setBackgroundColor(Color.parseColor("#18191D"))
            setPadding(28, 24, 28, 28)
        }
        val topHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 0, 4, 16)
        }
        topHeader.addView(TextView(this).apply {
            text = if (isBn) "ট্যাব ম্যানেজার (${browserTabs.size})" else "Tabs (${browserTabs.size})"
            setTextColor(Color.WHITE); textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        topHeader.addView(TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#94A3B8")); textSize = 18f; setPadding(16, 4, 8, 4)
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(topHeader)

        browserTabs.forEachIndexed { idx, tab ->
            val isSel = idx == activeBrowserTab
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = SmartProFeatures.makeMinimalCard(if (isSel) "#26334D" else "#22242A", 12f)
                setPadding(24, 20, 18, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                setOnClickListener { dialog.dismiss(); switchBrowserTab(idx) }
            }
            val rawTitle = tab.webView.title?.takeIf { it.isNotBlank() && it != "about:blank" }
                ?: (if (isBn) "হোম পেজ" else "Home Page")
            val badge = if (tab.incognito) "[Private] " else ""
            row.addView(TextView(this).apply {
                text = "$badge$rawTitle"
                setTextColor(if (isSel) Color.parseColor("#60A5FA") else Color.WHITE)
                textSize = 13.5f
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (browserTabs.size > 1) {
                row.addView(TextView(this).apply {
                    text = "✕"; setTextColor(Color.parseColor("#F87171")); textSize = 15f; setPadding(18, 4, 8, 4)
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

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 8, 0, 0) }
        btnRow.addView(Button(this).apply {
            text = if (isBn) "+ নতুন ট্যাব" else "+ New Tab"
            setBackgroundColor(Color.parseColor("#2563EB")); setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 10 }
            setOnClickListener { dialog.dismiss(); createNewBrowserTab(null, false) }
        })
        btnRow.addView(Button(this).apply {
            text = if (isBn) "+ প্রাইভেট" else "+ Incognito"
            setBackgroundColor(Color.parseColor("#334155")); setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { dialog.dismiss(); createNewBrowserTab(null, true) }
        })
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
        val wv = createProWebView(true, false, forceDesktop)
        wv.loadUrl(url)
        activeWebApps.add(WebAppItem(name, url, wv, forceDesktop))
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
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_pill)?.mutate()?.apply {
                    if (sel) setTint(Color.parseColor("#2563EB"))
                }
                setPadding(24, 12, 20, 12)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = 10 }
                setOnClickListener { onClick() }
                addView(TextView(this@MainActivity).apply { text = label; setTextColor(Color.WHITE); textSize = 12f })
                if (onClose != null) {
                    addView(TextView(this@MainActivity).apply {
                        text = "  ✕"; setTextColor(Color.parseColor("#FCA5A5")); textSize = 12f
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
        savedWebAppsList.removeAllViews()
        val arr = JSONArray(prefs.getString("pro_webapps", "[]"))
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.getString("name"); val url = obj.getString("url")
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = SmartProFeatures.makeMinimalCard("#22242A", 12f)
                setPadding(26, 20, 20, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                setOnClickListener { openWebAppInTab(name, url, false) }
            }
            row.addView(TextView(this).apply {
                text = "$name\n$url"; setTextColor(Color.WHITE); textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = "✕"; setTextColor(Color.parseColor("#F87171")); textSize = 15f; setPadding(16, 8, 8, 8)
                setOnClickListener { arr.remove(i); prefs.edit().putString("pro_webapps", arr.toString()).apply(); renderSavedWebApps() }
            })
            savedWebAppsList.addView(row)
        }
    }
    private fun openWebAppMiniNotePopup() {
        if (notesArray.length() == 0) {
            Toast.makeText(this, if (isBn) "আগে Smart Note-এ ফোল্ডার তৈরি করুন" else "Create a folder in Smart Note first", Toast.LENGTH_SHORT).show()
            return
        }
        if (activeMiniNoteFolderId == null) activeMiniNoteFolderId = notesArray.getJSONObject(0).getString("id")

        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#18191D"))
            setPadding(28, 24, 28, 28)
        }

        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val folderSpinner = Spinner(this)
        val folderNames = mutableListOf<String>()
        val folderIds = mutableListOf<String>()
        for (i in 0 until notesArray.length()) {
            val f = notesArray.getJSONObject(i)
            folderNames.add(f.getString("title"))
            folderIds.add(f.getString("id"))
        }
        folderSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, folderNames)
        folderSpinner.setSelection(folderIds.indexOf(activeMiniNoteFolderId).coerceAtLeast(0))

        val copyNextBtn = TextView(this).apply {
            text = "Copy Next"
            setTextColor(Color.BLACK); textSize = 12f
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_pill)?.mutate()?.apply { setTint(Color.parseColor("#FF9800")) }
            setPadding(24, 12, 24, 12)
        }
        header.addView(folderSpinner, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(copyNextBtn)
        root.addView(header)

        val itemsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 460).apply { topMargin = 14 }
            addView(itemsBox)
        }
        root.addView(scroll)

        fun populateMiniItems() {
            itemsBox.removeAllViews()
            val folder = findFolderById(activeMiniNoteFolderId) ?: return
            val items = folder.getJSONArray("items")
            for (i in 0 until items.length()) {
                val itemObj = items.getJSONObject(i)
                val txt = itemObj.getString("text")
                val marked = itemObj.optBoolean("marked", false)
                val row = TextView(this).apply {
                    text = "${if (marked) "✓" else "${i + 1}."}  $txt"
                    setTextColor(if (marked) Color.parseColor("#6EE7B7") else Color.WHITE)
                    textSize = 13f
                    background = SmartProFeatures.makeMinimalCard("#22242A", 10f)
                    setPadding(22, 18, 22, 18)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                    setOnClickListener {
                        lastCopiedItemIndex = i
                        copyToSystemClipboard(txt)
                        itemObj.put("marked", true)
                        saveAndSyncNotes()
                        populateMiniItems()
                        Toast.makeText(this@MainActivity, "Copied #${i + 1}", Toast.LENGTH_SHORT).show()
                    }
                }
                itemsBox.addView(row)
            }
        }

        folderSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                activeMiniNoteFolderId = folderIds[pos]
                activeFolderId = activeMiniNoteFolderId
                populateMiniItems()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        copyNextBtn.setOnClickListener {
            activeFolderId = activeMiniNoteFolderId
            copyNextUnmarkedLine(true)
            dialog.dismiss()
        }

        dialog.setContentView(root)
        dialog.show()
    }

    private fun setupSmartNoteControls() {
        findViewById<Button>(R.id.btnCloudLogin).setOnClickListener {
            val email = findViewById<EditText>(R.id.etCloudEmail).text.toString().trim().lowercase()
            val pass = findViewById<EditText>(R.id.etCloudPass).text.toString().trim()
            if (!email.contains("@") || pass.length < 4) {
                Toast.makeText(this, if (isBn) "সঠিক Gmail এবং পাসওয়ার্ড দিন" else "Enter valid Gmail & password", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            loginOrSignupFirebase(email, pass)
        }

        findViewById<Button>(R.id.btnNoteOfflineMode).setOnClickListener {
            prefs.edit().putBoolean("offline_note_active", true).apply()
            openNoteWorkspace(null)
        }

        findViewById<Button>(R.id.btnCreateFolder).setOnClickListener {
            val et = findViewById<EditText>(R.id.etNewFolderName)
            val title = et.text.toString().trim().ifEmpty { "New Folder" }
            val folder = JSONObject().put("id", System.currentTimeMillis().toString())
                .put("title", title).put("pinned", false).put("hidden", showHiddenFolders).put("items", JSONArray())
            val newArr = JSONArray().put(folder)
            for (i in 0 until notesArray.length()) newArr.put(notesArray.getJSONObject(i))
            notesArray = newArr
            et.setText("")
            saveAndSyncNotes()
            renderFolders()
        }

        findViewById<TextView>(R.id.btnSendNoteLine).setOnClickListener {
            val et = findViewById<EditText>(R.id.etQuickNoteLine)
            val raw = et.text.toString().trim()
            if (raw.isNotEmpty()) { addLinesToActiveFolder(raw); et.setText(""); renderFolderItems() }
        }

        findViewById<TextView>(R.id.btnNotePasteLine).setOnClickListener {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cb.primaryClip?.getItemAt(0)?.text?.toString()
            if (!clip.isNullOrEmpty()) {
                val et = findViewById<EditText>(R.id.etQuickNoteLine)
                et.setText(if (et.text.isEmpty()) clip else "${et.text}\n$clip")
            }
        }

        findViewById<TextView>(R.id.btnNoteFilter).setOnClickListener {
            noteFilter = when (noteFilter) { "all" -> "unmarked"; "unmarked" -> "marked"; else -> "all" }
            findViewById<TextView>(R.id.btnNoteFilter).text = noteFilter.uppercase()
            renderFolderItems()
        }

        findViewById<TextView>(R.id.btnNoteDedup).setOnClickListener {
            val f = findFolderById(activeFolderId) ?: return@setOnClickListener
            val items = f.getJSONArray("items")
            val seen = mutableSetOf<String>()
            val clean = JSONArray()
            for (i in 0 until items.length()) {
                val obj = items.getJSONObject(i)
                if (seen.add(obj.getString("text"))) clean.put(obj)
            }
            f.put("items", clean); saveAndSyncNotes(); renderFolderItems()
        }

        findViewById<TextView>(R.id.btnNotePhotoOcr).setOnClickListener {
            pickOcrPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        findViewById<TextView>(R.id.btnNoteTools).setOnClickListener { showSmartToolsSheet() }
    }
    private fun checkCloudAndLockState() {
        val uKey = prefs.getString("cloud_ukey", null)
        val isOffline = prefs.getBoolean("offline_note_active", false)
        if (uKey.isNullOrEmpty() && !isOffline) {
            noteAuthBox.visibility = View.VISIBLE
            noteWorkspace.visibility = View.GONE
            return
        }
        val pin = prefs.getString("note_pin", "") ?: ""
        if (pin.isNotEmpty() && !prefs.getBoolean("session_unlocked", false)) {
            val input = EditText(this).apply { hint = if (isBn) "গোপন পাসকোড দিন" else "Enter Passcode" }
            AlertDialog.Builder(this).setTitle(if (isBn) "সিকিউরিটি লক" else "Security Lock").setView(input).setCancelable(false)
                .setPositiveButton("Unlock") { _, _ ->
                    if (input.text.toString() == pin) { prefs.edit().putBoolean("session_unlocked", true).apply(); openNoteWorkspace(uKey) }
                    else { Toast.makeText(this, "Wrong PIN", Toast.LENGTH_SHORT).show(); switchMode(0) }
                }.setNegativeButton("Cancel") { _, _ -> switchMode(0) }.show()
        } else {
            openNoteWorkspace(uKey)
        }
    }

    private fun openNoteWorkspace(uKey: String?) {
        noteAuthBox.visibility = View.GONE
        noteWorkspace.visibility = View.VISIBLE
        if (activeFolderId == null) showNoteFoldersView() else renderFolderItems()
        if (!uKey.isNullOrEmpty()) pullNotesFromFirebase(uKey)
    }

    private fun loginOrSignupFirebase(email: String, pass: String) {
        val uKey = email.replace(Regex("[^a-z0-9]"), "_")
        val hashed = MessageDigest.getInstance("SHA-256").digest(pass.toByteArray()).joinToString("") { "%02x".format(it) }
        thread {
            try {
                val conn = (URL("$fbUrl/users/$uKey.json").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000; readTimeout = 10000
                }
                val code = conn.responseCode
                val resp = if (code in 200..299) conn.inputStream.bufferedReader().readText() else ""
                if (resp == "null" || resp.isEmpty()) {
                    val payload = JSONObject().put("profile", JSONObject().put("email", email).put("pass", hashed)).put("notes", notesArray)
                    val putConn = (URL("$fbUrl/users/$uKey.json").openConnection() as HttpURLConnection).apply {
                        requestMethod = "PUT"; doOutput = true; setRequestProperty("Content-Type", "application/json")
                    }
                    putConn.outputStream.use { it.write(payload.toString().toByteArray()) }
                    putConn.responseCode
                } else {
                    val userObj = JSONObject(resp)
                    val savedPass = userObj.optJSONObject("profile")?.optString("pass", "") ?: ""
                    if (savedPass != hashed && savedPass != pass) {
                        runOnUiThread { Toast.makeText(this, if (isBn) "পাসওয়ার্ড ভুল!" else "Wrong Password!", Toast.LENGTH_SHORT).show() }
                        return@thread
                    }
                    userObj.optJSONArray("notes")?.let { notesArray = it }
                }
                prefs.edit().putString("cloud_ukey", uKey).putString("cloud_email", email).putBoolean("session_unlocked", true).apply()
                saveLocalNotes()
                runOnUiThread {
                    openNoteWorkspace(uKey)
                    Toast.makeText(this, if (isBn) "ক্লাউড সিঙ্ক সফল!" else "Cloud Sync Connected!", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Error: ${e.localizedMessage ?: "Network"}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun pullNotesFromFirebase(uKey: String) {
        thread {
            try {
                val txt = URL("$fbUrl/users/$uKey/notes.json").readText()
                if (txt != "null" && txt.startsWith("[")) {
                    notesArray = JSONArray(txt); saveLocalNotes()
                    runOnUiThread { if (activeFolderId == null) renderFolders() else renderFolderItems() }
                }
            } catch (_: Exception) {}
        }
    }

    private fun saveAndSyncNotes() {
        saveLocalNotes()
        val uKey = prefs.getString("cloud_ukey", null) ?: return
        thread {
            try {
                val conn = (URL("$fbUrl/users/$uKey/notes.json").openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"; doOutput = true; setRequestProperty("Content-Type", "application/json")
                }
                conn.outputStream.use { it.write(notesArray.toString().toByteArray()) }
                conn.responseCode
            } catch (_: Exception) {}
        }
    }

    private fun loadLocalNotes() {
        val f = File(filesDir, "private_notes.json")
        if (f.exists()) notesArray = JSONArray(f.readText())
    }

    private fun saveLocalNotes() { File(filesDir, "private_notes.json").writeText(notesArray.toString()) }

    private fun findFolderById(id: String?): JSONObject? {
        if (id == null) return null
        for (i in 0 until notesArray.length()) if (notesArray.getJSONObject(i).getString("id") == id) return notesArray.getJSONObject(i)
        return null
    }

    private fun showNoteFoldersView() {
        noteFoldersView.visibility = View.VISIBLE; noteItemsView.visibility = View.GONE
        tvNoteHeaderTitle.text = if (showHiddenFolders) (if (isBn) "সিক্রেট ফোল্ডার" else "Secret Vault") else "Smart Note"
        updateBottomBarForMode(); renderFolders()
    }

    private fun renderFolders() {
        foldersListContainer.removeAllViews()
        for (i in 0 until notesArray.length()) {
            val f = notesArray.getJSONObject(i)
            val isHidden = f.optBoolean("hidden", false)
            if (showHiddenFolders != isHidden) continue
            val id = f.getString("id"); val title = f.getString("title"); val items = f.getJSONArray("items")
            var marked = 0
            for (j in 0 until items.length()) if (items.getJSONObject(j).optBoolean("marked", false)) marked++

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = SmartProFeatures.makeMinimalCard("#22242A", 12f)
                setPadding(26, 20, 18, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                setOnClickListener {
                    activeFolderId = id; lastCopiedItemIndex = -1
                    noteFoldersView.visibility = View.GONE; noteItemsView.visibility = View.VISIBLE
                    tvNoteHeaderTitle.text = title; updateBottomBarForMode(); renderFolderItems()
                }
            }
            card.addView(TextView(this).apply {
                text = "$title\n$marked / ${items.length()} marked"; setTextColor(Color.WHITE); textSize = 13.5f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            card.addView(TextView(this).apply {
                text = "⋮"; setTextColor(Color.WHITE); textSize = 18f; setPadding(18, 6, 12, 6)
                setOnClickListener {
                    val opts = arrayOf(if (isHidden) "Unhide Folder" else "Hide Folder (Secret)", "Delete Folder")
                    AlertDialog.Builder(this@MainActivity).setItems(opts) { _, w ->
                        if (w == 0) f.put("hidden", !isHidden) else notesArray.remove(i)
                        saveAndSyncNotes(); renderFolders()
                    }.show()
                }
            })
            foldersListContainer.addView(card)
        }
    }
    private fun renderFolderItems() {
        noteItemsContainer.removeAllViews()
        val f = findFolderById(activeFolderId) ?: return
        val items = f.getJSONArray("items")
        var markedCount = 0
        for (i in 0 until items.length()) {
            val itemObj = items.getJSONObject(i)
            val txt = itemObj.getString("text"); val marked = itemObj.optBoolean("marked", false)
            if (marked) markedCount++
            if (noteFilter == "unmarked" && marked) continue
            if (noteFilter == "marked" && !marked) continue

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = SmartProFeatures.makeMinimalCard("#22242A", 10f)
                setPadding(22, 16, 16, 16)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 8 }
            }
            row.addView(TextView(this).apply {
                text = "${i + 1}. $txt"; setTextColor(if (marked) Color.parseColor("#6EE7B7") else Color.WHITE)
                textSize = 13f; setTextIsSelectable(true)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = if (marked) "✓" else "Copy"; setTextColor(Color.BLACK); textSize = 11.5f
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_pill)?.mutate()?.apply {
                    setTint(Color.parseColor(if (marked) "#10B981" else "#FF9800"))
                }
                setPadding(22, 10, 22, 10)
                setOnClickListener {
                    lastCopiedItemIndex = i; copyToSystemClipboard(txt); itemObj.put("marked", true)
                    saveAndSyncNotes(); renderFolderItems(); updateCopyNextLabel()
                }
            })
            noteItemsContainer.addView(row)
        }
        tvNoteStats.text = "Total: ${items.length()} | Marked: $markedCount | Left: ${items.length() - markedCount}"
        updateCopyNextLabel()
    }

    private fun copyNextUnmarkedLine(fromMiniPopup: Boolean) {
        val f = findFolderById(activeFolderId) ?: return
        val items = f.getJSONArray("items")
        var nextIdx = -1
        for (i in (lastCopiedItemIndex + 1) until items.length()) if (!items.getJSONObject(i).optBoolean("marked", false)) { nextIdx = i; break }
        if (nextIdx == -1) for (i in 0 until items.length()) if (!items.getJSONObject(i).optBoolean("marked", false)) { nextIdx = i; break }
        if (nextIdx == -1) { Toast.makeText(this, if (isBn) "সব লাইন মার্ক হয়ে গেছে!" else "All marked!", Toast.LENGTH_SHORT).show(); return }
        val itemObj = items.getJSONObject(nextIdx)
        val txt = itemObj.getString("text"); lastCopiedItemIndex = nextIdx
        copyToSystemClipboard(txt); itemObj.put("marked", true); saveAndSyncNotes()
        if (!fromMiniPopup && activeFolderId != null) renderFolderItems()
        updateCopyNextLabel()
        Toast.makeText(this, "Copied #${nextIdx + 1}", Toast.LENGTH_SHORT).show()
    }

    private fun updateCopyNextLabel() {
        val f = findFolderById(activeFolderId) ?: return
        val items = f.getJSONArray("items")
        var nextIdx = -1
        for (i in (lastCopiedItemIndex + 1) until items.length()) if (!items.getJSONObject(i).optBoolean("marked", false)) { nextIdx = i; break }
        if (nextIdx == -1) for (i in 0 until items.length()) if (!items.getJSONObject(i).optBoolean("marked", false)) { nextIdx = i; break }
        navBtnCenterAction.text = if (nextIdx == -1) "Done" else "Copy Next #${nextIdx + 1}"
    }

    private fun addLinesToActiveFolder(raw: String) {
        val f = findFolderById(activeFolderId) ?: return
        val items = f.getJSONArray("items")
        raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.forEach { items.put(JSONObject().put("text", it).put("marked", false)) }
        saveAndSyncNotes()
    }

    private fun saveHighlightToDefaultNote(text: String) {
        if (notesArray.length() == 0) notesArray.put(JSONObject().put("id", System.currentTimeMillis().toString()).put("title", "Web Clips").put("hidden", false).put("items", JSONArray()))
        val target = findFolderById(activeFolderId) ?: notesArray.getJSONObject(0)
        val items = target.getJSONArray("items")
        text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.forEach { items.put(JSONObject().put("text", it).put("marked", false)) }
        saveAndSyncNotes()
        Toast.makeText(this, if (isBn) "Smart Note-এ সেভ হয়েছে!" else "Saved to Smart Note!", Toast.LENGTH_SHORT).show()
    }

    private fun copyToSystemClipboard(txt: String) {
        lastSmartCopiedText = txt
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("SmartNote", txt))
        val activeApp = activeWebApps.getOrNull(currentWebAppIndex)
        SmartProFeatures.injectSmartWebScripts(activeApp?.webView, true, activeApp?.isDesktop == true, txt)
    }

    private fun processPhotoWithOcr(uri: Uri) {
        val file = saveImageLocally(uri, "ocr_${System.currentTimeMillis()}.jpg") ?: return
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromFilePath(this, Uri.fromFile(file)))
            .addOnSuccessListener { res ->
                val extracted = res.text.trim()
                if (extracted.isNotEmpty()) { saveHighlightToDefaultNote(extracted); if (activeFolderId != null) renderFolderItems() else renderFolders() }
            }
    }
    private fun showSmartToolsSheet() {
        val opts = arrayOf(if (isBn) "ফোন নম্বর আলাদা করুন" else "Extract Phone Numbers", if (isBn) "লিংক আলাদা করুন" else "Extract Links", if (isBn) "ভাষা: বাংলা / English" else "Language: বাংলা / English")
        AlertDialog.Builder(this).setTitle("Smart Tools").setItems(opts) { _, w ->
            if (w == 2) { isBn = !isBn; applyGlobalLanguage() }
            else {
                val input = EditText(this).apply { hint = "Paste text..." }
                AlertDialog.Builder(this).setView(input).setPositiveButton("Extract") { _, _ ->
                    val regex = if (w == 0) Regex("\\+?\\d[\\d\\s\\-]{6,15}\\d") else Regex("https?://[^\\s]+")
                    val found = regex.findAll(input.text.toString()).map { it.value.trim() }.distinct().joinToString("\n")
                    if (found.isNotEmpty()) { saveHighlightToDefaultNote(found); if (activeFolderId != null) renderFolderItems() }
                }.show()
            }
        }.show()
    }

    private fun showSmartNoteBottomMenu() {
        val opts = arrayOf("Pro Browser", "Standalone WebApps", if (isBn) "সিক্রেট ফোল্ডার অন/অফ" else "Toggle Secret Folders", if (isBn) "পাসকোড সেট" else "Set Passcode", if (isBn) "ক্লাউড লগআউট" else "Cloud Logout")
        AlertDialog.Builder(this).setTitle("Smart Note").setItems(opts) { _, w ->
            when (w) {
                0 -> switchMode(0); 1 -> switchMode(1)
                2 -> { showHiddenFolders = !showHiddenFolders; showNoteFoldersView() }
                3 -> {
                    val inp = EditText(this).apply { hint = "New PIN" }
                    AlertDialog.Builder(this).setView(inp).setPositiveButton("Save") { _, _ -> prefs.edit().putString("note_pin", inp.text.toString().trim()).apply() }.show()
                }
                4 -> { prefs.edit().remove("cloud_ukey").remove("offline_note_active").remove("session_unlocked").apply(); checkCloudAndLockState() }
            }
        }.show()
    }

    private fun saveBrowserHistory(title: String, url: String) {
        if (url == "about:blank") return
        val domain = Uri.parse(url).host?.removePrefix("www.") ?: "Other"
        val arr = JSONArray(prefs.getString("pro_history_v2", "[]"))
        val next = JSONArray().put(JSONObject().put("title", title).put("url", url).put("domain", domain))
        for (i in 0 until arr.length().coerceAtMost(50)) next.put(arr.getJSONObject(i))
        prefs.edit().putString("pro_history_v2", next.toString()).apply()
    }

    private fun showGroupedHistorySheet() {
        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#18191D")); setPadding(28, 24, 28, 28) }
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
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = SmartProFeatures.makeMinimalCard("#22242A", 10f); setPadding(20, 14, 14, 14)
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
            2 -> if (activeFolderId != null) { activeFolderId = null; showNoteFoldersView() }
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val tab = browserTabs.getOrNull(activeBrowserTab)
                if (currentMode == 0 && tab != null && !tab.isHomeVisible && tab.webView.canGoBack()) tab.webView.goBack()
                else if (currentMode == 1 && activeWebApps.getOrNull(currentWebAppIndex)?.webView?.canGoBack() == true) activeWebApps[currentWebAppIndex].webView.goBack()
                else if (currentMode == 2 && activeFolderId != null) { activeFolderId = null; showNoteFoldersView() }
                else { isEnabled = false; onBackPressedDispatcher.onBackPressed() }
            }
        })
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }
}
