package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.webkit.*
import android.widget.*

class BerryTabManager(
    private val activity: Activity,
    private val webContainer: FrameLayout,
    private val homeContainer: View,
    private val tabStrip: LinearLayout,
    private val tvTabCount: TextView,
    private val etUrl: EditText,
    private val onVideoDetected: (DetectedVideo) -> Unit
) {
    data class BrowserTab(val webView: WebView, var title: String = "Home", var isHome: Boolean = true)

    val tabs = mutableListOf<BrowserTab>()
    var activeIndex = 0
    var isDesktop = false

    fun currentWebView(): WebView? = tabs.getOrNull(activeIndex)?.webView

    fun newTab(url: String? = null) {
        val wv = createWebView()
        tabs.add(BrowserTab(wv, if (url == null) "Home" else "Loading...", url == null))
        switchToTab(tabs.size - 1)
        if (url != null) loadUrl(url)
    }
        fun switchToTab(index: Int) {
        if (index !in tabs.indices) return
        activeIndex = index
        val tab = tabs[index]
        webContainer.removeAllViews()
        if (tab.isHome) {
            webContainer.visibility = View.GONE
            homeContainer.visibility = View.VISIBLE
            etUrl.setText("")
        } else {
            homeContainer.visibility = View.GONE
            webContainer.visibility = View.VISIBLE
            webContainer.addView(tab.webView)
            etUrl.setText(tab.webView.url ?: "")
        }
        renderTabStrip()
    }

    fun loadUrl(raw: String) {
        val q = raw.trim()
        if (q.isEmpty()) return
        val url = when {
            q.startsWith("http://") || q.startsWith("https://") || q.startsWith("file://") -> q
            q.contains(".") && !q.contains(" ") -> "https://$q"
            else -> SmartProFeatures.searchEngines[SmartProFeatures.currentSearchEngine].third + android.net.Uri.encode(q)
        }
        val tab = tabs.getOrNull(activeIndex) ?: return
        tab.isHome = false
        switchToTab(activeIndex)
        tab.webView.loadUrl(url)
    }

    fun renderTabStrip() {
        tvTabCount.text = tabs.size.toString()
        tabStrip.removeAllViews()
        tabs.forEachIndexed { idx, tab ->
            val tv = TextView(activity).apply {
                text = if (idx == activeIndex) "● ${tab.title.take(14)}  ✕" else "${tab.title.take(12)}  ✕"
                setTextColor(if (idx == activeIndex) Color.WHITE else Color.parseColor("#94A3B8"))
                textSize = 12f
                gravity = Gravity.CENTER_VERTICAL
                setPadding(24, 0, 24, 0)
                setOnClickListener {
                    if (idx == activeIndex && tabs.size > 1) {
                        tabs[idx].webView.destroy()
                        tabs.removeAt(idx)
                        switchToTab((idx - 1).coerceAtLeast(0))
                    } else switchToTab(idx)
                }
            }
            tabStrip.addView(tv)
        }
    }
    fun toggleDesktopMode() {
        isDesktop = !isDesktop
        SmartProFeatures.isDesktopMode = isDesktop
        val wv = currentWebView() ?: return
        wv.settings.userAgentString = if (isDesktop) SmartProFeatures.WINDOWS_11_UA else null
        wv.settings.useWideViewPort = isDesktop
        wv.settings.loadWithOverviewMode = isDesktop
        wv.reload()
        Toast.makeText(activity, if (isDesktop) "Windows Desktop Mode: ON" else "Mobile Mode: ON", Toast.LENGTH_SHORT).show()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        val wv = WebView(activity)
        val sniffer = SmartVideoSniffer(wv, onVideoDetected)
        wv.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; setSupportZoom(true); builtInZoomControls = true; displayZoomControls = false
            if (isDesktop) { userAgentString = SmartProFeatures.WINDOWS_11_UA; useWideViewPort = true; loadWithOverviewMode = true }
        }
        sniffer.attachToWebView()
        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) { sniffer.onPageStarted(view) }
            override fun onPageFinished(view: WebView?, url: String?) {
                sniffer.onPageFinished(view)
                SmartProFeatures.injectSmartWebScripts(view, false, isDesktop, "")
                tabs.find { it.webView == view }?.title = view?.title ?: "Web"
                if (currentWebView() == view) etUrl.setText(url ?: "")
                renderTabStrip()
            }
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                sniffer.onInterceptRequest(request)
                return if (SmartProFeatures.shouldBlockAd(request?.url?.host)) SmartProFeatures.emptyResponse() else null
            }
        }
        wv.setDownloadListener { url, _, disp, mime, _ -> SmartDownloadManager.startInAppDownload(activity, true, url, disp, mime) }
        return wv
    }


}
