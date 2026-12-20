package com.smart.webbrowser

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Base64
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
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
    private lateinit var homeHost: FrameLayout
    private lateinit var webAppHost: FrameLayout
    private lateinit var browserHost: FrameLayout
    private lateinit var noteHost: FrameLayout
    private lateinit var recentsHost: FrameLayout
    private lateinit var dockView: View
    private lateinit var fullscreenBox: FrameLayout
    private lateinit var trackpadBox: LinearLayout
    private lateinit var pointerView: ImageView

    private var homeView: View? = null
    private var browserChromeView: View? = null
    private var browserWebHost: FrameLayout? = null
    private var browserUpdateHeader: ((String, String, Boolean, Boolean, Boolean, Int) -> Unit)? = null
    private var browserShowVideo: ((DetectedVideo) -> Unit)? = null
    private var browserOpenMenu: (() -> Unit)? = null
    private var browserSetBarVisible: ((Boolean) -> Unit)? = null
    private var browserSetBarBottomOffset: ((Int, Boolean) -> Unit)? = null
    private var isBrowserBarVisible = true
    private var lastBrowserBarHeightPx = 0

    private var topInsetPx = 0
    private var navBottomPx = 0
    private var imeBottomPx = 0
    private var isDockCurrentlyVisible = true

    private data class WebTab(
        val id: String,
        var name: String,
        var rootUrl: String,
        var url: String,
        val webView: WebView,
        val isWebApp: Boolean,
        val isIncognito: Boolean = false,
        var locked: Boolean = false,
        var desktop: Boolean = false,
        var zoomEnabled: Boolean = false,
        var lastThumb: Bitmap? = null,
        var sniffer: SmartVideoSniffer? = null
    )

    private val tabs = mutableListOf<WebTab>()
    private var noteTab: WebTab? = null
    private lateinit var webAppAutoSave: SmartWebAppAutoSave
    private lateinit var serialPaster: SmartSerialPasterOverlay
    private var pendingSharedWebAppUrl: String? = null
    private var noteTabPageReady = false
    private var noteTabLoadedAtMs = 0L
    private val pendingNoteScripts = mutableListOf<Pair<String, ((String?) -> Unit)?>>()
    private var pendingNoteJump: Pair<String, Int>? = null
    private var activeTabId: String? = null
    private var currentScreen = "home" // home | webapp | browser | note | recents
    private var isUnlocked = false
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingWebPerm: PermissionRequest? = null
    private var customVideoView: View? = null
    private var customVideoCb: WebChromeClient.CustomViewCallback? = null

    private val filePicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        var uris = WebChromeClient.FileChooserParams.parseResult(res.resultCode, res.data)
        if (uris == null && res.resultCode == RESULT_OK) {
            val clip = res.data?.clipData
            if (clip != null && clip.itemCount > 0) {
                uris = Array(clip.itemCount) { idx -> clip.getItemAt(idx).uri }
            } else {
                res.data?.data?.let { single -> uris = arrayOf(single) }
            }
        }
        fileCallback?.onReceiveValue(uris)
        fileCallback = null
    }

    private val mediaPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val req = pendingWebPerm ?: return@registerForActivityResult
        pendingWebPerm = null
        req.grant(req.resources)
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
            SmartHomeScreen.refreshHomeState(homeView)
        } catch (_: Exception) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SmartProFeatures.init(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }

        val d = resources.displayMetrics.density
        root = FrameLayout(this)
        stage = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        homeHost = FrameLayout(this).apply { layoutParams = matchLayout(); isClickable = false; isFocusable = false }
        webAppHost = FrameLayout(this).apply { layoutParams = matchLayout(); visibility = View.GONE; isClickable = false; isFocusable = false }
        browserHost = FrameLayout(this).apply { layoutParams = matchLayout(); visibility = View.GONE; isClickable = false; isFocusable = false }
        noteHost = FrameLayout(this).apply { layoutParams = matchLayout(); visibility = View.GONE; isClickable = false; isFocusable = false }
        recentsHost = FrameLayout(this).apply { layoutParams = matchLayout(); visibility = View.GONE; isClickable = false; isFocusable = false }

        stage.addView(homeHost)
        stage.addView(webAppHost)
        stage.addView(browserHost)
        stage.addView(noteHost)
        stage.addView(recentsHost)

        dockView = SmartDockAndRecents.attachDock(
            activity = this,
            root = root,
            onDockVisibilityChanged = { visible ->
                isDockCurrentlyVisible = visible
                updateStageInsets()
            },
            onAction = { act -> handleDockAction(act) }
        )

        fullscreenBox = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            layoutParams = matchLayout()
        }
        trackpadBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                (220 * d).toInt(),
                (225 * d).toInt(),
                Gravity.BOTTOM or Gravity.END
            ).apply { bottomMargin = (76 * d).toInt() }
        }
        pointerView = ImageView(this).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt())
        }

        root.addView(stage)
        root.addView(dockView)
        root.addView(trackpadBox)
        root.addView(pointerView)
        root.addView(fullscreenBox)
        webAppAutoSave = SmartWebAppAutoSave(
            activity = this,
            root = root,
            getCurrentScreen = { currentScreen },
            getActiveWebAppWebView = { tid ->
                tabs.firstOrNull { it.id == tid && it.isWebApp && it.id == activeTabId }?.webView
            },
            runNoteJs = { js, onResult -> runSmartNoteJs(js, onResult) },
            openNoteAtLine = { folderId, lineIdx -> openSmartNoteAtLine(folderId, lineIdx) }
        )
        serialPaster = SmartSerialPasterOverlay(
            activity = this,
            root = root,
            getActiveWebView = { getCurrentlyVisibleWebView() },
            runNoteJs = { js, onResult -> runSmartNoteJs(js, onResult) }
        )
        setContentView(root)
        applyAppThemeEverywhere()

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            topInsetPx = insets.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()).top
            navBottomPx = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            imeBottomPx = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            updateStageInsets()
            insets
        }

        attachTrackpad()
        setupBack()
        syncPinFromFirebase()

        val launchUrl = intent?.dataString
        val sharedWebAppUrl = extractSharedWebAppUrl(intent)
        if (!sharedWebAppUrl.isNullOrBlank()) {
            pendingSharedWebAppUrl = sharedWebAppUrl
        }
        showAppOpeningSplash {
            SmartProFeatures.requireSpecialCodeOnLaunch(this, SmartProFeatures.isBn(this)) {
                isUnlocked = true
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                pushPinToFirebase(SmartProFeatures.getSpecialCode(this))
                restoreTabsState()
                val pendingShare = pendingSharedWebAppUrl
                pendingSharedWebAppUrl = null
                if (!pendingShare.isNullOrBlank()) {
                    openSharedUrlInWebApp(pendingShare)
                } else if (!launchUrl.isNullOrBlank() && (launchUrl.startsWith("http://") || launchUrl.startsWith("https://"))) {
                    openBuiltInBrowser(launchUrl, newTab = false, isIncognito = false)
                } else {
                    val lastScreen = prefs.getString("last_screen", "home") ?: "home"
                    val lastId = prefs.getString("last_active_tab_id", "") ?: ""
                    val restored = tabs.firstOrNull { it.id == lastId }
                    if (restored != null && (lastScreen == "webapp" || lastScreen == "browser")) {
                        showTab(restored)
                    } else {
                        showHome()
                    }
                }
                serialPaster.setVisibleAllowed(currentScreen != "recents" && customVideoView == null)
            }
        }
    }

    private fun extractSharedWebAppUrl(srcIntent: Intent?): String? {
        if (srcIntent == null || srcIntent.action != Intent.ACTION_SEND) return null
        val sharedText = srcIntent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        if (sharedText.isEmpty()) return null
        val match = Regex("https?://[^\\s<>\"'\\)]+", RegexOption.IGNORE_CASE).find(sharedText)
        val raw = match?.value ?: return null
        return raw.trimEnd('.', ',', ';', '!', '?')
    }

    private fun openSharedUrlInWebApp(url: String) {
        val targetHost = normalizedRootHost(url)
        val existing = tabs.firstOrNull {
            it.isWebApp && (it.rootUrl.equals(url, true) ||
                (targetHost.isNotEmpty() && normalizedRootHost(it.rootUrl) == targetHost))
        }
        if (existing != null) {
            existing.url = url
            existing.webView.loadUrl(url)
            webAppAutoSave.onTabOpened(existing.id, existing.rootUrl)
            showTab(existing)
            return
        }
        openWebAppTab(url, "")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val sharedUrl = extractSharedWebAppUrl(intent)
        if (!sharedUrl.isNullOrBlank()) {
            if (isUnlocked) {
                openSharedUrlInWebApp(sharedUrl)
            } else {
                pendingSharedWebAppUrl = sharedUrl
            }
            return
        }
        val u = intent.dataString
        if (isUnlocked && !u.isNullOrBlank() && (u.startsWith("http://") || u.startsWith("https://"))) {
            openBuiltInBrowser(u, newTab = true, isIncognito = false)
        }
    }

    private fun matchLayout(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

    private fun currentDockClearPx(): Int {
        val showDock = currentScreen != "recents" && isDockCurrentlyVisible
        return if (showDock && imeBottomPx == 0) SmartDockAndRecents.estimatedDockClearancePx(this) else 0
    }

    private fun updateDockPositionForBrowser(animate: Boolean = true) {
        SmartDockAndRecents.setDockOffsetY(0f, animate)
        val d = resources.displayMetrics.density
        val dockH = if (isDockCurrentlyVisible && dockView.visibility == View.VISIBLE && dockView.height > 0) {
            dockView.height + (8 * d).toInt()
        } else {
            currentDockClearPx()
        }
        val browserOffset = if (currentScreen == "browser" &&
            SmartProFeatures.browserBarBottom &&
            imeBottomPx == 0 &&
            isDockCurrentlyVisible
        ) dockH else 0
        browserSetBarBottomOffset?.invoke(browserOffset, animate)
    }

    private fun applyNoteDockClearance(clearPx: Int) {
        val wv = noteTab?.webView ?: return
        val clearDp = (clearPx / resources.displayMetrics.density).toInt()
        val js = "(function(){var c=$clearDp;" +
            "var s=document.getElementById('sw_note_dock_css');" +
            "if(!s){s=document.createElement('style');s.id='sw_note_dock_css';(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=c>0?" +
            "('body{padding-bottom:'+(85+c)+'px !important;}.container{padding-bottom:'+(95+c)+'px !important;}.bottom-chat-bar,.bulk-bar{bottom:'+c+'px !important;transition:bottom 0.18s ease;}#floatingCopyNext:not([style*=\"top:\"]){bottom:'+(72+c)+'px !important;}#sendUndoToastBtn{bottom:'+(132+c)+'px !important;}#toast{bottom:'+(75+c)+'px !important;}#inAppBrowserLayer{bottom:'+c+'px !important;}#inAppBrowserLayer.floating-mini-mode{bottom:'+(68+c)+'px !important;}'):" +
            "('body{padding-bottom:85px !important;}.container{padding-bottom:95px !important;}.bottom-chat-bar,.bulk-bar{bottom:0px !important;transition:bottom 0.18s ease;}#floatingCopyNext:not([style*=\"top:\"]){bottom:72px !important;}#sendUndoToastBtn{bottom:132px !important;}#toast{bottom:75px !important;}#inAppBrowserLayer{bottom:0px !important;}#inAppBrowserLayer.floating-mini-mode{bottom:68px !important;}');" +
            "})();"
        wv.evaluateJavascript(js, null)
    }

    private fun applyWebAppDockClearance(wv: WebView?, clearPx: Int) {
        if (wv == null) return
        val clearDp = (clearPx / resources.displayMetrics.density).toInt()
        val js = "(function(){try{" +
            "var c=$clearDp,b=document.body;if(!b)return;" +
            "if(b.dataset.swOrigPb===undefined){b.dataset.swOrigPb=String(parseFloat(getComputedStyle(b).paddingBottom)||0);}" +
            "var op=parseFloat(b.dataset.swOrigPb)||0;" +
            "if(c>0){b.style.setProperty('padding-bottom',(op+c)+'px','important');}" +
            "else{b.style.removeProperty('padding-bottom');if(op>0)b.style.paddingBottom=op+'px';delete b.dataset.swOrigPb;}" +
            "var s=document.getElementById('sw_webapp_dock_css');" +
            "if(!s){s=document.createElement('style');s.id='sw_webapp_dock_css';(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=c>0?('html{scroll-padding-bottom:'+c+'px !important;}'):'';" +
            "function shift(cur){" +
            "var vh=window.innerHeight||document.documentElement.clientHeight||0;if(!vh)return;" +
            "var els=document.querySelectorAll('*');" +
            "for(var i=0;i<els.length;i++){var el=els[i];if(el===b||el===document.documentElement)continue;" +
            "if(cur===0){if(el.dataset.swOrigBottom!==undefined){el.style.removeProperty('bottom');delete el.dataset.swOrigBottom;}continue;}" +
            "var st=getComputedStyle(el);if(st.position==='fixed'&&st.display!=='none'&&st.visibility!=='hidden'){" +
            "if(el.dataset.swOrigBottom!==undefined){if(el.dataset.swOrigBottom!=='auto'){var ob=parseFloat(el.dataset.swOrigBottom)||0;el.style.setProperty('bottom',(ob+cur)+'px','important');}continue;}" +
            "var r=el.getBoundingClientRect();" +
            "if(r.height>0&&r.height<vh*0.45&&r.top>vh*0.35&&r.bottom>=vh-24){" +
            "el.dataset.swOrigBottom=(st.bottom!=='auto')?String(parseFloat(st.bottom)||0):'auto';" +
            "if(el.dataset.swOrigBottom!=='auto'){var ob2=parseFloat(el.dataset.swOrigBottom)||0;el.style.setProperty('bottom',(ob2+cur)+'px','important');}" +
            "}}}}" +
            "shift(c);window.__swDockClearDp=c;window.__swShiftDockFixed=shift;" +
            "if(!window.__swDockObs){window.__swDockObs=true;var tm=null;" +
            "var obs=new MutationObserver(function(){if(tm)clearTimeout(tm);tm=setTimeout(function(){if(window.__swShiftDockFixed)window.__swShiftDockFixed(window.__swDockClearDp||0);},300);});" +
            "obs.observe(document.documentElement,{childList:true,subtree:true});}" +
            "}catch(e){}})();"
        wv.evaluateJavascript(js, null)
    }

    private fun updateStageInsets() {
        val d = resources.displayMetrics.density
        val dockClear = currentDockClearPx()
        val dockLP = dockView.layoutParams as? FrameLayout.LayoutParams
        if (dockLP != null && dockLP.bottomMargin != (4 * d).toInt() + navBottomPx) {
            dockLP.bottomMargin = (4 * d).toInt() + navBottomPx
            dockView.layoutParams = dockLP
        }
        val activeBottom = if (imeBottomPx > 0) imeBottomPx else navBottomPx
        if (currentScreen == "home") {
            stage.setPadding(0, 0, 0, 0)
            SmartHomeScreen.applyHomeInsets(topInsetPx, activeBottom + dockClear)
        } else {
            stage.setPadding(0, topInsetPx, 0, activeBottom)
        }
        updateDockPositionForBrowser(animate = true)
        webAppAutoSave.setTopInset(topInsetPx)
        if (currentScreen == "note") {
            applyNoteDockClearance(dockClear)
        } else if (currentScreen == "webapp") {
            tabs.firstOrNull { it.id == activeTabId && it.isWebApp }?.webView?.let {
                applyWebAppDockClearance(it, dockClear)
            }
        }
    }

    private fun attachTrackpad() {
        SmartTrackpadOverlay.attachToBox(
            activity = this,
            isBn = SmartProFeatures.isBn(this),
            rootContainer = root,
            trackpadBox = trackpadBox,
            pointerView = pointerView,
            getActiveWebView = { getCurrentlyVisibleWebView() },
            onDispatchClick = { screenX, screenY, isRightClick ->
                val wv = getCurrentlyVisibleWebView() ?: return@attachToBox
                val loc = IntArray(2)
                wv.getLocationOnScreen(loc)
                val rx = (screenX - loc[0]).coerceIn(0f, wv.width.toFloat().coerceAtLeast(1f))
                val ry = (screenY - loc[1]).coerceIn(0f, wv.height.toFloat().coerceAtLeast(1f))
                if (isRightClick) {
                    val cssX = (rx / resources.displayMetrics.density).toInt()
                    val cssY = (ry / resources.displayMetrics.density).toInt()
                    val js = "(function(){var el=document.elementFromPoint($cssX,$cssY);" +
                        "if(el){el.dispatchEvent(new MouseEvent('contextmenu',{bubbles:true,cancelable:true,clientX:$cssX,clientY:$cssY,button:2}));}})();"
                    wv.evaluateJavascript(js, null)
                } else {
                    val now = SystemClock.uptimeMillis()
                    wv.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, rx, ry, 0))
                    wv.dispatchTouchEvent(MotionEvent.obtain(now, now + 35L, MotionEvent.ACTION_UP, rx, ry, 0))
                }
            }
        )
    }

    private fun getCurrentlyVisibleWebView(): WebView? {
        return when (currentScreen) {
            "note" -> noteTab?.webView
            "webapp", "browser" -> tabs.firstOrNull { it.id == activeTabId }?.webView
            else -> null
        }
    }

    override fun onResume() {
        super.onResume()
        if (isUnlocked && currentScreen == "home") {
            SmartHomeScreen.refreshHomeState(homeView)
        }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
        snapshotActiveTab()
        persistTabsState()
    }

    override fun onStop() {
        super.onStop()
        snapshotActiveTab()
        persistTabsState()
    }

    override fun onDestroy() {
        if (SmartProFeatures.isClearOnExit) {
            SmartProFeatures.clearHistory(this)
            tabs.filter { !it.isWebApp }.forEach { it.webView.clearCache(true) }
        }
        if (::webAppAutoSave.isInitialized) {
            webAppAutoSave.destroy()
        }
        tabs.forEach { it.webView.destroy() }
        tabs.clear()
        noteTab?.webView?.destroy()
        noteTab = null
        super.onDestroy()
    }

    private fun thumbFile(id: String): File {
        val dir = File(cacheDir, "tab_thumbs")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$id.jpg")
    }

    private fun snapshotActiveTab() {
        if (currentScreen == "note") {
            noteTab?.let { nt ->
                captureThumb(nt.webView)?.let { bmp -> nt.lastThumb = bmp }
            }
            return
        }
        val cur = tabs.firstOrNull { it.id == activeTabId } ?: return
        val bmp = captureThumb(cur.webView) ?: return
        cur.lastThumb = bmp
        if (!cur.isIncognito) {
            try {
                FileOutputStream(thumbFile(cur.id)).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 72, fos)
                }
            } catch (_: Exception) {}
        }
    }

    private fun persistTabsState() {
        val arr = JSONArray()
        tabs.filter { !it.isIncognito }.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("name", t.name)
                    .put("rootUrl", t.rootUrl)
                    .put("url", t.url)
                    .put("isWebApp", t.isWebApp)
                    .put("locked", t.locked)
                    .put("desktop", t.desktop)
                    .put("zoom", t.zoomEnabled)
            )
        }
        prefs.edit()
            .putString("saved_tabs_v2", arr.toString())
            .putString("last_screen", currentScreen)
            .putString("last_active_tab_id", activeTabId ?: "")
            .commit()
    }

    private fun restoreTabsState() {
        if (tabs.isNotEmpty()) return
        try {
            val raw = prefs.getString("saved_tabs_v2", null) ?: prefs.getString("saved_tabs_v1", "[]")
            val arr = JSONArray(raw ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val url = o.optString("url")
                if (url.isBlank()) continue
                val id = o.optString("id", UUID.randomUUID().toString())
                val rootUrl = o.optString("rootUrl", url).ifBlank { url }
                val isWebApp = o.optBoolean("isWebApp", true)
                val desk = o.optBoolean("desktop", false)
                val zoom = o.optBoolean("zoom", !isWebApp)
                val tab = createManagedTab(
                    id = id,
                    name = o.optString("name", if (isWebApp) "WebApp" else "Browser"),
                    rootUrl = rootUrl,
                    url = url,
                    isWebApp = isWebApp,
                    isIncognito = false,
                    locked = o.optBoolean("locked", false),
                    desktop = desk,
                    zoomEnabled = zoom,
                    loadImmediately = false
                )
                val tf = thumbFile(id)
                if (tf.exists()) {
                    tab.lastThumb = BitmapFactory.decodeFile(tf.absolutePath)
                }
                tabs.add(tab)
            }
        } catch (_: Exception) {}
    }

    private fun showOnlyHost(target: FrameLayout) {
        val hosts = listOf(homeHost, webAppHost, browserHost, noteHost, recentsHost)
        hosts.forEach { host ->
            host.animate().cancel()
            if (host == target) {
                host.alpha = 1f
                host.visibility = View.VISIBLE
                host.bringToFront()
            } else {
                host.visibility = View.GONE
            }
        }
        if (::webAppAutoSave.isInitialized) {
            webAppAutoSave.onScreenChanged(currentScreen)
        }
        if (::serialPaster.isInitialized) {
            serialPaster.setVisibleAllowed(isUnlocked && currentScreen != "recents" && customVideoView == null)
        }
    }

    private fun showHome() {
        snapshotActiveTab()
        currentScreen = "home"
        activeTabId = null
        SmartTrackpadOverlay.hideAll(trackpadBox, pointerView)
        if (homeView == null) {
            homeView = SmartHomeScreen.buildHomeView(
                activity = this,
                onOpenBrowser = { url -> handleBrowserLaunch(url) },
                onOpenWebApp = { url, label -> openWebAppTab(url, label) },
                onToggleVpn = { cb ->
                    SmartVpnHelper.toggle1111VpnInvisible(this, SmartProFeatures.isBn(this)) {
                        runOnUiThread(cb)
                    }
                },
                onLaunchApp = { pkg, name ->
                    packageManager.getLaunchIntentForPackage(pkg)?.let { li ->
                        SmartVpnHelper.launchExternalWithOverlay(this, pkg, name, li)
                    }
                },
                onPickWallpaper = { wallPicker.launch("image/*") }
            )
            homeHost.removeAllViews()
            homeHost.addView(homeView)
        } else {
            SmartHomeScreen.refreshHomeState(homeView)
        }
        showOnlyHost(homeHost)
        SmartDockAndRecents.syncDockVisibility(this, true)
        updateStageInsets()
    }

    private fun handleBrowserLaunch(url: String) {
        val pkg = prefs.getString("selected_browser_pkg", "__builtin__").orEmpty()
        if (pkg.isEmpty() || pkg == "__builtin__") {
            openBuiltInBrowser(url, newTab = false, isIncognito = false)
            return
        }
        val nm = prefs.getString("selected_browser_name", "Browser").orEmpty()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        try {
            intent.setPackage(pkg)
            if (intent.resolveActivity(packageManager) != null) {
                SmartVpnHelper.launchExternalWithOverlay(this, pkg, nm, intent)
                return
            }
        } catch (_: Exception) {}
        openBuiltInBrowser(url, newTab = false, isIncognito = false)
    }

    private fun browserHomeUrl(): String {
        val raw = SmartProFeatures.searchEngines
            .getOrElse(SmartProFeatures.currentSearchEngine) { SmartProFeatures.searchEngines[0] }
            .third.substringBefore("?").removeSuffix("search")
        return if (raw.endsWith("/")) raw else "$raw/"
    }

    private fun ensureBuiltInBrowserChrome() {
        if (browserChromeView != null && browserWebHost != null) return
        val callbacks = SmartBuiltInBrowser.BrowserChromeCallbacks(
            onNavigate = { raw ->
                val targetUrl = SmartProFeatures.resolveQueryOrUrl(this, raw)
                val active = tabs.firstOrNull { it.id == activeTabId && !it.isWebApp }
                if (active != null && targetUrl.isNotEmpty()) {
                    active.url = targetUrl
                    active.webView.loadUrl(targetUrl)
                }
            },
            onBack = {
                val active = tabs.firstOrNull { it.id == activeTabId && !it.isWebApp }
                if (active != null && active.webView.canGoBack()) active.webView.goBack()
            },
            onGoHome = {
                val homeUrl = browserHomeUrl()
                val active = tabs.firstOrNull { it.id == activeTabId && !it.isWebApp }
                if (active != null) {
                    active.url = homeUrl
                    active.webView.loadUrl(homeUrl)
                } else {
                    openBuiltInBrowser(homeUrl, newTab = false, isIncognito = false)
                }
            },
            onForward = {
                val active = tabs.firstOrNull { it.id == activeTabId && !it.isWebApp }
                if (active != null && active.webView.canGoForward()) active.webView.goForward()
            },
            onReload = {
                tabs.firstOrNull { it.id == activeTabId && !it.isWebApp }?.webView?.reload()
            },
            onOpenTabs = { showRecents(true) },
            onNewTab = { incog ->
                openBuiltInBrowser(browserHomeUrl(), newTab = true, isIncognito = incog)
            },
            onToggleDesktop = {
                tabs.firstOrNull { it.id == activeTabId && !it.isWebApp }?.let { t ->
                    t.desktop = !t.desktop
                    applyWebViewMode(t.webView, t.desktop, isWebApp = false)
                    t.webView.reload()
                    persistTabsState()
                }
            },
            onToggleTrackpad = { toggleTrackpadVisibility() },
            onClearSiteData = {
                tabs.firstOrNull { it.id == activeTabId && !it.isWebApp }?.let { t ->
                    clearSiteDataForTab(t)
                }
            },
            onPickExternalBrowser = { openBrowserPickerFromOutside() },
            onSettingsChanged = { onBrowserSettingsUpdated() },
            onShareUrl = { url ->
                if (url.isNotBlank()) {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, url)
                    }
                    startActivity(Intent.createChooser(share, "Share link"))
                }
            },
            getCurrentTabInfo = {
                val t = tabs.firstOrNull { it.id == activeTabId && !it.isWebApp }
                Triple(t?.url.orEmpty(), t?.name.orEmpty(), t?.isIncognito ?: false)
            },
            getCurrentWebView = {
                tabs.firstOrNull { it.id == activeTabId && !it.isWebApp }?.webView
            },
            getTabCount = {
                tabs.count { !it.isWebApp }.coerceAtLeast(1)
            },
            onChromeBarVisibilityChanged = { visible, barH ->
                isBrowserBarVisible = visible
                if (barH > 0) lastBrowserBarHeightPx = barH
                updateDockPositionForBrowser(animate = true)
            }
        )
        browserChromeView = SmartBuiltInBrowser.buildBrowserContainer(this, callbacks) { wHost, updHdr, showVid, openMenu, setBarVis, setBarBottomOff ->
            browserWebHost = wHost
            browserUpdateHeader = updHdr
            browserShowVideo = showVid
            browserOpenMenu = openMenu
            browserSetBarVisible = setBarVis
            browserSetBarBottomOffset = setBarBottomOff
        }
        browserHost.removeAllViews()
        browserHost.addView(browserChromeView)
    }

    private fun onBrowserSettingsUpdated() {
        tabs.filter { !it.isWebApp }.forEach { t ->
            applyWebViewMode(t.webView, SmartProFeatures.isDesktopMode || t.desktop, isWebApp = false)
            SmartProFeatures.injectSmartWebScripts(t.webView, isWebApp = false, isDesktop = SmartProFeatures.isDesktopMode || t.desktop, lastCopied = "")
        }
        // Rebuild browser chrome in case bar position (top/bottom) or theme changed
        val currentBrowserTabs = tabs.filter { !it.isWebApp }.map { it.webView }
        currentBrowserTabs.forEach { wv -> (wv.parent as? ViewGroup)?.removeView(wv) }
        browserChromeView = null
        browserWebHost = null
        browserSetBarVisible = null
        browserSetBarBottomOffset = null
        isBrowserBarVisible = true
        lastBrowserBarHeightPx = 0
        ensureBuiltInBrowserChrome()
        currentBrowserTabs.forEach { wv -> browserWebHost?.addView(wv) }
        val active = tabs.firstOrNull { it.id == activeTabId && !it.isWebApp }
        if (active != null) {
            currentBrowserTabs.forEach { it.visibility = if (it == active.webView) View.VISIBLE else View.GONE }
            syncBrowserHeader(active, 100)
        }
        updateDockPositionForBrowser(animate = true)
        persistTabsState()
    }

    private fun syncBrowserHeader(tab: WebTab, progress: Int) {
        if (tab.isWebApp) return
        browserUpdateHeader?.invoke(
            tab.url,
            tab.name,
            tab.isIncognito,
            tab.webView.canGoBack(),
            tab.webView.canGoForward(),
            progress
        )
    }

    private fun openBuiltInBrowser(url: String, newTab: Boolean, isIncognito: Boolean) {
        ensureBuiltInBrowserChrome()
        val existing = if (!newTab && !isIncognito) {
            tabs.lastOrNull { !it.isWebApp && !it.isIncognito }
        } else null
        if (existing != null) {
            existing.url = url
            existing.webView.loadUrl(url)
            showTab(existing)
            return
        }
        val title = Uri.parse(url).host ?: "Browser"
        val tab = createManagedTab(
            id = UUID.randomUUID().toString(),
            name = title,
            rootUrl = url,
            url = url,
            isWebApp = false,
            isIncognito = isIncognito,
            locked = false,
            desktop = SmartProFeatures.isDesktopMode,
            zoomEnabled = true,
            loadImmediately = true
        )
        tabs.add(tab)
        persistTabsState()
        showTab(tab)
    }

    private fun normalizedRootHost(rawUrl: String): String {
        val h = try { Uri.parse(rawUrl).host.orEmpty().lowercase() } catch (_: Exception) { "" }
        return h.removePrefix("www.").removePrefix("m.")
    }

    private fun openWebAppTab(url: String, label: String) {
        val targetHost = normalizedRootHost(url)
        val existing = tabs.firstOrNull {
            it.isWebApp && (it.rootUrl.equals(url, true) ||
                (targetHost.isNotEmpty() && normalizedRootHost(it.rootUrl) == targetHost))
        }
        if (existing != null) {
            webAppAutoSave.onTabOpened(existing.id, existing.rootUrl)
            showTab(existing)
            return
        }
        val title = label.ifBlank { Uri.parse(url).host?.removePrefix("www.") ?: "WebApp" }
        val tab = createManagedTab(
            id = UUID.randomUUID().toString(),
            name = title,
            rootUrl = url,
            url = url,
            isWebApp = true,
            isIncognito = false,
            locked = false,
            desktop = false,
            zoomEnabled = false,
            loadImmediately = true
        )
        webAppAutoSave.onTabOpened(tab.id, tab.rootUrl)
        tabs.add(tab)
        persistTabsState()
        showTab(tab)
    }

    private fun createManagedTab(
        id: String,
        name: String,
        rootUrl: String,
        url: String,
        isWebApp: Boolean,
        isIncognito: Boolean,
        locked: Boolean,
        desktop: Boolean,
        zoomEnabled: Boolean,
        loadImmediately: Boolean
    ): WebTab {
        lateinit var tabRef: WebTab
        val wv = createConfiguredWebView(
            isWebApp = isWebApp,
            isIncognito = isIncognito,
            desktop = desktop,
            zoomEnabled = zoomEnabled,
            enableWebAppAutoSave = isWebApp && !isIncognito,
            getTab = { tabRef }
        )
        var sniffer: SmartVideoSniffer? = null
        if (!isWebApp) {
            sniffer = SmartVideoSniffer(wv) { vid ->
                if (activeTabId == tabRef.id) {
                    browserShowVideo?.invoke(vid)
                }
            }.also { it.attachToWebView() }
        }
        tabRef = WebTab(
            id = id,
            name = name,
            rootUrl = rootUrl,
            url = url,
            webView = wv,
            isWebApp = isWebApp,
            isIncognito = isIncognito,
            locked = locked,
            desktop = desktop,
            zoomEnabled = zoomEnabled,
            sniffer = sniffer
        )
        if (isWebApp) {
            webAppHost.addView(wv)
        } else {
            ensureBuiltInBrowserChrome()
            browserWebHost?.addView(wv)
        }
        if (loadImmediately) wv.loadUrl(url)
        return tabRef
    }

    private fun showTab(tab: WebTab) {
        snapshotActiveTab()
        activeTabId = tab.id
        if (tab.isWebApp) {
            currentScreen = "webapp"
            for (i in 0 until webAppHost.childCount) {
                val v = webAppHost.getChildAt(i)
                v.visibility = if (v == tab.webView) View.VISIBLE else View.GONE
            }
            showOnlyHost(webAppHost)
        } else {
            ensureBuiltInBrowserChrome()
            currentScreen = "browser"
            isBrowserBarVisible = true
            browserSetBarVisible?.invoke(true)
            val wh = browserWebHost
            if (wh != null) {
                for (i in 0 until wh.childCount) {
                    val v = wh.getChildAt(i)
                    v.visibility = if (v == tab.webView) View.VISIBLE else View.GONE
                }
            }
            showOnlyHost(browserHost)
            syncBrowserHeader(tab, 100)
        }
        if (tab.webView.url.isNullOrEmpty()) tab.webView.loadUrl(tab.url)
        updateDockPositionForBrowser(animate = false)
        SmartDockAndRecents.syncDockVisibility(this, true)
        updateStageInsets()
    }
    private var prevScreenBeforeRecents = "home"
    private var prevTabIdBeforeRecents: String? = null

    private fun returnFromRecents() {
        when (prevScreenBeforeRecents) {
            "note" -> openSmartNote()
            "browser", "webapp" -> {
                val prevTab = prevTabIdBeforeRecents?.let { pid -> tabs.firstOrNull { it.id == pid } }
                if (prevTab != null) {
                    showTab(prevTab)
                } else if (prevScreenBeforeRecents == "browser") {
                    tabs.lastOrNull { !it.isWebApp }?.let { showTab(it) } ?: showHome()
                } else {
                    showHome()
                }
            }
            else -> showHome()
        }
    }

    private fun closeSmartNoteTab() {
        noteTab?.webView?.destroy()
        noteTab = null
        noteTabPageReady = false
        noteTabLoadedAtMs = 0L
        pendingNoteJump = null
        pendingNoteScripts.clear()
        noteHost.removeAllViews()
        if (prevScreenBeforeRecents == "note") {
            prevScreenBeforeRecents = "home"
        }
    }

    private fun showRecents(onlyBrowserTabs: Boolean = false) {
        if (currentScreen != "recents") {
            prevScreenBeforeRecents = currentScreen
            prevTabIdBeforeRecents = activeTabId
        }
        snapshotActiveTab()
        currentScreen = "recents"
        SmartTrackpadOverlay.hideAll(trackpadBox, pointerView)
        val filteredTabs = if (onlyBrowserTabs) {
            tabs.filter { !it.isWebApp }
        } else {
            val webApps = tabs.filter { it.isWebApp }
            val activeBrowser = tabs.firstOrNull { !it.isWebApp && it.id == activeTabId } ?: tabs.firstOrNull { !it.isWebApp }
            if (activeBrowser != null) listOf(activeBrowser) + webApps else webApps
        }
        val entries = mutableListOf<SmartDockAndRecents.RecentEntry>()
        filteredTabs.forEach { t ->
            val cardName = if (!onlyBrowserTabs && !t.isWebApp) (if (SmartProFeatures.isBn(this)) "ব্রাউজার" else "Browser") else t.name
            val tag = if (t.isWebApp) "App" else "Tab"
            entries.add(
                SmartDockAndRecents.RecentEntry(
                    id = t.id,
                    name = cardName,
                    url = t.url,
                    locked = t.locked,
                    isWebApp = t.isWebApp,
                    thumb = captureThumb(t.webView) ?: t.lastThumb,
                    kindLabel = tag
                )
            )
        }
        if (!onlyBrowserTabs) {
            noteTab?.let { nt ->
                val noteTitle = if (SmartProFeatures.isBn(this)) "স্মার্ট নোট" else "Smart Note"
                val noteTag = if (SmartProFeatures.isBn(this)) "নোট" else "Note"
                entries.add(
                    SmartDockAndRecents.RecentEntry(
                        id = nt.id,
                        name = noteTitle,
                        url = nt.url,
                        locked = nt.locked,
                        isWebApp = true,
                        thumb = captureThumb(nt.webView) ?: nt.lastThumb,
                        kindLabel = noteTag
                    )
                )
            }
        }
        recentsHost.removeAllViews()
        recentsHost.addView(SmartDockAndRecents.buildRecentsView(
            activity = this,
            entries = entries,
            onOpen = { id ->
                if (id == "smart_note_tab") {
                    openSmartNote()
                } else {
                    tabs.firstOrNull { it.id == id }?.let { showTab(it) }
                }
            },
            onPin = { id, locked ->
                if (id == "smart_note_tab") {
                    noteTab?.locked = locked
                } else {
                    tabs.firstOrNull { it.id == id }?.locked = locked
                    persistTabsState()
                }
            },
            onCloseOne = { id ->
                if (id == "smart_note_tab") {
                    closeSmartNoteTab()
                } else if (!onlyBrowserTabs && tabs.firstOrNull { it.id == id }?.isWebApp == false) {
                    tabs.filter { !it.isWebApp }.forEach { it.webView.destroy(); thumbFile(it.id).delete() }
                    tabs.removeAll { !it.isWebApp }
                } else {
                    webAppAutoSave.onTabClosed(id)
                    tabs.firstOrNull { it.id == id }?.webView?.destroy()
                    tabs.removeAll { it.id == id }
                    thumbFile(id).delete()
                }
                persistTabsState()
                val hasAny = tabs.isNotEmpty() || (!onlyBrowserTabs && noteTab != null)
                if (!hasAny) showHome() else showRecents(onlyBrowserTabs)
            },
            onClearUnlocked = {
                if (!onlyBrowserTabs && noteTab != null && noteTab?.locked != true) {
                    closeSmartNoteTab()
                }
                tabs.filter { !it.locked && (!onlyBrowserTabs || !it.isWebApp) }.forEach {
                    webAppAutoSave.onTabClosed(it.id)
                    it.webView.destroy()
                    thumbFile(it.id).delete()
                }
                tabs.removeAll { !it.locked && (!onlyBrowserTabs || !it.isWebApp) }
                persistTabsState()
                val hasAny = tabs.isNotEmpty() || (!onlyBrowserTabs && noteTab != null)
                if (!hasAny) showHome() else showRecents(onlyBrowserTabs)
            },
            onDismissEmpty = { returnFromRecents() }
        ))
        showOnlyHost(recentsHost)
        SmartDockAndRecents.syncDockVisibility(this, false)
        updateStageInsets()
    }
     

    private fun showWebAppMenu(tab: WebTab) {
        val isBn = SmartProFeatures.isBn(this)
        val trackOn = trackpadBox.visibility == View.VISIBLE
        val opts = listOf(
            if (isBn) "রিলোড / রিফ্রেশ" else "Reload / Refresh",
            if (isBn) "লিংক পরিবর্তন করুন" else "Change Start Link",
            if (tab.desktop) (if (isBn) "মোবাইল ভিউ চালু করুন" else "Switch to Mobile View")
            else (if (isBn) "ডেস্কটপ ভিউ চালু করুন" else "Switch to Desktop View"),
            if (tab.zoomEnabled) (if (isBn) "পিঞ্চ জুম: চালু" else "Pinch Zoom: ON")
            else (if (isBn) "পিঞ্চ জুম: বন্ধ" else "Pinch Zoom: OFF"),
            if (isBn) "বিল্ট-ইন ব্রাউজারে খুলুন" else "Open in Built-in Browser",
            if (trackOn) (if (isBn) "মাউস / ট্র্যাকপ্যাড: চালু" else "Mouse / Trackpad: ON")
            else (if (isBn) "মাউস / ট্র্যাকপ্যাড: বন্ধ" else "Mouse / Trackpad: OFF"),
            if (isBn) "এই অ্যাপের ডেটা ক্লিয়ার" else "Clear This App's Data",
            if (isBn) "ওয়েবঅ্যাপ বন্ধ করুন" else "Close WebApp"
        )
        SmartProFeatures.showDarkOptionSheet(this, tab.name, opts, -1) { idx ->
            when (idx) {
                0 -> tab.webView.reload()
                1 -> {
                    val et = EditText(this).apply { setText(tab.rootUrl); isSingleLine = true }
                    AlertDialog.Builder(this)
                        .setTitle(if (isBn) "লিংক পরিবর্তন" else "Change Start Link")
                        .setView(et)
                        .setPositiveButton("Go") { _, _ ->
                            val next = SmartProFeatures.resolveQueryOrUrl(this, et.text.toString())
                            if (next.isNotEmpty()) {
                                tab.rootUrl = next
                                tab.url = next
                                persistTabsState()
                                tab.webView.loadUrl(next)
                            }
                        }
                        .setNegativeButton(if (isBn) "বাতিল" else "Cancel", null)
                        .show()
                }
                2 -> {
                    tab.desktop = !tab.desktop
                    applyWebViewMode(tab.webView, tab.desktop, isWebApp = true, zoomEnabled = tab.zoomEnabled)
                    persistTabsState()
                    tab.webView.reload()
                }
                3 -> {
                    tab.zoomEnabled = !tab.zoomEnabled
                    applyWebViewMode(tab.webView, tab.desktop, isWebApp = true, zoomEnabled = tab.zoomEnabled)
                    persistTabsState()
                    SmartProFeatures.injectSmartWebScripts(tab.webView, true, tab.desktop, "", tab.zoomEnabled)
                }
                4 -> {
                    val curUrl = tab.url
                    openBuiltInBrowser(curUrl, newTab = true, isIncognito = false)
                }
                5 -> toggleTrackpadVisibility()
                6 -> clearSiteDataForTab(tab)
                7 -> {
                    webAppAutoSave.onTabClosed(tab.id)
                    tab.webView.destroy()
                    tabs.removeAll { it.id == tab.id }
                    thumbFile(tab.id).delete()
                    persistTabsState()
                    showHome()
                }
            }
        }
    }

    private fun clearSiteDataForTab(tab: WebTab) {
        val origin = try {
            val u = Uri.parse(tab.url)
            "${u.scheme ?: "https"}://${u.host ?: ""}"
        } catch (_: Exception) { "" }
        if (origin.length > 8) {
            WebStorage.getInstance().deleteOrigin(origin)
        }
        val host = try { Uri.parse(tab.url).host.orEmpty() } catch (_: Exception) { "" }
        if (host.isNotEmpty()) {
            val cm = CookieManager.getInstance()
            val rawCookies = cm.getCookie(tab.url).orEmpty()
            rawCookies.split(";").forEach { kv ->
                val cookieName = kv.substringBefore("=").trim()
                if (cookieName.isNotEmpty()) {
                    cm.setCookie(tab.url, "$cookieName=; Max-Age=0; path=/")
                }
            }
            cm.flush()
        }
        tab.webView.clearCache(true)
        tab.webView.reload()
        Toast.makeText(
            this,
            if (SmartProFeatures.isBn(this)) "এই সাইটের ডেটা ক্লিয়ার হয়েছে" else "Site data cleared",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun toggleTrackpadVisibility() {
        if (trackpadBox.visibility == View.VISIBLE) {
            SmartTrackpadOverlay.hideAll(trackpadBox, pointerView)
        } else {
            SmartTrackpadOverlay.showActivePadMode(root, trackpadBox, pointerView)
        }
    }

    private fun handleDockAction(action: String) {
        when (action) {
            "home" -> showHome()
            "recents" -> showRecents()
            "note" -> openSmartNote()
            "menu" -> {
                when (currentScreen) {
                    "webapp" -> tabs.firstOrNull { it.id == activeTabId && it.isWebApp }?.let { showWebAppMenu(it) }
                    "browser" -> browserOpenMenu?.invoke()
                    else -> SmartProFeatures.showGlobalHomeSettings(
                        this,
                        SmartProFeatures.isBn(this),
                        onPickWallpaper = { wallPicker.launch("image/*") },
                        onChanged = { applyAppThemeEverywhere() }
                    )
                }
            }
        }
    }

    private fun ensureSmartNoteTabCreated() {
        if (noteTab != null) return
        noteTabPageReady = false
        noteTabLoadedAtMs = 0L
        lateinit var ref: WebTab
        val wv = createConfiguredWebView(
            isWebApp = true,
            isIncognito = false,
            desktop = false,
            zoomEnabled = false,
            enableWebAppAutoSave = false,
            getTab = { ref }
        ).apply {
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true
            settings.domStorageEnabled = true
            addJavascriptInterface(object {
                @JavascriptInterface
                fun onTextCopied(txt: String) {
                    runOnUiThread {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("SmartNote", txt))
                    }
                }

                @JavascriptInterface
                fun getClipboardText(): String {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    return cm.primaryClip?.getItemAt(0)?.coerceToText(this@MainActivity)?.toString() ?: ""
                }

                @JavascriptInterface
                fun saveDataUrl(dataUrl: String, contentDisp: String?, mimeType: String?) {
                    runOnUiThread {
                        saveDataUrlToDownloads(
                            dataUrl = dataUrl,
                            contentDisp = contentDisp,
                            mimeHint = mimeType,
                            isBn = SmartProFeatures.isBn(this@MainActivity)
                        )
                    }
                }

                @JavascriptInterface
                fun saveTextFile(fileName: String, content: String, mimeType: String?) {
                    runOnUiThread {
                        val safeName = fileName.ifBlank { "smart_note_${System.currentTimeMillis()}.txt" }
                        val mime = mimeType?.takeIf { it.isNotBlank() } ?: "text/plain"
                        saveBytesToDownloads(
                            bytes = content.toByteArray(Charsets.UTF_8),
                            fileName = safeName,
                            mimeType = mime,
                            isBn = SmartProFeatures.isBn(this@MainActivity)
                        )
                    }
                }

                @JavascriptInterface
                fun shareText(title: String?, text: String) {
                    runOnUiThread {
                        try {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                if (!title.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            startActivity(Intent.createChooser(share, title?.ifBlank { "Share Note" } ?: "Share Note"))
                        } catch (_: Exception) {}
                    }
                }

                @JavascriptInterface
                fun sha256Hex(input: String): String {
                    return try {
                        val digest = java.security.MessageDigest.getInstance("SHA-256")
                            .digest(input.toByteArray(Charsets.UTF_8))
                        digest.joinToString("") { "%02x".format(it) }
                    } catch (_: Exception) {
                        ""
                    }
                }

                @JavascriptInterface
                fun shareFile(fileName: String, content: String, mimeType: String?) {
                    runOnUiThread {
                        try {
                            val cleanName = fileName.ifBlank { "smart_note_backup.json" }
                                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                            val outFile = File(cacheDir, cleanName)
                            FileOutputStream(outFile).use { it.write(content.toByteArray(Charsets.UTF_8)) }
                            val uri = FileProvider.getUriForFile(
                                this@MainActivity,
                                "$packageName.fileprovider",
                                outFile
                            )
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = mimeType?.takeIf { it.isNotBlank() } ?: "application/json"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(Intent.createChooser(share, "Share Backup"))
                        } catch (_: Exception) {
                            shareText(fileName, content)
                        }
                    }
                }
            }, "AndroidNoteBridge")
        }
        ref = WebTab(
            id = "smart_note_tab",
            name = "Smart Note",
            rootUrl = "file:///android_asset/smart_note.html",
            url = "file:///android_asset/smart_note.html",
            webView = wv,
            isWebApp = true
        )
        noteTab = ref
        noteHost.removeAllViews()
        noteHost.addView(wv)
        wv.loadUrl(ref.url)
    }

    private fun runSmartNoteJs(js: String, onResult: ((String?) -> Unit)? = null) {
        ensureSmartNoteTabCreated()
        val wv = noteTab?.webView
        if (noteTabPageReady && wv != null) {
            wv.evaluateJavascript(js) { res -> onResult?.invoke(res) }
        } else {
            pendingNoteScripts.add(js to onResult)
        }
    }

    private fun openSmartNoteAtLine(folderId: String, lineIndex: Int) {
        pendingNoteJump = folderId to lineIndex
        openSmartNote()
        if (noteTabPageReady) {
            executeSmartNoteJump(folderId, lineIndex)
        }
    }

    private fun executeSmartNoteJump(folderId: String, lineIndex: Int) {
        val wv = noteTab?.webView ?: return
        val qId = JSONObject.quote(folderId)
        val jumpJs = "(function(){try{" +
            "var fid=$qId;var lIdx=$lineIndex;" +
            "if(typeof notes==='undefined'||!Array.isArray(notes))return;" +
            "if(!notes.some(function(n){return String(n.id)===String(fid);}))return;" +
            "localStorage.setItem('smartNoteResumeState',JSON.stringify({noteId:String(fid),slide:Math.floor(lIdx/100),scrollY:0,draft:'',inBrowser:false,browserUrl:''}));" +
            "if(typeof openNote==='function'){openNote(fid,lIdx);}" +
            "}catch(e){}})();"
        wv.evaluateJavascript(jumpJs, null)
        val elapsed = SystemClock.elapsedRealtime() - noteTabLoadedAtMs
        if (elapsed < 2200L) {
            wv.postDelayed({
                if (noteTab?.webView == wv) {
                    wv.evaluateJavascript(jumpJs, null)
                }
            }, (2000L - elapsed).coerceAtLeast(150L))
        }
        pendingNoteJump = null
    }

    private fun openSmartNote() {
        snapshotActiveTab()
        currentScreen = "note"
        activeTabId = null
        trackpadBox.animate().cancel()
        trackpadBox.alpha = 1f
        trackpadBox.scaleX = 1f
        trackpadBox.scaleY = 1f
        SmartTrackpadOverlay.hideAll(trackpadBox, pointerView)
        if (customVideoView == null) {
            fullscreenBox.visibility = View.GONE
        }
        ensureSmartNoteTabCreated()
        noteHost.isClickable = false
        noteHost.isFocusable = false
        showOnlyHost(noteHost)
        noteTab?.webView?.let { wv ->
            wv.visibility = View.VISIBLE
            wv.alpha = 1f
            wv.isClickable = true
            wv.isFocusable = true
            wv.isFocusableInTouchMode = true
            wv.requestFocus()
        }
        SmartDockAndRecents.syncDockVisibility(this, true)
        updateStageInsets()
    }

    private fun applyWebViewMode(
        wv: WebView,
        desktop: Boolean,
        isWebApp: Boolean,
        zoomEnabled: Boolean = !isWebApp
    ) {
        wv.isVerticalScrollBarEnabled = !isWebApp
        wv.isHorizontalScrollBarEnabled = !isWebApp
        wv.settings.apply {
            useWideViewPort = true
            loadWithOverviewMode = true
            javaScriptEnabled = if (isWebApp) true else SmartProFeatures.isJsEnabled
            textZoom = if (isWebApp) 100 else SmartProFeatures.textZoom
            setSupportZoom(if (isWebApp) zoomEnabled else true)
            builtInZoomControls = if (isWebApp) zoomEnabled else true
            displayZoomControls = false
            setSupportMultipleWindows(if (isWebApp) true else !SmartProFeatures.isBlockPopups)
            userAgentString = if (desktop) {
                SmartProFeatures.WINDOWS_11_UA
            } else {
                WebSettings.getDefaultUserAgent(this@MainActivity)
                    .replace("; wv", "")
                    .replace("Version/4.0 ", "")
            }
        }
    }

    private fun saveDataUrlToDownloads(
        dataUrl: String,
        contentDisp: String?,
        mimeHint: String?,
        isBn: Boolean
    ) {
        try {
            val commaIdx = dataUrl.indexOf(',')
            if (commaIdx <= 0) return
            val header = dataUrl.substring(5, commaIdx) // after "data:"
            val payload = dataUrl.substring(commaIdx + 1)
            val isBase64 = header.split(";").any { it.equals("base64", ignoreCase = true) }
            val headerMime = header.substringBefore(";").trim().ifBlank { null }
            val rawMime = headerMime ?: mimeHint?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
            val mimeType = if (rawMime.equals("text/json", true)) "application/json" else rawMime
            val bytes = if (isBase64) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                Uri.decode(payload).toByteArray(Charsets.UTF_8)
            }
            val dispName = contentDisp?.let { cd ->
                Regex("""filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?""", RegexOption.IGNORE_CASE)
                    .find(cd)?.groupValues?.getOrNull(1)?.trim()?.let { Uri.decode(it) }
            }?.takeIf { it.isNotBlank() }
            var guessed = dispName ?: URLUtil.guessFileName(dataUrl, contentDisp, mimeType)
            if (guessed.isBlank() || guessed.startsWith("download", true)) {
                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
                    ?: when {
                        mimeType.contains("json", true) -> "json"
                        mimeType.contains("text", true) -> "txt"
                        mimeType.contains("png", true) -> "png"
                        mimeType.contains("jpeg", true) || mimeType.contains("jpg", true) -> "jpg"
                        else -> "bin"
                    }
                guessed = "smart_note_${System.currentTimeMillis()}.$ext"
            }
            saveBytesToDownloads(bytes, guessed, mimeType, isBn)
        } catch (_: Exception) {
            Toast.makeText(
                this,
                if (isBn) "ফাইল সেভ করতে সমস্যা হয়েছে" else "Failed to save file",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun saveBytesToDownloads(
        bytes: ByteArray,
        fileName: String,
        mimeType: String,
        isBn: Boolean
    ) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SmartWeb")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("MediaStore insert failed")
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                contentResolver.update(uri, done, null, null)
            } else {
                val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir
                if (!dir.exists()) dir.mkdirs()
                FileOutputStream(File(dir, fileName), false).use { it.write(bytes) }
            }
            Toast.makeText(
                this,
                if (isBn) "Downloads/SmartWeb-এ সেভ হয়েছে: $fileName" else "Saved: $fileName",
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: Exception) {
            Toast.makeText(
                this,
                if (isBn) "ফাইল সেভ করতে সমস্যা হয়েছে" else "Failed to save file",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(
        isWebApp: Boolean,
        isIncognito: Boolean,
        desktop: Boolean,
        zoomEnabled: Boolean,
        enableWebAppAutoSave: Boolean = false,
        getTab: () -> WebTab
    ): WebView = WebView(this).apply {
        layoutParams = matchLayout()
        overScrollMode = View.OVER_SCROLL_NEVER
        settings.apply {
            domStorageEnabled = true
            databaseEnabled = !isIncognito
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            allowContentAccess = true
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = true
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = true
            javaScriptCanOpenWindowsAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            if (isIncognito) {
                cacheMode = WebSettings.LOAD_NO_CACHE
            }
        }
        applyWebViewMode(this, desktop, isWebApp, zoomEnabled)
        if (enableWebAppAutoSave) {
            webAppAutoSave.attachBridge(
                webView = this,
                getTabId = { getTab().id },
                getTabRootUrl = { getTab().rootUrl }
            )
        }
        if (!isWebApp) {
            setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                if (currentScreen != "browser") return@setOnScrollChangeListener
                val dy = scrollY - oldScrollY
                if (dy > 14) {
                    browserSetBarVisible?.invoke(false)
                } else if (dy < -14 || scrollY <= 10) {
                    browserSetBarVisible?.invoke(true)
                }
            }
        }

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(!isIncognito)
        cm.setAcceptThirdPartyCookies(this, !isIncognito)

        setDownloadListener { url, _, cd, mime, _ ->
            val isBn = SmartProFeatures.isBn(this@MainActivity)
            when {
                url.startsWith("data:", true) -> {
                    saveDataUrlToDownloads(url, cd, mime, isBn)
                }
                url.startsWith("blob:", true) -> {
                    val safeUrl = JSONObject.quote(url)
                    val safeCd = JSONObject.quote(cd ?: "")
                    val safeMime = JSONObject.quote(mime ?: "")
                    val js = "(function(){fetch($safeUrl).then(function(r){return r.blob();}).then(function(b){" +
                        "var fr=new FileReader();fr.onloadend=function(){" +
                        "if(window.AndroidNoteBridge&&window.AndroidNoteBridge.saveDataUrl){" +
                        "window.AndroidNoteBridge.saveDataUrl(fr.result,$safeCd,$safeMime);" +
                        "}};fr.readAsDataURL(b);}).catch(function(){});})();"
                    this.evaluateJavascript(js, null)
                }
                else -> {
                    SmartDownloadManager.startInAppDownload(this@MainActivity, isBn, url, cd, mime)
                }
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                val tab = getTab()
                if (!tab.isWebApp && activeTabId == tab.id) {
                    syncBrowserHeader(tab, newProgress)
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                val clean = title?.trim().orEmpty()
                if (clean.isNotEmpty() && !clean.startsWith("http")) {
                    val tab = getTab()
                    if (!tab.isWebApp) tab.name = clean
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                if (!isWebApp && SmartProFeatures.isBlockPopups) return false
                val tab = getTab()
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val temp = WebView(this@MainActivity).apply {
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                            val target = req?.url?.toString()
                            if (!target.isNullOrBlank()) {
                                if (tab.id == "smart_note_tab") {
                                    if (target.startsWith("http://") || target.startsWith("https://")) {
                                        openBuiltInBrowser(target, newTab = true, isIncognito = false)
                                    } else {
                                        try {
                                            val i = Intent(Intent.ACTION_VIEW, Uri.parse(target))
                                            if (i.resolveActivity(packageManager) != null) startActivity(i)
                                        } catch (_: Exception) {}
                                    }
                                } else {
                                    view?.loadUrl(target)
                                }
                            }
                            v?.destroy()
                            return true
                        }
                    }
                }
                transport.webView = temp
                resultMsg.sendToTarget()
                return true
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = filePathCallback
                val allowMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                val accept = fileChooserParams?.acceptTypes?.joinToString(",")?.trim().orEmpty()
                return try {
                    val intent = when {
                        accept.contains("image/", ignoreCase = true) -> {
                            Intent(Intent.ACTION_GET_CONTENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                type = "image/*"
                            }
                        }
                        accept.isBlank() || accept.contains(".json", ignoreCase = true) || !accept.contains("/") -> {
                            Intent(Intent.ACTION_GET_CONTENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                type = "*/*"
                            }
                        }
                        else -> {
                            fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                type = "*/*"
                            }
                        }
                    }
                    if (allowMultiple) {
                        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                    filePicker.launch(intent)
                    true
                } catch (_: Exception) {
                    try {
                        val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                            if (allowMultiple) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        }
                        filePicker.launch(Intent.createChooser(fallback, "Select File"))
                        true
                    } catch (_: Exception) {
                        fileCallback?.onReceiveValue(null)
                        fileCallback = null
                        false
                    }
                }
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                val req = request ?: return
                runOnUiThread {
                    val need = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                        .filter {
                            ContextCompat.checkSelfPermission(this@MainActivity, it) !=
                                PackageManager.PERMISSION_GRANTED
                        }
                    if (need.isEmpty()) req.grant(req.resources)
                    else {
                        pendingWebPerm = req
                        mediaPermLauncher.launch(need.toTypedArray())
                    }
                }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) return
                customVideoView = view
                customVideoCb = callback
                fullscreenBox.removeAllViews()
                fullscreenBox.addView(view)
                fullscreenBox.visibility = View.VISIBLE
                fullscreenBox.bringToFront()
                if (::serialPaster.isInitialized) serialPaster.setVisibleAllowed(false)
            }

            override fun onHideCustomView() {
                fullscreenBox.removeAllViews()
                fullscreenBox.visibility = View.GONE
                customVideoCb?.onCustomViewHidden()
                customVideoView = null
                customVideoCb = null
                if (::serialPaster.isInitialized) {
                    serialPaster.setVisibleAllowed(isUnlocked && currentScreen != "recents")
                }
            }
        }

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val u = request?.url?.toString() ?: return false
                if (u.startsWith("http://") || u.startsWith("https://")) {
                    val tab = getTab()
                    if (tab.id == "smart_note_tab" && request.isForMainFrame) {
                        openBuiltInBrowser(u, newTab = true, isIncognito = false)
                        return true
                    }
                    tab.url = u
                    return false
                }
                return try {
                    val i = Intent(Intent.ACTION_VIEW, Uri.parse(u))
                    if (i.resolveActivity(packageManager) != null) startActivity(i)
                    true
                } catch (_: Exception) {
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                val tab = getTab()
                if (!url.isNullOrBlank()) tab.url = url
                tab.sniffer?.onPageStarted(view)
                if (tab.isWebApp && tab.id != "smart_note_tab") {
                    webAppAutoSave.onPageStarted(tab.id, url)
                }
                if (tab.isWebApp && url?.startsWith("file://") != true) {
                    SmartProFeatures.injectSmartWebScripts(
                        view,
                        isWebApp = true,
                        isDesktop = tab.desktop,
                        lastCopied = "",
                        enableZoom = tab.zoomEnabled
                    )
                }
                if (!tab.isWebApp && activeTabId == tab.id) syncBrowserHeader(tab, 15)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                val tab = getTab()
                if (!url.isNullOrBlank()) tab.url = url
                if (tab.isWebApp && tab.id != "smart_note_tab") {
                    webAppAutoSave.onUrlVisited(tab.id, url)
                }
            }


            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val tab = getTab()
                tab.sniffer?.onInterceptRequest(request)
                if (SmartProFeatures.shouldBlockAd(request?.url?.host)) {
                    return SmartProFeatures.emptyResponse()
                }
                if (request?.isForMainFrame == false && SmartProFeatures.isNetworkRoutingEnabled() &&
                    request.method.equals("GET", true)
                ) {
                    val reqUrl = request.url?.toString().orEmpty()
                    val cookies = if (tab.isIncognito) "" else CookieManager.getInstance().getCookie(reqUrl).orEmpty()
                    val ua = if (tab.desktop) SmartProFeatures.WINDOWS_11_UA else WebSettings.getDefaultUserAgent(this@MainActivity)
                    val routed = SmartProFeatures.interceptWithNetworkRouting(reqUrl, ua, cookies)
                    if (routed != null) return routed
                }
                return null
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                val tab = getTab()
                if (!tab.isIncognito) CookieManager.getInstance().flush()
                if (!url.isNullOrBlank()) tab.url = url
                tab.sniffer?.onPageFinished(view)
                if (url?.startsWith("file://") != true) {
                    val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    @Suppress("DEPRECATION")
                    am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                    SmartProFeatures.injectSmartWebScripts(
                        view,
                        isWebApp = tab.isWebApp,
                        isDesktop = tab.desktop,
                        lastCopied = "",
                        enableZoom = tab.zoomEnabled
                    )
                    if (!tab.isWebApp && !tab.isIncognito && !url.isNullOrBlank()) {
                        SmartProFeatures.addHistory(this@MainActivity, tab.name, url, false)
                    }
                    if (tab.isWebApp && currentScreen == "webapp" && activeTabId == tab.id) {
                        applyWebAppDockClearance(view, currentDockClearPx())
                    }
                    if (tab.isWebApp && !tab.isIncognito && tab.id != "smart_note_tab") {
                        webAppAutoSave.onPageFinished(tab.id, view, url, tab.rootUrl)
                    }
                    view?.evaluateJavascript(
                        "(function(){if(window.__swFocusTrack)return;window.__swFocusTrack=true;" +
                            "document.addEventListener('focusin',function(e){" +
                            "var t=e.target;if(!t)return;var tg=(t.tagName||'').toLowerCase();" +
                            "if(tg==='input'||tg==='textarea'||t.isContentEditable){window.__swLastFocusedInput=t;}" +
                            "},true);})();",
                        null
                    )
                } else if (tab.id == "smart_note_tab") {
                    val noteBridgePoly = "(function(){" +
                        "if(!window.AndroidNoteBridge)return;" +
                        "var swClip={writeText:function(t){try{window.AndroidNoteBridge.onTextCopied(String(t||''));}catch(e){}return Promise.resolve();}," +
                        "readText:function(){try{return Promise.resolve(String(window.AndroidNoteBridge.getClipboardText()||''));}catch(e){return Promise.resolve('');}}};" +
                        "try{Object.defineProperty(navigator,'clipboard',{value:swClip,configurable:true});}" +
                        "catch(_c){try{if(!navigator.clipboard){navigator.clipboard=swClip;}else{navigator.clipboard.writeText=swClip.writeText;navigator.clipboard.readText=swClip.readText;}}catch(_c2){}}" +
                        "navigator.canShare=function(){return true;};" +
                        "navigator.share=function(d){return new Promise(function(res){" +
                        "try{if(d&&d.files&&d.files.length){var f=d.files[0];" +
                        "var sendTxt=function(txt){window.AndroidNoteBridge.shareFile(f.name||'smart_note.json',txt,f.type||'application/json');res();};" +
                        "if(f.text){f.text().then(sendTxt).catch(function(){res();});}" +
                        "else{var fr=new FileReader();fr.onload=function(){sendTxt(String(fr.result||''));};fr.onerror=function(){res();};fr.readAsText(f);}" +
                        "}else{window.AndroidNoteBridge.shareText((d&&d.title)||'Smart Note',(d&&(d.text||d.url))||'');res();}" +
                        "}catch(e){res();}});};" +
                        "if(!window.__swAnchorClickHooked){window.__swAnchorClickHooked=true;" +
                        "var origClick=HTMLAnchorElement.prototype.click;" +
                        "HTMLAnchorElement.prototype.click=function(){" +
                        "var h=this.getAttribute('href')||this.href||'';var dl=this.getAttribute('download')||'';" +
                        "if(h.indexOf('data:')===0&&window.AndroidNoteBridge.saveDataUrl){" +
                        "window.AndroidNoteBridge.saveDataUrl(h,dl?('attachment; filename=\"'+dl+'\"'):'','');return;}" +
                        "return origClick.apply(this,arguments);};}" +
                        "if((!window.crypto||!window.crypto.subtle)&&window.AndroidNoteBridge.sha256Hex){" +
                        "if(!window.crypto)window.crypto={};" +
                        "var swSubtle={digest:function(_alg,buf){" +
                        "var str=typeof buf==='string'?buf:new TextDecoder().decode(buf);" +
                        "var hex=window.AndroidNoteBridge.sha256Hex(str)||'';" +
                        "var bytes=new Uint8Array(hex.length/2);" +
                        "for(var i=0;i<bytes.length;i++){bytes[i]=parseInt(hex.substr(i*2,2),16);}" +
                        "return Promise.resolve(bytes.buffer);}};" +
                        "try{Object.defineProperty(window.crypto,'subtle',{value:swSubtle,configurable:true});}" +
                        "catch(_e){try{window.crypto.subtle=swSubtle;}catch(_e2){}}" +
                        "}" +
                        "window.onAndroidBack=function(){" +
                        "var dr=document.getElementById('bTabsDrawerBackdrop');if(dr&&!dr.classList.contains('hidden')){if(typeof closeBrowserMenus==='function')closeBrowserMenus();return 'handled';}" +
                        "var mn=document.getElementById('bThreeDotMenu');if(mn&&!mn.classList.contains('hidden')){if(typeof closeBrowserMenus==='function')closeBrowserMenus();return 'handled';}" +
                        "var br=document.getElementById('inAppBrowserLayer');if(br&&!br.classList.contains('hidden')){if(typeof toggleBrowserMode==='function')toggleBrowserMode(false);return 'handled';}" +
                        "var mc=document.getElementById('modalContainer');if(mc&&mc.innerHTML!==''){if(typeof closeModal==='function')closeModal();return 'handled';}" +
                        "if(typeof currentNoteId!=='undefined'&&currentNoteId!==null){if(typeof goHome==='function')goHome();return 'handled';}" +
                        "return 'exit';};" +
                        "})();"
                    view?.evaluateJavascript(noteBridgePoly, null)
                    noteTabPageReady = true
                    noteTabLoadedAtMs = SystemClock.elapsedRealtime()
                    if (pendingNoteScripts.isNotEmpty()) {
                        val queued = pendingNoteScripts.toList()
                        pendingNoteScripts.clear()
                        queued.forEach { (script, cb) ->
                            view?.evaluateJavascript(script) { res -> cb?.invoke(res) }
                        }
                    }
                    pendingNoteJump?.let { (fid, lIdx) ->
                        executeSmartNoteJump(fid, lIdx)
                    }
                    if (currentScreen == "note") {
                        applyNoteDockClearance(currentDockClearPx())
                    }
                }
                if (!tab.isWebApp && activeTabId == tab.id) syncBrowserHeader(tab, 100)
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true) {
                    val pal = SmartProFeatures.palette(this@MainActivity)
                    val bg = String.format("#%06X", 0xFFFFFF and pal.bgBottom)
                    val acc = String.format("#%06X", 0xFFFFFF and pal.accent)
                    val html = "<body style='background:$bg;color:$acc;" +
                        "font-family:sans-serif;text-align:center;padding-top:38vh'>" +
                        "<h3>Page could not load</h3>" +
                        "<p style='opacity:.7'>Check connection and reload.</p></body>"
                    view?.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                }
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    tabs.firstOrNull { it.webView == view }?.let { t ->
                        webAppAutoSave.onTabClosed(t.id)
                        t.webView.destroy()
                        tabs.remove(t)
                    }
                    showHome()
                }
                return true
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
        val base = "https://smart-note-e5e60-default-rtdb.asia-southeast1.firebasedatabase.app"
        return "$base/browser_backup/pins/${SmartProFeatures.getDevicePinId(this)}.json"
    }

    private fun syncPinFromFirebase() {
        Thread {
            try {
                val raw = URL(pinEndpoint()).readText().trim().trim('"')
                if (raw.length == 4 && raw.all { it.isDigit() } &&
                    SmartProFeatures.getSpecialCode(this).isEmpty()
                ) {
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
                if (currentScreen == "recents") {
                    returnFromRecents()
                    return
                }
                if (currentScreen == "note" && noteTab != null) {
                    noteTab?.webView?.evaluateJavascript(
                        "(function(){return window.onAndroidBack?window.onAndroidBack():'exit';})()"
                    ) { res ->
                        if (res?.contains("handled") != true) {
                            showHome()
                        }
                    }
                    return
                }
                if (::webAppAutoSave.isInitialized && webAppAutoSave.handleBack()) {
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

    fun syncUpdatedPinToCloud(newPin: String) {
        pushPinToFirebase(newPin)
    }

    fun refreshAfterBackupRestore() {
        SmartProFeatures.init(this)
        applyAppThemeEverywhere()
        SmartDockAndRecents.syncDockVisibility(this, currentScreen != "recents")
        SmartHomeScreen.refreshHomeState(homeView)
    }

    fun applyAppThemeEverywhere() {
        val pal = SmartProFeatures.palette(this)
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(pal.bgTop, pal.bgBottom)
        )
        SmartDockAndRecents.refreshDock()
        SmartHomeScreen.refreshHomeState(homeView)
        attachTrackpad()
        if (browserChromeView != null) {
            onBrowserSettingsUpdated()
        }
        if (::serialPaster.isInitialized) {
            serialPaster.refreshTheme()
        }
    }

    fun openBrowserSettingsDialog() {
        SmartBuiltInBrowser.showFullBrowserSettingsDialog(this, null)
    }

    fun openBrowserPickerFromOutside() {
        SmartHomeScreen.showBrowserPicker(this) {
            SmartHomeScreen.refreshHomeState(homeView)
        }
    }

    fun toggleGlobalLanguageFromSettings() {
        val cur = prefs.getString("lang", "en")
        prefs.edit().putString("lang", if (cur == "bn") "en" else "bn").commit()
        applyAppThemeEverywhere()
    }

    private fun showAppOpeningSplash(onDone: () -> Unit) {
        val pal = SmartProFeatures.palette(this)
        val d = resources.displayMetrics.density
        val splash = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(pal.bgTop, pal.bgBottom)
            )
            layoutParams = matchLayout()
        }
        val card = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams((94 * d).toInt(), (94 * d).toInt())
            background = SmartProFeatures.makeCard(pal.surface, 26 * d, pal.accent, (2 * d).toInt())
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_app_logo)
                layoutParams = FrameLayout.LayoutParams(
                    (48 * d).toInt(),
                    (48 * d).toInt(),
                    Gravity.CENTER
                )
            })
        }
        val title = TextView(this).apply {
            text = "SmartWeb"
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
            setTextColor(pal.accent)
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
                intArrayOf(pal.accent, pal.accentEnd)
            ).apply { cornerRadius = 99f }
        }
        track.addView(fill)
        splash.addView(card)
        splash.addView(title)
        splash.addView(track)
        root.addView(splash)
        fill.translationX = -100 * d
        fill.animate().translationX(210 * d).setDuration(1500).start()
        splash.postDelayed({
            onDone()
            splash.animate().alpha(0f).setDuration(240).withEndAction {
                root.removeView(splash)
            }.start()
        }, 1600)
    }
}
