package com.smart.webbrowser

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.icu.util.IslamicCalendar
import android.net.Uri
import android.os.*
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE) }

    private var currentMode = 0
    private var isWindowsPcMode = false
    private var isSmartNoteOpened = false
    private var openedFromSocialFolder = false
    private var isBn = true
    private var isMouseCursorEnabled = false
    private var trackpadSpeedMultiplier = 1.5f
    private var trackpadSizeStage = 0
    private var lastSmartCopiedText = ""
    private var lastBackPressTime = 0L
    private var currentHomePageIndex = 0
    private var homeAnimStyle = 0
    private val clockHandler = Handler(Looper.getMainLooper())
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null

    data class BrowserTab(val webView: WebView, val incognito: Boolean, val isPcTab: Boolean)
    private val browserTabs = mutableListOf<BrowserTab>()
    private var activeBrowserTab = -1

    data class WebAppItem(val name: String, val url: String, val webView: WebView, var isDesktop: Boolean)
    private val activeWebApps = mutableListOf<WebAppItem>()
    private var currentWebAppIndex = -1

    private lateinit var smartVideoPlayer: SmartVideoPlayer
    private lateinit var bgWallpaper: ImageView
    private lateinit var themeTintOverlay: View
    private lateinit var extraDimOverlay: View

    private lateinit var launcherHomeSection: FrameLayout
    private lateinit var tvBrowserClock: TextView
    private lateinit var tvBrowserDateAll: TextView
    private lateinit var tvWeatherTemp: TextView
    private lateinit var tvWeatherCity: TextView
    private lateinit var btnHomeGlobalSettings: TextView
    private lateinit var homePagesContainer: FrameLayout
    private lateinit var tvHomePageDots: TextView
    private lateinit var homeLongPressBar: LinearLayout
    private lateinit var tvHomeEngineBadge: TextView
    private lateinit var etHomeCenterSearch: EditText
    private lateinit var launcherDockBar: LinearLayout
    private lateinit var browserSection: LinearLayout
    private lateinit var windowsTopTabStrip: HorizontalScrollView
    private lateinit var windowsTabsContainer: LinearLayout
    private lateinit var browserTopBar: LinearLayout
    private lateinit var viaBrowserBottomBar: LinearLayout
    private lateinit var tvPcModeBadge: TextView
    private lateinit var tvEngineBadge: TextView
    private lateinit var etBrowserUrl: EditText
    private lateinit var btnBrowserClearUrl: TextView
    private lateinit var btnToggleMouseCursor: ImageView
    private lateinit var virtualMousePointer: ImageView
    private lateinit var laptopTrackpadBox: LinearLayout
    private lateinit var trackpadDragHeader: LinearLayout
    private lateinit var btnTrackpadSpeed: TextView
    private lateinit var btnTrackpadResize: TextView
    private lateinit var trackpadTouchArea: FrameLayout
    private lateinit var btnTrackpadLeftClick: TextView
    private lateinit var btnTrackpadRightClick: TextView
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
    private lateinit var btnWebAppQuickPill: TextView
    private lateinit var webAppCreatorView: ScrollView
    private lateinit var savedWebAppsGrid: GridLayout
    private lateinit var chipSmartPaste: TextView

    private lateinit var smartNoteSection: FrameLayout
    private lateinit var smartNoteWebView: WebView
    private lateinit var videoPlayerSection: FrameLayout
    private lateinit var floatingOverlayContainer: FrameLayout

    private lateinit var recentsOverlaySection: FrameLayout
    private lateinit var recentsCardsRow: LinearLayout
    private lateinit var btnClearAllRecents: TextView

    private lateinit var androidSystemNavBar: LinearLayout
    private lateinit var navCornerOrb: TextView
    private lateinit var sysBtnBack: TextView
    private lateinit var sysBtnHome: TextView
    private lateinit var sysBtnRecents: TextView
    private lateinit var sysBtnHideNav: TextView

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
        try {
            setContentView(R.layout.activity_main)

            isBn = prefs.getString("lang", "bn") == "bn"
            homeAnimStyle = prefs.getInt("home_anim_style", 0)
            SmartProFeatures.currentThemeIndex = prefs.getInt("theme_idx", 0)
            SmartProFeatures.currentSearchEngine = prefs.getInt("search_idx", 0)
            SmartProFeatures.appFontStyleIndex = prefs.getInt("app_font_style", 0)
            SmartProFeatures.isAppLockEnabled = prefs.getBoolean("app_lock", false)
            SmartProFeatures.isUseGoogleAsBrowserHome = prefs.getBoolean("google_home", false)

            bindViews()
            setupGaplessWindowInsets()

            smartVideoPlayer = SmartVideoPlayer(
                activity = this, isBn = isBn,
                fullContainer = videoPlayerSection, floatingContainer = floatingOverlayContainer,
                onSwitchToFullMode = { switchMode(4) },
                onExitFullMode = { if (currentMode == 4) switchMode(0) }
            )

            applyThemeAndWallpaper()
            applyGlobalLanguage()
            startLiveClockAndDates()
            fetchLiveWeather()
            setupMultiPageHomeLauncher()
            setupLauncherDock()
            setupBrowserControls()
            setupLaptopTrackpad()
            setupWebAppControls()
            setupHtmlSmartNote()
            setupCornerOrb3ButtonNav()
            setupBackHandler()
            requestRuntimeMediaPermissions()

            if (SmartProFeatures.isAppLockEnabled) {
                SmartProFeatures.authenticateAppLock(this, isBn) { switchMode(0); handleIncomingIntent(intent) }
            } else {
                switchMode(0); handleIncomingIntent(intent)
            }
        } catch (e: Exception) {
            setContentView(TextView(this).apply {
                text = "STARTUP INFO:\n${android.util.Log.getStackTraceString(e)}"
                setTextColor(Color.WHITE); setBackgroundColor(Color.BLACK); setPadding(40, 80, 40, 40); textSize = 12f
            })
        }
    }

    private fun setupGaplessWindowInsets() {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.parseColor("#0D0E11")
        val rootView = findViewById<FrameLayout>(R.id.rootContainer)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            val sysBars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            launcherHomeSection.setPadding(32, sysBars.top + 8, 32, 12)
            browserSection.setPadding(0, sysBars.top, 0, 0)
            webAppSection.setPadding(0, sysBars.top, 0, 0)
            smartNoteSection.setPadding(0, sysBars.top, 0, 0)
            videoPlayerSection.setPadding(0, sysBars.top, 0, 0)
            androidSystemNavBar.layoutParams.height = (36 * resources.displayMetrics.density).toInt() + sysBars.bottom
            androidSystemNavBar.setPadding(0, 0, 0, sysBars.bottom)
            insets
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::smartVideoPlayer.isInitialized) {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cb.primaryClip?.getItemAt(0)?.text?.toString()
            smartVideoPlayer.onNewClipboardLinkCopied(clip)
        }
    }

    private fun bindViews() {
        bgWallpaper = findViewById(R.id.bgWallpaper)
        themeTintOverlay = findViewById(R.id.themeTintOverlay)
        extraDimOverlay = findViewById(R.id.extraDimOverlay)

        launcherHomeSection = findViewById(R.id.launcherHomeSection)
        tvBrowserClock = findViewById(R.id.tvBrowserClock)
        tvBrowserDateAll = findViewById(R.id.tvBrowserDateAll)
        tvWeatherTemp = findViewById(R.id.tvWeatherTemp)
        tvWeatherCity = findViewById(R.id.tvWeatherCity)
        btnHomeGlobalSettings = findViewById(R.id.btnHomeGlobalSettings)
        homePagesContainer = findViewById(R.id.homePagesContainer)
        tvHomePageDots = findViewById(R.id.tvHomePageDots)
        homeLongPressBar = findViewById(R.id.homeLongPressBar)
        tvHomeEngineBadge = findViewById(R.id.tvHomeEngineBadge)
        etHomeCenterSearch = findViewById(R.id.etHomeCenterSearch)
        launcherDockBar = findViewById(R.id.launcherDockBar)

        browserSection = findViewById(R.id.browserSection)
        windowsTopTabStrip = findViewById(R.id.windowsTopTabStrip)
        windowsTabsContainer = findViewById(R.id.windowsTabsContainer)
        browserTopBar = findViewById(R.id.browserTopBar)
        viaBrowserBottomBar = findViewById(R.id.viaBrowserBottomBar)
        tvPcModeBadge = findViewById(R.id.tvPcModeBadge)
        tvEngineBadge = findViewById(R.id.tvEngineBadge)
        etBrowserUrl = findViewById(R.id.etBrowserUrl)
        btnBrowserClearUrl = findViewById(R.id.btnBrowserClearUrl)
        btnToggleMouseCursor = findViewById(R.id.btnToggleMouseCursor)
        virtualMousePointer = findViewById(R.id.virtualMousePointer)
        laptopTrackpadBox = findViewById(R.id.laptopTrackpadBox)
        trackpadDragHeader = findViewById(R.id.trackpadDragHeader)
        btnTrackpadSpeed = findViewById(R.id.btnTrackpadSpeed)
        btnTrackpadResize = findViewById(R.id.btnTrackpadResize)
        trackpadTouchArea = findViewById(R.id.trackpadTouchArea)
        btnTrackpadLeftClick = findViewById(R.id.btnTrackpadLeftClick)
        btnTrackpadRightClick = findViewById(R.id.btnTrackpadRightClick)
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
        btnWebAppQuickPill = findViewById(R.id.btnWebAppQuickPill)
        webAppCreatorView = findViewById(R.id.webAppCreatorView)
        savedWebAppsGrid = findViewById(R.id.savedWebAppsGrid)
        chipSmartPaste = findViewById(R.id.chipSmartPaste)

        smartNoteSection = findViewById(R.id.smartNoteSection)
        smartNoteWebView = findViewById(R.id.smartNoteWebView)
        videoPlayerSection = findViewById(R.id.videoPlayerSection)
        floatingOverlayContainer = findViewById(R.id.floatingOverlayContainer)

        recentsOverlaySection = findViewById(R.id.recentsOverlaySection)
        recentsCardsRow = findViewById(R.id.recentsCardsRow)
        btnClearAllRecents = findViewById(R.id.btnClearAllRecents)

        androidSystemNavBar = findViewById(R.id.androidSystemNavBar)
        navCornerOrb = findViewById(R.id.navCornerOrb)
        sysBtnBack = findViewById(R.id.sysBtnBack)
        sysBtnHome = findViewById(R.id.sysBtnHome)
        sysBtnRecents = findViewById(R.id.sysBtnRecents)
        sysBtnHideNav = findViewById(R.id.sysBtnHideNav)
    }

    private fun fetchLiveWeather() {
        Thread {
            try {
                val api = "https://" + "https://open-meteo.com"
                val jsonStr = URL(api).readText()
                val temp = JSONObject(jsonStr).getJSONObject("current_weather").getDouble("temperature").toInt()
                runOnUiThread {
                    tvWeatherTemp.text = "${temp}°C ☀"
                    tvWeatherCity.text = if (isBn) "বাংলাদেশ • লাইভ" else "Bangladesh • Live"
                }
            } catch (_: Exception) {}
        }.start()
    }

    private fun startLiveClockAndDates() {
        val ticker = object : Runnable {
            override fun run() {
                val now = Calendar.getInstance()
                tvBrowserClock.text = SimpleDateFormat("hh:mm", Locale.US).format(now.time)
                val engDate = SimpleDateFormat("EEE, MMMM d", Locale.US).format(now.time)
                val bnMonths = arrayOf("বৈশাখ", "জ্যৈষ্ঠ", "আষাঢ়", "শ্রাবণ", "ভাদ্র", "আশ্বিন", "কার্তিক", "অগ্রহায়ণ", "পৌষ", "মাঘ", "ফাল্গুন", "চৈত্র")
                val dayOfYear = now.get(Calendar.DAY_OF_YEAR)
                val banglaYear = now.get(Calendar.YEAR) - if (dayOfYear < 104) 594 else 593
                val shifted = if (dayOfYear >= 104) dayOfYear - 104 else dayOfYear + 261
                val bnDate = "${(shifted % 30) + 1} ${bnMonths[(shifted / 30).coerceIn(0, 11)]} $banglaYear"
                val hijriDate = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        val ic = IslamicCalendar()
                        val hMonths = arrayOf("মুহাররম", "সফর", "রবিউল আউয়াল", "রবিউস সানি", "জমাদিউল আউয়াল", "জমাদিউস সানি", "রজব", "শাবান", "রমজান", "শাওয়াল", "জিলকদ", "জিলহজ")
                        "${ic.get(IslamicCalendar.DAY_OF_MONTH)} ${hMonths[ic.get(IslamicCalendar.MONTH).coerceIn(0, 11)]}"
                    } else ""
                } catch (_: Exception) { "" }
                tvBrowserDateAll.text = "$engDate\n$bnDate • $hijriDate"
                clockHandler.postDelayed(this, 10000)
            }
        }
        clockHandler.post(ticker)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupMultiPageHomeLauncher() {
        btnHomeGlobalSettings.setOnClickListener {
            SmartProFeatures.showGlobalHomeSettings(
                activity = this, isBn = isBn,
                onPickWallpaper = { pickWallpaperLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onChanged = { applyThemeAndWallpaper(); renderActiveHomePage(); renderSavedWebApps() }
            )
        }

        var downX = 0f; var longPressTriggered = false
        val longPressRunnable = Runnable { longPressTriggered = true; homeLongPressBar.visibility = View.VISIBLE }

        homePagesContainer.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { downX = ev.rawX; longPressTriggered = false; clockHandler.postDelayed(longPressRunnable, 550); true }
                MotionEvent.ACTION_MOVE -> { if (kotlin.math.abs(ev.rawX - downX) > 25f) clockHandler.removeCallbacks(longPressRunnable); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    clockHandler.removeCallbacks(longPressRunnable)
                    val dx = ev.rawX - downX; val totalPages = getHomePagesArray().length()
                    if (!longPressTriggered && kotlin.math.abs(dx) > 85f) {
                        if (dx < 0 && currentHomePageIndex < totalPages - 1) animatePageChange(1)
                        else if (dx > 0 && currentHomePageIndex > 0) animatePageChange(-1)
                    } else if (!longPressTriggered && homeLongPressBar.visibility == View.VISIBLE) {
                        homeLongPressBar.visibility = View.GONE
                    }
                    true
                }
                else -> false
            }
        }

        findViewById<TextView>(R.id.btnHomeAddPage).setOnClickListener {
            val pages = getHomePagesArray(); pages.put(JSONArray())
            prefs.edit().putString("home_pages_v2", pages.toString()).apply()
            SmartCloudBackup.syncSelectedToFirebase(this, isBn, false)
            currentHomePageIndex = pages.length() - 1; homeLongPressBar.visibility = View.GONE
            renderActiveHomePage()
        }
        findViewById<View>(R.id.btnHomeDeletePage).setOnClickListener {
            val pages = getHomePagesArray()
            if (pages.length() <= 1) return@setOnClickListener
            pages.remove(currentHomePageIndex); prefs.edit().putString("home_pages_v2", pages.toString()).apply()
            SmartCloudBackup.syncSelectedToFirebase(this, isBn, false)
            currentHomePageIndex = (currentHomePageIndex - 1).coerceAtLeast(0); homeLongPressBar.visibility = View.GONE
            renderActiveHomePage()
        }
        findViewById<TextView>(R.id.btnHomeAddShortcut).setOnClickListener {
            homeLongPressBar.visibility = View.GONE; showAddHomeShortcutDialog()
        }
        findViewById<TextView>(R.id.btnHomeAnimStyle).setOnClickListener {
            val styles = listOf("Smooth Slide", "3D Depth Zoom", "Card Flip")
            SmartProFeatures.showDarkOptionSheet(this, "Page Transition Effect", styles, homeAnimStyle) { w ->
                homeAnimStyle = w; prefs.edit().putInt("home_anim_style", w).apply()
            }
        }
        renderActiveHomePage()
    }

    private fun animatePageChange(dir: Int) {
        val outX = if (dir > 0) -280f else 280f
        when (homeAnimStyle) {
            1 -> homePagesContainer.animate().scaleX(0.82f).scaleY(0.82f).alpha(0f).setDuration(220).withEndAction {
                currentHomePageIndex += dir; renderActiveHomePage()
                homePagesContainer.scaleX = 1.15f; homePagesContainer.scaleY = 1.15f
                homePagesContainer.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(260).start()
            }.start()
            2 -> homePagesContainer.animate().rotationY(if (dir > 0) -45f else 45f).alpha(0f).setDuration(220).withEndAction {
                currentHomePageIndex += dir; renderActiveHomePage()
                homePagesContainer.rotationY = if (dir > 0) 45f else -45f
                homePagesContainer.animate().rotationY(0f).alpha(1f).setDuration(260).start()
            }.start()
            else -> homePagesContainer.animate().translationX(outX).alpha(0f).setDuration(210).withEndAction {
                currentHomePageIndex += dir; renderActiveHomePage()
                homePagesContainer.translationX = -outX
                homePagesContainer.animate().translationX(0f).alpha(1f).setDuration(250).start()
            }.start()
        }
    }
    private fun getHomePagesArray(): JSONArray {
        val defaultPages = """[[
            {"name":"Google","url":"https://google.com"},
            {"name":"YouTube","url":"https://youtube.com"},
            {"name":"Facebook","url":"https://facebook.com"},
            {"name":"ChatGPT","url":"https://chatgpt.com"}
        ]]"""
        return JSONArray(prefs.getString("home_pages_v2", defaultPages))
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun renderActiveHomePage() {
        val pages = getHomePagesArray()
        if (currentHomePageIndex >= pages.length()) currentHomePageIndex = 0
        tvHomePageDots.text = List(pages.length()) { i -> if (i == currentHomePageIndex) "●" else "○" }.joinToString("  ")

        homePagesContainer.removeAllViews()
        val grid = GridLayout(this).apply {
            columnCount = 4
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val items = pages.getJSONArray(currentHomePageIndex)
        val colWidth = (resources.displayMetrics.widthPixels - 80) / 4
        val tf = getSelectedAppTypeface()

        for (i in 0 until items.length()) {
            val obj = items.getJSONObject(i)
            val name = obj.getString("name"); val url = obj.getString("url")
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(6, 12, 6, 12)
                layoutParams = GridLayout.LayoutParams().apply { width = colWidth; height = ViewGroup.LayoutParams.WRAP_CONTENT }
            }
            var isDragging = false; var dX = 0f; var dY = 0f; var startRawX = 0f
            val dragRunnable = Runnable { isDragging = true; cell.scaleX = 1.15f; cell.scaleY = 1.15f; cell.alpha = 0.85f }

            cell.setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> { isDragging = false; startRawX = ev.rawX; dX = v.translationX - ev.rawX; dY = v.translationY - ev.rawY; clockHandler.postDelayed(dragRunnable, 420); true }
                    MotionEvent.ACTION_MOVE -> {
                        if (!isDragging && kotlin.math.abs(ev.rawX - startRawX) > 20f) clockHandler.removeCallbacks(dragRunnable)
                        if (isDragging) { v.translationX = ev.rawX + dX; v.translationY = ev.rawY + dY }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        clockHandler.removeCallbacks(dragRunnable)
                        if (isDragging) {
                            v.scaleX = 1f; v.scaleY = 1f; v.alpha = 1f
                            val screenW = resources.displayMetrics.widthPixels
                            if (ev.rawX > screenW - 90 && currentHomePageIndex < pages.length() - 1) {
                                items.remove(i); pages.getJSONArray(currentHomePageIndex + 1).put(obj)
                                prefs.edit().putString("home_pages_v2", pages.toString()).apply()
                                SmartCloudBackup.syncSelectedToFirebase(this, isBn, false)
                                currentHomePageIndex += 1; renderActiveHomePage()
                            } else if (ev.rawX < 90 && currentHomePageIndex > 0) {
                                items.remove(i); pages.getJSONArray(currentHomePageIndex - 1).put(obj)
                                prefs.edit().putString("home_pages_v2", pages.toString()).apply()
                                SmartCloudBackup.syncSelectedToFirebase(this, isBn, false)
                                currentHomePageIndex -= 1; renderActiveHomePage()
                            } else {
                                val targetCol = (ev.rawX / colWidth).toInt().coerceIn(0, items.length() - 1)
                                if (targetCol != i) {
                                    val tmp = items.getJSONObject(targetCol); items.put(targetCol, obj); items.put(i, tmp)
                                    prefs.edit().putString("home_pages_v2", pages.toString()).apply()
                                    SmartCloudBackup.syncSelectedToFirebase(this, isBn, false)
                                }
                                renderActiveHomePage()
                            }
                        } else if (kotlin.math.abs(ev.rawX - startRawX) < 18f) {
                            openBrowserMode(isPc = false, initialUrl = url)
                        }
                        true
                    }
                    else -> false
                }
            }

            val iconFrame = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(110, 110); background = SmartProFeatures.makeMinimalCard("#222631", 18f); setPadding(18, 18, 18, 18) }
            val img = ImageView(this).apply { layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
            loadHighResFavicon(url, img); iconFrame.addView(img); cell.addView(iconFrame)
            cell.addView(TextView(this).apply { text = name; typeface = tf; setTextColor(Color.WHITE); textSize = 11.5f; gravity = Gravity.CENTER; maxLines = 1; setPadding(0, 6, 0, 0) })
            grid.addView(cell)
        }
        homePagesContainer.addView(grid)
    }
    private fun getSelectedAppTypeface(): Typeface {
        return when (SmartProFeatures.appFontStyleIndex) {
            1 -> Typeface.SERIF
            2 -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
    }

    private fun showAddHomeShortcutDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 24, 44, 12) }
        val etName = EditText(this).apply { hint = if (isBn) "সাইটের নাম" else "Shortcut Name" }
        val etUrl = EditText(this).apply { hint = "https://..." }
        box.addView(etName); box.addView(etUrl)
        AlertDialog.Builder(this).setTitle(if (isBn) "হোম স্ক্রিনে যোগ করুন" else "Add to Home Screen").setView(box)
            .setPositiveButton(if (isBn) "যোগ করুন" else "Add") { _, _ ->
                val n = etName.text.toString().trim(); var u = etUrl.text.toString().trim()
                if (n.isNotEmpty() && u.isNotEmpty()) {
                    if (!u.startsWith("http")) u = "https://$u"
                    val pages = getHomePagesArray()
                    pages.getJSONArray(currentHomePageIndex).put(JSONObject().put("name", n).put("url", u))
                    prefs.edit().putString("home_pages_v2", pages.toString()).apply()
                    SmartCloudBackup.syncSelectedToFirebase(this, isBn, false)
                    renderActiveHomePage()
                }
            }.setNegativeButton(if (isBn) "বাতিল" else "Cancel", null).show()
    }

    private fun setupLauncherDock() {
        launcherDockBar.removeAllViews()
        data class DockApp(val glyph: String?, val iconRes: Int?, val bgHex: String, val onClick: () -> Unit)
        val dockApps = listOf(
            DockApp("🌐", null, "#2563EB") { openBrowserMode(isPc = false, initialUrl = null) },
            DockApp("🖥", null, "#0EA5E9") { openBrowserMode(isPc = true, initialUrl = null) },
            DockApp(null, R.drawable.ic_video_player, "#E11D48") { smartVideoPlayer.openPlayerHub() },
            DockApp("💬", null, "#10B981") {
                SmartProFeatures.showSocialMediaManagerDialog(this, isBn) { name, url, isDesk, isClone ->
                    openedFromSocialFolder = true; switchMode(2); openWebAppInTab(name, url, isDesk, isClone)
                }
            },
            DockApp("❖", null, "#8B5CF6") { openedFromSocialFolder = false; switchMode(2); selectWebAppTab(-1) },
            DockApp("✎", null, "#F59E0B") { switchMode(3) }
        )
        dockApps.forEach { app ->
            val slot = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener { app.onClick() }
            }
            if (app.iconRes != null) {
                val box = FrameLayout(this).apply {
                    background = SmartProFeatures.makeMinimalCard(app.bgHex, 16f); setPadding(22, 22, 22, 22)
                    layoutParams = FrameLayout.LayoutParams(108, 108, Gravity.CENTER)
                }
                box.addView(ImageView(this).apply { setImageResource(app.iconRes) }); slot.addView(box)
            } else {
                slot.addView(TextView(this).apply {
                    text = app.glyph; setTextColor(Color.WHITE); textSize = 20f; gravity = Gravity.CENTER
                    background = SmartProFeatures.makeMinimalCard(app.bgHex, 16f)
                    layoutParams = FrameLayout.LayoutParams(108, 108, Gravity.CENTER)
                })
            }
            launcherDockBar.addView(slot)
        }
    }

    private fun openBrowserMode(isPc: Boolean, initialUrl: String?) {
        isWindowsPcMode = isPc; switchMode(1)
        tvPcModeBadge.visibility = if (isPc) View.VISIBLE else View.GONE
        windowsTopTabStrip.visibility = if (isPc) View.VISIBLE else View.GONE
        val existingIdx = browserTabs.indexOfFirst { it.isPcTab == isPc }
        if (existingIdx != -1) {
            switchBrowserTab(existingIdx)
            if (!initialUrl.isNullOrEmpty()) loadInBrowser(initialUrl)
        } else createNewBrowserTab(initialUrl, false, isPc)
        renderWindowsTopTabStrip()
    }

    private fun switchMode(mode: Int) {
        currentMode = mode; if (mode == 3) isSmartNoteOpened = true
        recentsOverlaySection.visibility = View.GONE; homeLongPressBar.visibility = View.GONE
        launcherHomeSection.visibility = if (mode == 0) View.VISIBLE else View.GONE
        browserSection.visibility = if (mode == 1) View.VISIBLE else View.GONE
        webAppSection.visibility = if (mode == 2) View.VISIBLE else View.GONE
        smartNoteSection.visibility = if (mode == 3) View.VISIBLE else View.GONE
        videoPlayerSection.visibility = if (mode == 4) View.VISIBLE else View.GONE
        val showWall = (mode == 0 || mode == 2)
        bgWallpaper.visibility = if (showWall) View.VISIBLE else View.GONE
        themeTintOverlay.visibility = if (showWall) View.VISIBLE else View.GONE
    }

    fun toggleGlobalLanguageFromSettings() { isBn = !isBn; applyGlobalLanguage(); SmartCloudBackup.syncSelectedToFirebase(this, isBn, false) }
    fun saveAppLockState(enabled: Boolean) { prefs.edit().putBoolean("app_lock", enabled).apply() }
    fun saveHomeModeState(useGoogle: Boolean) { prefs.edit().putBoolean("google_home", useGoogle).apply() }
    fun saveFontStyleState(idx: Int) { prefs.edit().putInt("app_font_style", idx).apply(); SmartCloudBackup.syncSelectedToFirebase(this, isBn, false) }

    private fun applyThemeAndWallpaper() {
        val (_, bgHex, accentHex) = SmartProFeatures.themes[SmartProFeatures.currentThemeIndex]
        findViewById<FrameLayout>(R.id.rootContainer).setBackgroundColor(Color.parseColor(bgHex))
        val wallFile = File(filesDir, "pro_wall.jpg")
        if (wallFile.exists()) {
            bgWallpaper.setImageBitmap(BitmapFactory.decodeFile(wallFile.absolutePath))
            themeTintOverlay.setBackgroundColor(Color.parseColor("#33121316"))
        } else { bgWallpaper.setImageDrawable(null); themeTintOverlay.setBackgroundColor(Color.TRANSPARENT) }
        val badge = SmartProFeatures.searchEngines[SmartProFeatures.currentSearchEngine].second
        tvEngineBadge.text = badge; tvEngineBadge.setTextColor(Color.parseColor(accentHex))
        tvHomeEngineBadge.text = badge; tvHomeEngineBadge.setTextColor(Color.parseColor(accentHex))
        val tf = getSelectedAppTypeface()
        tvBrowserClock.typeface = tf; tvBrowserDateAll.typeface = tf
        prefs.edit().putInt("theme_idx", SmartProFeatures.currentThemeIndex).putInt("search_idx", SmartProFeatures.currentSearchEngine).apply()
    }

    private fun applyGlobalLanguage() {
        prefs.edit().putString("lang", if (isBn) "bn" else "en").apply()
        etBrowserUrl.hint = if (isBn) "সার্চ করুন বা ওয়েবসাইট লিংক দিন..." else "Search or type URL..."
        etHomeCenterSearch.hint = if (isBn) "সার্চ করুন..." else "Search"
        findViewById<EditText>(R.id.etWebAppName).hint = if (isBn) "অ্যাপের নাম (যেমন: ChatGPT)" else "App Name (e.g. ChatGPT)"
        findViewById<EditText>(R.id.etWebAppUrl).hint = if (isBn) "ওয়েবসাইট লিংক পেস্ট করুন..." else "Paste website URL..."
        findViewById<Button>(R.id.btnLaunchWebApp).text = if (isBn) "Standalone WebApp খুলুন" else "Open as Standalone App"
    }
    @SuppressLint("ClickableViewAccessibility")
    private fun setupLaptopTrackpad() {
        btnToggleMouseCursor.setOnClickListener {
            isMouseCursorEnabled = !isMouseCursorEnabled
            if (isMouseCursorEnabled) {
                virtualMousePointer.visibility = View.VISIBLE
                laptopTrackpadBox.visibility = View.VISIBLE
                virtualMousePointer.x = (browserSection.width / 2f).coerceAtLeast(180f)
                virtualMousePointer.y = (browserSection.height / 3f).coerceAtLeast(200f)
                btnToggleMouseCursor.alpha = 1.0f
            } else {
                virtualMousePointer.visibility = View.GONE
                laptopTrackpadBox.visibility = View.GONE
                btnToggleMouseCursor.alpha = 0.45f
            }
        }

        laptopTrackpadBox.removeAllViews()
        laptopTrackpadBox.setBackgroundColor(Color.TRANSPARENT)
        val d = resources.displayMetrics.density
        laptopTrackpadBox.layoutParams = (laptopTrackpadBox.layoutParams as FrameLayout.LayoutParams).apply {
            width = (185 * d).toInt(); height = (195 * d).toInt()
        }

        val rootFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.parseColor("#0D0F172A"))
                cornerRadius = 12 * d
                setStroke((1.5f * d).toInt(), Color.parseColor("#6638BDF8"))
            }
        }

        val outerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val leftMainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        val rightWheelCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams((34 * d).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.parseColor("#260F172A"))
                setStroke((1 * d).toInt(), Color.parseColor("#8838BDF8"))
            }
        }

        val btnPlus = TextView(this).apply { text = "+"; setTextColor(Color.parseColor("#38BDF8")); textSize = 15f; gravity = Gravity.CENTER; setPadding(0, 4, 0, 2) }
        val wheelStrip = View(this).apply { layoutParams = LinearLayout.LayoutParams((4 * d).toInt(), 0, 1f).apply { setMargins(0, 4, 0, 4) }; setBackgroundColor(Color.parseColor("#94A3B8")) }
        val btnMinus = TextView(this).apply { text = "−"; setTextColor(Color.parseColor("#FF9800")); textSize = 15f; gravity = Gravity.CENTER; setPadding(0, 2, 0, 4) }
        val btnCornerMove = TextView(this).apply {
            text = "✥"; setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (32 * d).toInt())
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.parseColor("#661E293B")); setStroke((1 * d).toInt(), Color.parseColor("#9938BDF8"))
            }
        }
        rightWheelCol.addView(btnPlus); rightWheelCol.addView(wheelStrip); rightWheelCol.addView(btnMinus); rightWheelCol.addView(btnCornerMove)

        btnPlus.setOnClickListener { browserTabs.getOrNull(activeBrowserTab)?.webView?.zoomIn() }
        btnMinus.setOnClickListener { browserTabs.getOrNull(activeBrowserTab)?.webView?.zoomOut() }

        var wheelY = 0f
        rightWheelCol.setOnTouchListener { _, ev ->
            val wv = browserTabs.getOrNull(activeBrowserTab)?.webView ?: return@setOnTouchListener false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { wheelY = ev.rawY; true }
                MotionEvent.ACTION_MOVE -> { wv.scrollBy(0, ((wheelY - ev.rawY) * 2.5f).toInt()); wheelY = ev.rawY; true }
                else -> false
            }
        }
        var moveDx = 0f; var moveDy = 0f
        val moveDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                trackpadSpeedMultiplier = if (trackpadSpeedMultiplier == 1.5f) 2.3f else if (trackpadSpeedMultiplier == 2.3f) 3.2f else 1.5f
                Toast.makeText(this@MainActivity, "Cursor Speed: ${trackpadSpeedMultiplier}x", Toast.LENGTH_SHORT).show()
                return true
            }
        })
        btnCornerMove.setOnTouchListener { _, ev ->
            moveDetector.onTouchEvent(ev)
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { moveDx = laptopTrackpadBox.x - ev.rawX; moveDy = laptopTrackpadBox.y - ev.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    laptopTrackpadBox.x = (ev.rawX + moveDx).coerceIn(0f, (browserSection.width - laptopTrackpadBox.width).toFloat().coerceAtLeast(0f))
                    laptopTrackpadBox.y = (ev.rawY + moveDy).coerceIn(0f, (browserSection.height - laptopTrackpadBox.height).toFloat().coerceAtLeast(0f)); true
                }
                else -> true
            }
        }

        val cursorTouchPad = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        var lastX = 0f; var lastY = 0f
        val padDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (e.y >= cursorTouchPad.height / 2f) sendVirtualMouseClick(isRightClick = false)
                else sendVirtualMouseClick(isRightClick = true)
                return true
            }
        })
        cursorTouchPad.setOnTouchListener { _, ev ->
            padDetector.onTouchEvent(ev)
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { lastX = ev.x; lastY = ev.y; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.x - lastX) * trackpadSpeedMultiplier
                    val dy = (ev.y - lastY) * trackpadSpeedMultiplier
                    virtualMousePointer.x = (virtualMousePointer.x + dx).coerceIn(0f, (browserSection.width - 24).toFloat().coerceAtLeast(0f))
                    virtualMousePointer.y = (virtualMousePointer.y + dy).coerceIn(0f, (browserSection.height - 24).toFloat().coerceAtLeast(0f))
                    lastX = ev.x; lastY = ev.y; true
                }
                else -> true
            }
        }

        // + এর পাশের ওপরের-ডান কর্নার দিয়ে Free-Size ছোট-বড় করা
        val topRightResizeCorner = View(this).apply {
            layoutParams = FrameLayout.LayoutParams((22 * d).toInt(), (22 * d).toInt(), Gravity.TOP or Gravity.END)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.parseColor("#8038BDF8")); cornerRadius = 6 * d
            }
        }
        var resStartX = 0f; var resStartY = 0f; var initW = 0; var initH = 0
        topRightResizeCorner.setOnTouchListener { _, ev ->
            val lp = laptopTrackpadBox.layoutParams
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { resStartX = ev.rawX; resStartY = ev.rawY; initW = laptopTrackpadBox.width; initH = laptopTrackpadBox.height; true }
                MotionEvent.ACTION_MOVE -> {
                    val dw = (ev.rawX - resStartX).toInt()
                    val dh = (resStartY - ev.rawY).toInt()
                    lp.width = (initW + dw).coerceIn((130 * d).toInt(), (340 * d).toInt())
                    lp.height = (initH + dh).coerceIn((135 * d).toInt(), (360 * d).toInt())
                    laptopTrackpadBox.layoutParams = lp; true
                }
                else -> true
            }
        }
        val bottomSplitRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (30 * d).toInt())
            background = android.graphics.drawable.GradientDrawable().apply { setStroke((1 * d).toInt(), Color.parseColor("#9938BDF8")) }
        }
        val zoomPanZone = TextView(this).apply { text = "↔"; setTextColor(Color.parseColor("#94A3B8")); textSize = 12f; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f) }
        val copyZone = TextView(this).apply {
            text = "Copy"; setTextColor(Color.parseColor("#38BDF8")); textSize = 10f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            background = android.graphics.drawable.GradientDrawable().apply { setStroke((1 * d).toInt(), Color.parseColor("#6638BDF8")) }
        }
        bottomSplitRow.addView(zoomPanZone); bottomSplitRow.addView(copyZone)

        var panX = 0f; var panY = 0f
        zoomPanZone.setOnTouchListener { _, ev ->
            val wv = browserTabs.getOrNull(activeBrowserTab)?.webView ?: return@setOnTouchListener false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { panX = ev.rawX; panY = ev.rawY; true }
                MotionEvent.ACTION_MOVE -> { wv.scrollBy(((panX - ev.rawX) * 2.5f).toInt(), ((panY - ev.rawY) * 2.5f).toInt()); panX = ev.rawX; panY = ev.rawY; true }
                else -> true
            }
        }
        copyZone.setOnClickListener {
            val wv = browserTabs.getOrNull(activeBrowserTab)?.webView ?: return@setOnClickListener
            val ptrLoc = IntArray(2); virtualMousePointer.getLocationOnScreen(ptrLoc)
            val wvLoc = IntArray(2); wv.getLocationOnScreen(wvLoc)
            val relX = (ptrLoc[0] - wvLoc[0]).coerceAtLeast(0)
            val relY = (ptrLoc[1] - wvLoc[1]).coerceAtLeast(0)
            val jsSingleWord = """
                (function(){
                    var scale = window.innerWidth / ${wv.width.coerceAtLeast(1)};
                    var x = $relX * scale, y = $relY * scale;
                    if (document.caretRangeFromPoint) {
                        var r = document.caretRangeFromPoint(x, y);
                        if (r && r.startContainer && r.startContainer.nodeType === 3) {
                            var txt = r.startContainer.textContent || '';
                            var i = r.startOffset, s = i, e = i;
                            while (s > 0 && !/\s/.test(txt[s - 1])) s--;
                            while (e < txt.length && !/\s/.test(txt[e])) e++;
                            var w = txt.slice(s, e).trim();
                            if (w) return w;
                        }
                    }
                    var el = document.elementFromPoint(x, y);
                    return el ? (el.href || el.value || (el.innerText||'').trim().split(/\s+/)[0] || '') : '';
                })();
            """.trimIndent()
            wv.evaluateJavascript(jsSingleWord) { res ->
                val word = res?.trim('"')?.trim() ?: ""
                if (word.isNotEmpty() && word != "null") {
                    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("SmartWord", word))
                    Toast.makeText(this, "Copied: $word", Toast.LENGTH_SHORT).show()
                }
            }
        }

        leftMainCol.addView(cursorTouchPad); leftMainCol.addView(bottomSplitRow)
        outerRow.addView(leftMainCol); outerRow.addView(rightWheelCol)
        rootFrame.addView(outerRow); rootFrame.addView(topRightResizeCorner)
        laptopTrackpadBox.addView(rootFrame)
    }

    private fun sendVirtualMouseClick(isRightClick: Boolean = false) {
        val ptrLoc = IntArray(2); virtualMousePointer.getLocationOnScreen(ptrLoc)
        val sx = ptrLoc[0].toFloat(); val sy = ptrLoc[1].toFloat(); val now = SystemClock.uptimeMillis()

        fun dispatchToView(target: View): Boolean {
            if (target.visibility != View.VISIBLE) return false
            val loc = IntArray(2); target.getLocationOnScreen(loc)
            if (sx >= loc[0] && sx <= loc[0] + target.width && sy >= loc[1] && sy <= loc[1] + target.height) {
                val rx = sx - loc[0]; val ry = sy - loc[1]
                target.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, rx, ry, 0))
                target.dispatchTouchEvent(MotionEvent.obtain(now, now + 35, MotionEvent.ACTION_UP, rx, ry, 0))
                return true
            }
            return false
        }

        if (!isRightClick) {
            if (dispatchToView(windowsTopTabStrip)) return
            if (dispatchToView(browserTopBar)) return
            if (dispatchToView(viaBrowserBottomBar)) return
        }

        val wv = browserTabs.getOrNull(activeBrowserTab)?.webView ?: return
        val wvLoc = IntArray(2); wv.getLocationOnScreen(wvLoc)
        val rx = (sx - wvLoc[0]).coerceAtLeast(0f); val ry = (sy - wvLoc[1]).coerceAtLeast(0f)

        if (!isRightClick) {
            wv.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, rx, ry, 0))
            wv.dispatchTouchEvent(MotionEvent.obtain(now, now + 35, MotionEvent.ACTION_UP, rx, ry, 0))
        } else {
            val jsFindTarget = """
                (function(){
                    var scale = window.innerWidth / ${wv.width.coerceAtLeast(1)};
                    var el = document.elementFromPoint($rx * scale, $ry * scale);
                    if (!el) return '';
                    var a = el.closest('a');
                    var img = el.tagName === 'IMG' ? el : el.querySelector('img');
                    if (img && img.src) return 'IMG|' + img.src;
                    if (a && a.href) return 'LINK|' + a.href;
                    return '';
                })();
            """.trimIndent()
            wv.evaluateJavascript(jsFindTarget) { res ->
                val raw = res?.trim('"') ?: ""
                if (raw.contains("|")) {
                    val parts = raw.split("|", limit = 2)
                    SmartProFeatures.showSoulBrowserContextMenu(
                        activity = this, isBn = isBn, targetUrl = parts[1], isImage = parts[0] == "IMG",
                        onOpenNewTab = { u, inc -> createNewBrowserTab(u, inc, isWindowsPcMode) },
                        onPreviewUrl = { u -> smartVideoPlayer.smartResolveAndPlay(u, true) }
                    )
                }
            }
        }
    }

    
    private fun setupBrowserControls() {
        val cycleEngine = View.OnClickListener {
            SmartProFeatures.currentSearchEngine = (SmartProFeatures.currentSearchEngine + 1) % SmartProFeatures.searchEngines.size
            applyThemeAndWallpaper()
            Toast.makeText(this, SmartProFeatures.searchEngines[SmartProFeatures.currentSearchEngine].first, Toast.LENGTH_SHORT).show()
        }
        tvEngineBadge.setOnClickListener(cycleEngine); tvHomeEngineBadge.setOnClickListener(cycleEngine)

        etBrowserUrl.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { btnBrowserClearUrl.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE }
            override fun afterTextChanged(s: Editable?) {}
        })
        btnBrowserClearUrl.setOnClickListener { etBrowserUrl.setText(""); etBrowserUrl.requestFocus() }

        val pasteAndSearch = View.OnClickListener {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cb.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
            if (!clip.isNullOrEmpty()) {
                if (currentMode == 0) openBrowserMode(isPc = false, initialUrl = clip) else loadInBrowser(clip)
            }
        }
        findViewById<TextView>(R.id.btnBrowserPasteGo).setOnClickListener(pasteAndSearch)
        findViewById<TextView>(R.id.btnHomePasteSearch).setOnClickListener(pasteAndSearch)

        btnBrowserReload.setOnClickListener {
            val wv = browserTabs.getOrNull(activeBrowserTab)?.webView ?: return@setOnClickListener
            if (btnBrowserReload.text == "✕") wv.stopLoading() else wv.reload()
        }
        etBrowserUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) { loadInBrowser(etBrowserUrl.text.toString().trim()); true } else false
        }
        etHomeCenterSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                val q = etHomeCenterSearch.text.toString().trim(); etHomeCenterSearch.setText("")
                openBrowserMode(isPc = false, initialUrl = q); true
            } else false
        }

        viaBtnBack.setOnClickListener {
            val wv = browserTabs.getOrNull(activeBrowserTab)?.webView
            if (wv != null && wv.canGoBack()) wv.goBack() else switchMode(0)
        }
        viaBtnForward.setOnClickListener { browserTabs.getOrNull(activeBrowserTab)?.webView?.let { if (it.canGoForward()) it.goForward() } }
        viaBtnHome.setOnClickListener {
            val wv = browserTabs.getOrNull(activeBrowserTab)?.webView ?: return@setOnClickListener
            browserTopBar.animate().translationY(0f).setDuration(200).start()
            viaBrowserBottomBar.animate().translationY(0f).setDuration(200).start()
            if (SmartProFeatures.isUseGoogleAsBrowserHome) wv.loadUrl("https://google.com")
            else { etBrowserUrl.setText(""); loadBrowserCleanHome(wv) }
        }
        viaBtnTabs.setOnClickListener { showPremiumTabsSheet() }
        viaBtnMenu.setOnClickListener {
            val activeWv = browserTabs.getOrNull(activeBrowserTab)?.webView
            SmartProFeatures.showViaMinimalMenu(
                activity = this, isBn = isBn, activeWebView = activeWv, dimOverlay = extraDimOverlay,
                onNewTab = { incog -> createNewBrowserTab(null, incog, isWindowsPcMode) },
                onShowBookmarks = { showBookmarksSheet() }, onAddBookmark = { addCurrentPageBookmark() },
                onShowHistory = { showGroupedHistorySheet() },
                onShowDownloads = { SmartDownloadManager.showDownloadManagerSheet(this, isBn) },
                onPickWallpaper = { pickWallpaperLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onThemeOrLangChanged = { applyThemeAndWallpaper() },
                onReload = { activeWv?.reload() }, onExitApp = { finishAffinity() }
            )
        }
    }

    private fun loadBrowserCleanHome(wv: WebView) {
        val label = if (isWindowsPcMode) "Windows 11 PC Browser" else "Smart Mobile Browser"
        val sub = if (isBn) "ওপরের সার্চ বারে লিখুন বা দ্রুত সাইট খুলুন" else "Search above or tap a quick site"
        val html = """
            <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
            <style>
            body{margin:0;background:#121316;color:#f8fafc;font-family:sans-serif;display:flex;flex-direction:column;align-items:center;justify-content:center;height:85vh;text-align:center;}
            .logo{font-size:24px;font-weight:700;color:#60a5fa;margin-bottom:8px;}
            .sub{font-size:13px;color:#94a3b8;margin-bottom:26px;}
            .grid{display:grid;grid-template-columns:repeat(4,1fr);gap:12px;width:90%;max-width:360px;}
            a{text-decoration:none;color:#e2e8f0;background:#1b1e26;padding:14px 4px;border-radius:14px;font-size:12px;border:1px solid #2b2f38;}
            </style></head><body>
            <div class="logo">$label</div><div class="sub">$sub</div>
            <div class="grid">
                <a href="https://google.com">Google</a><a href="https://youtube.com">YouTube</a>
                <a href="https://facebook.com">Facebook</a><a href="https://whatsapp.com">WhatsApp</a>
            </div></body></html>
        """.trimIndent()
        wv.loadDataWithBaseURL("https://smart.home", html, "text/html", "utf-8", null)
    }

    private fun loadInBrowser(input: String) {
        if (input.isEmpty()) return
        val base = SmartProFeatures.searchEngines[SmartProFeatures.currentSearchEngine].third
        val url = when {
            input.startsWith("http://") || input.startsWith("https://") -> input
            input.contains(".") && !input.contains(" ") -> "https://$input"
            else -> "$base${Uri.encode(input)}"
        }
        browserTabs.getOrNull(activeBrowserTab)?.webView?.loadUrl(url)
    }
