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

    // 0 = HyperOS Home, 1 = Browser (Mobile/Windows PC), 2 = WebApps, 3 = Smart Note
    private var currentMode = 0
    private var isWindowsPcMode = false
    private var isBn = true
    private var lastSmartCopiedText = ""
    private var lastBackPressTime = 0L
    private val clockHandler = Handler(Looper.getMainLooper())
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null

    data class BrowserTab(val webView: WebView, val incognito: Boolean, val isPcTab: Boolean)
    private val browserTabs = mutableListOf<BrowserTab>()
    private var activeBrowserTab = -1

    data class WebAppItem(val name: String, val url: String, val webView: WebView, var isDesktop: Boolean)
    private val activeWebApps = mutableListOf<WebAppItem>()
    private var currentWebAppIndex = -1

    private lateinit var bgWallpaper: ImageView
    private lateinit var themeTintOverlay: View
    private lateinit var extraDimOverlay: View

    private lateinit var launcherHomeSection: FrameLayout
    private lateinit var draggableHomeWidget: LinearLayout
    private lateinit var tvBrowserClock: TextView
    private lateinit var tvBrowserDateAll: TextView
    private lateinit var tvHomeEngineBadge: TextView
    private lateinit var etHomeCenterSearch: EditText
    private lateinit var launcherDockBar: LinearLayout

    private lateinit var browserSection: LinearLayout
    private lateinit var browserTopBar: LinearLayout
    private lateinit var tvPcModeBadge: TextView
    private lateinit var tvEngineBadge: TextView
    private lateinit var etBrowserUrl: EditText
    private lateinit var btnBrowserReload: TextView
    private lateinit var pageProgressBar: ProgressBar
    private lateinit var browserWebContainer: FrameLayout
    private lateinit var viaBtnBack: ImageView
    private lateinit var viaBtnForward: ImageView
    private lateinit var viaBtnHome: ImageView
    private lateinit var viaBtnTabs: TextView
    private lateinit var viaBtnMenu: ImageView

    private lateinit var webAppSection: FrameLayout
    private lateinit var webAppWebContainer: FrameLayout
    private lateinit var webAppCreatorView: ScrollView
    private lateinit var savedWebAppsGrid: GridLayout
    private lateinit var chipSmartPaste: TextView

    private lateinit var smartNoteSection: FrameLayout
    private lateinit var smartNoteWebView: WebView

    private lateinit var recentsOverlaySection: FrameLayout
    private lateinit var recentsCardsRow: LinearLayout
    private lateinit var btnClearAllRecents: TextView

    private lateinit var sysBtnBack: TextView
    private lateinit var sysBtnHome: TextView
    private lateinit var sysBtnRecents: TextView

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
        window.statusBarColor = Color.parseColor("#121316")
        window.navigationBarColor = Color.parseColor("#0D0E11")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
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
        setupLauncherDock()
        setupBrowserControls()
        setupWebAppControls()
        setupHtmlSmartNote()
        setupAndroid3ButtonNav()
        setupBackHandler()

        switchMode(0)
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun bindViews() {
        bgWallpaper = findViewById(R.id.bgWallpaper)
        themeTintOverlay = findViewById(R.id.themeTintOverlay)
        extraDimOverlay = findViewById(R.id.extraDimOverlay)

        launcherHomeSection = findViewById(R.id.launcherHomeSection)
        draggableHomeWidget = findViewById(R.id.draggableHomeWidget)
        tvBrowserClock = findViewById(R.id.tvBrowserClock)
        tvBrowserDateAll = findViewById(R.id.tvBrowserDateAll)
        tvHomeEngineBadge = findViewById(R.id.tvHomeEngineBadge)
        etHomeCenterSearch = findViewById(R.id.etHomeCenterSearch)
        launcherDockBar = findViewById(R.id.launcherDockBar)

        browserSection = findViewById(R.id.browserSection)
        browserTopBar = findViewById(R.id.browserTopBar)
        tvPcModeBadge = findViewById(R.id.tvPcModeBadge)
        tvEngineBadge = findViewById(R.id.tvEngineBadge)
        etBrowserUrl = findViewById(R.id.etBrowserUrl)
        btnBrowserReload = findViewById(R.id.btnBrowserReload)
        pageProgressBar = findViewById(R.id.pageProgressBar)
        browserWebContainer = findViewById(R.id.browserWebContainer)
        viaBtnBack = findViewById(R.id.viaBtnBack)
        viaBtnForward = findViewById(R.id.viaBtnForward)
        viaBtnHome = findViewById(R.id.viaBtnHome)
        viaBtnTabs = findViewById(R.id.viaBtnTabs)
        viaBtnMenu = findViewById(R.id.viaBtnMenu)

        webAppSection = findViewById(R.id.webAppSection)
        webAppWebContainer = findViewById(R.id.webAppWebContainer)
        webAppCreatorView = findViewById(R.id.webAppCreatorView)
        savedWebAppsGrid = findViewById(R.id.savedWebAppsGrid)
        chipSmartPaste = findViewById(R.id.chipSmartPaste)

        smartNoteSection = findViewById(R.id.smartNoteSection)
        smartNoteWebView = findViewById(R.id.smartNoteWebView)

        recentsOverlaySection = findViewById(R.id.recentsOverlaySection)
        recentsCardsRow = findViewById(R.id.recentsCardsRow)
        btnClearAllRecents = findViewById(R.id.btnClearAllRecents)

        sysBtnBack = findViewById(R.id.sysBtnBack)
        sysBtnHome = findViewById(R.id.sysBtnHome)
        sysBtnRecents = findViewById(R.id.sysBtnRecents)
    }

    private fun startLiveClockAndDates() {
        val ticker = object : Runnable {
            override fun run() {
                val now = Calendar.getInstance()
                tvBrowserClock.text = SimpleDateFormat("hh:mm", Locale.US).format(now.time)
                val engDate = SimpleDateFormat("EEE, MMMM d", Locale.US).format(now.time)
                val bnDate = getBanglaDateString(now)
                val hijriDate = getHijriDateString()
                tvBrowserDateAll.text = "$engDate\n$bnDate • $hijriDate"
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
        return "$day ${bnMonths[monthIdx]} $banglaYear"
    }

    private fun getHijriDateString(): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val ic = IslamicCalendar()
                val hMonths = arrayOf("মুহাররম", "সফর", "রবিউল আউয়াল", "রবিউস সানি", "জমাদিউল আউয়াল", "জমাদিউস সানি", "রজব", "শাবান", "রমজান", "শাওয়াল", "জিলকদ", "জিলহজ")
                "${ic.get(IslamicCalendar.DAY_OF_MONTH)} ${hMonths[ic.get(IslamicCalendar.MONTH).coerceIn(0, 11)]} ${ic.get(IslamicCalendar.YEAR)}"
            } else ""
        } catch (_: Exception) { "" }
    }
    private fun setupLauncherDock() {
        launcherDockBar.removeAllViews()
        data class DockApp(val glyph: String, val bgHex: String, val onClick: () -> Unit)
        val dockApps = listOf(
            // ১. Mobile Browser (Via-স্টাইল)
            DockApp("🌐", "#2563EB") { openBrowserMode(isPc = false, initialUrl = null) },
            // ২. Windows 11 PC Browser (কল সাপোর্টসহ)
            DockApp("🖥", "#0EA5E9") { openBrowserMode(isPc = true, initialUrl = "https://google.com") },
            // ৩. Social Folder (WhatsApp, Telegram, Facebook, Messenger)
            DockApp("💬", "#10B981") {
                SmartProFeatures.showSocialMediaManagerDialog(this, isBn) { name, url, isDesk ->
                    switchMode(2)
                    openWebAppInTab(name, url, isDesk)
                }
            },
            // ৪. Standalone WebApps
            DockApp("❖", "#8B5CF6") { switchMode(2) },
            // ৫. HTML Smart Note
            DockApp("✎", "#F59E0B") { switchMode(3) }
        )

        dockApps.forEach { app ->
            val slot = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener { app.onClick() }
            }
            val iconBox = TextView(this).apply {
                text = app.glyph
                setTextColor(Color.WHITE)
                textSize = 22f
                gravity = Gravity.CENTER
                background = SmartProFeatures.makeMinimalCard(app.bgHex, 16f)
                layoutParams = FrameLayout.LayoutParams(116, 116, Gravity.CENTER)
            }
            slot.addView(iconBox)
            launcherDockBar.addView(slot)
        }
    }

    private fun openBrowserMode(isPc: Boolean, initialUrl: String?) {
        isWindowsPcMode = isPc
        switchMode(1)
        tvPcModeBadge.visibility = if (isPc) View.VISIBLE else View.GONE
        val existingIdx = browserTabs.indexOfFirst { it.isPcTab == isPc }
        if (existingIdx != -1) {
            switchBrowserTab(existingIdx)
            if (!initialUrl.isNullOrEmpty()) loadInBrowser(initialUrl)
        } else {
            createNewBrowserTab(initialUrl ?: "https://google.com", false, isPc)
        }
    }

    private fun switchMode(mode: Int) {
        currentMode = mode
        recentsOverlaySection.visibility = View.GONE
        launcherHomeSection.visibility = if (mode == 0) View.VISIBLE else View.GONE
        browserSection.visibility = if (mode == 1) View.VISIBLE else View.GONE
        webAppSection.visibility = if (mode == 2) View.VISIBLE else View.GONE
        smartNoteSection.visibility = if (mode == 3) View.VISIBLE else View.GONE
    }

    fun toggleGlobalLanguageFromSettings() {
        isBn = !isBn
        applyGlobalLanguage()
    }

    private fun applyThemeAndWallpaper() {
        val (_, bgHex, accentHex) = SmartProFeatures.themes[SmartProFeatures.currentThemeIndex]
        findViewById<FrameLayout>(R.id.rootContainer).setBackgroundColor(Color.parseColor(bgHex))
        val wallFile = File(filesDir, "pro_wall.jpg")
        if (wallFile.exists()) {
            bgWallpaper.setImageBitmap(BitmapFactory.decodeFile(wallFile.absolutePath))
            themeTintOverlay.setBackgroundColor(Color.parseColor("#44121316"))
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
        etHomeCenterSearch.hint = if (isBn) "সার্চ করুন..." else "Search"
        findViewById<EditText>(R.id.etWebAppName).hint = if (isBn) "অ্যাপের নাম (যেমন: ChatGPT)" else "App Name (e.g. ChatGPT)"
        findViewById<EditText>(R.id.etWebAppUrl).hint = if (isBn) "ওয়েবসাইট লিংক পেস্ট করুন..." else "Paste website URL..."
        findViewById<Button>(R.id.btnLaunchWebApp).text = if (isBn) "Standalone WebApp খুলুন" else "Open as Standalone App"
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
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(bgHex) }
        canvas.drawRoundRect(0f, 0f, 120f, 120f, 32f, 32f, paint)
        val txtPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 56f; textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        canvas.drawText(letter, 60f, 78f, txtPaint)
        imageView.setImageBitmap(bmp)
    }

    private fun setupAndroid3ButtonNav() {
        sysBtnBack.setOnClickListener { handleSmartBack() }
        sysBtnHome.setOnClickListener {
            if (recentsOverlaySection.visibility == View.VISIBLE) {
                recentsOverlaySection.visibility = View.GONE
            }
            switchMode(0)
        }
        sysBtnRecents.setOnClickListener {
            if (recentsOverlaySection.visibility == View.VISIBLE) {
                recentsOverlaySection.visibility = View.GONE
            } else {
                showHorizontalCardRecents()
            }
        }
        btnClearAllRecents.setOnClickListener {
            browserTabs.forEach { it.webView.destroy() }
            browserTabs.clear()
            activeBrowserTab = -1
            activeWebApps.forEach { it.webView.destroy() }
            activeWebApps.clear()
            currentWebAppIndex = -1
            recentsOverlaySection.visibility = View.GONE
            switchMode(0)
            Toast.makeText(this, if (isBn) "সব রিসেন্ট অ্যাপ বন্ধ করা হয়েছে" else "All recent apps cleared", Toast.LENGTH_SHORT).show()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showHorizontalCardRecents() {
        recentsCardsRow.removeAllViews()
        data class RecentCardItem(val title: String, val badge: String, val accentHex: String, val onOpen: () -> Unit, val onClose: () -> Unit)
        val cards = mutableListOf<RecentCardItem>()

        browserTabs.forEachIndexed { idx, tab ->
            val label = tab.webView.title?.takeIf { it.isNotBlank() && it != "about:blank" } ?: if (tab.isPcTab) "Windows 11 PC" else "Mobile Browser"
            cards.add(RecentCardItem(
                title = label,
                badge = if (tab.isPcTab) "WIN 11 PC" else "BROWSER",
                accentHex = if (tab.isPcTab) "#0EA5E9" else "#2563EB",
                onOpen = {
                    recentsOverlaySection.visibility = View.GONE
                    isWindowsPcMode = tab.isPcTab
                    tvPcModeBadge.visibility = if (tab.isPcTab) View.VISIBLE else View.GONE
                    switchMode(1)
                    switchBrowserTab(idx)
                },
                onClose = {
                    tab.webView.destroy()
                    browserTabs.removeAt(idx)
                    activeBrowserTab = (browserTabs.size - 1).coerceAtLeast(-1)
                    showHorizontalCardRecents()
                }
            ))
        }

        activeWebApps.forEachIndexed { idx, app ->
            cards.add(RecentCardItem(
                title = app.name,
                badge = if (app.isDesktop) "PC APP" else "WEB APP",
                accentHex = "#10B981",
                onOpen = {
                    recentsOverlaySection.visibility = View.GONE
                    switchMode(2)
                    selectWebAppTab(idx)
                },
                onClose = {
                    app.webView.destroy()
                    activeWebApps.removeAt(idx)
                    currentWebAppIndex = (activeWebApps.size - 1).coerceAtLeast(-1)
                    showHorizontalCardRecents()
                }
            ))
        }

        cards.add(RecentCardItem(
            title = "Smart Note (HTML)",
            badge = "CLOUD NOTE",
            accentHex = "#F59E0B",
            onOpen = { recentsOverlaySection.visibility = View.GONE; switchMode(3) },
            onClose = { recentsOverlaySection.visibility = View.GONE; switchMode(0) }
        ))

        cards.forEach { card ->
            val cardBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = SmartProFeatures.makeMinimalCard("#1B1E26", 18f)
                setPadding(24, 24, 24, 24)
                layoutParams = LinearLayout.LayoutParams(540, 760).apply { marginEnd = 24 }
                setOnClickListener { card.onOpen() }
            }

            var startY = 0f
            cardBox.setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> { startY = ev.rawY; false }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = ev.rawY - startY
                        if (dy < 0) { v.translationY = dy; v.alpha = (1f + dy / 500f).coerceIn(0.2f, 1f) }
                        false
                    }
                    MotionEvent.ACTION_UP -> {
                        if (ev.rawY - startY < -180f) { card.onClose(); true }
                        else { v.animate().translationY(0f).alpha(1f).setDuration(150).start(); false }
                    }
                    else -> false
                }
            }

            val topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            topRow.addView(TextView(this).apply {
                text = card.badge
                setTextColor(Color.parseColor(card.accentHex))
                textSize = 11f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            topRow.addView(TextView(this).apply {
                text = "✕"
                setTextColor(Color.parseColor("#F87171"))
                textSize = 16f
                setPadding(12, 4, 4, 4)
                setOnClickListener { card.onClose() }
            })
            cardBox.addView(topRow)

            cardBox.addView(TextView(this).apply {
                text = card.title
                setTextColor(Color.WHITE)
                textSize = 17f
                maxLines = 2
                setPadding(0, 28, 0, 12)
            })
            cardBox.addView(TextView(this).apply {
                text = if (isBn) "খুলতে ট্যাপ করুন • বন্ধ করতে ওপরে সোয়াইপ করুন" else "Tap to open • Swipe up to close"
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 12f
            })
            recentsCardsRow.addView(cardBox)
        }
        recentsOverlaySection.visibility = View.VISIBLE
    }
    private fun openViaBrowserMenu() {
        val activeWv = browserTabs.getOrNull(activeBrowserTab)?.webView
        SmartProFeatures.showViaMinimalMenu(
            activity = this,
            isBn = isBn,
            activeWebView = activeWv,
            dimOverlay = extraDimOverlay,
            onNewTab = { incog -> createNewBrowserTab("https://google.com", incog, isWindowsPcMode) },
            onShowBookmarks = { showBookmarksSheet() },
            onAddBookmark = { addCurrentPageBookmark() },
            onShowHistory = { showGroupedHistorySheet() },
            onShowDownloads = { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) },
            onPickWallpaper = { pickWallpaperLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onThemeOrLangChanged = { applyThemeAndWallpaper() },
            onReload = { activeWv?.reload() },
            onExitApp = { finishAffinity() }
        )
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
            if (!clip.isNullOrEmpty()) {
                if (currentMode == 0) openBrowserMode(isPc = false, initialUrl = clip)
                else loadInBrowser(clip)
            }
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
                openBrowserMode(isPc = false, initialUrl = q)
                true
            } else false
        }

        viaBtnBack.setOnClickListener {
            val wv = browserTabs.getOrNull(activeBrowserTab)?.webView
            if (wv != null && wv.canGoBack()) wv.goBack() else switchMode(0)
        }
        viaBtnForward.setOnClickListener {
            val wv = browserTabs.getOrNull(activeBrowserTab)?.webView
            if (wv != null && wv.canGoForward()) wv.goForward()
        }
        viaBtnHome.setOnClickListener { switchMode(0) }
        viaBtnTabs.setOnClickListener { showPremiumTabsSheet() }
        viaBtnMenu.setOnClickListener { openViaBrowserMenu() }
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
        tab.webView.loadUrl(url)
    }

    inner class SmartWebBridge {
        @JavascriptInterface
        fun onInputFocused(copiedText: String) {
            runOnUiThread {
                if (currentMode == 2 && copiedText.isNotEmpty()) {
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
    private fun createProWebView(isWebApp: Boolean, incognito: Boolean, isWindowsPc: Boolean = false): WebView {
        return WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isScrollbarFadingEnabled = true

            settings.apply {
                javaScriptEnabled = SmartProFeatures.isJavaScriptEnabled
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
                if (isWindowsPc || (!isWebApp && SmartProFeatures.isDesktopMode)) {
                    userAgentString = SmartProFeatures.WINDOWS_11_UA
                }
            }
            addJavascriptInterface(SmartWebBridge(), "SmartBridge")
            CookieManager.getInstance().setAcceptCookie(!incognito && SmartProFeatures.isCookiesEnabled)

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
                    val pcMode = isWindowsPc || (!isWebApp && SmartProFeatures.isDesktopMode)
                    SmartProFeatures.injectSmartWebScripts(view, isWebApp, pcMode, lastSmartCopiedText)
                    if (!isWebApp && url != null && url != "about:blank") {
                        btnBrowserReload.text = "↻"
                        btnBrowserReload.setTextColor(Color.parseColor("#E2E8F0"))
                        etBrowserUrl.setText(url)
                        val tab = browserTabs.getOrNull(activeBrowserTab)
                        viaBtnForward.alpha = if (tab?.webView?.canGoForward() == true) 1.0f else 0.35f
                        if (!incognito) saveBrowserHistory(view?.title ?: url, url)
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest?) {
                    runOnUiThread {
                        if (isWindowsPc || isWebApp) {
                            request?.grant(request.resources)
                        } else {
                            request?.deny()
                        }
                    }
                }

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

    private fun createNewBrowserTab(url: String?, incognito: Boolean, isPc: Boolean) {
        val wv = createProWebView(false, incognito, isPc)
        browserTabs.add(BrowserTab(wv, incognito, isPc))
        switchBrowserTab(browserTabs.size - 1)
        if (!url.isNullOrEmpty()) loadInBrowser(url)
    }

    private fun switchBrowserTab(index: Int) {
        if (index !in browserTabs.indices) return
        activeBrowserTab = index
        browserWebContainer.removeAllViews()
        val tab = browserTabs[index]
        isWindowsPcMode = tab.isPcTab
        tvPcModeBadge.visibility = if (tab.isPcTab) View.VISIBLE else View.GONE
        browserWebContainer.addView(tab.webView)
        viaBtnTabs.text = "[ ${browserTabs.size} ]"
        etBrowserUrl.setText(tab.webView.url ?: "")
        viaBtnForward.alpha = if (tab.webView.canGoForward()) 1.0f else 0.35f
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
            val rawTitle = tab.webView.title?.takeIf { it.isNotBlank() && it != "about:blank" } ?: "New Tab"
            val badge = (if (tab.isPcTab) "[PC] " else "") + (if (tab.incognito) "[Private] " else "")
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
        btnRow.addView(slimPill(if (isBn) "+ নতুন ট্যাব" else "+ New Tab", "#2563EB") { createNewBrowserTab("https://google.com", false, isWindowsPcMode) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 10 })
        btnRow.addView(slimPill(if (isBn) "+ প্রাইভেট" else "+ Incognito", "#2A2E37") { createNewBrowserTab("https://google.com", true, isWindowsPcMode) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(btnRow)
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
            openWebAppInTab(name, url, false)
        }
        renderSavedWebApps()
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
        if (idx == -1) {
            webAppCreatorView.visibility = View.VISIBLE; webAppWebContainer.visibility = View.GONE; renderSavedWebApps()
        } else if (idx in activeWebApps.indices) {
            webAppCreatorView.visibility = View.GONE; webAppWebContainer.visibility = View.VISIBLE
            webAppWebContainer.removeAllViews(); webAppWebContainer.addView(activeWebApps[idx].webView)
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

    private fun saveBrowserHistory(title: String, url: String) {
        if (url == "about:blank") return
        val domain = Uri.parse(url).host?.removePrefix("www.") ?: "Other"
        val arr = JSONArray(prefs.getString("pro_history_v2", "[]"))
        val next = JSONArray().put(JSONObject().put("title", title).put("url", url).put("domain", domain))
        for (i in 0 until arr.length().coerceAtMost(60)) next.put(arr.getJSONObject(i))
        prefs.edit().putString("pro_history_v2", next.toString()).apply()
    }

    private fun showGroupedHistorySheet() {
        val arr = JSONArray(prefs.getString("pro_history_v2", "[]"))
        val titles = Array(arr.length()) { i -> arr.getJSONObject(i).getString("title") }
        AlertDialog.Builder(this).setTitle("History")
            .setItems(titles) { _, w -> loadInBrowser(arr.getJSONObject(w).getString("url")) }
            .setNegativeButton("Clear") { _, _ -> prefs.edit().putString("pro_history_v2", "[]").apply() }
            .show()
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
        if (intent?.action == Intent.ACTION_VIEW) intent.dataString?.let { openBrowserMode(isPc = false, initialUrl = it) }
    }

    private fun handleSmartBack() {
        if (recentsOverlaySection.visibility == View.VISIBLE) {
            recentsOverlaySection.visibility = View.GONE
            return
        }
        when (currentMode) {
            1 -> {
                val wv = browserTabs.getOrNull(activeBrowserTab)?.webView
                if (wv != null && wv.canGoBack()) wv.goBack() else switchMode(0)
            }
            2 -> {
                val wv = activeWebApps.getOrNull(currentWebAppIndex)?.webView
                if (wv != null && wv.canGoBack()) wv.goBack()
                else if (currentWebAppIndex != -1) selectWebAppTab(-1)
                else switchMode(0)
            }
            3 -> {
                if (smartNoteWebView.canGoBack()) smartNoteWebView.goBack() else switchMode(0)
            }
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackPressTime < 2000) finishAffinity()
                else {
                    lastBackPressTime = now
                    Toast.makeText(this, if (isBn) "অ্যাপ বন্ধ করতে আবার ব্যাক চাপুন" else "Press back again to exit", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleSmartBack()
        })
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }
}
