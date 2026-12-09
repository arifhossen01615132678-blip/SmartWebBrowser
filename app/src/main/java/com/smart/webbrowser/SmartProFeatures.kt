package com.smart.webbrowser

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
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
import java.net.URL
import kotlin.concurrent.thread

object SmartProFeatures {

    var isDohEnabled = true
    var isAdBlockEnabled = true
    var isBlockImages = false
    var isWebNightMode = false
    var isDesktopMode = false
    var isIncognitoMode = false
    var isDoNotTrack = true
    var isDisableWebRtc = true
    var isRestoreTabs = true
    var isClearOnExit = false
    var currentSearchEngine = 0
    var currentThemeIndex = 0
    var pageTextZoom = 100

    val searchEngines = listOf(
        Triple("Google", "G", "google.com"),
        Triple("DuckDuckGo", "D", "duckduckgo.com"),
        Triple("Bing", "B", "bing.com"),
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
            .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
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

    fun loadSiteLogoIntoView(siteUrl: String, imageView: ImageView) {
        val host = Uri.parse(siteUrl).host ?: return
        val iconUrl = "https://google.com"
        thread {
            try {
                val bmp = BitmapFactory.decodeStream(URL(iconUrl).openStream())
                if (bmp != null) imageView.post { imageView.setImageBitmap(bmp) }
            } catch (_: Exception) {}
        }
    }
    fun injectSmartWebScripts(webView: WebView?, isWebApp: Boolean, useDesktop: Boolean, copiedText: String) {
        if (webView == null) return
        val safeCopied = copiedText.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n")
        val js = """
            (function() {
                if ($isWebApp) {
                    try {
                        Object.defineProperty(navigator, 'standalone', { get: function() { return true; } });
                        window.matchMedia = (function(orig) {
                            return function(q) {
                                if (q && q.indexOf('display-mode: standalone') !== -1) {
                                    return { matches: true, media: q, onchange: null, addListener: function(){}, removeListener: function(){} };
                                }
                                return orig.apply(this, arguments);
                            };
                        })(window.matchMedia);
                    } catch(e) {}
                }
                if ($isDisableWebRtc) {
                    try { navigator.mediaDevices.getUserMedia = undefined; window.RTCPeerConnection = undefined; } catch(e) {}
                }
                var vp = document.querySelector('meta[name="viewport"]');
                if (!vp) {
                    vp = document.createElement('meta');
                    vp.name = 'viewport';
                    document.head && document.head.appendChild(vp);
                }
                if ($useDesktop) {
                    vp.setAttribute('content', 'width=1200, initial-scale=0.35, minimum-scale=0.15, maximum-scale=5.0, user-scalable=yes');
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
                            if (el.isContentEditable || el.tagName === 'TEXTAREA') {
                                el.style.fontSize = '16px';
                                setTimeout(function() { el.scrollIntoView({ behavior: 'smooth', block: 'center' }); }, 220);
                            }
                            if (window.SmartBridge && window.__smartCopiedText) {
                                window.SmartBridge.onInputFocused(window.__smartCopiedText);
                            }
                        }
                    }, true);
                    document.addEventListener('focusout', function(e) {
                        var el = e.target;
                        if (el && (el.isContentEditable || el.tagName === 'TEXTAREA')) {
                            el.style.fontSize = '';
                        }
                    }, true);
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
        onNewTab: (Boolean) -> Unit,
        onShowBookmarks: () -> Unit,
        onAddBookmark: () -> Unit,
        onShowHistory: () -> Unit,
        onShowDownloads: () -> Unit,
        onPickWallpaper: () -> Unit,
        onThemeOrLangChanged: () -> Unit,
        onSwitchMode: (Int) -> Unit,
        onReload: () -> Unit,
        onExitApp: () -> Unit
    ) {
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#141518"))
            setPadding(24, 24, 24, 20)
        }

        val pageIndicator = TextView(activity).apply {
            text = "•  ◦"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 10, 0, 6)
        }

        val gridContainer = FrameLayout(activity)
        var currentMenuPage = 0
        var downX = 0f

        data class MenuAction(val label: String, val active: Boolean, val glyph: String, val onClick: () -> Unit)

        fun renderMenuPage(page: Int) {
            currentMenuPage = page
            pageIndicator.text = if (page == 0) "•  ◦" else "◦  •"
            gridContainer.removeAllViews()

            val items = if (page == 0) {
                listOf(
                    MenuAction(if (isBn) "নাইট মোড" else "Night mode", isWebNightMode, "☾") {
                        isWebNightMode = !isWebNightMode
                        injectSmartWebScripts(activeWebView, false, isDesktopMode, "")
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
                    MenuAction(if (isBn) "বুকমার্ক যোগ" else "Add mark", false, "✦") { onAddBookmark() },
                    MenuAction(if (isBn) "ডেস্কটপ" else "Desktop", isDesktopMode, "▭") {
                        isDesktopMode = !isDesktopMode
                        activeWebView?.settings?.userAgentString = if (isDesktopMode)
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                        else null
                        onReload()
                    },
                    MenuAction(if (isBn) "টুলস" else "Tools", false, "⊞") {
                        showViaToolsDialog(activity, isBn, activeWebView, onReload)
                    },
                    MenuAction(if (isBn) "সেটিংস" else "Settings", false, "⚙") {
                        showViaFullSettings(activity, isBn, onPickWallpaper, onThemeOrLangChanged)
                    }
                )
            } else {
                listOf(
                    MenuAction("WebApps", false, "❖") { onSwitchMode(1) },
                    MenuAction("Smart Note", false, "✎") { onSwitchMode(2) },
                    MenuAction(if (isBn) "পেজে খুঁজুন" else "Find page", false, "⌕") {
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
                    setPadding(4, 18, 4, 18)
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
                    textSize = 21f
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

        // ডানে-বামে সোয়াইপ করলে মেনু পেজ পরিবর্তন হবে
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
        pageIndicator.setOnClickListener {
            renderMenuPage(if (currentMenuPage == 0) 1 else 0)
        }

        renderMenuPage(0)
        root.addView(gridContainer)
        root.addView(pageIndicator)


        // নিচের ডানপাশে পরিষ্কার Exit ও Close (⌄) বাটন
        val footer = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(12, 4, 12, 2)
        }
        footer.addView(TextView(activity).apply {
            text = "Exit"
            setTextColor(Color.parseColor("#F87171"))
            textSize = 13.5f
            setPadding(24, 10, 24, 10)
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

    fun showViaToolsDialog(activity: MainActivity, isBn: Boolean, activeWebView: WebView?, onReload: () -> Unit) {
        val opts = arrayOf(
            "${if (isBn) "Ad-Blocker (বিজ্ঞাপন ব্লক)" else "Ad-Blocker"}: ${if (isAdBlockEnabled) "ON" else "OFF"}",
            "${if (isBn) "1DM Fast Unblock (DoH)" else "1DM Fast Unblock (DoH)"}: ${if (isDohEnabled) "ON" else "OFF"}",
            if (isBn) "পেজের সোর্স কোড দেখুন" else "View Page Source"
        )
        AlertDialog.Builder(activity)
            .setTitle(if (isBn) "ব্রাউজার টুলস" else "Browser Tools")
            .setItems(opts) { _, w ->
                when (w) {
                    0 -> { isAdBlockEnabled = !isAdBlockEnabled; onReload() }
                    1 -> { isDohEnabled = !isDohEnabled; onReload() }
                    2 -> activeWebView?.evaluateJavascript("document.documentElement.outerHTML") { html ->
                        AlertDialog.Builder(activity).setTitle("Source").setMessage(html?.take(2500) ?: "").setPositiveButton("OK", null).show()
                    }
                }
            }.show()
    }
    fun showViaFullSettings(
        activity: MainActivity,
        isBn: Boolean,
        onPickWallpaper: () -> Unit,
        onThemeOrLangChanged: () -> Unit
    ) {
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0D0D0F"))
            setPadding(36, 32, 36, 36)
        }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 24)
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(TextView(activity).apply {
            text = "‹   ${if (isBn) "সেটিংস" else "Settings"}"
            setTextColor(Color.WHITE)
            textSize = 19f
        })
        root.addView(header)

        fun addCategoryTitle(label: String) {
            root.addView(TextView(activity).apply {
                text = label
                setTextColor(Color.parseColor("#60A5FA"))
                textSize = 12f
                setPadding(0, 18, 0, 8)
            })
        }

        fun addFlatItem(title: String, subtitle: String?, toggleState: Boolean? = null, onClick: () -> Unit) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 20, 0, 20)
                setOnClickListener { dialog.dismiss(); onClick() }
            }
            val textCol = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(activity).apply { text = title; setTextColor(Color.parseColor("#F1F5F9")); textSize = 15f })
            if (subtitle != null) {
                textCol.addView(TextView(activity).apply { text = subtitle; setTextColor(Color.parseColor("#64748B")); textSize = 12f; setPadding(0, 4, 0, 0) })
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

        addCategoryTitle(if (isBn) "General • সাধারণ" else "General")
        addFlatItem(if (isBn) "ভাষা (Language)" else "Language", if (isBn) "বাংলা" else "English") {
            activity.toggleGlobalLanguageFromSettings(); onThemeOrLangChanged()
        }
        addFlatItem(if (isBn) "সার্চ ইঞ্জিন" else "Search Engine", searchEngines[currentSearchEngine].first) {
            currentSearchEngine = (currentSearchEngine + 1) % searchEngines.size; onThemeOrLangChanged()
        }
        addFlatItem(if (isBn) "থিম পরিবর্তন" else "Theme", themes[currentThemeIndex].first) {
            currentThemeIndex = (currentThemeIndex + 1) % themes.size; onThemeOrLangChanged()
        }
        addFlatItem(if (isBn) "হোম ওয়ালপেপার" else "Wallpaper", if (isBn) "গ্যালারি থেকে ছবি বেছে নিন" else "Choose background image") {
            onPickWallpaper()
        }

        addCategoryTitle(if (isBn) "Privacy & System" else "Privacy & System")
        addFlatItem("Ad-Blocker", if (isBn) "অযাচিত বিজ্ঞাপন বন্ধ রাখুন" else "Block intrusive ads", isAdBlockEnabled) {
            isAdBlockEnabled = !isAdBlockEnabled
        }
        addFlatItem("1DM Fast Unblock (DoH)", if (isBn) "ব্লক সাইট দ্রুত খুলুন" else "Encrypted DNS over HTTPS", isDohEnabled) {
            isDohEnabled = !isDohEnabled
        }
        addFlatItem("Do Not Track", if (isBn) "ট্র্যাকিং প্রতিরোধ করুন" else "Send DNT header", isDoNotTrack) {
            isDoNotTrack = !isDoNotTrack
        }
        addFlatItem(if (isBn) "ডিফল্ট ব্রাউজার সেট করুন" else "Set as Default Browser", null) {
            try { activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) } catch (_: Exception) {}
        }

        val scroll = ScrollView(activity).apply { addView(root) }
        dialog.setContentView(scroll)
        dialog.show()
    }
        fun showSocialMediaManagerDialog(
        activity: MainActivity,
        isBn: Boolean,
        onOpenSocialApp: (String, String, Boolean) -> Unit
    ) {
                val defaultJson = """[
            {"name":"Facebook","url":"https://facebook.com","desktop":true},
            {"name":"Messenger","url":"https://messenger.com","desktop":true},
            {"name":"YouTube","url":"https://youtube.com","desktop":false},
            {"name":"WhatsApp","url":"https://whatsapp.com","desktop":true},
            {"name":"Telegram","url":"https://telegram.org","desktop":true},
            {"name":"TikTok","url":"https://tiktok.com","desktop":false},
            {"name":"Instagram","url":"https://instagram.com","desktop":false},
            {"name":"X","url":"https://x.com","desktop":false}
        ]"""
        if (!prefs.contains("social_apps_v3")) {
            prefs.edit().putString("social_apps_v3", defaultJson).apply()
        }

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
            text = "Social Media"
            setTextColor(Color.WHITE)
            textSize = 17f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        val appGrid = GridLayout(activity).apply { columnCount = 4 }

        fun renderAppDrawer() {
            appGrid.removeAllViews()
            val arr = org.json.JSONArray(prefs.getString("social_apps_v3, defaultJson))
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
                                prefs.edit().putString("social_apps_v2", arr.toString()).apply()
                                renderAppDrawer()
                            }.setNegativeButton("Cancel", null).show()
                        true
                    }
                

                val iconFrame = FrameLayout(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(124, 124)
                    background = makeMinimalCard("#20232A", 18f)
                    setPadding(22, 22, 22, 22)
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
            text = "Social Media"
            setTextColor(Color.WHITE)
            textSize = 17f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        val appGrid = GridLayout(activity).apply { columnCount = 4 }

        fun renderAppDrawer() {
            appGrid.removeAllViews()
            val arr = org.json.JSONArray(prefs.getString("social_apps_v3", defaultJson))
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
                                prefs.edit().putString("social_apps_v3", arr.toString()).apply()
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
                val cbD = CheckBox(activity).apply { text = "Open in Desktop Mode" }
                box.addView(etN); box.addView(etU); box.addView(cbD)
                AlertDialog.Builder(activity).setTitle("Add Social App").setView(box).setPositiveButton("Save") { _, _ ->
                    val n = etN.text.toString().trim()
                    var u = etU.text.toString().trim()
                    if (n.isNotEmpty() && u.isNotEmpty()) {
                        if (!u.startsWith("http")) u = "https://$u"
                        val arr = org.json.JSONArray(prefs.getString("social_apps_v3", defaultJson))
                        arr.put(org.json.JSONObject().put("name", n).put("url", u).put("desktop", cbD.isChecked))
                        prefs.edit().putString("social_apps_v3", arr.toString()).apply()
                        renderAppDrawer()
                    }
                }.setNegativeButton("Cancel", null).show()
            }
        }

        topRow.addView(addBtn)
        root.addView(topRow)
        root.addView(TextView(activity).apply {
            text = if (isBn) "টিপস: যেকোনো আইকন চেপে ধরলে Delete অপশন আসবে" else "Tip: Long-press any icon to delete"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 11f
            setPadding(4, 0, 0, 10)
        })
        renderAppDrawer()
        root.addView(appGrid)

        dialog.setContentView(root)
        dialog.show()
    }
}