private val pageVideoCache = mutableMapOf<String, MutableList<String>>()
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
             @JavascriptInterface
        fun onVideoDetected(videoUrl: String, pageUrl: String) {
            if (!videoUrl.startsWith("http")) return
            val host = pageUrl.lowercase()
            if (host.contains("facebook.com") || host.contains("fb.com")) return
            runOnUiThread {
                val list = pageVideoCache.getOrPut(pageUrl) { mutableListOf() }
                if (!list.contains(videoUrl)) {
                    list.add(videoUrl)
                    showSoulSnifferFloatingButton(pageUrl, list.toList())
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

            if (!isWebApp) {
               
                var isBarsHidden = false
                setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                    val dy = scrollY - oldScrollY
                    if (dy > 45 && scrollY > 220 && !isBarsHidden) {
                        isBarsHidden = true
                        browserTopBar.animate().translationY(-160f).setDuration(220).start()
                        viaBrowserBottomBar.animate().translationY(140f).setDuration(220).start()
                    } else if ((dy < -30 || scrollY <= 20) && isBarsHidden) {
                        isBarsHidden = false
                        browserTopBar.animate().translationY(0f).setDuration(220).start()
                        viaBrowserBottomBar.animate().translationY(0f).setDuration(220).start()
                    }
                }
            }

            settings.apply {
                javaScriptEnabled = SmartProFeatures.isJavaScriptEnabled
                domStorageEnabled = !incognito; databaseEnabled = !incognito
                useWideViewPort = true; loadWithOverviewMode = true
                mediaPlaybackRequiresUserGesture = false
                setSupportZoom(true); builtInZoomControls = true; displayZoomControls = false
                allowFileAccess = true; allowContentAccess = true
                textZoom = SmartProFeatures.webTextZoom
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                if (isWindowsPc || SmartProFeatures.isDesktopMode) userAgentString = SmartProFeatures.WINDOWS_11_UA
            }
            addJavascriptInterface(SmartWebBridge(), "SmartBridge")
            CookieManager.getInstance().setAcceptCookie(!incognito && SmartProFeatures.isCookiesEnabled)

            setDownloadListener { url, _, contentDisposition, mimeType, _ ->
                SmartDownloadManager.startInAppDownload(this@MainActivity, isBn, url, contentDisposition, mimeType)
            }

                        setOnLongClickListener {
                val res = hitTestResult
                val url = res.extra ?: return@setOnLongClickListener false
                val isImg = res.type == WebView.HitTestResult.IMAGE_TYPE || res.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                SmartProFeatures.showSoulBrowserContextMenu(
                    activity = this@MainActivity, isBn = isBn, targetUrl = url, isImage = isImg,
                    onOpenNewTab = { u, inc -> createNewBrowserTab(u, inc, isWindowsPcMode) },
                    onPreviewUrl = { u -> smartVideoPlayer.smartResolveAndPlay(u, true) }
                )
                true
            }

                                    var currentLoadedPageUrl = ""
            val soulHookJs = """
                (function(){
                    if(window.__soulHooked) return; window.__soulHooked=true;
                    function report(u){ if(u && typeof u==='string' && u.startsWith('http') && window.SmartBridge) SmartBridge.onVideoDetected(u, location.href); }
                    var origPlay = HTMLMediaElement.prototype.play;
                    HTMLMediaElement.prototype.play = function(){ report(this.currentSrc || this.src); return origPlay.apply(this, arguments); };
                    var origOpen = XMLHttpRequest.prototype.open;
                    XMLHttpRequest.prototype.open = function(m, u){ if(u && (u.includes('.m3u8')||u.includes('.mp4')||u.includes('master'))) report(u); return origOpen.apply(this, arguments); };
                    if(window.fetch){ var origFetch = window.fetch; window.fetch = function(r){ var u = typeof r==='string'?r:(r&&r.url); if(u && (u.includes('.m3u8')||u.includes('.mp4')||u.includes('master'))) report(u); return origFetch.apply(this, arguments); }; }
                })();
            """.trimIndent()

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    currentLoadedPageUrl = url ?: ""
                    view?.evaluateJavascript(soulHookJs, null)
                    if (!isWebApp) {
                        btnBrowserReload.text = "✕"; btnBrowserReload.setTextColor(Color.parseColor("#F87171"))
                        floatingOverlayContainer.removeAllViews()
                    }
                }
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val req = request?.url?.toString() ?: return false
                    if (req.startsWith("http://") || req.startsWith("https://")) view?.loadUrl(req)
                    return true
                }
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val reqUrl = request?.url?.toString() ?: return super.shouldInterceptRequest(view, request)
                    if (SmartProFeatures.shouldBlockAd(request?.url?.host)) return SmartProFeatures.emptyResponse()
                    val l = reqUrl.lowercase()
                    val pageHost = currentLoadedPageUrl.lowercase()
                    if (!pageHost.contains("facebook.com") && !pageHost.contains("fb.com") &&
                        (l.contains(".m3u8") || l.contains(".mpd") || l.contains(".mp4")) && !l.contains("bytestart=")) {
                        runOnUiThread {
                            val list = pageVideoCache.getOrPut(currentLoadedPageUrl) { mutableListOf() }
                            if (!list.contains(reqUrl)) {
                                list.add(reqUrl)
                                showSoulSnifferFloatingButton(currentLoadedPageUrl, list.toList())
                            }
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (url != null) currentLoadedPageUrl = url
                    view?.evaluateJavascript(soulHookJs, null)
                    val pcMode = isWindowsPc || SmartProFeatures.isDesktopMode
                    SmartProFeatures.injectSmartWebScripts(view, isWebApp, pcMode, lastSmartCopiedText)
                    if (!isWebApp && url != null) {
                        btnBrowserReload.text = "↻"; btnBrowserReload.setTextColor(Color.parseColor("#E2E8F0"))
                        if (url.startsWith("https://smart.home") || url == "about:blank") etBrowserUrl.setText("")
                        else { etBrowserUrl.setText(url); if (!incognito) saveBrowserHistory(view?.title ?: url, url) }
                        viaBtnForward.alpha = if (browserTabs.getOrNull(activeBrowserTab)?.webView?.canGoForward() == true) 1.0f else 0.35f
                        renderWindowsTopTabStrip()
                    }
                }
                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean = true
            }




            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest?) {
                    runOnUiThread { if (isWindowsPc || isWebApp) request?.grant(request.resources) else request?.deny() }
                }
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    pageProgressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
                    pageProgressBar.progress = newProgress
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

    private fun renderWindowsTopTabStrip() {
        if (!isWindowsPcMode) { windowsTopTabStrip.visibility = View.GONE; return }
        windowsTopTabStrip.visibility = View.VISIBLE
        windowsTabsContainer.removeAllViews()
        browserTabs.forEachIndexed { idx, tab ->
            val active = idx == activeBrowserTab
            val tabChip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = SmartProFeatures.makeMinimalCard(if (active) "#1E293B" else "#151820", 8f)
                setPadding(16, 4, 12, 4)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT).apply { marginEnd = 6 }
                setOnClickListener { switchBrowserTab(idx) }
            }
            val title = (tab.webView.title?.takeIf { it.isNotBlank() && it != "about:blank" } ?: "Tab ${idx + 1}").take(14)
            tabChip.addView(TextView(this).apply { text = title; setTextColor(if (active) Color.parseColor("#38BDF8") else Color.parseColor("#CBD5E1")); textSize = 11f })
            if (browserTabs.size > 1) {
                tabChip.addView(TextView(this).apply {
                    text = " ✕"; setTextColor(Color.parseColor("#F87171")); textSize = 11f
                    setOnClickListener { tab.webView.destroy(); browserTabs.removeAt(idx); switchBrowserTab((idx - 1).coerceAtLeast(0)) }
                })
            }
            windowsTabsContainer.addView(tabChip)
        }
        windowsTabsContainer.addView(TextView(this).apply {
            text = " + "; setTextColor(Color.WHITE); textSize = 14f; setPadding(14, 2, 14, 2)
            setOnClickListener { createNewBrowserTab(null, false, true) }
        })
    }

    private fun createNewBrowserTab(url: String?, incognito: Boolean, isPc: Boolean) {
        val wv = createProWebView(false, incognito, isPc)
        browserTabs.add(BrowserTab(wv, incognito, isPc))
        switchBrowserTab(browserTabs.size - 1)
        if (!url.isNullOrEmpty()) loadInBrowser(url) else { etBrowserUrl.setText(""); loadBrowserCleanHome(wv) }
        renderWindowsTopTabStrip()
    }

    private fun switchBrowserTab(index: Int) {
        if (index !in browserTabs.indices) return
        activeBrowserTab = index; browserWebContainer.removeAllViews()
        val tab = browserTabs[index]; isWindowsPcMode = tab.isPcTab
        tvPcModeBadge.visibility = if (tab.isPcTab) View.VISIBLE else View.GONE
        browserWebContainer.addView(tab.webView); viaBtnTabs.text = "[ ${browserTabs.size} ]"
        val curUrl = tab.webView.url ?: ""
        etBrowserUrl.setText(if (curUrl.startsWith("https://smart.home") || curUrl == "about:blank") "" else curUrl)
        renderWindowsTopTabStrip()
    }

    private fun showPremiumTabsSheet() {
        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#141518")); setPadding(28, 22, 28, 24) }
        browserTabs.forEachIndexed { idx, tab ->
            val isSel = idx == activeBrowserTab
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = SmartProFeatures.makeMinimalCard(if (isSel) "#243046" else "#1E2026", 11f); setPadding(22, 16, 16, 16)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                setOnClickListener { dialog.dismiss(); switchBrowserTab(idx) }
            }
            val title = tab.webView.title?.takeIf { it.isNotBlank() && it != "about:blank" } ?: "New Tab"
            row.addView(TextView(this).apply {
                text = (if (tab.isPcTab) "[PC] " else "") + title
                setTextColor(if (isSel) Color.parseColor("#60A5FA") else Color.WHITE); textSize = 13f; maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (browserTabs.size > 1) {
                row.addView(TextView(this).apply {
                    text = "✕"; setTextColor(Color.parseColor("#F87171")); textSize = 14f; setPadding(16, 4, 8, 4)
                    setOnClickListener { dialog.dismiss(); tab.webView.destroy(); browserTabs.removeAt(idx); switchBrowserTab((idx - 1).coerceAtLeast(0)) }
                })
            }
            root.addView(row)
        }
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 6, 0, 0) }
        fun pill(t: String, bg: String, act: () -> Unit) = TextView(this).apply {
            text = t; setTextColor(Color.WHITE); textSize = 12.5f; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard(bg, 12f); setPadding(16, 18, 16, 18)
            setOnClickListener { dialog.dismiss(); act() }
        }
        btnRow.addView(pill(if (isBn) "+ নতুন ট্যাব" else "+ New Tab", "#2563EB") { createNewBrowserTab(null, false, isWindowsPcMode) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 10 })
        btnRow.addView(pill(if (isBn) "+ প্রাইভেট" else "+ Incognito", "#2A2E37") { createNewBrowserTab(null, true, isWindowsPcMode) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(btnRow); dialog.setContentView(root); dialog.show()
    }

    private fun setupWebAppControls() {
        findViewById<Button>(R.id.btnLaunchWebApp).setOnClickListener {
            var url = findViewById<EditText>(R.id.etWebAppUrl).text.toString().trim()
            if (url.isEmpty()) return@setOnClickListener
            if (!url.startsWith("http")) url = "https://$url"
            val name = findViewById<EditText>(R.id.etWebAppName).text.toString().trim().ifEmpty { Uri.parse(url).host ?: "WebApp" }
            saveWebAppRecord(name, url)
            findViewById<EditText>(R.id.etWebAppName).setText(""); findViewById<EditText>(R.id.etWebAppUrl).setText("")
            openedFromSocialFolder = false
            openWebAppInTab(name, url, isWindowsPcMode || SmartProFeatures.isDesktopMode, false)
        }
        btnWebAppQuickPill.setOnClickListener {
            val app = activeWebApps.getOrNull(currentWebAppIndex) ?: return@setOnClickListener
            val opts = listOf(
                if (isBn) "↻ পেজ রিলোড করুন" else "↻ Reload App",
                if (app.isDesktop) (if (isBn) "📱 Mobile ভিউতে যান" else "📱 Switch to Mobile") else (if (isBn) "🖥 Desktop ভিউতে যান" else "🖥 Switch to Desktop"),
                if (isBn) "🎬 ভিডিও প্লেয়ারে চালান" else "🎬 Open in Video Player",
                if (isBn) "✕ অ্যাপটি বন্ধ করুন" else "✕ Close App"
            )
            SmartProFeatures.showDarkOptionSheet(this, app.name, opts, -1) { w ->
                when (w) {
                    0 -> app.webView.reload()
                    1 -> {
                        app.isDesktop = !app.isDesktop
                        app.webView.settings.userAgentString = if (app.isDesktop) SmartProFeatures.WINDOWS_11_UA else null
                        app.webView.reload()
                    }
                    2 -> smartVideoPlayer.smartResolveAndPlay(app.webView.url ?: app.url, false)
                    3 -> { app.webView.destroy(); activeWebApps.removeAt(currentWebAppIndex); selectWebAppTab(-1) }
                }
            }
        }
        renderSavedWebApps()
    }

    private fun openWebAppInTab(name: String, url: String, forceDesktop: Boolean, isClone: Boolean) {
        val exist = activeWebApps.indexOfFirst { it.name == name && it.url == url }
        if (exist != -1) { selectWebAppTab(exist); return }
        val wv = createProWebView(true, isClone, forceDesktop)
        wv.loadUrl(url)
        activeWebApps.add(WebAppItem(name, url, wv, forceDesktop))
        selectWebAppTab(activeWebApps.size - 1)
    }

    private fun selectWebAppTab(idx: Int) {
        currentWebAppIndex = idx; chipSmartPaste.visibility = View.GONE
        if (idx == -1) {
            bgWallpaper.visibility = View.VISIBLE; themeTintOverlay.visibility = View.VISIBLE
            webAppCreatorView.visibility = View.VISIBLE; webAppWebContainer.visibility = View.GONE
            btnWebAppQuickPill.visibility = View.GONE; renderSavedWebApps()
        } else if (idx in activeWebApps.indices) {
            bgWallpaper.visibility = View.GONE; themeTintOverlay.visibility = View.GONE
            webAppCreatorView.visibility = View.GONE; webAppWebContainer.visibility = View.VISIBLE
            btnWebAppQuickPill.visibility = View.VISIBLE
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
        val colWidth = (resources.displayMetrics.widthPixels - 80) / 4
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i); val name = obj.getString("name"); val url = obj.getString("url")
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(6, 12, 6, 12)
                layoutParams = GridLayout.LayoutParams().apply { width = colWidth; height = ViewGroup.LayoutParams.WRAP_CONTENT }
                setOnClickListener { openedFromSocialFolder = false; openWebAppInTab(name, url, isWindowsPcMode || SmartProFeatures.isDesktopMode, false) }
                setOnLongClickListener {
                    SmartProFeatures.showDarkOptionSheet(this@MainActivity, name, listOf(if (isBn) "মুছে ফেলুন" else "Remove"), -1) {
                        arr.remove(i); prefs.edit().putString("pro_webapps", arr.toString()).apply(); renderSavedWebApps()
                        SmartCloudBackup.syncSelectedToFirebase(this@MainActivity, isBn, false)
                    }; true
                }
            }
            val iconFrame = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(112, 112); background = SmartProFeatures.makeMinimalCard("#20232A", 18f); setPadding(18, 18, 18, 18) }
            val img = ImageView(this).apply { layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
            loadHighResFavicon(url, img); iconFrame.addView(img); cell.addView(iconFrame)
            cell.addView(TextView(this).apply { text = name; setTextColor(Color.WHITE); textSize = 11.5f; gravity = Gravity.CENTER; maxLines = 1; setPadding(0, 6, 0, 0) })
            savedWebAppsGrid.addView(cell)
        }
    }

    fun loadHighResFavicon(siteUrl: String, imageView: ImageView) {
        val lower = siteUrl.lowercase()
        val (bgHex, letter) = when {
            lower.contains("messenger") -> Pair("#00B2FF", "M")
            lower.contains("facebook") -> Pair("#1877F2", "f")
            lower.contains("youtube") -> Pair("#FF0000", "▶")
            lower.contains("whatsapp") -> Pair("#25D366", "W")
            lower.contains("telegram") -> Pair("#26A5E4", "✈")
            lower.contains("tiktok") -> Pair("#111111", "♪")
            lower.contains("instagram") -> Pair("#E4405F", "◎")
            lower.contains("x.com") || lower.contains("twitter") -> Pair("#0F1419", "𝕏")
            lower.contains("chatgpt") -> Pair("#10A37F", "✦")
            lower.contains("google") -> Pair("#4285F4", "G")
            else -> Pair("#2563EB", (Uri.parse(siteUrl).host ?: siteUrl).removePrefix("www.").take(1).uppercase())
        }
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(bgHex) }
        canvas.drawRoundRect(0f, 0f, 120f, 120f, 32f, 32f, paint)
        val txtPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 54f; textAlign = android.graphics.Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText(letter, 60f, 76f, txtPaint)
        imageView.setImageBitmap(bmp)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupCornerOrb3ButtonNav() {
        sysBtnBack.setOnClickListener { handleSmartBack() }
        sysBtnHome.setOnClickListener {
            if (smartVideoPlayer.isPlayingFullScreen()) smartVideoPlayer.minimizeToFloating()
            if (recentsOverlaySection.visibility == View.VISIBLE) recentsOverlaySection.visibility = View.GONE
            openedFromSocialFolder = false; switchMode(0)
        }
        sysBtnRecents.setOnClickListener {
            if (recentsOverlaySection.visibility == View.VISIBLE) recentsOverlaySection.visibility = View.GONE
            else showHorizontalCardRecents()
        }
        sysBtnHideNav.setOnClickListener {
            androidSystemNavBar.visibility = View.GONE
            navCornerOrb.visibility = View.VISIBLE
            val isLeft = prefs.getBoolean("nav_orb_left", false)
            val lp = navCornerOrb.layoutParams as FrameLayout.LayoutParams
            lp.gravity = Gravity.BOTTOM or (if (isLeft) Gravity.START else Gravity.END)
            navCornerOrb.layoutParams = lp
        }

        // গ্লোব-সাইজের Corner Orb ড্র্যাগ করে বাম বা ডান কোণায় নেওয়া ও এক ট্যাপে বার ফেরানো
        var orbDownX = 0f; var orbDownY = 0f; var orbMoving = false
        navCornerOrb.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { orbDownX = ev.rawX; orbDownY = ev.rawY; orbMoving = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - orbDownX; val dy = ev.rawY - orbDownY
                    if (kotlin.math.abs(dx) > 15f || kotlin.math.abs(dy) > 15f) {
                        orbMoving = true
                        v.translationX = dx; v.translationY = dy
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (orbMoving) {
                        val screenW = resources.displayMetrics.widthPixels
                        val goLeft = ev.rawX < screenW / 2f
                        prefs.edit().putBoolean("nav_orb_left", goLeft).apply()
                        v.translationX = 0f; v.translationY = 0f
                        val lp = v.layoutParams as FrameLayout.LayoutParams
                        lp.gravity = Gravity.BOTTOM or (if (goLeft) Gravity.START else Gravity.END)
                        v.layoutParams = lp
                    } else {
                        androidSystemNavBar.visibility = View.VISIBLE
                        navCornerOrb.visibility = View.GONE
                    }
                    true
                }
                else -> false
            }
        }

        btnClearAllRecents.setOnClickListener {
            browserTabs.forEach { it.webView.destroy() }; browserTabs.clear(); activeBrowserTab = -1
            activeWebApps.forEach { it.webView.destroy() }; activeWebApps.clear(); currentWebAppIndex = -1
            smartVideoPlayer.releasePlayer(); isSmartNoteOpened = false; openedFromSocialFolder = false
            recentsOverlaySection.visibility = View.GONE; switchMode(0)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showHorizontalCardRecents() {
        recentsCardsRow.removeAllViews()
        data class CardItem(val title: String, val badge: String, val accent: String, val onOpen: () -> Unit, val onClose: () -> Unit)
        val cards = mutableListOf<CardItem>()
        browserTabs.forEachIndexed { idx, tab ->
            val label = tab.webView.title?.takeIf { it.isNotBlank() && it != "about:blank" } ?: if (tab.isPcTab) "Windows 11 PC" else "Browser"
            cards.add(CardItem(label, if (tab.isPcTab) "WIN 11 PC" else "BROWSER", "#2563EB",
                { recentsOverlaySection.visibility = View.GONE; switchMode(1); switchBrowserTab(idx) },
                { tab.webView.destroy(); browserTabs.removeAt(idx); activeBrowserTab = (browserTabs.size - 1).coerceAtLeast(-1); showHorizontalCardRecents() }))
        }
        activeWebApps.forEachIndexed { idx, app ->
            cards.add(CardItem(app.name, if (app.isDesktop) "PC APP" else "WEB APP", "#10B981",
                { recentsOverlaySection.visibility = View.GONE; switchMode(2); selectWebAppTab(idx) },
                { app.webView.destroy(); activeWebApps.removeAt(idx); currentWebAppIndex = (activeWebApps.size - 1).coerceAtLeast(-1); showHorizontalCardRecents() }))
        }
        if (isSmartNoteOpened) {
            cards.add(CardItem("Smart Note", "NOTE", "#F59E0B", { recentsOverlaySection.visibility = View.GONE; switchMode(3) }, { isSmartNoteOpened = false; showHorizontalCardRecents() }))
        }
        if (cards.isEmpty()) recentsCardsRow.addView(TextView(this).apply { text = if (isBn) "কোনো রিসেন্ট অ্যাপ চালু নেই" else "No recent apps"; setTextColor(Color.parseColor("#94A3B8")); textSize = 15f; setPadding(120, 0, 120, 0) })
        cards.forEach { card ->
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = SmartProFeatures.makeMinimalCard("#1B1E26", 18f); setPadding(24, 24, 24, 24); layoutParams = LinearLayout.LayoutParams(540, 740).apply { marginEnd = 24 } }
            var startY = 0f
            box.setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> { startY = ev.rawY; true }
                    MotionEvent.ACTION_MOVE -> { val dy = ev.rawY - startY; if (dy < -15f) { v.translationY = dy; v.alpha = (1f + dy / 450f).coerceIn(0.15f, 1f) }; true }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (ev.rawY - startY < -140f) v.animate().translationY(-800f).alpha(0f).setDuration(140).withEndAction { card.onClose() }.start()
                        else if (kotlin.math.abs(ev.rawY - startY) < 15f) card.onOpen()
                        else v.animate().translationY(0f).alpha(1f).setDuration(150).start(); true
                    }
                    else -> false
                }
            }
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(TextView(this).apply { text = card.badge; setTextColor(Color.parseColor(card.accent)); textSize = 11f; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
            top.addView(TextView(this).apply { text = "✕"; setTextColor(Color.parseColor("#F87171")); textSize = 16f; setOnClickListener { card.onClose() } })
            box.addView(top); box.addView(TextView(this).apply { text = card.title; setTextColor(Color.WHITE); textSize = 17f; maxLines = 2; setPadding(0, 28, 0, 12) })
            recentsCardsRow.addView(box)
        }
        recentsOverlaySection.visibility = View.VISIBLE
    }

    inner class AndroidNoteBridge {
        @JavascriptInterface fun onTextCopied(txt: String) { runOnUiThread { lastSmartCopiedText = txt; (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("SmartNote", txt)) } }
        @JavascriptInterface fun getClipboardText(): String = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString() ?: ""
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupHtmlSmartNote() {
        smartNoteWebView.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; databaseEnabled = true; allowFileAccess = true }
        smartNoteWebView.addJavascriptInterface(AndroidNoteBridge(), "AndroidNoteBridge")
        smartNoteWebView.loadUrl("file:///android_asset/smart_note.html")
    }
    private fun saveBrowserHistory(title: String, url: String) {
        if (url == "about:blank" || url.startsWith("https://smart.home")) return
        val arr = JSONArray(prefs.getString("pro_history_v3", "[]"))
        if (arr.length() > 0 && arr.getJSONObject(0).getString("url") == url) return
        val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date())
        val next = JSONArray().put(JSONObject().put("title", title).put("url", url).put("date", dateStr))
        for (i in 0 until arr.length().coerceAtMost(80)) next.put(arr.getJSONObject(i))
        prefs.edit().putString("pro_history_v3", next.toString()).apply()
    }

    private fun showGroupedHistorySheet() {
        val arr = JSONArray(prefs.getString("pro_history_v3", "[]"))
        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#13151B")); setPadding(28, 26, 28, 30) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextView(this).apply { text = if (isBn) "ব্রাউজিং হিস্ট্রি" else "Browsing History"; setTextColor(Color.WHITE); textSize = 17f; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        top.addView(TextView(this).apply {
            text = if (isBn) "সব মুছুন (Clear)" else "Clear All"; setTextColor(Color.parseColor("#F87171")); textSize = 13.5f; setPadding(12, 6, 6, 6)
            setOnClickListener { prefs.edit().putString("pro_history_v3", "[]").apply(); dialog.dismiss(); Toast.makeText(this@MainActivity, "History Cleared", Toast.LENGTH_SHORT).show() }
        })
        root.addView(top)

        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 14, 0, 8) }
        var lastDate = ""
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val d = obj.optString("date", "Recent")
            if (d != lastDate) {
                lastDate = d
                listBox.addView(TextView(this).apply { text = d; setTextColor(Color.parseColor("#38BDF8")); textSize = 12f; setPadding(4, 14, 0, 6) })
            }
            val row = TextView(this).apply {
                text = obj.getString("title"); setTextColor(Color.WHITE); textSize = 13.5f; maxLines = 1
                background = SmartProFeatures.makeMinimalCard("#1B1E26", 10f); setPadding(20, 18, 20, 18)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 8 }
                setOnClickListener { dialog.dismiss(); loadInBrowser(obj.getString("url")) }
            }
            listBox.addView(row)
        }
        root.addView(ScrollView(this).apply { addView(listBox) })
        dialog.setContentView(root); dialog.show()
    }

    private fun addCurrentPageBookmark() {
        val tab = browserTabs.getOrNull(activeBrowserTab) ?: return
        val u = tab.webView.url ?: return
        if (u == "about:blank" || u.startsWith("https://smart.home")) return
        val arr = JSONArray(prefs.getString("pro_bookmarks", "[]"))
        arr.put(JSONObject().put("title", tab.webView.title ?: u).put("url", u))
        prefs.edit().putString("pro_bookmarks", arr.toString()).apply()
        SmartCloudBackup.syncSelectedToFirebase(this, isBn, false)
        Toast.makeText(this, if (isBn) "বুকমার্ক সেভ হয়েছে" else "Bookmarked!", Toast.LENGTH_SHORT).show()
    }

    private fun showBookmarksSheet() {
        val arr = JSONArray(prefs.getString("pro_bookmarks", "[]"))
        SmartProFeatures.showDarkOptionSheet(this, "Bookmarks", List(arr.length()) { i -> arr.getJSONObject(i).getString("title") }, -1) { w -> loadInBrowser(arr.getJSONObject(w).getString("url")) }
    }

    private fun saveImageLocally(uri: Uri, name: String): File? = try {
        val f = File(filesDir, name); contentResolver.openInputStream(uri)?.use { i -> FileOutputStream(f).use { o -> i.copyTo(o) } }; f
    } catch (_: Exception) { null }

    private fun requestRuntimeMediaPermissions() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        if (perms.any { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }) {
            ActivityCompat.requestPermissions(this, perms, 101)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) intent.dataString?.let { openBrowserMode(isPc = false, initialUrl = it) }
    }

    private fun handleSmartBack() {
        if (recentsOverlaySection.visibility == View.VISIBLE) { recentsOverlaySection.visibility = View.GONE; return }
        if (homeLongPressBar.visibility == View.VISIBLE) { homeLongPressBar.visibility = View.GONE; return }
        when (currentMode) {
            1 -> {
                val wv = browserTabs.getOrNull(activeBrowserTab)?.webView
                if (wv != null && wv.canGoBack()) wv.goBack() else switchMode(0)
            }
            2 -> {
                val wv = activeWebApps.getOrNull(currentWebAppIndex)?.webView
                if (wv != null && wv.canGoBack()) wv.goBack()
                else if (openedFromSocialFolder) { openedFromSocialFolder = false; selectWebAppTab(-1); switchMode(0) }
                else if (currentWebAppIndex != -1) selectWebAppTab(-1)
                else switchMode(0)
            }
            3 -> if (smartNoteWebView.canGoBack()) smartNoteWebView.goBack() else switchMode(0)
            4 -> if (smartVideoPlayer.isPlayingFullScreen()) smartVideoPlayer.stopPlaybackAndReturnToHub() else switchMode(0)
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackPressTime < 2000) finishAffinity()
                else { lastBackPressTime = now; Toast.makeText(this, if (isBn) "অ্যাপ বন্ধ করতে আবার ব্যাক চাপুন" else "Press back again to exit", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleSmartBack()
        })
    }

    override fun onPause() { super.onPause(); CookieManager.getInstance().flush() }
    override fun onDestroy() { clockHandler.removeCallbacksAndMessages(null); smartVideoPlayer.releasePlayer(); super.onDestroy() }

    private fun showSoulSnifferFloatingButton(pageUrl: String, videos: List<String>) {
        if (currentMode != 1 || videos.isEmpty()) return
        floatingOverlayContainer.removeAllViews()
        val d = resources.displayMetrics.density
        val orb = TextView(this).apply {
            text = "▶ ${videos.size}"; setTextColor(Color.WHITE); textSize = 12f; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard("#E6FF6F00", 20f)
            setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            elevation = 18f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            ).apply { setMargins(0, 0, (14 * d).toInt(), (52 * d).toInt()) }
            setOnClickListener {
                val labels = mutableListOf("⧉ Play 1st Video in PiP Mode")
                videos.forEachIndexed { i, _ -> labels.add("▶ Stream Video #${i + 1} (VLC Pro)") }
                SmartProFeatures.showDarkOptionSheet(this@MainActivity, "Detected Videos (${videos.size})", labels, -1) { w ->
                    smartVideoPlayer.currentReferer = pageUrl
                    if (w == 0) smartVideoPlayer.startExoPlayback(videos[0], true)
                    else smartVideoPlayer.startExoPlayback(videos[w - 1], false)
                }
            }
        }
        floatingOverlayContainer.addView(orb)
    }
      fun openUrlInMainBrowserFromPlayer(url: String) {
        smartVideoPlayer.releasePlayer()
        openBrowserMode(isPc = false, initialUrl = url)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (::smartVideoPlayer.isInitialized && smartVideoPlayer.isPlayingFullScreen()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val params = android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(android.util.Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        androidSystemNavBar.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
    }
  
}

