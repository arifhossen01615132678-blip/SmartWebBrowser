package com.smart.webbrowser

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.*
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.InetAddress

object SmartProFeatures {

    const val WINDOWS_11_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0"

    var isAdBlockEnabled = true
    var isDoHEnabled = true
    var isDesktopMode = false
    var isNightMode = false
    var isJavaScriptEnabled = true
    var isCookiesEnabled = true
    var isAppLockEnabled = false
    var isUseGoogleAsBrowserHome = false
    var isPopupBlockEnabled = true
    var webTextZoom = 100
    var currentSearchEngine = 0
    var currentThemeIndex = 0
    var activeProxyHost = ""
    var activeProxyPort = ""

    val searchEngines = listOf(
        Triple("Google", "G", "https://google.com"),
        Triple("DuckDuckGo", "D", "https://duckduckgo.com"),
        Triple("Bing", "B", "https://bing.com"),
        Triple("Brave Search", "Br", "https://brave.com"),
        Triple("Yahoo", "Y", "https://yahoo.com")
    )

    val themes = listOf(
        Triple("Obsidian Dark", "#121316", "#3B82F6"),
        Triple("AMOLED Pure Black", "#000000", "#10B981"),
        Triple("Midnight Slate", "#0F172A", "#38BDF8")
    )

