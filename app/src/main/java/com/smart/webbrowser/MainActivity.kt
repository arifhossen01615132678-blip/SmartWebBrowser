package com.smart.webbrowser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class MainActivity : AppCompatActivity() {
    private val prefs by lazy {
        getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE)
    }
    private lateinit var root: FrameLayout
    private lateinit var stage: FrameLayout
    private lateinit var dockView: View
    private lateinit var fullscreenBox: FrameLayout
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
    private var currentScreen = "home"
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var customVideoView: View? = null
    private var customVideoCb: WebChromeClient.CustomViewCallback? = null

    private val filePicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val uris = WebChromeClient.FileChooserParams.parseResult(res.resultCode, res.data)
        fileCallback?.onReceiveValue(uris)
        fileCallback = null
    }

    private val wallPicker = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val out = File(filesDir, "home_wallpaper.jpg")
            contentResolver.openInputStream(uri)?.use { inp ->
                FileOutputStream(out).use { fos -> inp.copyTo(fos) }
            }
            if (currentScreen == "home") showHome()
        } catch (_: Exception) {}
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        val d = resources.displayMetrics.density
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#090C13"))
        }
        stage = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply { bottomMargin = (64 * d).toInt() }
        }
        ViewCompat.setOnApplyWindowInsetsListener(stage) { v, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            v.setPadding(0, top, 0, 0)
            insets
        }
        dockView = SmartDockAndRecents.attachDock(this, root) { act ->
            handleDockAction(act)
        }.apply { visibility = View.GONE }

        fullscreenBox = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        trackpadBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                (220 * d).toInt(),
                (225 * d).toInt(),
                Gravity.BOTTOM or Gravity.END
            ).apply { bottomMargin = (72 * d).toInt() }
        }
        pointerView = ImageView(this).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(48, 48)
        }

        root.addView(stage)
        root.addView(dockView)
        root.addView(trackpadBox)
        root.addView(pointerView)
        root.addView(fullscreenBox)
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
                    wv.dispatchTouchEvent(
                        MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
                    )
                    wv.dispatchTouchEvent(
                        MotionEvent.obtain(now, now + 35L, MotionEvent.ACTION_UP, x, y, 0)
                    )
                }
            }
        )
        setupBack()
        syncPinFromFirebase()
        showAppOpeningSplash()
        SmartProFeatures.requireSpecialCodeOnLaunch(this, false) {
            pushPinToFirebase(SmartProFeatures.getSpecialCode(this))
            showHome()
        }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }
    private fun showHome() {
        currentScreen = "home"
        activeTabId = null
        dockView.visibility = View.VISIBLE
        stage.removeAllViews()
        stage.addView(
            SmartHomeScreen.buildHomeView(
                activity = this,
                onOpenBrowser = { url -> openExternalBrowser(url) },
                onOpenWebApp = { url, label -> openWebAppTab(url, label) },
                onToggleVpn = { cb -> SmartVpnHelper.toggle1111VpnInvisible(this, false, cb) },
                onLaunchApp = { pkg, name ->
                    packageManager.getLaunchIntentForPackage(pkg)?.let { li ->
                        SmartVpnHelper.launchExternalWithOverlay(this, pkg, name, li)
                    }
                },
                onPickWallpaper = { wallPicker.launch("image/*") }
            )
        )
    }

    private fun openExternalBrowser(url: String) {
        val pkg = prefs.getString("selected_browser_pkg", "").orEmpty()
        val nm = prefs.getString("selected_browser_name", "Browser").orEmpty()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (pkg.isNotEmpty()) {
            intent.setPackage(pkg)
            SmartVpnHelper.launchExternalWithOverlay(this, pkg, nm, intent)
        } else {
            startActivity(intent)
        }
    }

    private fun openWebAppTab(url: String, label: String) {
        val existing = tabs.firstOrNull { it.url == url }
        if (existing != null) {
            showTab(existing)
            return
        }
        val title = label.ifBlank { Uri.parse(url).host ?: "WebApp" }
        val wv = createWebAppView()
        val tab = WebTab(UUID.randomUUID().toString(), title, url, wv)
        tabs.add(tab)
        showTab(tab)
        wv.loadUrl(url)
    }

    private fun showTab(tab: WebTab) {
        currentScreen = "tab"
        activeTabId = tab.id
        dockView.visibility = View.VISIBLE
        stage.removeAllViews()
        stage.addView(tab.webView)
    }

    private fun showRecents() {
        currentScreen = "recents"
        activeTabId = null
        dockView.visibility = View.VISIBLE
        val entries = tabs.map { t ->
            SmartDockAndRecents.RecentEntry(
                id = t.id,
                name = t.name,
                url = t.url,
                locked = t.locked,
                thumb = captureThumb(t.webView)
            )
        }
        stage.removeAllViews()
        stage.addView(
            SmartDockAndRecents.buildRecentsView(
                activity = this,
                entries = entries,
                onOpen = { id -> tabs.firstOrNull { it.id == id }?.let { showTab(it) } },
                onPin = { id, locked -> tabs.firstOrNull { it.id == id }?.locked = locked },
                onCloseOne = { id ->
                    tabs.firstOrNull { it.id == id }?.webView?.destroy()
                    tabs.removeAll { it.id == id }
                },
                onClearUnlocked = {
                    tabs.filter { !it.locked }.forEach { it.webView.destroy() }
                    tabs.removeAll { !it.locked }
                    if (tabs.isEmpty()) showHome() else showRecents()
                }
            )
        )
    }

    private fun handleDockAction(action: String) {
        when (action) {
            "home" -> showHome()
            "recents" -> showRecents()
            "note" -> {
                val noteTab = tabs.firstOrNull { it.id == "smart_note_tab" }
                if (noteTab != null) {
                    showTab(noteTab)
                } else {
                    val wv = createWebAppView().apply {
                        addJavascriptInterface(object {
                            @JavascriptInterface
                            fun onTextCopied(txt: String) {
                                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("SmartNote", txt))
                            }

                            @JavascriptInterface
                            fun getClipboardText(): String {
                                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                return cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                            }
                        }, "AndroidNoteBridge")
                    }
                    val tab = WebTab("smart_note_tab", "Smart Note", "file:///android_asset/smart_note.html", wv)
                    tabs.add(tab)
                    showTab(tab)
                    wv.loadUrl(tab.url)
                }
            }
            "menu" -> {
                if (trackpadBox.visibility != View.VISIBLE) {
                    SmartTrackpadOverlay.showActivePadMode(root, trackpadBox, pointerView)
                } else {
                    trackpadBox.visibility = View.GONE
                    pointerView.visibility = View.GONE
                }
            }
        }
    }
    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebAppView(): WebView = WebView(this).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        overScrollMode = View.OVER_SCROLL_NEVER
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = false
            loadWithOverviewMode = false
            textZoom = 100
            mediaPlaybackRequiresUserGesture = false
            setSupportZoom(true)
            builtInZoomControls = true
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
        setDownloadListener { url, _, cd, mime, _ ->
            SmartDownloadManager.startInAppDownload(this@MainActivity, false, url, cd, mime)
        }
        webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = filePathCallback
                return try {
                    fileChooserParams?.createIntent()?.let { filePicker.launch(it) }
                    true
                } catch (_: Exception) {
                    fileCallback = null
                    false
                }
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                runOnUiThread { request?.grant(request.resources) }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) return
                customVideoView = view
                customVideoCb = callback
                fullscreenBox.removeAllViews()
                fullscreenBox.addView(view)
                fullscreenBox.visibility = View.VISIBLE
            }

            override fun onHideCustomView() {
                fullscreenBox.removeAllViews()
                fullscreenBox.visibility = View.GONE
                customVideoCb?.onCustomViewHidden()
                customVideoView = null
                customVideoCb = null
            }
        }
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

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? =
                if (SmartProFeatures.shouldBlockAd(request?.url?.host)) {
                    SmartProFeatures.emptyResponse()
                } else null

            override fun onPageFinished(view: WebView?, url: String?) {
                CookieManager.getInstance().flush()
                SmartProFeatures.injectSmartWebScripts(view, true, false, "")
            }
        }
    }

    private fun captureThumb(wv: WebView): Bitmap? {
        if (wv.width <= 0 || wv.height <= 0) return null
        return try {
            val w = 240
            val h = (wv.height * (w.toFloat() / wv.width)).toInt().coerceIn(240, 520)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bmp)
            cv.scale(w.toFloat() / wv.width, h.toFloat() / wv.height)
            wv.draw(cv)
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun pinEndpoint(): String {
        val custom = prefs.getString("firebase_pin_url", "")?.trim().orEmpty()
        if (custom.isNotEmpty()) return custom
        return "https://firebasedatabase.app"
    }

    private fun syncPinFromFirebase() {
        Thread {
            try {
                val raw = URL(pinEndpoint()).readText().trim().trim('"')
                if (raw.length == 4 && raw.all { it.isDigit() }) {
                    SmartProFeatures.saveSpecialCode(this, raw)
                }
            } catch (_: Exception) {}
        }.start()
    }

    private fun pushPinToFirebase(code: String) {
        if (code.length != 4 || !code.all { it.isDigit() }) return
        Thread {
            try {
                val conn = (URL(pinEndpoint()).openConnection() as HttpURLConnection).apply {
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
                if (customVideoView != null) {
                    fullscreenBox.removeAllViews()
                    fullscreenBox.visibility = View.GONE
                    customVideoCb?.onCustomViewHidden()
                    customVideoView = null
                    customVideoCb = null
                    return
                }
                val active = tabs.firstOrNull { it.id == activeTabId }
                if (active != null) {
                    if (active.webView.canGoBack()) active.webView.goBack() else showHome()
                    return
                }
                if (currentScreen != "home") showHome() else finish()
            }
        })
    }

    fun toggleGlobalLanguageFromSettings() {
        val cur = prefs.getString("lang", "en")
        prefs.edit().putString("lang", if (cur == "bn") "en" else "bn").apply()
    }

    private fun showAppOpeningSplash() {
        val d = resources.displayMetrics.density
        val splash = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#070A12"))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val card = FrameLayout(this).apply {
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
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
            setTextColor(Color.parseColor("#4ADE80"))
            textSize = 23f
            setPadding(0, (16 * d).toInt(), 0, (16 * d).toInt())
        }
        val track = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams((210 * d).toInt(), (4.5f * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 99f
                setColor(Color.parseColor("#1FFFFFFF"))
            }
        }
        val fill = View(this).apply {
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
