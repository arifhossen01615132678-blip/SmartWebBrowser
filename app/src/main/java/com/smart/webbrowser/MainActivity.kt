package com.smart.webbrowser

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    lateinit var tabManager: BerryTabManager
    private val foundVideos = mutableListOf<DetectedVideo>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val btnVideo = findViewById<ImageButton>(R.id.btnFloatingVideo)
        tabManager = BerryTabManager(
            this,
            findViewById(R.id.webViewContainer),
            findViewById(R.id.homeScrollContainer),
            findViewById(R.id.tabStripContainer),
            findViewById(R.id.tvTabCount),
            findViewById(R.id.etUrlBar)
        ) { video ->
            foundVideos.add(0, video)
            btnVideo.visibility = View.VISIBLE
        }

        btnVideo.setOnClickListener {
            foundVideos.firstOrNull()?.let { SmartVideoPlayer.play(this, it) }
        }
        setupHomeAndBars()
        tabManager.newTab(intent?.dataString)
    }
        private fun setupHomeAndBars() {
        val etUrl = findViewById<EditText>(R.id.etUrlBar)
        etUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) { tabManager.loadUrl(etUrl.text.toString()); true } else false
        }
        findViewById<View>(R.id.btnUrlGo).setOnClickListener { tabManager.loadUrl(etUrl.text.toString()) }
        findViewById<View>(R.id.tvHomeSearchTrigger).setOnClickListener { etUrl.requestFocus() }

        BerryHomeManager(this, findViewById(R.id.homeSpeedDialGrid)) { item ->
            when (item) {
                "Downloads" -> SmartDownloadManager.showDownloadManagerSheet(this, true)
                "Smart Note" -> SmartNoteDialog.show(this)
                "Apps" -> AppLauncherSheet.showInstalledApps(this)
                "WebApps" -> AppLauncherSheet.showWebApps(this) { url -> tabManager.loadUrl(url) }
                "Social" -> SmartProFeatures.showSocialMediaManagerDialog(this, true) { _, url, desk, _ ->
                    if (desk != tabManager.isDesktop) tabManager.toggleDesktopMode()
                    tabManager.loadUrl(url)
                }
                "Settings" -> SmartProFeatures.showGlobalHomeSettings(this, true, {}) {}
                else -> Toast.makeText(this, "$item clicked", Toast.LENGTH_SHORT).show()
            }
        }.render()

        findViewById<View>(R.id.btnNavBack).setOnClickListener { if (tabManager.currentWebView()?.canGoBack() == true) tabManager.currentWebView()?.goBack() }
        findViewById<View>(R.id.btnNavForward).setOnClickListener { if (tabManager.currentWebView()?.canGoForward() == true) tabManager.currentWebView()?.goForward() }
        findViewById<View>(R.id.btnNavReload).setOnClickListener { tabManager.currentWebView()?.reload() }
        findViewById<View>(R.id.btnNavNewTab).setOnClickListener { tabManager.newTab(null) }
        findViewById<View>(R.id.btnNavTabs).setOnClickListener { tabManager.switchToTab((tabManager.activeIndex + 1) % tabManager.tabs.size) }
                val menuManager = BerryMenuManager(this) { action ->
            when (action) {
                "Back" -> if (tabManager.currentWebView()?.canGoBack() == true) tabManager.currentWebView()?.goBack()
                "Forward" -> if (tabManager.currentWebView()?.canGoForward() == true) tabManager.currentWebView()?.goForward()
                "Reload" -> tabManager.currentWebView()?.reload()
                "Windows / Desktop Mode" -> tabManager.toggleDesktopMode()
                "Scan Screen Text (OCR)" -> tabManager.currentWebView()?.let { SmartProFeatures.scanScreenTextWithOCR(this, it, true) }
                "Save Page as PDF" -> SmartProFeatures.saveWebPageAsPdf(this, tabManager.currentWebView())
                "Downloads" -> SmartDownloadManager.showDownloadManagerSheet(this, true)
                "Smart Note" -> SmartNoteDialog.show(this)
                "Proxy & IP Changer" -> SmartProFeatures.showProxyConfigDialog(this, true)
                "Settings" -> SmartProFeatures.showBrowserOnlySettings(this, true, tabManager.currentWebView()) {}
            }
        }
        findViewById<View>(R.id.btnNavMenu).setOnClickListener { menuManager.showMenu(it) }
    }

    fun loadHighResFavicon(url: String, img: ImageView) { img.setImageResource(android.R.drawable.ic_menu_compass) }
    fun saveAppLockState(enabled: Boolean) { getSharedPreferences("smartweb_pro_prefs", MODE_PRIVATE).edit().putBoolean("app_lock", enabled).apply() }
    fun saveFontStyleState(idx: Int) { getSharedPreferences("smartweb_pro_prefs", MODE_PRIVATE).edit().putInt("app_font_style", idx).apply() }
    fun saveHomeModeState(isGoogle: Boolean) { getSharedPreferences("smartweb_pro_prefs", MODE_PRIVATE).edit().putBoolean("google_home", isGoogle).apply() }
    fun toggleGlobalLanguageFromSettings() { recreate() }
}

