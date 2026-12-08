package com.smart.webbrowser

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.WebResourceRequest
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
    var isDesktopMode = false
    var isIncognitoMode = false
    var currentSearchEngine = 0 // 0=Google, 1=DuckDuckGo, 2=Bing, 3=Brave
    var currentThemeIndex = 0 // 0=Midnight OLED, 1=Cyber Neon, 2=Emerald Glass, 3=Sunset Gold

    val searchEngines = listOf(
        Triple("Google", "G", "https://google.com"),
        Triple("DuckDuckGo", "D", "https://duckduckgo.com"),
        Triple("Bing", "B", "https://bing.com"),
        Triple("Brave", "Br", "https://brave.com")
    )

    val themes = listOf(
        Triple("🌌 Midnight OLED", "#070B14", "#3B82F6"),
        Triple("🔮 Cyber Neon", "#130722", "#A855F7"),
        Triple("🌲 Emerald Glass", "#041C15", "#10B981"),
        Triple("🌅 Sunset Gold", "#1F0F08", "#F59E0B")
    )

    private val adDomains = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adnxs.com",
        "taboola.com", "outbrain.com", "pubmatic.com", "rubiconproject.com", "criteo.com",
        "moatads.com", "scorecardresearch.com", "zedo.com", "adroll.com", "popads.net",
        "propellerads.com", "exoclick.com", "juicyads.com", "trafficjunky.com", "mgid.com"
    )

    private val dohClient: OkHttpClient by lazy {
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

    fun injectWebAppAndSmartScripts(webView: WebView?, isWebApp: Boolean, copiedText: String) {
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
                if ($isAdBlockEnabled) {
                    var style = document.getElementById('smart-adblock-css') || document.createElement('style');
                    style.id = 'smart-adblock-css';
                    style.innerHTML = '[id*="google_ads"], [class*="adsbygoogle"], [id*="ad-banner"], .ad-container, .sponsored-ad { display: none !important; }';
                    document.head && document.head.appendChild(style);
                }
                if ($isWebNightMode) {
                    document.documentElement.style.filter = 'invert(0.9) hue-rotate(180deg)';
                } else {
                    document.documentElement.style.filter = '';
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
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                } else if (el.isContentEditable) {
                    el.innerText = '$safe';
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    fun showSoulBrowserBottomMenu(
        activity: MainActivity,
        isBn: Boolean,
        activeWebView: WebView?,
        onNewTab: (Boolean) -> Unit,
        onShowHistory: () -> Unit,
        onPickWallpaper: () -> Unit,
        onThemeChanged: () -> Unit,
        onSwitchToNote: () -> Unit,
        onReload: () -> Unit,
        onExitApp: () -> Unit
    ) {
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(32, 28, 32, 28)
        }

        // টপ অ্যাকশন স্ট্রিপ (Reload, DoH Unblock, Wallpaper)
        val topStrip = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 20)
        }

        fun makeTopChip(label: String, active: Boolean, onClick: () -> Unit): TextView {
            return TextView(activity).apply {
                text = label
                setTextColor(if (active) Color.BLACK else Color.WHITE)
                textSize = 11.5f
                gravity = Gravity.CENTER
                background = ContextCompat.getDrawable(activity, R.drawable.bg_glass_pill)?.mutate()?.apply {
                    if (active) setTint(Color.parseColor("#38BDF8"))
                }
                setPadding(24, 14, 24, 14)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = 10
                }
                setOnClickListener {
                    dialog.dismiss()
                    onClick()
                }
            }
        }

        topStrip.addView(makeTopChip(if (isBn) "⚡ DoH: ${if (isDohEnabled) "ON" else "OFF"}" else "⚡ DoH: ${if (isDohEnabled) "ON" else "OFF"}", isDohEnabled) {
            isDohEnabled = !isDohEnabled
            onReload()
            Toast.makeText(activity, if (isDohEnabled) "1DM DoH Unblock ON" else "DoH OFF", Toast.LENGTH_SHORT).show()
        })

        topStrip.addView(makeTopChip(if (isBn) "🔍 ${searchEngines[currentSearchEngine].first}" else "🔍 ${searchEngines[currentSearchEngine].first}", false) {
            currentSearchEngine = (currentSearchEngine + 1) % searchEngines.size
            onThemeChanged()
            Toast.makeText(activity, "Search: ${searchEngines[currentSearchEngine].first}", Toast.LENGTH_SHORT).show()
        })

        topStrip.addView(makeTopChip(if (isBn) "🖼 ওয়ালপেপার" else "🖼 Wallpaper", false) {
            onPickWallpaper()
        })
        root.addView(topStrip)

        // Soul Browser-এর মতো গ্রিড আইকন মেনু
        val gridItems = listOf(
            Pair(if (isBn) "➕ নতুন ট্যাব" else "➕ New Tab") { onNewTab(false) },
            Pair(if (isBn) "📜 হিস্ট্রি" else "📜 History") { onShowHistory() },
            Pair(if (isBn) "🛡 AdBlock: ${if (isAdBlockEnabled) "ON" else "OFF"}" else "🛡 AdBlock: ${if (isAdBlockEnabled) "ON" else "OFF"}") {
                isAdBlockEnabled = !isAdBlockEnabled
                onReload()
            },
            Pair(if (isBn) "💻 ডেস্কটপ সাইট" else "💻 Desktop Site") {
                isDesktopMode = !isDesktopMode
                activeWebView?.settings?.userAgentString = if (isDesktopMode)
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                else null
                onReload()
            },
            Pair(if (isBn) "🔎 পেজে খুঁজুন" else "🔎 Find in Page") {
                val input = EditText(activity).apply { hint = if (isBn) "শব্দ লিখুন..." else "Find text..." }
                AlertDialog.Builder(activity)
                    .setTitle(if (isBn) "পেজে খুঁজুন" else "Find in Page")
                    .setView(input)
                    .setPositiveButton("Find") { _, _ ->
                        val q = input.text.toString()
                        if (q.isNotEmpty()) activeWebView?.findAllAsync(q)
                    }
                    .show()
            },
            Pair(if (isBn) "🖼 ছবি ব্লক: ${if (isBlockImages) "ON" else "OFF"}" else "🖼 No Image: ${if (isBlockImages) "ON" else "OFF"}") {
                isBlockImages = !isBlockImages
                activeWebView?.settings?.loadsImagesAutomatically = !isBlockImages
                onReload()
            },
            Pair(if (isBn) "📤 লিংক শেয়ার" else "📤 Share URL") {
                val u = activeWebView?.url ?: return@Pair
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, u)
                }
                activity.startActivity(Intent.createChooser(sendIntent, "Share URL"))
            },
            Pair(if (isBn) "🎨 প্রিমিয়াম থিম" else "🎨 Themes") {
                currentThemeIndex = (currentThemeIndex + 1) % themes.size
                onThemeChanged()
                Toast.makeText(activity, themes[currentThemeIndex].first, Toast.LENGTH_SHORT).show()
            },
            Pair(if (isBn) "📝 Smart Note" else "📝 Smart Note") { onSwitchToNote() }
        )

        val grid = GridLayout(activity).apply {
            columnCount = 3
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        gridItems.forEach { (label, action) ->
            val cell = TextView(activity).apply {
                text = label
                setTextColor(Color.parseColor("#F8FAFC"))
                textSize = 11.5f
                gravity = Gravity.CENTER
                background = ContextCompat.getDrawable(activity, R.drawable.bg_glass_card)
                setPadding(12, 24, 12, 24)
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = ViewGroup.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(8, 8, 8, 8)
                }
                setOnClickListener {
                    dialog.dismiss()
                    action()
                }
            }
            grid.addView(cell)
        }
        root.addView(grid)

        // একদম নিচের সারি: Private Tab, Day/Night Mode, এবং ডানপাশে Power / Exit বাটন
        val bottomRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 22, 0, 6)
        }

        bottomRow.addView(makeTopChip(if (isBn) "🕵️ প্রাইভেট" else "🕵️ Private", isIncognitoMode) {
            isIncognitoMode = !isIncognitoMode
            onNewTab(isIncognitoMode)
        })

        bottomRow.addView(makeTopChip(if (isBn) "🌙 নাইট মোড" else "🌙 Night Mode", isWebNightMode) {
            isWebNightMode = !isWebNightMode
            injectWebAppAndSmartScripts(activeWebView, false, "")
        })

        val exitBtn = TextView(activity).apply {
            text = "⏻ Exit"
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            background = ContextCompat.getDrawable(activity, R.drawable.bg_glass_pill)?.mutate()?.apply {
                setTint(Color.parseColor("#EF4444"))
            }
            setPadding(28, 14, 28, 14)
            setOnClickListener {
                dialog.dismiss()
                onExitApp()
            }
        }
        bottomRow.addView(exitBtn)
        root.addView(bottomRow)

        dialog.setContentView(root)
        dialog.show()
    }
}

