package com.smart.webbrowser

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.*
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.ByteArrayInputStream
import java.net.InetAddress

object SmartProFeatures {

    var isDohEnabled = true
    var isAdBlockEnabled = true
    var isBlockImages = false
    var isWebNightMode = false
    var isReaderMode = false
    var isDesktopMode = false
    var isIncognitoMode = false
    var isDoNotTrack = true
    var isDisableWebRtc = false
    var isRestoreTabs = true
    var isJavaScriptEnabled = true
    var isCookiesEnabled = true
    var customUserScript = ""
    var currentSearchEngine = 0
    var currentThemeIndex = 0
    var pageTextZoom = 100
    var appBrightnessPercent = -1 // -1 = Auto System
    var extraDimPercent = 0

    const val WINDOWS_11_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    val searchEngines = listOf(
        Triple("Google", "G", "https://google.com"),
        Triple("DuckDuckGo", "D", "https://duckduckgo.com"),
        Triple("Bing", "B", "https://bing.com"),
        Triple("Brave", "Br", "https://brave.com")
    )

    val themes = listOf(
        Triple("Via Dark", "#121316", "#60A5FA"),
        Triple("Midnight OLED", "#050810", "#38BDF8"),
        Triple("Amethyst", "#140C24", "#A78BFA"),
        Triple("Forest Slate", "#081713", "#34D399")
    )

