package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Base64
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID

class MainActivity : AppCompatActivity() {
    private val prefs by lazy { getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE) }
    private lateinit var root: FrameLayout
    private lateinit var stage: FrameLayout
    private lateinit var uiWebView: WebView
    private lateinit var dockWebView: WebView
    private lateinit var trackpadBox: LinearLayout
    private lateinit var pointerView: ImageView

    private data class WebTab(
        val id: String,
        val name: String,
        var url: String,
        val webView: WebView,
        var locked: Boolean = false
    )

    private val tabs = mutableListOf<WebTab>()
    private var activeTabId: String? = null
    private var currentAsset = "pin.html"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#090C13"))
        }
        stage = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        uiWebView = createAssetWebView(transparent = false)
        dockWebView = createAssetWebView(transparent = true).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (110 * resources.displayMetrics.density).toInt(),
                Gravity.BOTTOM
            )
            visibility = View.GONE
            loadUrl("file:///android_asset/dock.html")
        }
        trackpadBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                (220 * resources.displayMetrics.density).toInt(),
                (225 * resources.displayMetrics.density).toInt(),
                Gravity.BOTTOM or Gravity.END
            ).apply { bottomMargin = (96 * resources.displayMetrics.density).toInt() }
        }
        pointerView = ImageView(this).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(48, 48)
        }
        root.addView(stage)
        root.addView(dockWebView)
        root.addView(trackpadBox)
        root.addView(pointerView)
        setContentView(root)

        WindowCompat.getInsetsController(window, window.decorView).hide(
            WindowInsetsCompat.Type.navigationBars()
        )
        SmartTrackpadOverlay.attachToBox(
            activity = this,
            isBn = false,
            rootContainer = root,
            trackpadBox = trackpadBox,
            pointerView = pointerView,
            getActiveWebView = { tabs.firstOrNull { it.id == activeTabId }?.webView },
            onDispatchClick = { x, y, _ ->
                tabs.firstOrNull { it.id == activeTabId }?.webView?.let { wv ->
                    val now = SystemClock.uptimeMillis()
                    wv.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0))
                    wv.dispatchTouchEvent(MotionEvent.obtain(now, now + 35L, MotionEvent.ACTION_UP, x, y, 0))
                }
            }
        )
        setupBack()
        syncPinFromFirebase()
        showAssetPage("pin.html", showDock = false)
        showAppOpeningSplash()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createAssetWebView(transparent: Boolean): WebView = WebView(this).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        overScrollMode = View.OVER_SCROLL_NEVER
        if (transparent) setBackgroundColor(Color.TRANSPARENT)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            textZoom = 100
            useWideViewPort = false
            loadWithOverviewMode = false
        }
        addJavascriptInterface(SmartBridge(), "SmartBridge")
        webViewClient = WebViewClient()
    }

    private fun showAssetPage(file: String, showDock: Boolean) {
        currentAsset = file
        activeTabId = null
        stage.removeAllViews()
        stage.addView(uiWebView)
        uiWebView.loadUrl("file:///android_asset/$file")
        dockWebView.visibility = if (showDock) View.VISIBLE else View.GONE
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebAppView(): WebView = WebView(this).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        overScrollMode = View.OVER_SCROLL_NEVER
        setInitialScale(0)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = false
            loadWithOverviewMode = false
            textZoom = 100
            mediaPlaybackRequiresUserGesture = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            allowFileAccess = true
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = WebSettings.getDefaultUserAgent(this@MainActivity)
                .replace("; wv", "")
                .replace("Version/4.0 ", "")
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val u = request?.url?.toString() ?: return false
                if (u.startsWith("http://") || u.startsWith("https://")) {
                    view?.loadUrl(u)
                }
                return true
            }
        }
    }
    private fun openTab(tab: WebTab) {
        activeTabId = tab.id
        stage.removeAllViews()
        stage.addView(tab.webView)
        dockWebView.visibility = View.VISIBLE
    }

    private fun captureThumb(wv: WebView): String {
        if (wv.width <= 0 || wv.height <= 0) return ""
        return try {
            val w = 240
            val h = (wv.height * (w.toFloat() / wv.width)).toInt().coerceIn(240, 520)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bmp)
            cv.scale(w.toFloat() / wv.width, h.toFloat() / wv.height)
            wv.draw(cv)
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
            bmp.recycle()
            "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
    }

    private fun syncPinFromFirebase() {
        val dbUrl = prefs.getString("firebase_pin_url", "")?.trim().orEmpty()
        if (dbUrl.isEmpty()) return
        Thread {
            try {
                val raw = URL(dbUrl).readText().trim().trim('"')
                if (raw.length == 4 && raw.all { it.isDigit() }) {
                    prefs.edit().putString("special_backup_code", raw).apply()
                    runOnUiThread {
                        if (currentAsset == "pin.html") {
                            uiWebView.evaluateJavascript("window.onFirebasePinSynced&&window.onFirebasePinSynced();", null)
                        }
                    }
                }
            } catch (_: Exception) {}
        }.start()
    }

    private fun pushPinToFirebase(code: String) {
        val dbUrl = prefs.getString("firebase_pin_url", "")?.trim().orEmpty()
        if (dbUrl.isEmpty()) return
        Thread {
            try {
                val conn = (URL(dbUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                conn.outputStream.use { it.write("\"$code\"".toByteArray()) }
                conn.responseCode
                conn.disconnect()
            } catch (_: Exception) {}
        }.start()
    }

    private fun setupBack() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val active = tabs.firstOrNull { it.id == activeTabId }
                if (active != null) {
                    if (active.webView.canGoBack()) active.webView.goBack()
                    else showAssetPage("Home.html", showDock = true)
                    return
                }
                if (currentAsset != "Home.html" && currentAsset != "pin.html") {
                    showAssetPage("Home.html", showDock = true)
                } else {
                    finish()
                }
            }
        })
    }
    inner class SmartBridge {
        @JavascriptInterface
        fun hasPin(): Boolean =
            !prefs.getString("special_backup_code", "").isNullOrEmpty()

        @JavascriptInterface
        fun setPin(code: String): Boolean {
            if (code.length != 4 || !code.all { it.isDigit() }) return false
            prefs.edit().putString("special_backup_code", code).apply()
            pushPinToFirebase(code)
            return true
        }

        @JavascriptInterface
        fun verifyPin(code: String): Boolean =
            code == prefs.getString("special_backup_code", "")

        @JavascriptInterface
        fun onUnlocked() = runOnUiThread {
            showAssetPage("Home.html", showDock = true)
        }

        @JavascriptInterface
        fun isVpnOn(): Boolean = SmartVpnHelper.isVpnActive(this@MainActivity)

        @JavascriptInterface
        fun toggleVpn() = runOnUiThread {
            SmartVpnHelper.toggle1111VpnInvisible(this@MainActivity, false) {}
        }

        @JavascriptInterface
        fun getSavedLinks(): String = prefs.getString("pro_webapps", "[]") ?: "[]"

        @JavascriptInterface
        fun saveLink(name: String, url: String) {
            val arr = JSONArray(getSavedLinks())
            for (i in 0 until arr.length()) {
                if (arr.getJSONObject(i).optString("url") == url) return
            }
            arr.put(JSONObject().put("name", name).put("url", url))
            prefs.edit().putString("pro_webapps", arr.toString()).apply()
        }

        @JavascriptInterface
        fun openWebApp(url: String, label: String) = runOnUiThread {
            val existing = tabs.firstOrNull { it.url == url }
            if (existing != null) {
                openTab(existing)
                return@runOnUiThread
            }
            val title = label.ifBlank { Uri.parse(url).host ?: "WebApp" }
            val wv = createWebAppView()
            val tab = WebTab(UUID.randomUUID().toString(), title, url, wv)
            tabs.add(tab)
            openTab(tab)
            wv.loadUrl(url)
        }

        @JavascriptInterface
        fun getInstalledBrowsers(): String {
            val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            val arr = JSONArray()
            packageManager.queryIntentActivities(probe, 0)
                .filter { it.activityInfo.packageName != packageName }
                .distinctBy { it.activityInfo.packageName }
                .forEach { ri ->
                    arr.put(
                        JSONObject()
                            .put("name", ri.loadLabel(packageManager).toString())
                            .put("pkg", ri.activityInfo.packageName)
                    )
                }
            return arr.toString()
        }

        @JavascriptInterface
        fun selectBrowser(pkg: String, name: String) {
            prefs.edit()
                .putString("selected_browser_pkg", pkg)
                .putString("selected_browser_name", name)
                .apply()
        }

        @JavascriptInterface
        fun openBrowser(url: String) = runOnUiThread {
            val pkg = prefs.getString("selected_browser_pkg", "").orEmpty()
            val nm = prefs.getString("selected_browser_name", "Browser").orEmpty()
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            if (pkg.isNotEmpty()) {
                intent.setPackage(pkg)
                SmartVpnHelper.launchExternalWithOverlay(this@MainActivity, pkg, nm, intent)
            } else {
                startActivity(intent)
            }
        }
        @JavascriptInterface
        fun getInstalledApps(): String {
            val probe = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val arr = JSONArray()
            packageManager.queryIntentActivities(probe, 0)
                .filter { it.activityInfo.packageName != packageName }
                .sortedBy { it.loadLabel(packageManager).toString().lowercase(Locale.US) }
                .forEach { ri ->
                    arr.put(
                        JSONObject()
                            .put("name", ri.loadLabel(packageManager).toString())
                            .put("pkg", ri.activityInfo.packageName)
                    )
                }
            return arr.toString()
        }

        @JavascriptInterface
        fun launchApp(pkg: String, name: String) = runOnUiThread {
            packageManager.getLaunchIntentForPackage(pkg)?.let { li ->
                SmartVpnHelper.launchExternalWithOverlay(this@MainActivity, pkg, name, li)
            }
        }

        @JavascriptInterface
        fun saveDockPref(key: String, value: String) {
            prefs.edit().putString("dock_$key", value).apply()
        }

        @JavascriptInterface
        fun onNavAction(action: String) = runOnUiThread {
            when (action) {
                "home" -> showAssetPage("Home.html", showDock = true)
                "recents" -> showAssetPage("recents.html", showDock = true)
                "note" -> {
                    val noteTab = tabs.firstOrNull { it.id == "smart_note_tab" }
                    if (noteTab != null) {
                        openTab(noteTab)
                    } else {
                        val wv = createWebAppView()
                        val tab = WebTab("smart_note_tab", "Smart Note", "file:///android_asset/smart_note.html", wv)
                        tabs.add(tab)
                        openTab(tab)
                        wv.loadUrl(tab.url)
                    }
                }
                "menu" -> {
                    val show = trackpadBox.visibility != View.VISIBLE
                    if (show) SmartTrackpadOverlay.showActivePadMode(root, trackpadBox, pointerView)
                    else {
                        trackpadBox.visibility = View.GONE
                        pointerView.visibility = View.GONE
                    }
                }
            }
        }

        @JavascriptInterface
        fun getRamInfo(): String {
            val mi = ActivityManager.MemoryInfo()
            (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
            val free = String.format(Locale.US, "%.1f", mi.availMem / (1024.0 * 1024.0 * 1024.0))
            val total = String.format(Locale.US, "%.1f", mi.totalMem / (1024.0 * 1024.0 * 1024.0))
            return "$free GB of $total GB available"
        }

        @JavascriptInterface
        fun getRecentTabs(): String {
            val arr = JSONArray()
            tabs.forEach { t ->
                arr.put(
                    JSONObject()
                        .put("id", t.id)
                        .put("name", t.name)
                        .put("url", t.url)
                        .put("locked", t.locked)
                        .put("thumb", captureThumb(t.webView))
                )
            }
            return arr.toString()
        }

        @JavascriptInterface
        fun togglePinRecentTab(id: String, locked: Boolean) {
            tabs.firstOrNull { it.id == id }?.locked = locked
        }

        @JavascriptInterface
        fun openRecentTab(id: String) = runOnUiThread {
            tabs.firstOrNull { it.id == id }?.let { openTab(it) }
        }

        @JavascriptInterface
        fun closeRecentTab(id: String) = runOnUiThread {
            tabs.firstOrNull { it.id == id }?.webView?.destroy()
            tabs.removeAll { it.id == id }
        }

        @JavascriptInterface
        fun clearUnlockedRecentTabs() = runOnUiThread {
            tabs.filter { !it.locked }.forEach { it.webView.destroy() }
            tabs.removeAll { !it.locked }
        }

        @JavascriptInterface
        fun closeRecentsView() = runOnUiThread {
            showAssetPage("Home.html", showDock = true)
        }
    }

    fun toggleGlobalLanguageFromSettings() {
        val cur = prefs.getString("lang", "en")
        prefs.edit().putString("lang", if (cur == "bn") "en" else "bn").apply()
    }

    private fun showAppOpeningSplash() {
        val ctx: Context = this@MainActivity
        val d = ctx.resources.displayMetrics.density
        val splash = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#070A12"))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val card = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams((94 * d).toInt(), (94 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 26 * d
                setColor(Color.parseColor("#0C1220"))
                setStroke((2.2f * d).toInt(), Color.parseColor("#22C55E"))
            }
            addView(ImageView(ctx).apply {
                setImageResource(R.drawable.ic_app_logo)
                layoutParams = FrameLayout.LayoutParams((48 * d).toInt(), (48 * d).toInt(), Gravity.CENTER)
            })
        }
        val title = TextView(ctx).apply {
            text = "SmartWeb"
            setTextColor(Color.parseColor("#4ADE80"))
            textSize = 23f
            setPadding(0, (16 * d).toInt(), 0, (16 * d).toInt())
        }
        val track = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams((210 * d).toInt(), (4.5f * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 99f
                setColor(Color.parseColor("#1FFFFFFF"))
            }
        }
        val fill = View(ctx).apply {
            layoutParams = FrameLayout.LayoutParams((96 * d).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(
                    Color.parseColor("#38BDF8"),
                    Color.parseColor("#22C55E"),
                    Color.parseColor("#A855F7"),
                    Color.parseColor("#F97316")
                )
            ).apply { cornerRadius = 99f }
        }
        track.addView(fill)
        splash.addView(card)
        splash.addView(title)
        splash.addView(track)
        root.addView(splash)
        fill.translationX = -100 * d
        fill.animate().translationX(210 * d).setDuration(1900).start()
        splash.postDelayed({
            splash.animate().alpha(0f).setDuration(260).withEndAction {
                root.removeView(splash)
            }.start()
        }, 2000)
    }
}