    private val adDomains = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adnxs.com", "taboola.com", "outbrain.com", "popads.net", "propellerads.com",
        "adsterra.com", "exoclick.com", "juicyads.com", "mgid.com", "https://unity3d.com"
    )

    private val dohClient: OkHttpClient by lazy {
        val bootstrap = OkHttpClient.Builder().build()
        val dns = DnsOverHttps.Builder().client(bootstrap)
            .url("https://cloudflare-dns.com".toHttpUrl())
            .bootstrapDnsHosts(InetAddress.getByName("1.1.1.1"), InetAddress.getByName("1.0.0.1"))
            .build()
        bootstrap.newBuilder().dns(dns).build()
    }

    fun shouldBlockAd(host: String?): Boolean {
        if (!isAdBlockEnabled || host.isNullOrEmpty()) return false
        val h = host.lowercase()
        return adDomains.any { h == it || h.endsWith(".$it") }
    }

    fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    fun resolveWithDoH(url: String): WebResourceResponse? {
        if (!isDoHEnabled || !url.startsWith("https://")) return null
        return try {
            val req = Request.Builder().url(url).header("User-Agent", WINDOWS_11_UA).build()
            val res = dohClient.newCall(req).execute()
            val mime = res.header("Content-Type")?.substringBefore(";") ?: "text/html"
            val body = res.body?.byteStream() ?: return null
            WebResourceResponse(mime, "utf-8", body)
        } catch (_: Exception) { null }
    }

    fun applyCustomProxy(context: Context, host: String, port: String, isBn: Boolean) {
        activeProxyHost = host.trim(); activeProxyPort = port.trim()
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            Toast.makeText(context, if (isBn) "Proxy সাপোর্ট নেই" else "Proxy not supported", Toast.LENGTH_SHORT).show()
            return
        }
        val executor = ContextCompat.getMainExecutor(context)
        if (activeProxyHost.isEmpty() || activeProxyPort.isEmpty()) {
            ProxyController.getInstance().clearProxyOverride(executor) {}
            Toast.makeText(context, if (isBn) "Proxy বন্ধ করা হয়েছে" else "Proxy Cleared", Toast.LENGTH_SHORT).show()
        } else {
            val config = ProxyConfig.Builder().addProxyRule("$activeProxyHost:$activeProxyPort").build()
            ProxyController.getInstance().setProxyOverride(config, executor) {}
            Toast.makeText(context, if (isBn) "Proxy চালু: $activeProxyHost" else "Proxy Active: $activeProxyHost", Toast.LENGTH_SHORT).show()
        }
    }

    fun applyNativeDarkMode(webView: WebView?, enable: Boolean) {
        val wv = webView ?: return
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, enable)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            wv.settings.forceDark = if (enable) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
        }
    }

    fun injectSmartWebScripts(webView: WebView?, isWebApp: Boolean, isDesktop: Boolean, lastCopied: String) {
        val wv = webView ?: return
        val viewport = if (isDesktop) {
            "var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}m.content='width=1280';"
        } else ""
        val safeClip = lastCopied.replace("'", "\\'").replace("\n", " ")
        val smartPasteJs = if (isWebApp) {
            "document.addEventListener('focusin',function(e){var t=e.target;if(t&&(t.tagName==='INPUT'||t.tagName==='TEXTAREA'||t.isContentEditable)){if(window.SmartBridge)SmartBridge.onInputFocused('$safeClip');}});"
        } else ""
        val adHide = if (isAdBlockEnabled) {
            "document.querySelectorAll('ins.adsbygoogle,[id^=\"div-gpt-ad\"],.ad-banner,.adsbox,.pop-under').forEach(function(e){e.remove();});"
        } else ""

        wv.evaluateJavascript("(function(){try{$viewport $smartPasteJs $adHide}catch(e){}})();", null)
        applyNativeDarkMode(wv, isNightMode)
    }

    fun pasteIntoFocusedWebInput(webView: WebView?, text: String) {
        val escaped = text.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n")
        val js = "(function(){var el=document.activeElement;if(!el)return;if(el.tagName==='INPUT'||el.tagName==='TEXTAREA'){el.value='$escaped';el.dispatchEvent(new Event('input',{bubbles:true}));}else if(el.isContentEditable){el.innerText='$escaped';}})();"
        webView?.evaluateJavascript(js, null)
    }

    fun scanScreenTextWithOCR(activity: MainActivity, targetView: View, isBn: Boolean) {
        if (targetView.width <= 0 || targetView.height <= 0) return
        val bmp = Bitmap.createBitmap(targetView.width, targetView.height, Bitmap.Config.ARGB_8888)
        targetView.draw(Canvas(bmp))
        val image = InputImage.fromBitmap(bmp, 0)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        Toast.makeText(activity, if (isBn) "স্ক্রিন থেকে লেখা স্ক্যান হচ্ছে..." else "Scanning text...", Toast.LENGTH_SHORT).show()

        recognizer.process(image).addOnSuccessListener { visionText ->
            val result = visionText.text.trim()
            if (result.isEmpty()) Toast.makeText(activity, if (isBn) "কোনো লেখা পাওয়া যায়নি" else "No text found", Toast.LENGTH_SHORT).show()
            else {
                AlertDialog.Builder(activity)
                    .setTitle(if (isBn) "স্ক্যান করা লেখা (OCR)" else "Scanned Text (OCR)")
                    .setMessage(result)
                    .setPositiveButton(if (isBn) "কপি করুন" else "Copy") { _, _ ->
                        (activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("OCR", result))
                    }
                    .setNegativeButton(if (isBn) "বন্ধ" else "Close", null)
                    .show()
            }
        }
    }

    fun saveWebPageAsPdf(activity: MainActivity, webView: WebView?) {
        val wv = webView ?: return
        val pm = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val jobName = "SmartWeb_${System.currentTimeMillis()}"
        pm.print(jobName, wv.createPrintDocumentAdapter(jobName), PrintAttributes.Builder().build())
    }

    fun authenticateAppLock(activity: MainActivity, isBn: Boolean, onSuccess: () -> Unit) {
        val bm = BiometricManager.from(activity)
        val canAuth = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) { onSuccess(); return }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(if (isBn) "Smart Browser লক করা আছে" else "Smart Browser Locked")
            .setSubtitle(if (isBn) "আনলক করতে ফিঙ্গারপ্রিন্ট বা পিন দিন" else "Verify fingerprint or PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(info)
    }

    fun makeMinimalCard(bgHex: String, radiusDp: Float = 16f): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * 2.5f
            setColor(Color.parseColor(bgHex))
        }
    }

    fun showSocialMediaManagerDialog(
        activity: MainActivity,
        isBn: Boolean,
        onOpenApp: (name: String, url: String, isDesktop: Boolean, isClone: Boolean) -> Unit
    ) {
        val prefs = activity.getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE)
        val defaultJson = """[
            {"name":"WhatsApp","url":"https://whatsapp.com","desk":true},
            {"name":"Telegram","url":"https://telegram.org","desk":false},
            {"name":"Messenger","url":"https://messenger.com","desk":false},
            {"name":"Facebook","url":"https://facebook.com","desk":false},
            {"name":"YouTube","url":"https://youtube.com","desk":false},
            {"name":"Instagram","url":"https://instagram.com","desk":false},
            {"name":"TikTok","url":"https://tiktok.com","desk":false},
            {"name":"X / Twitter","url":"https://x.com","desk":false}
        ]"""
        val arr = JSONArray(prefs.getString("social_folder_apps_v3", defaultJson))

        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#14161B"))
            setPadding(28, 26, 28, 30)
        }

        val header = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(activity).apply {
            text = if (isBn) "সোশ্যাল মিডিয়া ফোল্ডার" else "Social Media Folder"
            setTextColor(Color.WHITE); textSize = 16.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(activity).apply {
            text = if (isBn) "+ যোগ করুন" else "+ Add App"
            setTextColor(Color.parseColor("#38BDF8")); textSize = 13.5f; setPadding(14, 8, 8, 8)
            setOnClickListener {
                dialog.dismiss()
                showAddSocialAppDialog(activity, isBn, arr, prefs) {
                    showSocialMediaManagerDialog(activity, isBn, onOpenApp)
                }
            }
        })
        root.addView(header)

        val grid = GridLayout(activity).apply { columnCount = 4; setPadding(0, 18, 0, 8) }

        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.getString("name"); val url = obj.getString("url"); val desk = obj.optBoolean("desk", false)

            val cell = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(8, 12, 8, 12)
                layoutParams = GridLayout.LayoutParams().apply { width = 0; height = ViewGroup.LayoutParams.WRAP_CONTENT; columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f) }
                setOnClickListener { dialog.dismiss(); onOpenApp(name, url, desk, false) }
                setOnLongClickListener {
                    dialog.dismiss()
                    val opts = listOf(
                        if (isBn) "2nd Account (Clone খুলুন)" else "Open 2nd Account (Clone)",
                        if (isBn) "Desktop মোডে খুলুন" else "Open in Desktop Mode",
                        if (isBn) "ফোল্ডার থেকে সরান" else "Remove from Folder"
                    )
                    showDarkOptionSheet(activity, name, opts, -1) { choice ->
                        when (choice) {
                            0 -> onOpenApp("$name (2)", url, desk, true)
                            1 -> onOpenApp(name, url, true, false)
                            2 -> { arr.remove(i); prefs.edit().putString("social_folder_apps_v3", arr.toString()).apply() }
                        }
                    }
                    true
                }
            }
            val iconFrame = FrameLayout(activity).apply { layoutParams = LinearLayout.LayoutParams(118, 118); background = makeMinimalCard("#20242D", 18f); setPadding(18, 18, 18, 18) }
            val img = ImageView(activity).apply { layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
            activity.loadHighResFavicon(url, img); iconFrame.addView(img); cell.addView(iconFrame)
            cell.addView(TextView(activity).apply { text = name; setTextColor(Color.WHITE); textSize = 11.5f; gravity = Gravity.CENTER; maxLines = 1; setPadding(0, 6, 0, 0) })
            grid.addView(cell)
        }
        root.addView(grid); dialog.setContentView(root); dialog.show()
    }

    private fun showAddSocialAppDialog(activity: MainActivity, isBn: Boolean, arr: JSONArray, prefs: android.content.SharedPreferences, onSaved: () -> Unit) {
        val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 24, 44, 12) }
        val etName = EditText(activity).apply { hint = if (isBn) "অ্যাপের নাম" else "App Name" }
        val etUrl = EditText(activity).apply { hint = "https://..." }
        box.addView(etName); box.addView(etUrl)
        AlertDialog.Builder(activity).setTitle(if (isBn) "নতুন সোশ্যাল অ্যাপ" else "Add Social App").setView(box)
            .setPositiveButton(if (isBn) "সেভ" else "Save") { _, _ ->
                val n = etName.text.toString().trim(); var u = etUrl.text.toString().trim()
                if (n.isNotEmpty() && u.isNotEmpty()) {
                    if (!u.startsWith("http")) u = "https://$u"
                    arr.put(JSONObject().put("name", n).put("url", u).put("desk", false))
                    prefs.edit().putString("social_folder_apps_v3", arr.toString()).apply(); onSaved()
                }
            }.setNegativeButton(if (isBn) "বাতিল" else "Cancel", null).show()
    }

    fun showDarkOptionSheet(
        activity: MainActivity,
        title: String,
        items: List<String>,
        selectedIdx: Int,
        onSelect: (Int) -> Unit
    ) {
        val dialog = BottomSheetDialog(activity)
        val scroll = ScrollView(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#13151B"))
            setPadding(28, 26, 28, 30)
        }
        root.addView(TextView(activity).apply {
            text = title; setTextColor(Color.WHITE); textSize = 17f; setPadding(4, 0, 0, 18)
        })
        items.forEachIndexed { idx, label ->
            val isSel = idx == selectedIdx
            val row = TextView(activity).apply {
                text = if (isSel) "✓   $label" else label
                setTextColor(if (isSel) Color.parseColor("#38BDF8") else Color.parseColor("#F1F5F9"))
                textSize = 14.5f
                background = makeMinimalCard(if (isSel) "#1E293B" else "#1B1E26", 13f)
                setPadding(26, 24, 26, 24)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                setOnClickListener { dialog.dismiss(); onSelect(idx) }
            }
            root.addView(row)
        }
        scroll.addView(root); dialog.setContentView(scroll); dialog.show()
    }

    fun showMultiLanguageTranslator(activity: MainActivity, isBn: Boolean, webView: WebView?) {
        val cur = webView?.url ?: return
        if (!cur.startsWith("http")) return
        val langs = listOf(
            Pair("বাংলা (Bangla)", "bn"),
            Pair("English (ইংরেজি)", "en"),
            Pair("हिन्दी (Hindi)", "hi"),
            Pair("العربية (Arabic)", "ar"),
            Pair("اردو (Urdu)", "ur"),
            Pair("Español (Spanish)", "es")
        )
        showDarkOptionSheet(activity, if (isBn) "কোন ভাষায় অনুবাদ করবেন?" else "Translate Page To", langs.map { it.first }, -1) { w ->
            val code = langs[w].second
            val encoded = Uri.encode(cur)
            webView.loadUrl("https://google.com")
        }
    }

    fun showViaMinimalMenu(
        activity: MainActivity,
        isBn: Boolean,
        activeWebView: WebView?,
        dimOverlay: View,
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
        val menuItems = listOf(
            if (isBn) "+ নতুন ট্যাব (New Tab)" else "+ New Tab",
            if (isBn) "🕵 প্রাইভেট ট্যাব (Incognito)" else "🕵 Incognito Tab",
            if (isBn) "★ বুকমার্ক যোগ করুন" else "★ Add Bookmark",
            if (isBn) "▤ বুকমার্ক তালিকা" else "▤ Bookmarks",
            if (isBn) "⏱ হিস্ট্রি (History)" else "⏱ History",
            if (isBn) "⬇ স্মার্ট ডাউনলোড ম্যানেজার" else "⬇ Smart Downloads (IDM)",
            if (isBn) "🌐 অনুবাদ করুন (Multi-Language)" else "🌐 Translate Page",
            if (isBn) "🔍 স্ক্রিন থেকে লেখা কপি (OCR)" else "🔍 Scan Screen Text (OCR)",
            if (isBn) "📄 পেজটি PDF হিসেবে সেভ করুন" else "📄 Save Page as PDF",
            if (isBn) "🛡 Proxy & VPN IP চেঞ্জার" else "🛡 Proxy & IP Changer",
            if (isBn) "⚙ পূর্ণাঙ্গ ব্রাউজার সেটিংস" else "⚙ Full Browser Settings",
            if (isBn) "✕ অ্যাপ থেকে বের হন" else "✕ Exit App"
        )

        showDarkOptionSheet(activity, if (isBn) "স্মার্ট ব্রাউজার মেনু" else "Smart Browser Menu", menuItems, -1) { w ->
            when (w) {
                0 -> onNewTab(false)
                1 -> onNewTab(true)
                2 -> onAddBookmark()
                3 -> onShowBookmarks()
                4 -> onShowHistory()
                5 -> onShowDownloads()
                6 -> showMultiLanguageTranslator(activity, isBn, activeWebView)
                7 -> activeWebView?.let { scanScreenTextWithOCR(activity, it, isBn) }
                8 -> saveWebPageAsPdf(activity, activeWebView)
                9 -> showProxyConfigDialog(activity, isBn)
                10 -> showFullViaStyleSettings(activity, isBn, activeWebView, onPickWallpaper, onThemeOrLangChanged)
                11 -> onExitApp()
            }
        }
    }

    private fun showProxyConfigDialog(activity: MainActivity, isBn: Boolean) {
        val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 24, 44, 12) }
        val etHost = EditText(activity).apply { hint = if (isBn) "Proxy IP (যেমন: 104.21.45.12)" else "Proxy Host / IP"; setText(activeProxyHost) }
        val etPort = EditText(activity).apply { hint = if (isBn) "Port (যেমন: 8080)" else "Port (e.g. 8080)"; setText(activeProxyPort) }
        box.addView(etHost); box.addView(etPort)
        AlertDialog.Builder(activity).setTitle(if (isBn) "Proxy & IP চেঞ্জার" else "Proxy & IP Changer").setView(box)
            .setPositiveButton(if (isBn) "চালু করুন" else "Connect") { _, _ -> applyCustomProxy(activity, etHost.text.toString(), etPort.text.toString(), isBn) }
            .setNeutralButton(if (isBn) "বন্ধ করুন" else "Disconnect") { _, _ -> applyCustomProxy(activity, "", "", isBn) }
            .setNegativeButton(if (isBn) "বাতিল" else "Cancel", null).show()
    }

    fun showFullViaStyleSettings(
        activity: MainActivity,
        isBn: Boolean,
        activeWebView: WebView?,
        onPickWallpaper: () -> Unit,
        onChanged: () -> Unit
    ) {
        val dialog = BottomSheetDialog(activity)
        val scroll = ScrollView(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111318"))
            setPadding(28, 28, 28, 34)
        }

        root.addView(TextView(activity).apply {
            text = if (isBn) "ব্রাউজার ও সিস্টেম সেটিংস" else "Browser & System Settings"
            setTextColor(Color.WHITE); textSize = 18.5f; setPadding(4, 0, 0, 18)
        })

        fun addCategory(title: String) {
            root.addView(TextView(activity).apply {
                text = title.uppercase()
                setTextColor(Color.parseColor("#38BDF8")); textSize = 11.5f; setPadding(6, 18, 0, 8)
            })
        }

        fun addSettingRow(title: String, subtitle: String, onClick: () -> Unit) {
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = makeMinimalCard("#191D26", 14f)
                setPadding(24, 20, 24, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                setOnClickListener { dialog.dismiss(); onClick() }
            }
            card.addView(TextView(activity).apply { text = title; setTextColor(Color.WHITE); textSize = 15f })
            card.addView(TextView(activity).apply { text = subtitle; setTextColor(Color.parseColor("#94A3B8")); textSize = 12.5f; setPadding(0, 4, 0, 0) })
            root.addView(card)
        }

        fun popupBool(title: String, current: Boolean, onSave: (Boolean) -> Unit) {
            val opts = listOf(if (isBn) "চালু (ON)" else "Enabled (ON)", if (isBn) "বন্ধ (OFF)" else "Disabled (OFF)")
            showDarkOptionSheet(activity, title, opts, if (current) 0 else 1) { w ->
                onSave(w == 0)
                showFullViaStyleSettings(activity, isBn, activeWebView, onPickWallpaper, onChanged)
            }
        }

        addCategory(if (isBn) "সাধারণ (General)" else "General")
        addSettingRow(
            if (isBn) "ডিফল্ট সার্চ ইঞ্জিন" else "Default Search Engine",
            searchEngines[currentSearchEngine].first
        ) {
            showDarkOptionSheet(activity, if (isBn) "সার্চ ইঞ্জিন বেছে নিন" else "Select Search Engine", searchEngines.map { it.first }, currentSearchEngine) { w ->
                currentSearchEngine = w; onChanged()
                showFullViaStyleSettings(activity, isBn, activeWebView, onPickWallpaper, onChanged)
            }
        }
        addSettingRow(
            if (isBn) "ব্রাউজার হোম বাটন আচরণ" else "Browser Home Button Action",
            if (isUseGoogleAsBrowserHome) (if (isBn) "সরাসরি Google.com খুলবে" else "Loads Google.com") else (if (isBn) "কাস্টম কুইক হোম দেখাবে" else "Loads Custom Quick Home")
        ) {
            val opts = listOf(if (isBn) "কাস্টম কুইক হোম" else "Custom Quick Home", if (isBn) "সরাসরি Google.com" else "Load Google.com")
            showDarkOptionSheet(activity, if (isBn) "হোম বাটন সেটিং" else "Home Button", opts, if (isUseGoogleAsBrowserHome) 1 else 0) { w ->
                isUseGoogleAsBrowserHome = (w == 1); activity.saveHomeModeState(isUseGoogleAsBrowserHome)
                showFullViaStyleSettings(activity, isBn, activeWebView, onPickWallpaper, onChanged)
            }
        }
        addSettingRow(
            if (isBn) "অ্যাপের ভাষা (Language)" else "App Language",
            if (isBn) "বাংলা (Bangla)" else "English"
        ) {
            showDarkOptionSheet(activity, if (isBn) "ভাষা নির্বাচন করুন" else "Select Language", listOf("বাংলা (Bangla)", "English"), if (isBn) 0 else 1) { w ->
                if ((w == 0) != isBn) activity.toggleGlobalLanguageFromSettings()
            }
        }

        addCategory(if (isBn) "ডিজাইন ও ডিসপ্লে (Appearance)" else "Appearance & Display")
        addSettingRow(
            if (isBn) "নেটিভ ডার্ক মোড (Force Dark Web)" else "Native Web Dark Mode",
            if (isNightMode) "ON" else "OFF"
        ) { popupBool("Native Dark Mode", isNightMode) { isNightMode = it; applyNativeDarkMode(activeWebView, it) } }

        addSettingRow(
            if (isBn) "ওয়েবপেজ টেক্সট সাইজ (Font Zoom)" else "Webpage Text Zoom",
            "$webTextZoom%"
        ) {
            val zooms = listOf(85, 100, 115, 130, 150)
            showDarkOptionSheet(activity, "Text Zoom", zooms.map { "$it%" }, zooms.indexOf(webTextZoom)) { w ->
                webTextZoom = zooms[w]; activeWebView?.settings?.textZoom = webTextZoom
                showFullViaStyleSettings(activity, isBn, activeWebView, onPickWallpaper, onChanged)
            }
        }
        addSettingRow(
            if (isBn) "অ্যাপ থিম কালার" else "App Theme Color",
            themes[currentThemeIndex].first
        ) {
            showDarkOptionSheet(activity, "Select Theme", themes.map { it.first }, currentThemeIndex) { w ->
                currentThemeIndex = w; onChanged()
                showFullViaStyleSettings(activity, isBn, activeWebView, onPickWallpaper, onChanged)
            }
        }
        addSettingRow(if (isBn) "হোম স্ক্রিন ওয়ালপেপার" else "Home Wallpaper", if (isBn) "গ্যালারি থেকে ছবি বেছে নিন" else "Pick from gallery") { onPickWallpaper() }

        addCategory(if (isBn) "প্রাইভেসি ও অ্যাডভান্সড (Privacy & Advanced)" else "Privacy & Advanced")
        addSettingRow("AdBlocker & Tracker Shield", if (isAdBlockEnabled) "ON" else "OFF") { popupBool("AdBlocker", isAdBlockEnabled) { isAdBlockEnabled = it } }
        addSettingRow("Pop-up & Redirect Blocker", if (isPopupBlockEnabled) "ON" else "OFF") { popupBool("Pop-up Blocker", isPopupBlockEnabled) { isPopupBlockEnabled = it } }
        addSettingRow("DoH Encrypted DNS (1.1.1.1)", if (isDoHEnabled) "ON" else "OFF") { popupBool("DoH DNS Unblock", isDoHEnabled) { isDoHEnabled = it } }
        addSettingRow("Fingerprint / PIN App Lock", if (isAppLockEnabled) "ON" else "OFF") {
            popupBool("App Lock", isAppLockEnabled) { isAppLockEnabled = it; activity.saveAppLockState(it) }
        }
        addSettingRow("JavaScript Engine", if (isJavaScriptEnabled) "ON" else "OFF") {
            popupBool("JavaScript", isJavaScriptEnabled) { isJavaScriptEnabled = it; activeWebView?.settings?.javaScriptEnabled = it }
        }

        scroll.addView(root); dialog.setContentView(scroll); dialog.show()
    }
}
