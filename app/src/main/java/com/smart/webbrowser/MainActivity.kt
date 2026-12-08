package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.*
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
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
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private val fbUrl = "https://firebasedatabase.app"
    private val prefs by lazy { getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE) }

    private var currentMode = 0 // 0=Browser, 1=WebApps, 2=Smart Note
    private var isBn = true
    private var lastSmartCopiedText = ""

    // Browser & WebApps state
    private val browserTabs = mutableListOf<WebView>()
    private var activeBrowserTab = -1
    data class WebAppItem(val name: String, val url: String, val webView: WebView)
    private val activeWebApps = mutableListOf<WebAppItem>()
    private var currentWebAppIndex = -1

    // Smart Note state
    private var notesArray = JSONArray()
    private var activeFolderId: String? = null
    private var showHiddenFolders = false
    private var noteFilter = "all"
    private var lastCopiedItemIndex = -1
    private var activeMiniNoteFolderId: String? = null

    private lateinit var bgWallpaper: ImageView
    private lateinit var themeTintOverlay: View
    private lateinit var tabModeBrowser: TextView
    private lateinit var tabModeWebApp: TextView
    private lateinit var tabModeNote: TextView
    private lateinit var browserTopBar: LinearLayout
    private lateinit var tvEngineBadge: TextView
    private lateinit var etBrowserUrl: EditText
    private lateinit var pageProgressBar: ProgressBar
    private lateinit var browserSection: FrameLayout
    private lateinit var browserWebContainer: FrameLayout
    private lateinit var browserHomeView: ScrollView
    private lateinit var speedDialGrid: GridLayout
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

    // Fixed Bottom Nav Views
    private lateinit var navBtn1: ImageView
    private lateinit var navBtn2: ImageView
    private lateinit var navBtn3: ImageView
    private lateinit var navBtnCenterAction: TextView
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
        setupTopSwitcher()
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
        tabModeBrowser = findViewById(R.id.tabModeBrowser)
        tabModeWebApp = findViewById(R.id.tabModeWebApp)
        tabModeNote = findViewById(R.id.tabModeNote)
        browserTopBar = findViewById(R.id.browserTopBar)
        tvEngineBadge = findViewById(R.id.tvEngineBadge)
        etBrowserUrl = findViewById(R.id.etBrowserUrl)
        pageProgressBar = findViewById(R.id.pageProgressBar)
        browserSection = findViewById(R.id.browserSection)
        browserWebContainer = findViewById(R.id.browserWebContainer)
        browserHomeView = findViewById(R.id.browserHomeView)
        speedDialGrid = findViewById(R.id.speedDialGrid)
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

        navBtn1 = findViewById(R.id.navBtn1)
        navBtn2 = findViewById(R.id.navBtn2)
        navBtn3 = findViewById(R.id.navBtn3)
        navBtnCenterAction = findViewById(R.id.navBtnCenterAction)
        navBtn4Switch = findViewById(R.id.navBtn4Switch)
        navBtn5Tabs = findViewById(R.id.navBtn5Tabs)
        navBtn6Menu = findViewById(R.id.navBtn6Menu)
    }

    private fun applyThemeAndWallpaper() {
        val (_, bgHex, accentHex) = SmartProFeatures.themes[SmartProFeatures.currentThemeIndex]
        findViewById<FrameLayout>(R.id.rootContainer).setBackgroundColor(Color.parseColor(bgHex))
        val wallFile = File(filesDir, "pro_wall.jpg")
        if (wallFile.exists()) {
            bgWallpaper.setImageBitmap(BitmapFactory.decodeFile(wallFile.absolutePath))
            themeTintOverlay.setBackgroundColor(Color.parseColor("#66070B14"))
        } else {
            bgWallpaper.setImageDrawable(null)
            themeTintOverlay.setBackgroundColor(Color.TRANSPARENT)
        }
        tvEngineBadge.text = SmartProFeatures.searchEngines[SmartProFeatures.currentSearchEngine].second
        tvEngineBadge.setTextColor(Color.parseColor(accentHex))
        prefs.edit().putInt("theme_idx", SmartProFeatures.currentThemeIndex)
            .putInt("search_idx", SmartProFeatures.currentSearchEngine).apply()
        updateTopSwitcherUI()
    }

    private fun applyGlobalLanguage() {
        prefs.edit().putString("lang", if (isBn) "bn" else "en").apply()
        etBrowserUrl.hint = if (isBn) "সার্চ করুন বা ওয়েবসাইট লিংক দিন..." else "Search or enter website URL..."
        findViewById<EditText>(R.id.etWebAppName).hint = if (isBn) "অ্যাপের নাম (যেমন: ChatGPT)" else "App Name (e.g. ChatGPT)"
        findViewById<EditText>(R.id.etWebAppUrl).hint = if (isBn) "ওয়েবসাইট লিংক পেস্ট করুন..." else "Paste website URL..."
        findViewById<Button>(R.id.btnLaunchWebApp).text = if (isBn) "🚀 Standalone WebApp খুলুন" else "🚀 Open as Standalone App"
        findViewById<EditText>(R.id.etNewFolderName).hint = if (isBn) "নতুন ফোল্ডারের নাম..." else "New folder name..."
        findViewById<Button>(R.id.btnCreateFolder).text = if (isBn) "+ তৈরি" else "+ Create"
        findViewById<EditText>(R.id.etNoteGlobalSearch).hint = if (isBn) "সব ফোল্ডারে খুঁজুন..." else "Search all folders..."
        findViewById<EditText>(R.id.etQuickNoteLine).hint = if (isBn) "নতুন লাইন লিখুন বা পেস্ট করুন..." else "Write or paste new lines..."
        updateBottomBarForMode()
        renderSpeedDial()
        if (currentMode == 2) {
            if (activeFolderId == null) renderFolders() else renderFolderItems()
        }
    }

    private fun setupTopSwitcher() {
        tabModeBrowser.setOnClickListener { switchMode(0) }
        tabModeWebApp.setOnClickListener { switchMode(1) }
        tabModeNote.setOnClickListener { switchMode(2) }
    }

    private fun updateTopSwitcherUI() {
        val accentHex = SmartProFeatures.themes[SmartProFeatures.currentThemeIndex].third
        val activeBg = ContextCompat.getDrawable(this, R.drawable.bg_glass_pill)?.mutate()?.apply {
            setTint(Color.parseColor(accentHex))
        }
        tabModeBrowser.background = if (currentMode == 0) activeBg else null
        tabModeBrowser.setTextColor(if (currentMode == 0) Color.WHITE else Color.parseColor("#CBD5E1"))
        tabModeWebApp.background = if (currentMode == 1) activeBg else null
        tabModeWebApp.setTextColor(if (currentMode == 1) Color.WHITE else Color.parseColor("#CBD5E1"))
        tabModeNote.background = if (currentMode == 2) activeBg else null
        tabModeNote.setTextColor(if (currentMode == 2) Color.WHITE else Color.parseColor("#CBD5E1"))
    }

    private fun switchMode(mode: Int) {
        currentMode = mode
        updateTopSwitcherUI()
        browserTopBar.visibility = if (mode == 0) View.VISIBLE else View.GONE
        browserSection.visibility = if (mode == 0) View.VISIBLE else View.GONE
        webAppSection.visibility = if (mode == 1) View.VISIBLE else View.GONE
        smartNoteSection.visibility = if (mode == 2) View.VISIBLE else View.GONE

        if (mode == 2) checkCloudAndLockState()
        updateBottomBarForMode()
    }

    // ৩ মোডের জন্য ডায়নামিক ফিক্সড বটম নেভিগেশন বার
    private fun updateBottomBarForMode() {
        when (currentMode) {
            0 -> { // Browser Mode (Soul & Via Style)
                navBtn1.visibility = View.VISIBLE
                navBtn2.visibility = View.VISIBLE
                navBtn3.visibility = View.VISIBLE
                navBtnCenterAction.visibility = View.GONE
                navBtn4Switch.visibility = View.VISIBLE
                navBtn5Tabs.visibility = View.VISIBLE
                navBtn6Menu.visibility = View.VISIBLE
                navBtn5Tabs.text = "[ ${browserTabs.size} ]"
            }
            1 -> { // WebApps Mode (Back, Home, Switch, Mini Note)
                navBtn1.visibility = View.VISIBLE
                navBtn2.visibility = View.GONE
                navBtn3.visibility = View.VISIBLE
                navBtnCenterAction.visibility = View.VISIBLE
                navBtnCenterAction.setBackgroundColor(Color.parseColor("#38BDF8"))
                navBtnCenterAction.background = ContextCompat.getDrawable(this, R.drawable.bg_glass_pill)?.mutate()?.apply {
                    setTint(Color.parseColor("#38BDF8"))
                }
                navBtnCenterAction.text = if (isBn) "📝 মিনি নোট" else "📝 Mini Note"
                navBtn4Switch.visibility = View.VISIBLE
                navBtn5Tabs.visibility = View.GONE
                navBtn6Menu.visibility = View.GONE
            }
            2 -> { // Smart Note Mode (Back, Home, Copy Next, 3-Dot Menu)
                navBtn1.visibility = View.VISIBLE
                navBtn2.visibility = View.GONE
                navBtn3.visibility = View.VISIBLE
                navBtnCenterAction.visibility = if (activeFolderId != null) View.VISIBLE else View.GONE
                navBtnCenterAction.background = ContextCompat.getDrawable(this, R.drawable.bg_glass_pill)?.mutate()?.apply {
                    setTint(Color.parseColor("#FF9800"))
                }
                updateCopyNextLabel()
                navBtn4Switch.visibility = View.GONE
                navBtn5Tabs.visibility = View.GONE
                navBtn6Menu.visibility = View.VISIBLE
            }
        }
    }
    private fun setupBottomNavigation() {
        navBtn1.setOnClickListener { handleSmartBack() }
        navBtn2.setOnClickListener {
            if (currentMode == 0) browserTabs.getOrNull(activeBrowserTab)?.goForward()
        }
        navBtn3.setOnClickListener {
            when (currentMode) {
                0 -> {
                    browserTabs.getOrNull(activeBrowserTab)?.loadUrl("about:blank")
                    browserWebContainer.visibility = View.GONE
                    browserHomeView.visibility = View.VISIBLE
                    etBrowserUrl.setText("")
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
        navBtn4Switch.setOnClickListener { showQuickModeSwitchSheet() }
        navBtn5Tabs.setOnClickListener {
            if (currentMode == 0) showBrowserTabsSheet()
        }
        navBtn6Menu.setOnClickListener {
            if (currentMode == 0) {
                SmartProFeatures.showSoulBrowserBottomMenu(
                    activity = this,
                    isBn = isBn,
                    activeWebView = browserTabs.getOrNull(activeBrowserTab),
                    onNewTab = { incog -> createNewBrowserTab(null, incog) },
                    onShowHistory = { showHistorySheet() },
                    onPickWallpaper = { pickWallpaperLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onThemeChanged = { applyThemeAndWallpaper() },
                    onSwitchToNote = { switchMode(2) },
                    onReload = { browserTabs.getOrNull(activeBrowserTab)?.reload() },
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
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(36, 32, 36, 36)
        }
        val items = listOf(
            Pair(if (isBn) "🌐 Pro Browser" else "🌐 Pro Browser", 0),
            Pair(if (isBn) "📱 Standalone WebApps" else "📱 Standalone WebApps", 1),
            Pair(if (isBn) "📝 Smart Note (Cloud)" else "📝 Smart Note (Cloud)", 2)
        )
        items.forEach { (title, mode) ->
            box.addView(TextView(this).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 14f
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_card)
                setPadding(32, 26, 32, 26)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
                setOnClickListener { dialog.dismiss(); switchMode(mode) }
            })
        }
        dialog.setContentView(box)
        dialog.show()
    }

    private fun setupBrowserControls() {
        tvEngineBadge.setOnClickListener {
            SmartProFeatures.currentSearchEngine = (SmartProFeatures.currentSearchEngine + 1) % SmartProFeatures.searchEngines.size
            applyThemeAndWallpaper()
            Toast.makeText(this, SmartProFeatures.searchEngines[SmartProFeatures.currentSearchEngine].first, Toast.LENGTH_SHORT).show()
        }
        findViewById<TextView>(R.id.btnBrowserPasteGo).setOnClickListener {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cb.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
            if (!clip.isNullOrEmpty()) loadInBrowser(clip)
        }
        findViewById<TextView>(R.id.btnBrowserReload).setOnClickListener {
            browserTabs.getOrNull(activeBrowserTab)?.reload()
        }
        etBrowserUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                loadInBrowser(etBrowserUrl.text.toString().trim())
                true
            } else false
        }
        renderSpeedDial()
    }

    private fun renderSpeedDial() {
        speedDialGrid.removeAllViews()
        val sites = listOf(
            Pair("🔍 Google", "https://google.com"),
            Pair("▶️ YouTube", "https://youtube.com"),
            Pair("📘 Facebook", "https://facebook.com"),
            Pair("🤖 ChatGPT", "https://chatgpt.com"),
            Pair("💬 WA Web", "https://whatsapp.com"),
            Pair("✈️ TG Web", "https://telegram.org"),
            Pair("📚 Wiki", "https://wikipedia.org"),
            Pair("📝 Note", "smart://note")
        )
        sites.forEach { (label, url) ->
            val cell = TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 11.5f
                gravity = Gravity.CENTER
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_card)
                setPadding(8, 24, 8, 24)
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = ViewGroup.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(8, 8, 8, 8)
                }
                setOnClickListener { if (url == "smart://note") switchMode(2) else loadInBrowser(url) }
            }
            speedDialGrid.addView(cell)
        }
    }
    private fun loadInBrowser(input: String) {
        if (input.isEmpty()) return
        val engineBase = SmartProFeatures.searchEngines[SmartProFeatures.currentSearchEngine].third
        val url = when {
            input.startsWith("http://") || input.startsWith("https://") -> input
            input.contains(".") && !input.contains(" ") -> "https://$input"
            else -> "$engineBase${Uri.encode(input)}"
        }
        browserHomeView.visibility = View.GONE
        browserWebContainer.visibility = View.VISIBLE
        browserTabs.getOrNull(activeBrowserTab)?.loadUrl(url)
    }

    inner class SmartWebBridge {
        @JavascriptInterface
        fun onInputFocused(copiedText: String) {
            runOnUiThread {
                if (currentMode == 1 && copiedText.isNotEmpty()) {
                    chipSmartPaste.text = if (isBn) "📋 পেস্ট করুন: ${copiedText.take(16)}" else "📋 Paste: ${copiedText.take(16)}"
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
    private fun createProWebView(isWebApp: Boolean, incognito: Boolean): WebView {
        return WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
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
            }
            addJavascriptInterface(SmartWebBridge(), "SmartBridge")
            CookieManager.getInstance().setAcceptCookie(!incognito)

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
                    SmartProFeatures.injectWebAppAndSmartScripts(view, isWebApp, lastSmartCopiedText)
                    if (!isWebApp && url != null && url != "about:blank") {
                        etBrowserUrl.setText(url)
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
        mode?.menu?.add(0, 9911, 0, if (isBn) "📝 Smart Note-এ সেভ" else "📝 Send to Smart Note")
            ?.setOnMenuItemClickListener {
                val activeWv = if (currentMode == 1) activeWebApps.getOrNull(currentWebAppIndex)?.webView
                else browserTabs.getOrNull(activeBrowserTab)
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
        browserTabs.add(wv)
        switchBrowserTab(browserTabs.size - 1)
        if (!url.isNullOrEmpty()) loadInBrowser(url)
    }

    private fun switchBrowserTab(index: Int) {
        if (index !in browserTabs.indices) return
        activeBrowserTab = index
        browserWebContainer.removeAllViews()
        val wv = browserTabs[index]
        browserWebContainer.addView(wv)
        navBtn5Tabs.text = "[ ${browserTabs.size} ]"
        val hasUrl = !wv.url.isNullOrEmpty() && wv.url != "about:blank"
        browserWebContainer.visibility = if (hasUrl) View.VISIBLE else View.GONE
        browserHomeView.visibility = if (!hasUrl) View.VISIBLE else View.GONE
        etBrowserUrl.setText(if (hasUrl) wv.url else "")
    }
    private fun showBrowserTabsSheet() {
        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(32, 28, 32, 32)
        }
        browserTabs.forEachIndexed { idx, wv ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_card)
                setPadding(24, 20, 20, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                setOnClickListener { dialog.dismiss(); switchBrowserTab(idx) }
            }
            val title = wv.title?.takeIf { it.isNotBlank() && it != "about:blank" } ?: (if (isBn) "হোম ট্যাব ${idx + 1}" else "Home Tab ${idx + 1}")
            row.addView(TextView(this).apply {
                text = title; setTextColor(Color.WHITE); textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (browserTabs.size > 1) {
                row.addView(TextView(this).apply {
                    text = "✕"; setTextColor(Color.parseColor("#F87171")); setPadding(16, 4, 8, 4)
                    setOnClickListener {
                        dialog.dismiss(); wv.destroy(); browserTabs.removeAt(idx)
                        switchBrowserTab((idx - 1).coerceAtLeast(0))
                    }
                })
            }
            root.addView(row)
        }
        root.addView(Button(this).apply {
            text = if (isBn) "+ নতুন ট্যাব খুলুন" else "+ Open New Tab"
            setBackgroundColor(Color.parseColor("#3B82F6")); setTextColor(Color.WHITE)
            setOnClickListener { dialog.dismiss(); createNewBrowserTab(null, false) }
        })
        dialog.setContentView(root)
        dialog.show()
    }

    private fun setupWebAppControls() {
        findViewById<Button>(R.id.btnLaunchWebApp).setOnClickListener {
            var url = findViewById<EditText>(R.id.etWebAppUrl).text.toString().trim()
            if (url.isEmpty()) return@setOnClickListener
            if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
            val name = findViewById<EditText>(R.id.etWebAppName).text.toString().trim().ifEmpty { Uri.parse(url).host ?: "WebApp" }
            saveWebAppRecord(name, url)
            findViewById<EditText>(R.id.etWebAppName).setText("")
            findViewById<EditText>(R.id.etWebAppUrl).setText("")
            openWebAppInTab(name, url)
        }
        renderSavedWebApps()
        renderWebAppTabStrip()
    }

    private fun openWebAppInTab(name: String, url: String) {
        val exist = activeWebApps.indexOfFirst { it.url == url }
        if (exist != -1) { selectWebAppTab(exist); return }
        val wv = createProWebView(true, false)
        wv.loadUrl(url)
        activeWebApps.add(WebAppItem(name, url, wv))
        selectWebAppTab(activeWebApps.size - 1)
    }

    private fun selectWebAppTab(idx: Int) {
        currentWebAppIndex = idx
        chipSmartPaste.visibility = View.GONE
        renderWebAppTabStrip()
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
                    if (sel) setTint(Color.parseColor("#3B82F6"))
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
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_card)
                setPadding(28, 22, 24, 22)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                setOnClickListener { openWebAppInTab(name, url) }
            }
            row.addView(TextView(this).apply {
                text = "📱 $name\n$url"; setTextColor(Color.WHITE); textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = "🗑"; textSize = 15f; setPadding(16, 8, 8, 8)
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
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(28, 24, 28, 28)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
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
            text = "⚡ Copy Next"
            setTextColor(Color.BLACK)
            textSize = 12f
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_pill)?.mutate()?.apply {
                setTint(Color.parseColor("#FF9800"))
            }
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
                    background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_card)
                    setPadding(22, 18, 22, 18)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                    setOnClickListener {
                        lastCopiedItemIndex = i
                        copyToSystemClipboard(txt)
                        itemObj.put("marked", true)
                        saveAndSyncNotes()
                        populateMiniItems()
                        Toast.makeText(this@MainActivity, "Copied #${i + 1} (Tap Copy Next for #${i + 2})", Toast.LENGTH_SHORT).show()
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

        val addRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 12, 0, 0) }
        val etMiniAdd = EditText(this).apply {
            hint = if (isBn) "নতুন লাইন যোগ করুন..." else "Add quick line..."
            setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#94A3B8")); textSize = 12.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnMiniAdd = Button(this).apply {
            text = "+"
            setOnClickListener {
                val v = etMiniAdd.text.toString().trim()
                if (v.isNotEmpty()) {
                    activeFolderId = activeMiniNoteFolderId
                    addLinesToActiveFolder(v)
                    etMiniAdd.setText("")
                    populateMiniItems()
                }
            }
        }
        addRow.addView(etMiniAdd); addRow.addView(btnMiniAdd)
        root.addView(addRow)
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
            if (raw.isNotEmpty()) {
                addLinesToActiveFolder(raw)
                et.setText("")
                renderFolderItems()
            }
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
            f.put("items", clean)
            saveAndSyncNotes()
            renderFolderItems()
            Toast.makeText(this, if (isBn) "ডুপ্লিকেট বাদ দেওয়া হয়েছে" else "Duplicates removed", Toast.LENGTH_SHORT).show()
        }

        findViewById<TextView>(R.id.btnNotePhotoOcr).setOnClickListener {
            pickOcrPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        findViewById<TextView>(R.id.btnNoteTools).setOnClickListener { showSmartToolsSheet() }
    }

    private fun checkCloudAndLockState() {
        val uKey = prefs.getString("cloud_ukey", null)
        if (uKey.isNullOrEmpty()) {
            noteAuthBox.visibility = View.VISIBLE
            noteWorkspace.visibility = View.GONE
            return
        }
        val pin = prefs.getString("note_pin", "") ?: ""
        if (pin.isNotEmpty() && !prefs.getBoolean("session_unlocked", false)) {
            val input = EditText(this).apply { hint = if (isBn) "গোপন পাসকোড দিন" else "Enter Passcode" }
            AlertDialog.Builder(this)
                .setTitle(if (isBn) "🔐 সিকিউরিটি লক" else "🔐 Security Lock")
                .setView(input)
                .setCancelable(false)
                .setPositiveButton("Unlock") { _, _ ->
                    if (input.text.toString() == pin) {
                        prefs.edit().putBoolean("session_unlocked", true).apply()
                        openNoteWorkspace(uKey)
                    } else {
                        Toast.makeText(this, if (isBn) "ভুল পাসকোড!" else "Wrong PIN!", Toast.LENGTH_SHORT).show()
                        switchMode(0)
                    }
                }
                .setNegativeButton("Cancel") { _, _ -> switchMode(0) }
                .show()
        } else {
            openNoteWorkspace(uKey)
        }
    }

    private fun openNoteWorkspace(uKey: String) {
        noteAuthBox.visibility = View.GONE
        noteWorkspace.visibility = View.VISIBLE
        if (activeFolderId == null) showNoteFoldersView() else renderFolderItems()
        pullNotesFromFirebase(uKey)
    }

    private fun loginOrSignupFirebase(email: String, pass: String) {
        val uKey = email.replace(Regex("[^a-z0-9]"), "_")
        val hashed = MessageDigest.getInstance("SHA-256").digest(pass.toByteArray()).joinToString("") { "%02x".format(it) }
        thread {
            try {
                val conn = URL("$fbUrl/users/$uKey.json").openConnection() as HttpURLConnection
                val resp = conn.inputStream.bufferedReader().readText()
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
                    val cloudNotes = userObj.optJSONArray("notes")
                    if (cloudNotes != null) notesArray = cloudNotes
                }
                prefs.edit().putString("cloud_ukey", uKey).putString("cloud_email", email).putBoolean("session_unlocked", true).apply()
                saveLocalNotes()
                runOnUiThread {
                    openNoteWorkspace(uKey)
                    Toast.makeText(this, if (isBn) "☁️ ক্লাউড সিঙ্ক সফল!" else "☁️ Cloud Sync Connected!", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Network Error", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun pullNotesFromFirebase(uKey: String) {
        thread {
            try {
                val txt = URL("$fbUrl/users/$uKey/notes.json").readText()
                if (txt != "null" && txt.startsWith("[")) {
                    notesArray = JSONArray(txt)
                    saveLocalNotes()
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

    private fun saveLocalNotes() {
        File(filesDir, "private_notes.json").writeText(notesArray.toString())
    }

    private fun findFolderById(id: String?): JSONObject? {
        if (id == null) return null
        for (i in 0 until notesArray.length()) {
            val obj = notesArray.getJSONObject(i)
            if (obj.getString("id") == id) return obj
        }
        return null
    }

    private fun showNoteFoldersView() {
        noteFoldersView.visibility = View.VISIBLE
        noteItemsView.visibility = View.GONE
        tvNoteHeaderTitle.text = if (showHiddenFolders) (if (isBn) "🕵️ সিক্রেট ফোল্ডার" else "🕵️ Secret Vault") else "Smart Note"
        updateBottomBarForMode()
        renderFolders()
    }

    private fun renderFolders() {
        foldersListContainer.removeAllViews()
        for (i in 0 until notesArray.length()) {
            val f = notesArray.getJSONObject(i)
            val isHidden = f.optBoolean("hidden", false)
            if (showHiddenFolders != isHidden) continue
            val id = f.getString("id")
            val title = f.getString("title")
            val items = f.getJSONArray("items")
            var marked = 0
            for (j in 0 until items.length()) if (items.getJSONObject(j).optBoolean("marked", false)) marked++

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_card)
                setPadding(28, 22, 20, 22)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                setOnClickListener {
                    activeFolderId = id
                    lastCopiedItemIndex = -1
                    noteFoldersView.visibility = View.GONE
                    noteItemsView.visibility = View.VISIBLE
                    tvNoteHeaderTitle.text = title
                    updateBottomBarForMode()
                    renderFolderItems()
                }
            }
            card.addView(TextView(this).apply {
                text = "📁 $title\n$marked / ${items.length()} marked"
                setTextColor(Color.WHITE); textSize = 13.5f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            card.addView(TextView(this).apply {
                text = "⋮"; setTextColor(Color.WHITE); textSize = 18f; setPadding(18, 6, 12, 6)
                setOnClickListener {
                    val opts = arrayOf(
                        if (isHidden) "👁️ Unhide Folder" else "🕵️ Hide Folder (Secret)",
                        "🗑️ Delete Folder"
                    )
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
            val txt = itemObj.getString("text")
            val marked = itemObj.optBoolean("marked", false)
            if (marked) markedCount++
            if (noteFilter == "unmarked" && marked) continue
            if (noteFilter == "marked" && !marked) continue

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_card)
                setPadding(22, 16, 16, 16)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
            }
            row.addView(TextView(this).apply {
                text = "${i + 1}. $txt"
                setTextColor(if (marked) Color.parseColor("#6EE7B7") else Color.WHITE)
                textSize = 13f
                setTextIsSelectable(true)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = if (marked) "✓" else "Copy"
                setTextColor(Color.BLACK)
                textSize = 11.5f
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_pill)?.mutate()?.apply {
                    setTint(Color.parseColor(if (marked) "#10B981" else "#FF9800"))
                }
                setPadding(22, 10, 22, 10)
                setOnClickListener {
                    lastCopiedItemIndex = i
                    copyToSystemClipboard(txt)
                    itemObj.put("marked", true)
                    saveAndSyncNotes()
                    renderFolderItems()
                    updateCopyNextLabel()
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
        for (i in (lastCopiedItemIndex + 1) until items.length()) {
            if (!items.getJSONObject(i).optBoolean("marked", false)) { nextIdx = i; break }
        }
        if (nextIdx == -1) {
            for (i in 0 until items.length()) {
                if (!items.getJSONObject(i).optBoolean("marked", false)) { nextIdx = i; break }
            }
        }
        if (nextIdx == -1) {
            Toast.makeText(this, if (isBn) "সব লাইন মার্ক হয়ে গেছে!" else "All lines marked!", Toast.LENGTH_SHORT).show()
            return
        }
        val it = items.getJSONObject(nextIdx)
        val txt = it.getString("text")
        lastCopiedItemIndex = nextIdx
        copyToSystemClipboard(txt)
        it.put("marked", true)
        saveAndSyncNotes()
        if (!fromMiniPopup && activeFolderId != null) renderFolderItems()
        updateCopyNextLabel()
        Toast.makeText(this, "Copied #${nextIdx + 1}: ${txt.take(20)}", Toast.LENGTH_SHORT).show()
    }

    private fun updateCopyNextLabel() {
        val f = findFolderById(activeFolderId) ?: return
        val items = f.getJSONArray("items")
        var nextIdx = -1
        for (i in (lastCopiedItemIndex + 1) until items.length()) {
            if (!items.getJSONObject(i).optBoolean("marked", false)) { nextIdx = i; break }
        }
        if (nextIdx == -1) {
            for (i in 0 until items.length()) {
                if (!items.getJSONObject(i).optBoolean("marked", false)) { nextIdx = i; break }
            }
        }
        navBtnCenterAction.text = if (nextIdx == -1) "⚡ Done" else "⚡ Copy Next #${nextIdx + 1}"
    }

    private fun addLinesToActiveFolder(raw: String) {
        val f = findFolderById(activeFolderId) ?: return
        val items = f.getJSONArray("items")
        raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            items.put(JSONObject().put("text", line).put("marked", false))
        }
        saveAndSyncNotes()
    }

    private fun saveHighlightToDefaultNote(text: String) {
        if (notesArray.length() == 0) {
            notesArray.put(JSONObject().put("id", System.currentTimeMillis().toString()).put("title", "Web Clips").put("hidden", false).put("items", JSONArray()))
        }
        val target = findFolderById(activeFolderId) ?: notesArray.getJSONObject(0)
        val items = target.getJSONArray("items")
        text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
            items.put(JSONObject().put("text", it).put("marked", false))
        }
        saveAndSyncNotes()
        Toast.makeText(this, if (isBn) "📝 Smart Note-এ সেভ হয়েছে!" else "📝 Saved to Smart Note!", Toast.LENGTH_SHORT).show()
    }
    private fun copyToSystemClipboard(txt: String) {
        lastSmartCopiedText = txt
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("SmartNote", txt))
        SmartProFeatures.injectWebAppAndSmartScripts(activeWebApps.getOrNull(currentWebAppIndex)?.webView, true, txt)
    }

    private fun processPhotoWithOcr(uri: Uri) {
        val file = saveImageLocally(uri, "ocr_${System.currentTimeMillis()}.jpg") ?: return
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(InputImage.fromFilePath(this, Uri.fromFile(file)))
            .addOnSuccessListener { res ->
                val extracted = res.text.trim()
                if (extracted.isNotEmpty()) {
                    saveHighlightToDefaultNote(extracted)
                    if (activeFolderId != null) renderFolderItems() else renderFolders()
                } else {
                    Toast.makeText(this, if (isBn) "ছবিতে কোনো লেখা পাওয়া যায়নি" else "No text found", Toast.LENGTH_SHORT).show()
                }
            }
    }

    private fun showSmartToolsSheet() {
        val opts = arrayOf(
            if (isBn) "📞 টেক্সট থেকে ফোন নম্বর আলাদা করুন" else "📞 Extract Phone Numbers",
            if (isBn) "🔗 টেক্সট থেকে লিংক আলাদা করুন" else "🔗 Extract Links",
            if (isBn) "🌐 ভাষা পরিবর্তন (বাংলা / English)" else "🌐 Switch Language (বাংলা / English)"
        )
        AlertDialog.Builder(this).setTitle("Smart Tools").setItems(opts) { _, w ->
            if (w == 2) {
                isBn = !isBn
                applyGlobalLanguage()
            } else {
                val input = EditText(this).apply { hint = if (isBn) "এখানে লেখা পেস্ট করুন..." else "Paste text here..." }
                AlertDialog.Builder(this).setView(input).setPositiveButton("Extract") { _, _ ->
                    val raw = input.text.toString()
                    val regex = if (w == 0) Regex("\\+?\\d[\\d\\s\\-]{6,15}\\d") else Regex("https?://[^\\s]+")
                    val found = regex.findAll(raw).map { it.value.trim() }.distinct().joinToString("\n")
                    if (found.isNotEmpty()) {
                        saveHighlightToDefaultNote(found)
                        if (activeFolderId != null) renderFolderItems()
                    }
                }.show()
            }
        }.show()
    }

    private fun showSmartNoteBottomMenu() {
        val opts = arrayOf(
            if (isBn) "🌐 Browser-এ যান" else "🌐 Switch to Browser",
            if (isBn) "📱 WebApps-এ যান" else "📱 Switch to WebApps",
            if (isBn) "🕵️ সিক্রেট ফোল্ডার অন/অফ" else "🕵️ Toggle Secret Folders",
            if (isBn) "🔐 পাসকোড সেট/পরিবর্তন" else "🔐 Set/Change Passcode",
            if (isBn) "🌐 ভাষা: বাংলা / English" else "🌐 Language: বাংলা / English",
            if (isBn) "🚪 ক্লাউড লগআউট" else "🚪 Cloud Logout"
        )
        AlertDialog.Builder(this).setTitle("Smart Note Menu").setItems(opts) { _, w ->
            when (w) {
                0 -> switchMode(0)
                1 -> switchMode(1)
                2 -> {
                    val pin = prefs.getString("note_pin", "") ?: ""
                    if (pin.isEmpty()) {
                        showHiddenFolders = !showHiddenFolders
                        showNoteFoldersView()
                    } else {
                        val inp = EditText(this).apply { hint = "Passcode" }
                        AlertDialog.Builder(this).setView(inp).setPositiveButton("OK") { _, _ ->
                            if (inp.text.toString() == pin) { showHiddenFolders = !showHiddenFolders; showNoteFoldersView() }
                        }.show()
                    }
                }
                3 -> {
                    val inp = EditText(this).apply { hint = if (isBn) "নতুন পাসকোড দিন" else "New Passcode" }
                    AlertDialog.Builder(this).setView(inp).setPositiveButton("Save") { _, _ ->
                        prefs.edit().putString("note_pin", inp.text.toString().trim()).apply()
                    }.show()
                }
                4 -> { isBn = !isBn; applyGlobalLanguage() }
                5 -> {
                    prefs.edit().remove("cloud_ukey").remove("session_unlocked").apply()
                    checkCloudAndLockState()
                }
            }
        }.show()
    }

    private fun saveBrowserHistory(title: String, url: String) {
        val arr = JSONArray(prefs.getString("pro_history", "[]"))
        val next = JSONArray().put(JSONObject().put("title", title).put("url", url))
        for (i in 0 until arr.length().coerceAtMost(30)) next.put(arr.getJSONObject(i))
        prefs.edit().putString("pro_history", next.toString()).apply()
    }

    private fun showHistorySheet() {
        val arr = JSONArray(prefs.getString("pro_history", "[]"))
        val titles = Array(arr.length()) { i -> arr.getJSONObject(i).getString("title") }
        AlertDialog.Builder(this).setTitle(if (isBn) "ব্রাউজার হিস্ট্রি" else "Browser History")
            .setItems(titles) { _, w -> loadInBrowser(arr.getJSONObject(w).getString("url")) }.show()
    }

    private fun saveImageLocally(uri: Uri, name: String): File? {
        return try {
            val f = File(filesDir, name)
            contentResolver.openInputStream(uri)?.use { inp -> FileOutputStream(f).use { out -> inp.copyTo(out) } }
            f
        } catch (_: Exception) { null }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.dataString?.let { url ->
                switchMode(0)
                createNewBrowserTab(url, false)
            }
        }
    }

    private fun handleSmartBack() {
        when (currentMode) {
            0 -> {
                val wv = browserTabs.getOrNull(activeBrowserTab)
                if (wv != null && wv.canGoBack()) wv.goBack()
                else if (browserWebContainer.visibility == View.VISIBLE) {
                    browserWebContainer.visibility = View.GONE
                    browserHomeView.visibility = View.VISIBLE
                }
            }
            1 -> {
                val wv = activeWebApps.getOrNull(currentWebAppIndex)?.webView
                if (wv != null && wv.canGoBack()) wv.goBack()
                else if (currentWebAppIndex != -1) selectWebAppTab(-1)
            }
            2 -> {
                if (activeFolderId != null) {
                    activeFolderId = null
                    showNoteFoldersView()
                }
            }
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentMode == 0 && browserTabs.getOrNull(activeBrowserTab)?.canGoBack() == true) {
                    browserTabs[activeBrowserTab].goBack()
                } else if (currentMode == 1 && activeWebApps.getOrNull(currentWebAppIndex)?.webView?.canGoBack() == true) {
                    activeWebApps[currentWebAppIndex].webView.goBack()
                } else if (currentMode == 2 && activeFolderId != null) {
                    activeFolderId = null
                    showNoteFoldersView()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }
}