    private val adDomains = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adnxs.com",
        "taboola.com", "outbrain.com", "pubmatic.com", "rubiconproject.com", "criteo.com",
        "moatads.com", "scorecardresearch.com", "zedo.com", "adroll.com", "popads.net",
        "propellerads.com", "exoclick.com", "juicyads.com", "trafficjunky.com", "mgid.com"
    )

    val dohClient: OkHttpClient by lazy {
        val bootstrap = OkHttpClient.Builder().build()
        val dns = DnsOverHttps.Builder()
            .client(bootstrap)
            .url("https://cloudflare-dns.com".toHttpUrl())
            .bootstrapDnsHosts(InetAddress.getByName("1.1.1.1"), InetAddress.getByName("1.0.0.1"))
            .build()
        bootstrap.newBuilder().dns(dns).build()
    }

    fun shouldBlockAd(host: String?): Boolean {
        if (!isAdBlockEnabled || host.isNullOrEmpty()) return false
        return adDomains.any { host == it || host.endsWith(".$it") }
    }

    fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    fun makeMinimalCard(bgHex: String = "#1E2025", radiusDp: Float = 14f): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(bgHex))
            cornerRadius = radiusDp * 2.5f
            setStroke(1, Color.parseColor("#2B2F38"))
        }
    }

    fun applyAppBrightness(activity: MainActivity, dimOverlay: View?) {
        val lp = activity.window.attributes
        lp.screenBrightness = if (appBrightnessPercent < 0) {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            (appBrightnessPercent.coerceIn(1, 100) / 100f)
        }
        activity.window.attributes = lp
        val alpha = ((extraDimPercent.coerceIn(0, 80) / 100f) * 255).toInt()
        dimOverlay?.setBackgroundColor(Color.argb(alpha, 0, 0, 0))
    }

    fun showBrightnessDialog(activity: MainActivity, isBn: Boolean, dimOverlay: View?) {
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#141518"))
            setPadding(32, 28, 32, 32)
        }
        val tvTitle = TextView(activity).apply {
            text = if (isBn) "☀ স্ক্রিন ব্রাইটনেস ও নাইট ডিম" else "☀ Screen Brightness & Night Dim"
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(0, 0, 0, 18)
        }
        root.addView(tvTitle)

        val tvBrightVal = TextView(activity).apply {
            text = if (appBrightnessPercent < 0) "Brightness: Auto" else "Brightness: $appBrightnessPercent%"
            setTextColor(Color.parseColor("#60A5FA"))
            textSize = 13.5f
        }
        root.addView(tvBrightVal)

        val sbBright = SeekBar(activity).apply {
            max = 100
            progress = if (appBrightnessPercent < 0) 50 else appBrightnessPercent
            setPadding(0, 12, 0, 20)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        appBrightnessPercent = p
                        tvBrightVal.text = "Brightness: $p%"
                        applyAppBrightness(activity, dimOverlay)
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        root.addView(sbBright)

        val tvDimVal = TextView(activity).apply {
            text = if (isBn) "রাতের এক্সট্রা ডিম (Extra Dim): $extraDimPercent%" else "Night Extra Dim: $extraDimPercent%"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 13.5f
        }
        root.addView(tvDimVal)

        val sbDim = SeekBar(activity).apply {
            max = 75
            progress = extraDimPercent
            setPadding(0, 12, 0, 20)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        extraDimPercent = p
                        tvDimVal.text = if (isBn) "রাতের এক্সট্রা ডিম (Extra Dim): $p%" else "Night Extra Dim: $p%"
                        applyAppBrightness(activity, dimOverlay)
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        root.addView(sbDim)

        val btnAuto = TextView(activity).apply {
            text = if (isBn) "Auto সিস্টেম ব্রাইটনেস রিসেট করুন" else "Reset to Auto System Brightness"
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            background = ContextCompat.getDrawable(activity, R.drawable.bg_glass_pill)?.mutate()?.apply {
                setTint(Color.parseColor("#2563EB"))
            }
            setPadding(20, 18, 20, 18)
            setOnClickListener {
                appBrightnessPercent = -1
                extraDimPercent = 0
                applyAppBrightness(activity, dimOverlay)
                dialog.dismiss()
            }
        }
        root.addView(btnAuto)
        dialog.setContentView(root)
        dialog.show()
    }
    fun injectSmartWebScripts(webView: WebView?, isWebApp: Boolean, isWindowsPc: Boolean, copiedText: String) {
        if (webView == null) return
        val useDesktop = isWindowsPc || (!isWebApp && isDesktopMode)
        val safeCopied = copiedText.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n")
        val safeCustomJs = customUserScript.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n")
        val js = """
            (function() {
                if ($isWindowsPc) {
                    try {
                        Object.defineProperty(navigator, 'platform', { get: function() { return 'Win32'; } });
                        Object.defineProperty(navigator, 'oscpu', { get: function() { return 'Windows NT 10.0; Win64; x64'; } });
                        Object.defineProperty(navigator, 'maxTouchPoints', { get: function() { return 0; } });
                        Object.defineProperty(navigator, 'vendor', { get: function() { return 'Google Inc.'; } });
                    } catch(e) {}
                }
                if ($isWebApp) {
                    try {
                        Object.defineProperty(navigator, 'standalone', { get: function() { return true; } });
                    } catch(e) {}
                }
                if ($isDisableWebRtc && !$isWindowsPc) {
                    try { navigator.mediaDevices.getUserMedia = undefined; window.RTCPeerConnection = undefined; } catch(e) {}
                }
                var vp = document.querySelector('meta[name="viewport"]');
                if (!vp) {
                    vp = document.createElement('meta');
                    vp.name = 'viewport';
                    document.head && document.head.appendChild(vp);
                }
                if ($useDesktop) {
                    vp.setAttribute('content', 'width=1366, initial-scale=0.35, minimum-scale=0.15, maximum-scale=5.0, user-scalable=yes');
                } else {
                    vp.setAttribute('content', 'width=device-width, initial-scale=1.0, minimum-scale=0.5, maximum-scale=5.0, user-scalable=yes');
                }
                var darkSt = document.getElementById('smart-via-dark');
                if ($isWebNightMode) {
                    if (!darkSt) {
                        darkSt = document.createElement('style');
                        darkSt.id = 'smart-via-dark';
                        darkSt.innerHTML = 'html, body { background-color: #121212 !important; color: #e4e4e7 !important; } div, section, article, header, footer, nav, main, aside, ul, li, p, span, a { background-color: transparent !important; color: #e4e4e7 !important; border-color: #27272a !important; } input, textarea { background-color: #1e1e22 !important; color: #ffffff !important; } img, video, canvas, svg { filter: none !important; opacity: 1 !important; }';
                        document.head && document.head.appendChild(darkSt);
                    }
                } else if (darkSt) {
                    darkSt.remove();
                }
                var readerSt = document.getElementById('smart-via-reader');
                if ($isReaderMode) {
                    if (!readerSt) {
                        readerSt = document.createElement('style');
                        readerSt.id = 'smart-via-reader';
                        readerSt.innerHTML = 'nav, header, footer, aside, iframe, .ad, [class*="sidebar"], [class*="banner"] { display: none !important; } body { max-width: 720px !important; margin: 0 auto !important; padding: 18px !important; font-size: 18px !important; line-height: 1.75 !important; }';
                        document.head && document.head.appendChild(readerSt);
                    }
                } else if (readerSt) {
                    readerSt.remove();
                }
                if ($isAdBlockEnabled) {
                    var adSt = document.getElementById('smart-adblock-css') || document.createElement('style');
                    adSt.id = 'smart-adblock-css';
                    adSt.innerHTML = '[id*="google_ads"], [class*="adsbygoogle"], [id*="ad-banner"], .ad-container, .sponsored-ad { display: none !important; }';
                    document.head && document.head.appendChild(adSt);
                }
                window.__smartCopiedText = '$safeCopied';
                if (!window.__smartFocusHooked) {
                    window.__smartFocusHooked = true;
                    document.addEventListener('focusin', function(e) {
                        var el = e.target;
                        if (el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.isContentEditable)) {
                            window.__smartLastInput = el;
                            if (window.SmartBridge && window.__smartCopiedText) {
                                window.SmartBridge.onInputFocused(window.__smartCopiedText);
                            }
                        }
                    }, true);
                }
                if ('$safeCustomJs'.length > 0 && !window.__customJsRan) {
                    window.__customJsRan = true;
                    try { eval('$safeCustomJs'); } catch(e) {}
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    fun pasteIntoFocusedWebInput(webView: WebView?, text: String) {
        if (webView == null || text.isEmpty()) return
        val safe = text.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n")
        val js = """
            (function() {
                var el = window.__smartLastInput || document.activeElement;
                if (!el) return;
                if (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA') {
                    var nativeSetter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set ||
                                       Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value')?.set;
                    if (nativeSetter) nativeSetter.call(el, '$safe'); else el.value = '$safe';
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                } else if (el.isContentEditable) {
                    el.innerText = '$safe';
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }
    fun showViaMinimalMenu(
        activity: MainActivity,
        isBn: Boolean,
        activeWebView: WebView?,
        dimOverlay: View?,
        onNewTab: (Boolean) -> Unit,
        onShowBookmarks: () -> Unit,
        onAddBookmark: () -> Unit,
        onShowHistory: () -> Unit,
        onShowDownloads: () -> Unit,
        onPickWallpaper: () -> Unit,
        onThemeOrLangChanged: () -> Unit,
        onReload: () -> Unit,
        onExitApp: () -> Unit
    ) {
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#141518"))
            setPadding(24, 22, 24, 18)
        }

        val pageIndicator = TextView(activity).apply {
            text = "•  ◦"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 4)
        }

        val gridContainer = FrameLayout(activity)
        var currentMenuPage = 0

        data class MenuAction(val label: String, val active: Boolean, val glyph: String, val onClick: () -> Unit)

        fun renderMenuPage(page: Int) {
            currentMenuPage = page
            pageIndicator.text = if (page == 0) "•  ◦" else "◦  •"
            gridContainer.removeAllViews()

            val items = if (page == 0) {
                listOf(
                    MenuAction(if (isBn) "নাইট মোড" else "Night mode", isWebNightMode, "☾") {
                        isWebNightMode = !isWebNightMode
                        injectSmartWebScripts(activeWebView, false, false, "")
                    },
                    MenuAction(if (isBn) "বুকমার্ক" else "Bookmarks", false, "☆") { onShowBookmarks() },
                    MenuAction(if (isBn) "হিস্ট্রি" else "History", false, "◷") { onShowHistory() },
                    MenuAction(if (isBn) "ডাউনলোড" else "Downloads", false, "↓") { onShowDownloads() },
                    MenuAction(if (isBn) "প্রাইভেট" else "Incognito", isIncognitoMode, "◈") {
                        isIncognitoMode = !isIncognitoMode
                        onNewTab(isIncognitoMode)
                    },
                    MenuAction(if (isBn) "শেয়ার" else "Share", false, "↗") {
                        val u = activeWebView?.url ?: return@MenuAction
                        val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, u) }
                        activity.startActivity(Intent.createChooser(i, "Share"))
                    },
                    MenuAction(if (isBn) "বুকমার্ক যোগ" else "Add bookmark", false, "✦") { onAddBookmark() },
                    MenuAction(if (isBn) "ডেস্কটপ" else "Desktop site", isDesktopMode, "▭") {
                        isDesktopMode = !isDesktopMode
                        activeWebView?.settings?.userAgentString = if (isDesktopMode) WINDOWS_11_UA else null
                        onReload()
                    },
                    MenuAction(if (isBn) "টুলস" else "Tools", false, "⊞") {
                        showViaToolsDialog(activity, isBn, activeWebView, dimOverlay, onReload)
                    },
                    MenuAction(if (isBn) "সেটিংস" else "Settings", false, "⚙") {
                        showViaFullSettings(activity, isBn, activeWebView, dimOverlay, onPickWallpaper, onThemeOrLangChanged, onReload)
                    }
                )
            } else {
                listOf(
                    MenuAction(if (isBn) "ব্রাইটনেস" else "Brightness", appBrightnessPercent >= 0 || extraDimPercent > 0, "☀") {
                        showBrightnessDialog(activity, isBn, dimOverlay)
                    },
                    MenuAction(if (isBn) "রিডার মোড" else "Reader mode", isReaderMode, "≣") {
                        isReaderMode = !isReaderMode
                        injectSmartWebScripts(activeWebView, false, false, "")
                    },
                    MenuAction(if (isBn) "পেজে খুঁজুন" else "Find in page", false, "⌕") {
                        val inp = EditText(activity).apply { hint = if (isBn) "শব্দ লিখুন..." else "Find in page..." }
                        AlertDialog.Builder(activity).setView(inp).setPositiveButton("Find") { _, _ ->
                            val q = inp.text.toString()
                            if (q.isNotEmpty()) activeWebView?.findAllAsync(q)
                        }.show()
                    },
                    MenuAction(if (isBn) "ছবি ব্লক" else "No image", isBlockImages, "▨") {
                        isBlockImages = !isBlockImages
                        activeWebView?.settings?.loadsImagesAutomatically = !isBlockImages
                        onReload()
                    },
                    MenuAction(if (isBn) "নতুন ট্যাব" else "New tab", false, "+") { onNewTab(false) }
                )
            }

            val grid = GridLayout(activity).apply {
                columnCount = 5
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }

            items.forEach { item ->
                val cell = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(4, 16, 4, 16)
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = 0
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    }
                    setOnClickListener {
                        dialog.dismiss()
                        item.onClick()
                    }
                }
                val color = if (item.active) Color.parseColor("#60A5FA") else Color.parseColor("#E2E8F0")
                cell.addView(TextView(activity).apply {
                    text = item.glyph
                    setTextColor(color)
                    textSize = 20f
                    gravity = Gravity.CENTER
                })
                cell.addView(TextView(activity).apply {
                    text = item.label
                    setTextColor(if (item.active) Color.parseColor("#60A5FA") else Color.parseColor("#CBD5E1"))
                    textSize = 10.5f
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setPadding(0, 6, 0, 0)
                })
                grid.addView(cell)
            }
            gridContainer.addView(grid)
        }

        val swipeDetector = android.view.GestureDetector(activity, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                val dx = e2.x - (e1?.x ?: e2.x)
                if (kotlin.math.abs(dx) > 60f) {
                    renderMenuPage(if (currentMenuPage == 0) 1 else 0)
                    return true
                }
                return false
            }
        })
        gridContainer.setOnTouchListener { _, ev -> swipeDetector.onTouchEvent(ev) }
        pageIndicator.setOnClickListener { renderMenuPage(if (currentMenuPage == 0) 1 else 0) }

        renderMenuPage(0)
        root.addView(gridContainer)
        root.addView(pageIndicator)

        val footer = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(12, 4, 12, 2)
        }
        footer.addView(TextView(activity).apply {
            text = "⏻"
            setTextColor(Color.parseColor("#F87171"))
            textSize = 18f
            setPadding(24, 8, 24, 8)
            setOnClickListener { dialog.dismiss(); onExitApp() }
        })
        footer.addView(TextView(activity).apply {
            text = "⌄"
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 22f
            setPadding(24, 4, 12, 8)
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(footer)

        dialog.setContentView(root)
        dialog.show()
    }
    fun showViaToolsDialog(
        activity: MainActivity,
        isBn: Boolean,
        activeWebView: WebView?,
        dimOverlay: View?,
        onReload: () -> Unit
    ) {
        val opts = arrayOf(
            if (isBn) "☀ ব্রাইটনেস কন্ট্রোল (Brightness)" else "☀ Screen Brightness",
            "${if (isBn) "Ad-Blocker (বিজ্ঞাপন ব্লক)" else "Ad-Blocker"}: ${if (isAdBlockEnabled) "ON" else "OFF"}",
            "${if (isBn) "1DM Fast Unblock (DoH)" else "1DM Fast Unblock (DoH)"}: ${if (isDohEnabled) "ON" else "OFF"}",
            if (isBn) "পেজের সোর্স কোড দেখুন" else "View Page Source"
        )
        AlertDialog.Builder(activity)
            .setTitle(if (isBn) "ব্রাউজার টুলস" else "Browser Tools")
            .setItems(opts) { _, w ->
                when (w) {
                    0 -> showBrightnessDialog(activity, isBn, dimOverlay)
                    1 -> { isAdBlockEnabled = !isAdBlockEnabled; onReload() }
                    2 -> { isDohEnabled = !isDohEnabled; onReload() }
                    3 -> activeWebView?.evaluateJavascript("document.documentElement.outerHTML") { html ->
                        AlertDialog.Builder(activity).setTitle("Source").setMessage(html?.take(2500) ?: "").setPositiveButton("OK", null).show()
                    }
                }
            }.show()
    }

    fun showViaFullSettings(
        activity: MainActivity,
        isBn: Boolean,
        activeWebView: WebView?,
        dimOverlay: View?,
        onPickWallpaper: () -> Unit,
        onThemeOrLangChanged: () -> Unit,
        onReload: () -> Unit
    ) {
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0D0D0F"))
            setPadding(34, 28, 34, 34)
        }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 20)
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(TextView(activity).apply {
            text = "‹   ${if (isBn) "সেটিংস (Settings)" else "Settings"}"
            setTextColor(Color.WHITE)
            textSize = 19f
        })
        root.addView(header)

        fun addCategoryTitle(label: String) {
            root.addView(TextView(activity).apply {
                text = label
                setTextColor(Color.parseColor("#60A5FA"))
                textSize = 12.5f
                setPadding(0, 18, 0, 6)
            })
        }

        fun addFlatItem(title: String, subtitle: String?, toggleState: Boolean? = null, onClick: () -> Unit) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 18, 0, 18)
                setOnClickListener { dialog.dismiss(); onClick() }
            }
            val textCol = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(activity).apply { text = title; setTextColor(Color.parseColor("#F1F5F9")); textSize = 15f })
            if (subtitle != null) {
                textCol.addView(TextView(activity).apply { text = subtitle; setTextColor(Color.parseColor("#64748B")); textSize = 12f; setPadding(0, 3, 0, 0) })
            }
            row.addView(textCol)
            if (toggleState != null) {
                row.addView(TextView(activity).apply {
                    text = if (toggleState) "◉" else "○"
                    setTextColor(if (toggleState) Color.parseColor("#60A5FA") else Color.parseColor("#475569"))
                    textSize = 18f
                })
            }
            root.addView(row)
        }

        addCategoryTitle("General")
        addFlatItem(if (isBn) "সার্চ ইঞ্জিন (Search Engine)" else "Search Engine", searchEngines[currentSearchEngine].first) {
            currentSearchEngine = (currentSearchEngine + 1) % searchEngines.size; onThemeOrLangChanged()
        }
        addFlatItem("User-agent", if (isDesktopMode) "Windows 11 PC (Chrome 131)" else "Android Mobile (Default)") {
            isDesktopMode = !isDesktopMode
            activeWebView?.settings?.userAgentString = if (isDesktopMode) WINDOWS_11_UA else null
            onReload()
        }
        addFlatItem(if (isBn) "ডেটা পরিষ্কার করুন (Clear data)" else "Clear data", "Cache, History, Cookies") {
            activeWebView?.clearCache(true)
            android.webkit.CookieManager.getInstance().removeAllCookies(null)
            Toast.makeText(activity, "Browser data cleared", Toast.LENGTH_SHORT).show()
        }
        addFlatItem("Ad blocking", "Block ads & trackers", isAdBlockEnabled) {
            isAdBlockEnabled = !isAdBlockEnabled; onReload()
        }
        addFlatItem("Restore tabs on startup", null, isRestoreTabs) {
            isRestoreTabs = !isRestoreTabs
        }
        addFlatItem("Set as default browser", null) {
            try { activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) } catch (_: Exception) {}
        }

        addCategoryTitle("Customization")
        addFlatItem(if (isBn) "ভাষা (Language)" else "Language", if (isBn) "বাংলা" else "English") {
            activity.toggleGlobalLanguageFromSettings(); onThemeOrLangChanged()
        }
        addFlatItem("Theme", themes[currentThemeIndex].first) {
            currentThemeIndex = (currentThemeIndex + 1) % themes.size; onThemeOrLangChanged()
        }
        addFlatItem("Wallpaper", "Choose home background") { onPickWallpaper() }
        addFlatItem("Brightness & Night Dim", if (appBrightnessPercent < 0) "Auto" else "$appBrightnessPercent%") {
            showBrightnessDialog(activity, isBn, dimOverlay)
        }
        addFlatItem("Night mode", null, isWebNightMode) {
            isWebNightMode = !isWebNightMode
            injectSmartWebScripts(activeWebView, false, false, "")
        }
        addFlatItem("Reader mode", null, isReaderMode) {
            isReaderMode = !isReaderMode
            injectSmartWebScripts(activeWebView, false, false, "")
        }
        addFlatItem("Font size (Text Zoom)", "$pageTextZoom%") {
            pageTextZoom = if (pageTextZoom >= 140) 85 else pageTextZoom + 15
            activeWebView?.settings?.textZoom = pageTextZoom
        }

        addCategoryTitle("Privacy")
        addFlatItem("Do Not Track", null, isDoNotTrack) { isDoNotTrack = !isDoNotTrack }
        addFlatItem("Disable WebRTC (Mobile)", "Protect IP on mobile browser", isDisableWebRtc) { isDisableWebRtc = !isDisableWebRtc }
        addFlatItem("1DM Fast Unblock (DoH)", "Cloudflare 1.1.1.1 Encrypted DNS", isDohEnabled) { isDohEnabled = !isDohEnabled }

        addCategoryTitle("Advanced & Scripts")
        addFlatItem("JavaScript", null, isJavaScriptEnabled) {
            isJavaScriptEnabled = !isJavaScriptEnabled
            activeWebView?.settings?.javaScriptEnabled = isJavaScriptEnabled
            onReload()
        }
        addFlatItem("Cookies", null, isCookiesEnabled) {
            isCookiesEnabled = !isCookiesEnabled
            android.webkit.CookieManager.getInstance().setAcceptCookie(isCookiesEnabled)
        }
        addFlatItem("Scripts (Custom User JS)", if (customUserScript.isEmpty()) "Add custom JavaScript" else "Script Active") {
            val et = EditText(activity).apply { setText(customUserScript); hint = "document.body.style..." }
            AlertDialog.Builder(activity).setTitle("Custom User Script").setView(et)
                .setPositiveButton("Save") { _, _ -> customUserScript = et.text.toString(); onReload() }
                .setNegativeButton("Cancel", null).show()
        }
        addFlatItem("About", "Smart OS Launcher & Dual Browser v3.0") {}

        val scroll = ScrollView(activity).apply { addView(root) }
        dialog.setContentView(scroll)
        dialog.show()
    }
    fun showSocialMediaManagerDialog(
        activity: MainActivity,
        isBn: Boolean,
        onOpenSocialApp: (String, String, Boolean) -> Unit
    ) {
        val prefs = activity.getSharedPreferences("SmartBrowserProPrefs", Context.MODE_PRIVATE)
        val defaultJson = """[
            {"name":"Facebook","url":"https://facebook.com","desktop":true},
            {"name":"Messenger","url":"https://facebook.com","desktop":true},
            {"name":"YouTube","url":"https://youtube.com","desktop":false},
            {"name":"WhatsApp","url":"https://whatsapp.com","desktop":true},
            {"name":"Telegram","url":"https://telegram.org","desktop":true},
            {"name":"TikTok","url":"https://tiktok.com","desktop":false},
            {"name":"Instagram","url":"https://instagram.com","desktop":false},
            {"name":"X","url":"https://x.com","desktop":false}
        ]"""
        if (!prefs.contains("social_apps_v4")) {
            prefs.edit().putString("social_apps_v4", defaultJson).apply()
        }

        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#141518"))
            setPadding(28, 24, 28, 28)
        }

        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 0, 4, 18)
        }
        topRow.addView(TextView(activity).apply {
            text = "Social Folder"
            setTextColor(Color.WHITE)
            textSize = 17f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        val appGrid = GridLayout(activity).apply { columnCount = 4 }

        fun renderAppDrawer() {
            appGrid.removeAllViews()
            val arr = org.json.JSONArray(prefs.getString("social_apps_v4", defaultJson))
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val name = obj.getString("name")
                val url = obj.getString("url")
                val isDesk = obj.optBoolean("desktop", false)

                val cell = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(8, 14, 8, 14)
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = 0
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    }
                    setOnClickListener {
                        dialog.dismiss()
                        onOpenSocialApp(name, url, isDesk)
                    }
                    setOnLongClickListener {
                        AlertDialog.Builder(activity).setTitle(name)
                            .setMessage(if (isBn) "এই অ্যাপটি মুছে ফেলবেন?" else "Remove this app?")
                            .setPositiveButton("Delete") { _, _ ->
                                arr.remove(i)
                                prefs.edit().putString("social_apps_v4", arr.toString()).apply()
                                renderAppDrawer()
                            }.setNegativeButton("Cancel", null).show()
                        true
                    }
                }

                val iconFrame = FrameLayout(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(124, 124)
                    background = makeMinimalCard("#20232A", 18f)
                    setPadding(22, 22, 22, 22)
                }
                val img = ImageView(activity).apply {
                    layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                activity.loadHighResFavicon(url, img)
                iconFrame.addView(img)
                cell.addView(iconFrame)

                cell.addView(TextView(activity).apply {
                    text = name
                    setTextColor(Color.parseColor("#E2E8F0"))
                    textSize = 11.5f
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setPadding(0, 8, 0, 0)
                })
                appGrid.addView(cell)
            }
        }

        val addBtn = TextView(activity).apply {
            text = if (isBn) "+ যোগ করুন" else "+ Add"
            setTextColor(Color.WHITE)
            textSize = 12f
            background = ContextCompat.getDrawable(activity, R.drawable.bg_glass_pill)?.mutate()?.apply {
                setTint(Color.parseColor("#2563EB"))
            }
            setPadding(24, 10, 24, 10)
            setOnClickListener {
                val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 20, 40, 10) }
                val etN = EditText(activity).apply { hint = "App Name (e.g. LinkedIn)" }
                val etU = EditText(activity).apply { hint = "URL (https://...)" }
                val cbD = CheckBox(activity).apply { text = "Open in Windows PC Mode" }
                box.addView(etN); box.addView(etU); box.addView(cbD)
                AlertDialog.Builder(activity).setTitle("Add Social App").setView(box).setPositiveButton("Save") { _, _ ->
                    val n = etN.text.toString().trim()
                    var u = etU.text.toString().trim()
                    if (n.isNotEmpty() && u.isNotEmpty()) {
                        if (!u.startsWith("http")) u = "https://$u"
                        val arr = org.json.JSONArray(prefs.getString("social_apps_v4", defaultJson))
                        arr.put(org.json.JSONObject().put("name", n).put("url", u).put("desktop", cbD.isChecked))
                        prefs.edit().putString("social_apps_v4", arr.toString()).apply()
                        renderAppDrawer()
                    }
                }.setNegativeButton("Cancel", null).show()
            }
        }

        topRow.addView(addBtn)
        root.addView(topRow)
        renderAppDrawer()
        root.addView(appGrid)

        dialog.setContentView(root)
        dialog.show()
    }
}
