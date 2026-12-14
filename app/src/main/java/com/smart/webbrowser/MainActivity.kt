package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Dialog
import android.content.*
import android.content.pm.ActivityInfo
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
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
    private var isBn = false
    private var lastBackPressTime = 0L
    private val clockHandler = Handler(Looper.getMainLooper())
    private var customVideoView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    data class WebAppItem(
        val name: String,
        val url: String,
        val webView: WebView,
        var isDesktop: Boolean,
        var pinned: Boolean = false
    )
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
    private var navEdgeLine: View? = null
    private var selectionBar: LinearLayout? = null
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private val pickWallpaperLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            contentResolver.openInputStream(uri)?.use { i ->
                FileOutputStream(File(filesDir, "pro_wall.jpg")).use { o -> i.copyTo(o) }
            }
            applyThemeAndWallpaper()
        }
    }

    private val webFileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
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
        styleNeonSplashAndLaunch()
    }

    private fun styleNeonSplashAndLaunch() {
        val d = resources.displayMetrics.density
        splashOverlayView.removeAllViews()
        splashOverlayView.setBackgroundColor(Color.parseColor("#070A12"))
        val badge = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams((94 * d).toInt(), (94 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 26 * d
                setColor(Color.parseColor("#0C1220"))
                setStroke((2.2f * d).toInt(), Color.parseColor("#22C55E"))
            }
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_app_logo)
                layoutParams = FrameLayout.LayoutParams((48 * d).toInt(), (48 * d).toInt(), Gravity.CENTER)
            })
        }
        val title = TextView(this).apply {
            text = "SmartWeb"
            setTextColor(Color.parseColor("#4ADE80"))
            textSize = 23f
            setPadding(0, (16 * d).toInt(), 0, (16 * d).toInt())
        }
        val track = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams((210 * d).toInt(), (4.5f * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 99f; setColor(Color.parseColor("#1FFFFFFF")) }
        }
        val fill = View(this).apply {
            layoutParams = FrameLayout.LayoutParams((96 * d).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#38BDF8"), Color.parseColor("#22C55E"), Color.parseColor("#A855F7"), Color.parseColor("#F97316"))
            ).apply { cornerRadius = 99f }
        }
        track.addView(fill)
        splashOverlayView.addView(badge)
        splashOverlayView.addView(title)
        splashOverlayView.addView(track)
        fill.translationX = -100 * d
        fill.animate().translationX(210 * d).setDuration(1900).start()
        badge.animate().scaleX(1.05f).scaleY(1.05f).setDuration(950).start()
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
        btnQuick1111Vpn.setTextColor(Color.parseColor(if (active) "#10B981" else "#F3F2EE"))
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
            val bottomPad = maxOf((56 * d).toInt(), ime.bottom + (10 * d).toInt())
            webAppCreatorView.setPadding((16 * d).toInt(), 0, (16 * d).toInt(), bottomPad)
            val padLp = laptopTrackpadBox.layoutParams as FrameLayout.LayoutParams
            padLp.bottomMargin = maxOf((52 * d).toInt(), ime.bottom + (8 * d).toInt())
            laptopTrackpadBox.layoutParams = padLp
            androidSystemNavBar.layoutParams.height = (42 * d).toInt() + sys.bottom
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

    private fun normalizeUrl(raw: String): String {
        val v = raw.trim()
        if (v.isEmpty()) return ""
        return if (v.startsWith("http://") || v.startsWith("https://")) v else "https://$v"
    }

    private fun hideKeyboard(v: View) {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(v.windowToken, 0)
    }
    @SuppressLint("ClickableViewAccessibility")
    private fun setupWebAppLauncher() {
        val d = resources.displayMetrics.density
        val etBrowser = findViewById<EditText>(R.id.etWebAppName)
        val etWebUrl = findViewById<EditText>(R.id.etWebAppUrl)
        val btnApps = findViewById<TextView>(R.id.btnSavedAppsFolder)
        val btnSaveLink = findViewById<Button>(R.id.btnLaunchWebApp)

        etBrowser.hint = "Enter link or domain..."
        etBrowser.imeOptions = EditorInfo.IME_ACTION_DONE
        etBrowser.setSingleLine(true)
        etBrowser.background = SmartProFeatures.makeMinimalCard("#0CFFFFFF", 99f, "#22FFFFFF")
        etBrowser.setPadding((18 * d).toInt(), (10 * d).toInt(), (54 * d).toInt(), (10 * d).toInt())

        etWebUrl.hint = "Paste WebApp URL..."
        etWebUrl.imeOptions = EditorInfo.IME_ACTION_DONE
        etWebUrl.setSingleLine(true)
        etWebUrl.background = SmartProFeatures.makeMinimalCard("#0CFFFFFF", 99f, "#22FFFFFF")
        etWebUrl.setPadding((18 * d).toInt(), (10 * d).toInt(), (18 * d).toInt(), (10 * d).toInt())

        btnQuick1111Vpn.background = SmartProFeatures.makeMinimalCard("#1412141A", 99f, "#30FFFFFF")
        btnApps.background = SmartProFeatures.makeMinimalCard("#1412141A", 99f, "#30FFFFFF")
        btnSaveLink.text = "Save Link"
        btnSaveLink.setTextColor(Color.parseColor("#141519"))
        btnSaveLink.background = SmartOverlayManager.champagnePill(99f)

        val parent = etBrowser.parent as? ViewGroup
        if (parent != null) {
            val idx = parent.indexOfChild(etBrowser)
            val lp = etBrowser.layoutParams
            parent.removeView(etBrowser)
            val pillWrap = FrameLayout(this).apply { layoutParams = lp }
            etBrowser.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            val goPill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = SmartProFeatures.makeMinimalCard("#FF1E2129", 99f, "#33FFFFFF")
                setPadding((12 * d).toInt(), (4 * d).toInt(), (5 * d).toInt(), (4 * d).toInt())
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    (34 * d).toInt(),
                    Gravity.END or Gravity.CENTER_VERTICAL
                ).apply { marginEnd = (5 * d).toInt() }
                addView(TextView(this@MainActivity).apply {
                    text = "Go"
                    setTextColor(Color.parseColor("#F6F4EF"))
                    textSize = 12.5f
                    setPadding(0, 0, (6 * d).toInt(), 0)
                })
                addView(TextView(this@MainActivity).apply {
                    text = "↗"
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#141519"))
                    textSize = 12f
                    background = SmartOverlayManager.champagnePill(99f)
                    layoutParams = LinearLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt())
                })
            }
            goPill.setOnClickListener {
                val u = normalizeUrl(etBrowser.text.toString())
                if (u.isNotEmpty()) {
                    hideKeyboard(etBrowser)
                    openUrlInSelectedBrowser(u)
                }
            }
            pillWrap.addView(etBrowser)
            pillWrap.addView(goPill)
            parent.addView(pillWrap, idx)
        }

        val dblDet = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                showBrowserPickerPopup()
                return true
            }
        })
        etBrowser.setOnTouchListener { _, ev ->
            dblDet.onTouchEvent(ev)
            false
        }
        etBrowser.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                val u = normalizeUrl(etBrowser.text.toString())
                if (u.isNotEmpty()) { hideKeyboard(v); openUrlInSelectedBrowser(u) }
                true
            } else false
        }
        etWebUrl.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                val u = normalizeUrl(etWebUrl.text.toString())
                if (u.isNotEmpty()) {
                    hideKeyboard(v)
                    val nm = Uri.parse(u).host ?: "WebApp"
                    saveWebAppRecord(nm, u)
                    etWebUrl.setText("")
                    openWebAppInTab(nm, u, SmartProFeatures.isDesktopMode, false)
                }
                true
            } else false
        }
        btnQuick1111Vpn.setOnClickListener {
            SmartVpnHelper.toggle1111VpnInvisible(this, isBn) { updateVpnStatusLabel() }
        }
        btnApps.setOnClickListener { showFullAppDrawer() }
        btnSaveLink.setOnClickListener { showSaveLinkStorePopup() }

        var holdRun: Runnable? = null
        webAppCreatorView.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    holdRun = Runnable { showHomeCustomizePopup() }
                    clockHandler.postDelayed(holdRun!!, 450)
                    false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    holdRun?.let { clockHandler.removeCallbacks(it) }
                    false
                }
                else -> false
            }
        }
    }
    private fun getInstalledBrowsers(): List<Pair<String, String>> {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
        return packageManager.queryIntentActivities(probe, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .distinctBy { it.second }
    }

    private fun showBrowserPickerPopup() {
        val list = getInstalledBrowsers()
        if (list.isEmpty()) {
            Toast.makeText(this, "No external browser found", Toast.LENGTH_SHORT).show()
            return
        }
        val savedPkg = prefs.getString("selected_browser_pkg", list.first().second) ?: ""
        val selIdx = list.indexOfFirst { it.second == savedPkg }
        SmartProFeatures.showDarkOptionSheet(
            this,
            "Select Browser",
            list.map { it.first },
            selIdx
        ) { i ->
            prefs.edit()
                .putString("selected_browser_pkg", list[i].second)
                .putString("selected_browser_name", list[i].first)
                .apply()
            Toast.makeText(this, "Browser: ${list[i].first}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openUrlInSelectedBrowser(url: String) {
        val list = getInstalledBrowsers()
        val savedPkg = prefs.getString("selected_browser_pkg", "") ?: ""
        val chosen = list.firstOrNull { it.second == savedPkg } ?: list.firstOrNull()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (chosen != null) {
            intent.setPackage(chosen.second)
            SmartVpnHelper.launchExternalWithOverlay(this, chosen.second, chosen.first, intent)
        } else {
            startActivity(intent)
        }
    }
    private fun saveWebAppRecord(name: String, url: String) {
        val arr = JSONArray(prefs.getString("pro_webapps", "[]"))
        for (i in 0 until arr.length()) if (arr.getJSONObject(i).getString("url") == url) return
        arr.put(JSONObject().put("name", name).put("url", url).put("pinned", false))
        prefs.edit().putString("pro_webapps", arr.toString()).apply()
    }

    private fun showSaveLinkStorePopup() {
        val dlg = Dialog(this)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val d = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartOverlayManager.glassCard("#F20E1015", 22f, "#24FFFFFF")
            setPadding((16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt())
        }
        card.addView(TextView(this).apply {
            text = "Save Link"
            setTextColor(Color.parseColor("#F3EBDA"))
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, (12 * d).toInt())
        })
        val etName = EditText(this).apply {
            hint = "Link name..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#80F3F2EE"))
            background = SmartProFeatures.makeMinimalCard("#0CFFFFFF", 99f, "#20FFFFFF")
            setPadding((16 * d).toInt(), (10 * d).toInt(), (16 * d).toInt(), (10 * d).toInt())
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * d).toInt() }
        }
        val urlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = SmartProFeatures.makeMinimalCard("#0CFFFFFF", 99f, "#20FFFFFF")
            setPadding((14 * d).toInt(), (4 * d).toInt(), (5 * d).toInt(), (4 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12 * d).toInt() }
        }
        val etUrl = EditText(this).apply {
            hint = "Paste link..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#80F3F2EE"))
            background = null
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_DONE
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnSave = TextView(this).apply {
            text = "Save"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#141519"))
            textSize = 12.5f
            background = SmartOverlayManager.champagnePill(99f)
            setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
        }
        urlRow.addView(etUrl)
        urlRow.addView(btnSave)
        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun fillSaved() {
            listBox.removeAllViews()
            val arr = JSONArray(prefs.getString("pro_webapps", "[]"))
            for (i in arr.length() - 1 downTo 0) {
                val obj = arr.getJSONObject(i)
                val nm = obj.getString("name")
                val u = obj.getString("url")
                val itemRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = SmartProFeatures.makeMinimalCard("#0AFFFFFF", 99f, "#18FFFFFF")
                    setPadding((14 * d).toInt(), (7 * d).toInt(), (8 * d).toInt(), (7 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (7 * d).toInt() }
                }
                itemRow.addView(TextView(this).apply {
                    text = nm
                    setTextColor(Color.parseColor("#F3F2EE"))
                    textSize = 13f
                    maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                itemRow.addView(TextView(this).apply {
                    text = "WebApp"
                    setTextColor(Color.parseColor("#38BDF8"))
                    textSize = 11.5f
                    background = SmartProFeatures.makeMinimalCard("#1B2230", 99f, "#6638BDF8")
                    setPadding((10 * d).toInt(), (5 * d).toInt(), (10 * d).toInt(), (5 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = (6 * d).toInt() }
                    setOnClickListener {
                        dlg.dismiss()
                        openWebAppInTab(nm, u, SmartProFeatures.isDesktopMode, false)
                    }
                })
                itemRow.addView(TextView(this).apply {
                    text = "Browser"
                    setTextColor(Color.parseColor("#F3EBDA"))
                    textSize = 11.5f
                    background = SmartProFeatures.makeMinimalCard("#1B2230", 99f, "#66F3EBDA")
                    setPadding((10 * d).toInt(), (5 * d).toInt(), (10 * d).toInt(), (5 * d).toInt())
                    setOnClickListener {
                        dlg.dismiss()
                        openUrlInSelectedBrowser(u)
                    }
                })
                listBox.addView(itemRow)
            }
        }
        btnSave.setOnClickListener {
            val u = normalizeUrl(etUrl.text.toString())
            if (u.isEmpty()) return@setOnClickListener
            val nm = etName.text.toString().trim().ifEmpty { Uri.parse(u).host ?: "Link" }
            saveWebAppRecord(nm, u)
            etName.setText("")
            etUrl.setText("")
            fillSaved()
        }
        fillSaved()
        card.addView(etName)
        card.addView(urlRow)
        card.addView(ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (230 * d).toInt())
            addView(listBox)
        })
        dlg.setContentView(card)
        dlg.window?.setLayout((resources.displayMetrics.widthPixels * 0.90f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dlg.show()
    }
    private fun loadFaviconInto(url: String, img: ImageView, fallback: TextView) {
        val host = Uri.parse(url).host ?: return
        Thread {
            try {
                val iconUrl = URL("https://google.com")
                val bmp = iconUrl.openStream().use { BitmapFactory.decodeStream(it) }
                if (bmp != null) {
                    runOnUiThread {
                        img.setImageBitmap(bmp)
                        img.visibility = View.VISIBLE
                        fallback.visibility = View.GONE
                    }
                }
            } catch (_: Exception) {}
        }.start()
    }

    private fun showFullAppDrawer() {
        val dlg = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.parseColor("#E6090D16")))
        val d = resources.displayMetrics.density
        val cols = prefs.getInt("drawer_cols", 4)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#E6090D16"))
            setPadding((16 * d).toInt(), (42 * d).toInt(), (16 * d).toInt(), (24 * d).toInt())
        }
        val hdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val searchBox = EditText(this).apply {
            hint = "Search WebApps..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            background = SmartProFeatures.makeMinimalCard("#14FFFFFF", 99f, "#22FFFFFF")
            setPadding((16 * d).toInt(), (10 * d).toInt(), (16 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setSingleLine(true)
        }
        val closeBtn = TextView(this).apply {
            text = "Close"
            setTextColor(Color.parseColor("#F3EBDA"))
            textSize = 13.5f
            setPadding((14 * d).toInt(), (8 * d).toInt(), (6 * d).toInt(), (8 * d).toInt())
            setOnClickListener { dlg.dismiss() }
        }
        hdr.addView(searchBox)
        hdr.addView(closeBtn)
        root.addView(hdr)
        val grid = GridLayout(this).apply { columnCount = if (cols == 1) 1 else cols; setPadding(0, (18 * d).toInt(), 0, 0) }
        val cellW = (resources.displayMetrics.widthPixels - (32 * d).toInt()) / (if (cols == 1) 1 else cols)
        fun addAllAppsTile() {
            val tile = LinearLayout(this).apply {
                orientation = if (cols == 1) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(6, 12, 6, 14)
                layoutParams = GridLayout.LayoutParams().apply { width = cellW; height = ViewGroup.LayoutParams.WRAP_CONTENT }
                setOnClickListener { dlg.dismiss(); showDeviceAllAppsDialog() }
            }
            val circle = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams((48 * d).toInt(), (48 * d).toInt())
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#1AFFFFFF"))
                    setStroke((1.2f * d).toInt(), Color.parseColor("#66F3EBDA"))
                }
            }
            val phoneIcon = ImageView(this).apply {
                layoutParams = FrameLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt(), Gravity.CENTER)
                val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
                val cv = Canvas(bmp)
                cv.scale(2f, 2f)
                val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F3EBDA") }
                try {
                    cv.drawPath(PathParser.createPathFromPathData("M17,1.01L7,1c-1.1,0 -2,0.9 -2,2v18c0,1.1 0.9,2 2,2h10c1.1,0 2,-0.9 2,-2V3c0,-1.1 -0.9,-1.99 -2,-1.99zM17,19H7V5h10v14z"), pt)
                } catch (_: Exception) {}
                setImageDrawable(BitmapDrawable(resources, bmp))
            }
            circle.addView(phoneIcon)
            tile.addView(circle)
            tile.addView(TextView(this).apply {
                text = "All Apps"
                setTextColor(Color.parseColor("#F3EBDA"))
                textSize = 11f
                gravity = Gravity.CENTER
                setPadding(if (cols == 1) 14 else 0, if (cols == 1) 0 else 6, 0, 0)
            })
            grid.addView(tile)
        }
        fun populate(query: String) {
            grid.removeAllViews()
            if (query.isBlank()) addAllAppsTile()
            val raw = JSONArray(prefs.getString("pro_webapps", "[]"))
            val items = MutableList(raw.length()) { i -> raw.getJSONObject(i) }
            items.sortByDescending { it.optBoolean("pinned", false) }
            val q = query.trim().lowercase()
            items.filter { q.isEmpty() || it.getString("name").lowercase().contains(q) }.forEach { obj ->
                val name = obj.getString("name")
                val url = obj.getString("url")
                val pinned = obj.optBoolean("pinned", false)
                val cell = LinearLayout(this).apply {
                    orientation = if (cols == 1) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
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
                val iconBox = FrameLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams((48 * d).toInt(), (48 * d).toInt())
                    background = SmartProFeatures.makeMinimalCard(if (pinned) "#1E3A8A" else "#161B26", 14f, if (pinned) "#F3EBDA" else "#22FFFFFF")
                }
                val letterTv = TextView(this).apply {
                    text = name.take(1).uppercase()
                    setTextColor(Color.WHITE)
                    textSize = 17f
                    gravity = Gravity.CENTER
                    layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
                val favImg = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    visibility = View.GONE
                    setPadding(10, 10, 10, 10)
                    layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
                iconBox.addView(letterTv)
                iconBox.addView(favImg)
                loadFaviconInto(url, favImg, letterTv)
                cell.addView(iconBox)
                cell.addView(TextView(this).apply {
                    text = if (pinned) "* $name" else name
                    setTextColor(Color.WHITE)
                    textSize = 11f
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setPadding(if (cols == 1) 14 else 0, if (cols == 1) 0 else 6, 0, 0)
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
        dlg.setContentView(root)
        dlg.show()
    }
    private fun showDeviceAllAppsDialog() {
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
            hint = "Search phone apps..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            background = SmartProFeatures.makeMinimalCard("#14FFFFFF", 99f, "#22FFFFFF")
            setPadding((16 * d).toInt(), (10 * d).toInt(), (16 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setSingleLine(true)
        }
        val closeBtn = TextView(this).apply {
            text = "Close"
            setTextColor(Color.parseColor("#F3EBDA"))
            textSize = 13.5f
            setPadding((14 * d).toInt(), (8 * d).toInt(), (6 * d).toInt(), (8 * d).toInt())
            setOnClickListener { dlg.dismiss() }
        }
        hdr.addView(searchBox)
        hdr.addView(closeBtn)
        root.addView(hdr)
        val probe = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(probe, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        val grid = GridLayout(this).apply { columnCount = 4; setPadding(0, (18 * d).toInt(), 0, 0) }
        val cellW = (resources.displayMetrics.widthPixels - (32 * d).toInt()) / 4
        fun fillApps(q: String) {
            grid.removeAllViews()
            apps.filter { q.isEmpty() || it.loadLabel(packageManager).toString().lowercase().contains(q) }.forEach { ri ->
                val lbl = ri.loadLabel(packageManager).toString()
                val pkg = ri.activityInfo.packageName
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(6, 12, 6, 14)
                    layoutParams = GridLayout.LayoutParams().apply { width = cellW; height = ViewGroup.LayoutParams.WRAP_CONTENT }
                    setOnClickListener {
                        dlg.dismiss()
                        packageManager.getLaunchIntentForPackage(pkg)?.let { li ->
                            SmartVpnHelper.launchExternalWithOverlay(this@MainActivity, pkg, lbl, li)
                        }
                    }
                }
                cell.addView(ImageView(this).apply {
                    setImageDrawable(ri.loadIcon(packageManager))
                    layoutParams = LinearLayout.LayoutParams((48 * d).toInt(), (48 * d).toInt())
                })
                cell.addView(TextView(this).apply {
                    text = lbl
                    setTextColor(Color.WHITE)
                    textSize = 11f
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setPadding(0, 6, 0, 0)
                })
                grid.addView(cell)
            }
        }
        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                fillApps(s?.toString()?.trim()?.lowercase() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        fillApps("")
        root.addView(ScrollView(this).apply { addView(grid) })
        dlg.setContentView(root)
        dlg.show()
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
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(!incognito)
            cm.setAcceptThirdPartyCookies(this, !incognito)
            setDownloadListener { url, _, cd, mime, _ ->
                SmartDownloadManager.startInAppDownload(this@MainActivity, isBn, url, cd, mime)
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
            bgWallpaper.visibility = View.VISIBLE
            themeTintOverlay.visibility = View.VISIBLE
            webAppCreatorView.visibility = View.VISIBLE
            webAppWebContainer.visibility = View.GONE
        } else if (idx in activeWebApps.indices) {
            bgWallpaper.visibility = View.GONE
            themeTintOverlay.visibility = View.GONE
            webAppCreatorView.visibility = View.GONE
            webAppWebContainer.visibility = View.VISIBLE
            webAppWebContainer.removeAllViews()
            webAppWebContainer.addView(activeWebApps[idx].webView)
        }
    }

    private fun setVectorIcon(img: ImageView, path: String, hex: String = "#F3F2EE") {
        val bmp = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawCircle(36f, 36f, 30f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#73101218") })
        c.translate(15f, 15f)
        c.scale(1.75f, 1.75f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(hex)
            style = Paint.Style.STROKE
            strokeWidth = 2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        try { c.drawPath(PathParser.createPathFromPathData(path), p) } catch (_: Exception) {}
        img.setImageDrawable(BitmapDrawable(resources, bmp))
    }

    private fun applyDockTheme() {
        val d = resources.displayMetrics.density
        val styleIdx = prefs.getInt("dock_style", 0)
        val hPx = prefs.getInt("dock_h", 7)
        val wPct = prefs.getInt("dock_w", 92)
        val lp = androidSystemNavBar.layoutParams as FrameLayout.LayoutParams
        lp.width = (resources.displayMetrics.widthPixels * wPct / 100f).toInt()
        lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        androidSystemNavBar.layoutParams = lp
        androidSystemNavBar.setPadding((10 * d).toInt(), (hPx * d).toInt(), (10 * d).toInt(), (hPx * d).toInt())
        val (bg, stroke, rad) = when (styleIdx) {
            1 -> Triple("#00000000", "#00000000", 99f)
            2 -> Triple("#85101218", "#73FFFFFF", 14f)
            3 -> Triple("#8F101218", "#94F3EBDA", 99f)
            4 -> Triple("#A3181614", "#ADF3EBDA", 99f)
            5 -> Triple("#00000000", "#00000000", 13f)
            6 -> Triple("#7A181C26", "#94FFFFFF", 99f)
            7 -> Triple("#B80C1018", "#BF5EEAD4", 99f)
            8 -> Triple("#B81E1A18", "#80F3EBDA", 20f)
            else -> Triple("#85101218", "#73FFFFFF", 99f)
        }
        androidSystemNavBar.background = SmartProFeatures.makeMinimalCard(bg, rad, stroke)
        val packs = listOf(
            listOf("M4,7h16M4,12h16M4,17h16", "M3,10l9,-7 9,7M5,10v10h14V10", "M6,6h12v12H6z", "M12,20h9M16.5,3.5l3,3L7,19l-4,1 1,-4z", "M6,9l6,6 6,-6"),
            listOf("M5,8h8M5,12h14M11,16h8", "M12,3l7,7v10H5V10z", "M12,5a7,7 0 1 0 0,14 7,7 0 0 0 0,-14z", "M6,4h12v16l-6,-4 -6,4z", "M12,6v12m-5,-5l5,5 5,-5"),
            listOf("M5,7h4v4H5zM15,7h4v4h-4zM5,15h4v4H5zM15,15h4v4h-4z", "M12,4L4,12l8,8 8,-8z", "M4,7h11v11H4zM9,4h11v11", "M4,5h16M4,11h16M4,17h10", "M6,8h12l-6,9z"),
            listOf("M3,6h18l-3,6H6l-3,6h18", "M12,3L3,11h3v9h12v-9h3z", "M5,5h6v6H5zM13,13h6v6h-6z", "M4,4h12l4,4v12H4z", "M5,8h14l-7,8z"),
            listOf("M6,8h12M6,16h12", "M5,11l7,-7 7,7v9H5z", "M7,8h10v8H7z", "M7,6h10v10H9l-4,2z", "M7,10c2,3 8,3 10,0"),
            listOf("M6,9h12M6,15h8", "M5,12l7,-6 7,6M8,10v8h8v-8", "M8,8h8v8H8z", "M7,17L17,7M12,17h5", "M8,10l4,4 4,-4")
        )
        val pIdx = prefs.getInt("dock_icon", 0).coerceIn(packs.indices)
        val ids = listOf(R.id.sysBtnMenu, R.id.sysBtnHome, R.id.sysBtnRecents, R.id.sysBtnNote, R.id.sysBtnHideNav)
        ids.forEachIndexed { idx, id -> setVectorIcon(findViewById(id), packs[pIdx][idx]) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun hideNavToEdgeLine() {
        val root = findViewById<FrameLayout>(R.id.rootContainer)
        val d = resources.displayMetrics.density
        androidSystemNavBar.visibility = View.GONE
        navCornerOrb.visibility = View.GONE
        if (navEdgeLine == null) {
            val line = View(this).apply {
                layoutParams = FrameLayout.LayoutParams((7 * d).toInt(), (68 * d).toInt())
                background = GradientDrawable().apply {
                    cornerRadius = 99f
                    setColor(Color.parseColor("#DCF3EBDA"))
                    setStroke(1, Color.parseColor("#88FFFFFF"))
                }
                val isLeft = prefs.getString("nav_edge_side", "right") == "left"
                x = if (isLeft) 0f else (root.width - 7 * d).coerceAtLeast(0f)
                y = prefs.getFloat("nav_edge_y", root.height * 0.72f)
            }
            var dx = 0f; var dy = 0f; var sx = 0f; var sy = 0f; var moved = false
            line.setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = ev.rawX; sy = ev.rawY; dx = v.x - ev.rawX; dy = v.y - ev.rawY; moved = false; true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (Math.abs(ev.rawX - sx) > 8 || Math.abs(ev.rawY - sy) > 8) moved = true
                        v.x = (ev.rawX + dx).coerceIn(0f, (root.width - v.width).toFloat().coerceAtLeast(0f))
                        v.y = (ev.rawY + dy).coerceIn(0f, (root.height - v.height).toFloat().coerceAtLeast(0f))
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val left = ev.rawX < root.width / 2f
                        v.x = if (left) 0f else (root.width - v.width).toFloat().coerceAtLeast(0f)
                        prefs.edit().putString("nav_edge_side", if (left) "left" else "right").putFloat("nav_edge_y", v.y).apply()
                        if (!moved) { v.visibility = View.GONE; androidSystemNavBar.visibility = View.VISIBLE }
                        true
                    }
                    else -> true
                }
            }
            navEdgeLine = line
            root.addView(line)
        }
        navEdgeLine?.visibility = View.VISIBLE
    }

    private fun showBarSettingsPopup() {
        val groups = listOf(
            Triple("Bar Height (px)", listOf("4px", "7px", "12px", "18px"), listOf(4, 7, 12, 18).indexOf(prefs.getInt("dock_h", 7))),
            Triple("Bar Width (%)", listOf("72%", "84%", "92%", "98%"), listOf(72, 84, 92, 98).indexOf(prefs.getInt("dock_w", 92))),
            Triple("Icon Style", listOf("Classic", "Rounded", "Minimal Geo", "Tech Sharp", "Soft Loop", "Compact Line"), prefs.getInt("dock_icon", 0)),
            Triple("Bar Style", listOf("Glass Pill", "Icons Only", "Sleek Box", "Double Rim", "Champagne Glow", "Split Capsule", "Frosted Bar", "Neon Edge", "Glass Ribbon"), prefs.getInt("dock_style", 0)),
            Triple("Navigation Edge", listOf("Left Edge Line", "Right Edge Line"), if (prefs.getString("nav_edge_side", "right") == "left") 0 else 1)
        )
        SmartProFeatures.showAccordionPanel(this, "Bar Settings", groups) { g, i ->
            when (g) {
                0 -> prefs.edit().putInt("dock_h", listOf(4, 7, 12, 18)[i]).apply()
                1 -> prefs.edit().putInt("dock_w", listOf(72, 84, 92, 98)[i]).apply()
                2 -> prefs.edit().putInt("dock_icon", i).apply()
                3 -> prefs.edit().putInt("dock_style", i).apply()
                4 -> prefs.edit().putString("nav_edge_side", if (i == 0) "left" else "right").apply()
            }
            applyDockTheme()
        }
    }

    private fun showHomeCustomizePopup() {
        val groups = listOf(
            Triple("Theme", SmartProFeatures.themes.map { it.first }, SmartProFeatures.currentThemeIndex),
            Triple("Time Size", listOf("32px", "44px", "58px", "72px"), listOf(32, 44, 58, 72).indexOf(prefs.getInt("clock_sz", 44))),
            Triple("App Drawer & Photo", listOf("3-Column Grid", "4-Column Grid", "List View", "Pick Gallery Photo"), -1)
        )
        SmartProFeatures.showAccordionPanel(this, "Home Customize", groups) { g, i ->
            when (g) {
                0 -> { SmartProFeatures.currentThemeIndex = i; prefs.edit().putInt("theme_idx", i).apply(); applyThemeAndWallpaper() }
                1 -> { val sz = listOf(32, 44, 58, 72)[i]; prefs.edit().putInt("clock_sz", sz).apply(); tvMinimalClock.textSize = sz.toFloat() }
                2 -> when (i) {
                    0 -> prefs.edit().putInt("drawer_cols", 3).apply()
                    1 -> prefs.edit().putInt("drawer_cols", 4).apply()
                    2 -> prefs.edit().putInt("drawer_cols", 1).apply()
                    3 -> pickWallpaperLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
        }
    }

    private fun setupVectorNavAndTrackpad() {
        val root = findViewById<FrameLayout>(R.id.rootContainer)
        SmartTrackpadOverlay.attachToBox(
            activity = this, isBn = isBn, rootContainer = root,
            trackpadBox = laptopTrackpadBox, pointerView = virtualMousePointer,
            getActiveWebView = { if (currentMode == 1) smartNoteWebView else activeWebApps.getOrNull(currentWebAppIndex)?.webView },
            onDispatchClick = { cx, cy, isRight -> dispatchCursorClick(cx, cy, isRight) }
        )
        applyDockTheme()
        val bMenu = findViewById<ImageView>(R.id.sysBtnMenu)
        val bHome = findViewById<ImageView>(R.id.sysBtnHome)
        val bRec = findViewById<ImageView>(R.id.sysBtnRecents)
        val bNote = findViewById<ImageView>(R.id.sysBtnNote)
        val bHide = findViewById<ImageView>(R.id.sysBtnHideNav)
        bMenu.setOnClickListener { showMasterAppMenu() }
        bHome.setOnClickListener { if (currentMode == 0 && currentWebAppIndex != -1) selectWebAppTab(-1) else switchMode(0) }
        bRec.setOnClickListener { showLiveRecentsSheet() }
        bNote.setOnClickListener { switchMode(if (currentMode == 1) 0 else 1) }
        bHide.setOnClickListener { hideNavToEdgeLine() }
        listOf(bMenu, bHome, bRec, bNote).forEach { btn ->
            btn.setOnLongClickListener { showBarSettingsPopup(); true }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showLiveRecentsSheet() {
        val dlg = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.parseColor("#CC0A0D14")))
        val d = resources.displayMetrics.density
        val mi = ActivityManager.MemoryInfo()
        (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
        val availGb = String.format(Locale.US, "%.1f", mi.availMem / (1024.0 * 1024.0 * 1024.0))
        val totalGb = String.format(Locale.US, "%.1f", mi.totalMem / (1024.0 * 1024.0 * 1024.0))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#CC0A0D14"))
            setPadding(0, (38 * d).toInt(), 0, (24 * d).toInt())
        }
        root.addView(TextView(this).apply {
            text = "$availGb GB of $totalGb GB available"
            setTextColor(Color.parseColor("#B8F3F2EE"))
            textSize = 12f
            gravity = Gravity.END
            setPadding((18 * d).toInt(), 0, (18 * d).toInt(), (10 * d).toInt())
        })
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((32 * d).toInt(), (10 * d).toInt(), (32 * d).toInt(), (10 * d).toInt())
        }
        val cardW = (resources.displayMetrics.widthPixels * 0.58f).toInt().coerceAtMost((250 * d).toInt())
        val cardH = (resources.displayMetrics.heightPixels * 0.56f).toInt()
        activeWebApps.sortedByDescending { it.pinned }.forEach { item ->
            val slot = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = (16 * d).toInt()
                }
            }
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(4, 0, 4, (8 * d).toInt())
            }
            head.addView(TextView(this).apply {
                text = item.name.take(1).uppercase()
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                textSize = 12f
                background = SmartProFeatures.makeMinimalCard("#2B6CB0", 8f, null)
                layoutParams = LinearLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt()).apply { marginEnd = (8 * d).toInt() }
            })
            head.addView(TextView(this).apply {
                text = item.name
                setTextColor(Color.parseColor("#F3F2EE"))
                textSize = 13f
                maxLines = 1
            })
            val card = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(cardW, cardH)
                background = SmartOverlayManager.glassCard("#FF11141C", 24f, if (item.pinned) "#9EF3EBDA" else "#33FFFFFF")
            }
            val thumb = ImageView(this).apply {
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            if (item.webView.width > 0 && item.webView.height > 0) {
                val bmp = Bitmap.createBitmap(item.webView.width, item.webView.height, Bitmap.Config.ARGB_8888)
                item.webView.draw(Canvas(bmp))
                thumb.setImageBitmap(bmp)
            }
            val pinBtn = TextView(this).apply {
                text = if (item.pinned) "L" else "U"
                gravity = Gravity.CENTER
                textSize = 11f
                setTextColor(Color.parseColor(if (item.pinned) "#141519" else "#F3F2EE"))
                background = if (item.pinned) SmartOverlayManager.champagnePill(99f)
                else SmartProFeatures.makeMinimalCard("#AD0C0F16", 99f, "#57FFFFFF")
                layoutParams = FrameLayout.LayoutParams((30 * d).toInt(), (30 * d).toInt(), Gravity.TOP or Gravity.END).apply {
                    topMargin = (10 * d).toInt()
                    marginEnd = (10 * d).toInt()
                }
                setOnClickListener {
                    item.pinned = !item.pinned
                    dlg.dismiss()
                    showLiveRecentsSheet()
                }
            }
            card.addView(thumb)
            card.addView(pinBtn)
            var downY = 0f
            card.setOnTouchListener { _, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> { downY = ev.rawY; false }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = ev.rawY - downY
                        if (dy < -8f) {
                            slot.translationY = if (item.pinned) dy * 0.2f else dy
                            if (!item.pinned) slot.alpha = (1f + dy / 260f).coerceIn(0.15f, 1f)
                        }
                        false
                    }
                    MotionEvent.ACTION_UP -> {
                        val dy = ev.rawY - downY
                        if (!item.pinned && dy < -110f) {
                            item.webView.destroy()
                            activeWebApps.remove(item)
                            selectWebAppTab(activeWebApps.size - 1)
                            dlg.dismiss()
                            showLiveRecentsSheet()
                        } else if (Math.abs(dy) < 16f) {
                            dlg.dismiss()
                            selectWebAppTab(activeWebApps.indexOf(item))
                        } else {
                            slot.animate().translationY(0f).alpha(1f).setDuration(180).start()
                        }
                        true
                    }
                    else -> false
                }
            }
            slot.addView(head)
            slot.addView(card)
            row.addView(slot)
        }
        root.addView(HorizontalScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(row)
        })
        root.addView(TextView(this).apply {
            text = "×"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#F3F2EE"))
            background = SmartProFeatures.makeMinimalCard("#1FFFFFFF", 99f, "#38FFFFFF")
            layoutParams = LinearLayout.LayoutParams((50 * d).toInt(), (50 * d).toInt()).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
            setOnClickListener {
                activeWebApps.filter { !it.pinned }.forEach { it.webView.destroy() }
                activeWebApps.removeAll { !it.pinned }
                selectWebAppTab(activeWebApps.size - 1)
                dlg.dismiss()
            }
        })
        dlg.setContentView(root)
        dlg.show()
    }
    private fun showChangeLinkAboveKeyboardPopup() {
        val active = activeWebApps.getOrNull(currentWebAppIndex) ?: return
        val dlg = Dialog(this)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dlg.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
        )
        val d = resources.displayMetrics.density
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = SmartOverlayManager.glassCard("#F2131720", 99f, "#2EFFFFFF")
            setPadding((16 * d).toInt(), (5 * d).toInt(), (5 * d).toInt(), (5 * d).toInt())
        }
        val et = EditText(this).apply {
            hint = "Enter new link..."
            setText(active.url)
            setTextColor(Color.parseColor("#F3F2EE"))
            setHintTextColor(Color.parseColor("#80F3F2EE"))
            background = null
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_DONE
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        fun applyNewUrl() {
            val u = normalizeUrl(et.text.toString())
            if (u.isNotEmpty()) {
                hideKeyboard(et)
                dlg.dismiss()
                active.webView.loadUrl(u)
            }
        }
        val goBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = SmartProFeatures.makeMinimalCard("#FF1E2129", 99f, "#33FFFFFF")
            setPadding((12 * d).toInt(), (4 * d).toInt(), (5 * d).toInt(), (4 * d).toInt())
            addView(TextView(this@MainActivity).apply {
                text = "Go"
                setTextColor(Color.parseColor("#F6F4EF"))
                textSize = 12.5f
                setPadding(0, 0, (6 * d).toInt(), 0)
            })
            addView(TextView(this@MainActivity).apply {
                text = "↗"
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#141519"))
                textSize = 12f
                background = SmartOverlayManager.champagnePill(99f)
                layoutParams = LinearLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt())
            })
            setOnClickListener { applyNewUrl() }
        }
        et.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                applyNewUrl()
                true
            } else false
        }
        bar.addView(et)
        bar.addView(goBtn)
        dlg.setContentView(bar)
        dlg.window?.setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        dlg.window?.attributes = dlg.window?.attributes?.apply { y = (16 * d).toInt() }
        dlg.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dlg.show()
        et.requestFocus()
    }

    private fun showMasterAppMenu() {
        val active = activeWebApps.getOrNull(currentWebAppIndex)
        val root = findViewById<FrameLayout>(R.id.rootContainer)
        val webItems = if (currentMode == 0 && active != null) {
            listOf(
                "Reload / Refresh",
                "Change Link",
                if (active.isDesktop) "Switch to Mobile View" else "Switch to Desktop View",
                "Close Current WebApp"
            )
        } else listOf("Open Save Link")
        val groups = listOf(
            Triple("WebApp Controls", webItems, -1),
            Triple("Trackpad & Tools", listOf("Toggle Cursor Trackpad", "Trackpad Settings", "Auto-Paste List", "Toggle 1.1.1.1 VPN"), -1),
            Triple("System & Theme", listOf(if (currentMode == 1) "Switch to WebApp Hub" else "Switch to Smart Note", "Bar Settings", "Home Customize", "App Settings"), -1)
        )
        SmartProFeatures.showAccordionPanel(this, "Smart App Menu", groups) { g, i ->
            when (g) {
                0 -> if (currentMode == 0 && active != null) when (i) {
                    0 -> active.webView.reload()
                    1 -> showChangeLinkAboveKeyboardPopup()
                    2 -> {
                        active.isDesktop = !active.isDesktop
                        active.webView.settings.userAgentString = if (active.isDesktop) SmartProFeatures.WINDOWS_11_UA else null
                        active.webView.reload()
                    }
                    3 -> {
                        active.webView.destroy()
                        if (currentWebAppIndex in activeWebApps.indices) activeWebApps.removeAt(currentWebAppIndex)
                        selectWebAppTab(activeWebApps.size - 1)
                    }
                } else showSaveLinkStorePopup()
                1 -> when (i) {
                    0 -> {
                        if (laptopTrackpadBox.visibility == View.VISIBLE) {
                            laptopTrackpadBox.visibility = View.GONE
                            virtualMousePointer.visibility = View.GONE
                        } else SmartTrackpadOverlay.showActivePadMode(root, laptopTrackpadBox, virtualMousePointer)
                    }
                    1 -> SmartTrackpadOverlay.openTrackpadSettingsSheet(this, root, laptopTrackpadBox, virtualMousePointer) {
                        if (currentMode == 1) smartNoteWebView else activeWebApps.getOrNull(currentWebAppIndex)?.webView
                    }
                    2 -> SmartTrackpadOverlay.showPasteQueueSetupDialog(this, isBn)
                    3 -> SmartVpnHelper.toggle1111VpnInvisible(this, isBn) { updateVpnStatusLabel() }
                }
                2 -> when (i) {
                    0 -> switchMode(if (currentMode == 1) 0 else 1)
                    1 -> showBarSettingsPopup()
                    2 -> showHomeCustomizePopup()
                    3 -> SmartProFeatures.showGlobalHomeSettings(
                        this, isBn,
                        { pickWallpaperLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        { applyThemeAndWallpaper() }
                    )
                }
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
        val loc = IntArray(2)
        target.getLocationOnScreen(loc)
        val rx = cx - loc[0] + (SmartTrackpadOverlay.clickAreaRadiusPx * 0.25f)
        val ry = cy - loc[1] + (SmartTrackpadOverlay.clickAreaRadiusPx * 0.25f)
        val now = SystemClock.uptimeMillis()
        target.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, rx, ry, 0))
        val delay = if (isRightClick) 650L else 35L
        clockHandler.postDelayed({
            target.dispatchTouchEvent(MotionEvent.obtain(now, now + delay, MotionEvent.ACTION_UP, rx, ry, 0))
        }, delay)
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
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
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
