package com.smart.webbrowser

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

object SmartProFeatures {
    private const val PREF = "smartweb_pro_prefs"
    const val WINDOWS_11_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0"

    data class ThemePalette(
        val key: String,
        val name: String,
        val bgTop: Int,
        val bgBottom: Int,
        val surface: Int,
        val card: Int,
        val accent: Int,
        val accentEnd: Int,
        val accentText: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val border: Int
    )

    val palettes = listOf(
        ThemePalette(
            key = "base",
            name = "Obsidian Pearl",
            bgTop = Color.parseColor("#FF1B2230"),
            bgBottom = Color.parseColor("#FF0B0E15"),
            surface = Color.parseColor("#F20E1015"),
            card = Color.parseColor("#18FFFFFF"),
            accent = Color.parseColor("#FFF3EBDA"),
            accentEnd = Color.parseColor("#FFD8CBB2"),
            accentText = Color.parseColor("#FF141519"),
            textPrimary = Color.parseColor("#FFF3F2EE"),
            textSecondary = Color.parseColor("#FFAAB3C2"),
            border = Color.parseColor("#2EFFFFFF")
        ),
        ThemePalette(
            key = "neon",
            name = "Cyber Neon",
            bgTop = Color.parseColor("#FF0D2538"),
            bgBottom = Color.parseColor("#FF060A12"),
            surface = Color.parseColor("#F208101C"),
            card = Color.parseColor("#1838F9D7"),
            accent = Color.parseColor("#FF38F9D7"),
            accentEnd = Color.parseColor("#FF38BDF8"),
            accentText = Color.parseColor("#FF061018"),
            textPrimary = Color.parseColor("#FFF0FDF9"),
            textSecondary = Color.parseColor("#FF94B8C8"),
            border = Color.parseColor("#4438F9D7")
        ),
        ThemePalette(
            key = "classic",
            name = "Classic Gold",
            bgTop = Color.parseColor("#FF2A231B"),
            bgBottom = Color.parseColor("#FF14110E"),
            surface = Color.parseColor("#F217130F"),
            card = Color.parseColor("#18E6C786"),
            accent = Color.parseColor("#FFE6C786"),
            accentEnd = Color.parseColor("#FFC99F4F"),
            accentText = Color.parseColor("#FF18120B"),
            textPrimary = Color.parseColor("#FFF7F2E8"),
            textSecondary = Color.parseColor("#FFC4B8A3"),
            border = Color.parseColor("#40E6C786")
        ),
        ThemePalette(
            key = "modern",
            name = "Modern Aurora",
            bgTop = Color.parseColor("#FF211C3D"),
            bgBottom = Color.parseColor("#FF0D101D"),
            surface = Color.parseColor("#F2121024"),
            card = Color.parseColor("#1AA5B4FC"),
            accent = Color.parseColor("#FFA5B4FC"),
            accentEnd = Color.parseColor("#FF818CF8"),
            accentText = Color.parseColor("#FF0F1021"),
            textPrimary = Color.parseColor("#FFF3F4FF"),
            textSecondary = Color.parseColor("#FFABAEC9"),
            border = Color.parseColor("#40A5B4FC")
        )
    )

    val themes = palettes.map { Triple(it.name, String.format("#%06X", 0xFFFFFF and it.bgBottom), String.format("#%06X", 0xFFFFFF and it.accent)) }

    val searchEngines = listOf(
        Triple("Google", "G", "https://www.google.com/search?q="),
        Triple("DuckDuckGo", "D", "https://duckduckgo.com/?q="),
        Triple("Bing", "B", "https://www.bing.com/search?q="),
        Triple("Brave", "Br", "https://search.brave.com/search?q="),
        Triple("Yahoo", "Y", "https://search.yahoo.com/search?p=")
    )

    val dohProviders = listOf(
        "Off (System DNS)" to "",
        "Cloudflare 1.1.1.1" to "https://cloudflare-dns.com/dns-query",
        "AdGuard AdBlock DNS" to "https://dns.adguard-dns.com/dns-query",
        "Google Public DoH" to "https://dns.google/dns-query"
    )

    var isAdBlockEnabled = true
    var isDesktopMode = false
    var isNightMode = false
    var isJsEnabled = true
    var isBlockPopups = false
    var textZoom = 100
    var isClearOnExit = false
    var browserBarBottom = true
    var currentThemeIndex = 0
    var currentSearchEngine = 0
    var dohMode = 0
    var proxyHost = ""
    var proxyPort = 0

    @Volatile private var initialized = false
    @Volatile private var cachedDohClient: OkHttpClient? = null
    @Volatile private var cachedClientSig = ""

    private val adDomains = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
        "googletagmanager.com", "adnxs.com", "taboola.com", "outbrain.com", "popads.net",
        "adsterra.com", "propellerads.com", "adcolony.com", "applovin.com", "unityads.unity3d.com",
        "pubmatic.com", "rubiconproject.com", "openx.net", "criteo.com", "criteo.net",
        "moatads.com", "scorecardresearch.com", "quantserve.com", "chartbeat.com", "hotjar.com",
        "mixpanel.com", "ads.yahoo.com", "advertising.com", "revcontent.com", "mgid.com",
        "amazon-adsystem.com", "exoclick.com", "juicyads.com", "trafficjunky.net", "zedo.com"
    )

    fun init(context: Context) {
        if (initialized) return
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        isAdBlockEnabled = p.getBoolean("pref_adblock", true)
        isDesktopMode = p.getBoolean("pref_desktop", false)
        isNightMode = p.getBoolean("pref_night", false)
        isJsEnabled = p.getBoolean("pref_js", true)
        isBlockPopups = p.getBoolean("pref_block_popups", false)
        textZoom = p.getInt("pref_text_zoom", 100).coerceIn(75, 150)
        isClearOnExit = p.getBoolean("pref_clear_exit", false)
        browserBarBottom = p.getBoolean("pref_bar_bottom", true)
        currentSearchEngine = p.getInt("pref_search_engine", 0).coerceIn(0, searchEngines.lastIndex)
        dohMode = p.getInt("pref_doh_mode", 0).coerceIn(0, dohProviders.lastIndex)
        proxyHost = p.getString("pref_proxy_host", "") ?: ""
        proxyPort = p.getInt("pref_proxy_port", 0)
        val thKey = p.getString("home_th", "base") ?: "base"
        currentThemeIndex = palettes.indexOfFirst { it.key == thKey }.let { if (it >= 0) it else 0 }
        initialized = true
    }

    fun isBn(context: Context): Boolean =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("lang", "en") == "bn"

    fun palette(context: Context): ThemePalette {
        init(context)
        val thKey = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("home_th", "base") ?: "base"
        val idx = palettes.indexOfFirst { it.key == thKey }
        if (idx >= 0) currentThemeIndex = idx
        return palettes.getOrElse(currentThemeIndex) { palettes[0] }
    }

    fun setThemeByIndex(context: Context, index: Int) {
        val safe = index.coerceIn(0, palettes.lastIndex)
        currentThemeIndex = safe
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("home_th", palettes[safe].key)
            .commit()
    }

    fun setThemeByKey(context: Context, key: String) {
        val idx = palettes.indexOfFirst { it.key == key }
        if (idx >= 0) setThemeByIndex(context, idx)
    }

    fun saveBrowserSetting(context: Context, block: (android.content.SharedPreferences.Editor) -> Unit) {
        val ed = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
        block(ed)
        ed.commit()
        cachedDohClient = null
    }

    fun resolveQueryOrUrl(context: Context, raw: String): String {
        init(context)
        val q = raw.trim()
        if (q.isEmpty()) return ""
        if (q.startsWith("http://", true) || q.startsWith("https://", true) || q.startsWith("file://", true)) return q
        if (!q.contains(" ") && q.contains(".")) return "https://$q"
        val eng = searchEngines.getOrElse(currentSearchEngine) { searchEngines[0] }
        return eng.third + Uri.encode(q)
    }

    fun isNetworkRoutingEnabled(): Boolean = dohMode > 0 || (proxyHost.isNotBlank() && proxyPort > 0)

    fun interceptWithNetworkRouting(url: String, userAgent: String, cookies: String): WebResourceResponse? {
        if (!isNetworkRoutingEnabled()) return null
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
        return try {
            val client = getRoutingClient()
            val reqB = Request.Builder().url(url).header("User-Agent", userAgent)
            if (cookies.isNotBlank()) reqB.header("Cookie", cookies)
            val resp = client.newCall(reqB.build()).execute()
            val body = resp.body ?: return null
            val rawCt = resp.header("Content-Type") ?: "text/html; charset=utf-8"
            val mime = rawCt.substringBefore(";").trim().ifEmpty { "text/html" }
            val enc = rawCt.substringAfter("charset=", "utf-8").substringBefore(";").trim().ifEmpty { "utf-8" }
            WebResourceResponse(mime, enc, resp.code, resp.message.ifEmpty { "OK" }, emptyMap(), body.byteStream())
        } catch (_: Exception) {
            null
        }
    }

    private fun getRoutingClient(): OkHttpClient {
        val sig = "$dohMode|$proxyHost|$proxyPort"
        val cur = cachedDohClient
        if (cur != null && cachedClientSig == sig) return cur
        val bootstrap = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        val builder = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
        if (proxyHost.isNotBlank() && proxyPort in 1..65535) {
            builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(proxyHost.trim(), proxyPort)))
        }
        val dohUrl = dohProviders.getOrNull(dohMode)?.second.orEmpty()
        if (dohUrl.isNotEmpty()) {
            try {
                val bootstrapHosts = when (dohMode) {
                    1 -> listOf(InetAddress.getByName("1.1.1.1"), InetAddress.getByName("1.0.0.1"))
                    2 -> listOf(InetAddress.getByName("94.140.14.14"), InetAddress.getByName("94.140.15.15"))
                    else -> listOf(InetAddress.getByName("8.8.8.8"), InetAddress.getByName("8.8.4.4"))
                }
                val doh = DnsOverHttps.Builder()
                    .client(bootstrap)
                    .url(dohUrl.toHttpUrl())
                    .bootstrapDnsHosts(bootstrapHosts)
                    .build()
                builder.dns(doh)
            } catch (_: Exception) {}
        }
        return builder.build().also {
            cachedDohClient = it
            cachedClientSig = sig
        }
    }

    // Bookmarks & History persistence
    fun getBookmarks(context: Context): MutableList<Pair<String, String>> {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("pro_bookmarks", "[]") ?: "[]"
        val out = mutableListOf<Pair<String, String>>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val u = o.optString("url")
                if (u.isNotBlank()) out.add(o.optString("title", u) to u)
            }
        } catch (_: Exception) {}
        return out
    }

    fun isBookmarked(context: Context, url: String): Boolean =
        url.isNotBlank() && getBookmarks(context).any { it.second.equals(url, true) }

    fun toggleBookmark(context: Context, title: String, url: String): Boolean {
        if (url.isBlank() || url.startsWith("file://")) return false
        val list = getBookmarks(context)
        val idx = list.indexOfFirst { it.second.equals(url, true) }
        val added = if (idx >= 0) {
            list.removeAt(idx); false
        } else {
            list.add(0, title.ifBlank { url } to url); true
        }
        val arr = JSONArray()
        list.forEach { (t, u) -> arr.put(JSONObject().put("title", t).put("url", u)) }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("pro_bookmarks", arr.toString()).commit()
        return added
    }

    fun removeBookmark(context: Context, url: String) {
        val list = getBookmarks(context).filterNot { it.second.equals(url, true) }
        val arr = JSONArray()
        list.forEach { (t, u) -> arr.put(JSONObject().put("title", t).put("url", u)) }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("pro_bookmarks", arr.toString()).commit()
    }

    fun addHistory(context: Context, title: String, url: String, isIncognito: Boolean = false) {
        if (isIncognito || url.isBlank() || url.startsWith("file://") || url.startsWith("about:")) return
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("pro_history_v1", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val next = JSONArray()
        next.put(JSONObject().put("title", title.ifBlank { url }).put("url", url).put("ts", System.currentTimeMillis()))
        for (i in 0 until arr.length()) {
            if (next.length() >= 150) break
            val o = arr.optJSONObject(i) ?: continue
            if (!o.optString("url").equals(url, true)) next.put(o)
        }
        prefs.edit().putString("pro_history_v1", next.toString()).apply()
    }

    fun getHistory(context: Context): List<Triple<String, String, Long>> {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("pro_history_v1", "[]") ?: "[]"
        val out = mutableListOf<Triple<String, String, Long>>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Triple(o.optString("title"), o.optString("url"), o.optLong("ts")))
            }
        } catch (_: Exception) {}
        return out
    }

    fun clearHistory(context: Context) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("pro_history_v1", "[]").commit()
    }

    fun getSpecialCode(context: Context): String =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString("special_backup_code", "") ?: ""

    fun saveSpecialCode(context: Context, code: String) {
        val clean = code.trim()
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("special_backup_code", clean)
            .putString("user_backup_email", "$clean@smartbackup.app")
            .commit()
    }

    fun getDevicePinId(context: Context): String {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        var id = prefs.getString("device_pin_id", "") ?: ""
        if (id.isEmpty()) {
            id = java.util.UUID.randomUUID().toString().replace("-", "").take(16)
            prefs.edit().putString("device_pin_id", id).commit()
        }
        return id
    }

    fun makeMinimalCard(bgHex: String, radiusDp: Float = 22f, strokeHex: String? = "#22FFFFFF"): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * 2.5f
            setColor(Color.parseColor(bgHex))
            if (strokeHex != null) setStroke(2, Color.parseColor(strokeHex))
        }

    fun makeCard(color: Int, radiusPx: Float, strokeColor: Int? = null, strokeWidthPx: Int = 2): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(color)
            if (strokeColor != null) setStroke(strokeWidthPx, strokeColor)
        }

    fun makeAccentPill(context: Context, radiusPx: Float = 999f): GradientDrawable {
        val pal = palette(context)
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(pal.accent, pal.accentEnd)
        ).apply { cornerRadius = radiusPx }
    }

    fun requireSpecialCodeOnLaunch(activity: MainActivity, isBn: Boolean, onUnlocked: () -> Unit) {
        val saved = getSpecialCode(activity)
        val isSetup = saved.isEmpty()
        showDarkNumpadDialog(
            activity = activity,
            title = if (isSetup) (if (isBn) "৪-ডিজিট পিন সেট করুন" else "Set 4-Digit PIN")
            else (if (isBn) "পিন দিন" else "Enter the PIN"),
            isSetup = isSetup,
            isBn = isBn
        ) { code, dlg, onError ->
            if (isSetup) {
                if (code.length < 4) onError(if (isBn) "কমপক্ষে ৪ ডিজিট" else "Min 4 digits")
                else {
                    saveSpecialCode(activity, code)
                    dlg.dismiss()
                    onUnlocked()
                }
            } else {
                if (code == saved) {
                    dlg.dismiss()
                    onUnlocked()
                } else {
                    onError(if (isBn) "ভুল পিন" else "Wrong PIN")
                }
            }
        }
    }

    fun showDarkNumpadDialog(
        activity: MainActivity,
        title: String,
        isSetup: Boolean = false,
        isBn: Boolean = false,
        onSubmit: (String, Dialog, (String) -> Unit) -> Unit
    ) {
        val pal = palette(activity)
        val dlg = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.setCancelable(false)
        val bgGrad = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(pal.bgTop, pal.bgBottom)
        )
        dlg.window?.setBackgroundDrawable(bgGrad)
        val d = activity.resources.displayMetrics.density
        val h = Handler(Looper.getMainLooper())
        val root = FrameLayout(activity).apply { background = bgGrad }

        val topBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                (300 * d).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply { bottomMargin = (92 * d).toInt() }
        }
        val titleTv = TextView(activity).apply {
            text = title
            setTextColor(pal.accent)
            textSize = 20f
            setPadding(0, 0, 0, (16 * d).toInt())
        }
        val pinBox = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (58 * d).toInt())
            background = makeCard(Color.TRANSPARENT, 18 * d, pal.border, (1.2f * d).toInt())
        }
        val dotViews = List(4) {
            View(activity).apply {
                layoutParams = LinearLayout.LayoutParams((13 * d).toInt(), (13 * d).toInt()).apply {
                    setMargins((11 * d).toInt(), 0, (11 * d).toInt(), 0)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setStroke((1.5f * d).toInt(), pal.accent)
                }
            }
        }
        dotViews.forEach { pinBox.addView(it) }
        topBox.addView(titleTv)
        topBox.addView(pinBox)

        val padSheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((24 * d).toInt(), (14 * d).toInt(), (24 * d).toInt(), (26 * d).toInt())
            translationY = 0f
            alpha = 1f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }
        pinBox.setOnClickListener {
            pinBox.background = makeCard(Color.TRANSPARENT, 18 * d, pal.accent, (1.5f * d).toInt())
            padSheet.animate().translationY(0f).alpha(1f).setDuration(220).start()
        }
        val buf = StringBuilder()
        fun syncDots() {
            dotViews.forEachIndexed { i, v ->
                val fill = i < buf.length
                v.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (fill) setColor(pal.accent)
                    else setStroke((1.5f * d).toInt(), pal.accent)
                }
                v.animate().scaleX(if (fill) 1.2f else 1f).scaleY(if (fill) 1.2f else 1f).setDuration(140).start()
            }
        }
        fun triggerCheck() {
            if (buf.isEmpty()) return
            onSubmit(buf.toString(), dlg) { msg ->
                titleTv.text = msg
                pinBox.background = makeCard(Color.TRANSPARENT, 18 * d, Color.parseColor("#BFF87171"), (1.5f * d).toInt())
                pinBox.animate().translationX(-16f).setDuration(55).withEndAction {
                    pinBox.animate().translationX(16f).setDuration(55).withEndAction {
                        pinBox.animate().translationX(0f).setDuration(55).start()
                    }.start()
                }.start()
                h.postDelayed({
                    titleTv.text = title
                    pinBox.background = makeCard(Color.TRANSPARENT, 18 * d, pal.border, (1.2f * d).toInt())
                    buf.clear()
                    syncDots()
                }, 380)
            }
        }
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("×", "0", "OK"))
        rows.forEach { r ->
                        val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            }

            r.forEach { key ->
                val isAct = key == "×" || key == "OK"
                val btn = TextView(activity).apply {
                    text = key
                    setTextColor(if (isAct) pal.accent else pal.textPrimary)
                    textSize = if (isAct) 14f else 21f
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#12FFFFFF"))
                        setStroke((1 * d).toInt(), pal.border)
                    }
                    layoutParams = LinearLayout.LayoutParams((64 * d).toInt(), (64 * d).toInt()).apply {
                        setMargins((11 * d).toInt(), (7 * d).toInt(), (11 * d).toInt(), (7 * d).toInt())
                    }
                    setOnClickListener {
                        when (key) {
                            "×" -> if (buf.isNotEmpty()) { buf.deleteCharAt(buf.length - 1); syncDots() }
                            "OK" -> triggerCheck()
                            else -> if (buf.length < 4) {
                                buf.append(key)
                                syncDots()
                                if (!isSetup && buf.length == 4) {
                                    pinBox.background = makeCard(Color.TRANSPARENT, 18 * d, Color.parseColor("#B35EEAD4"), (1.5f * d).toInt())
                                    h.postDelayed({ triggerCheck() }, 120)
                                }
                            }
                        }
                    }
                }
                row.addView(btn)
            }
            padSheet.addView(row)
        }
        root.addView(topBox)
        root.addView(padSheet)
        dlg.setContentView(root)
        dlg.show()
    }

    fun showChangeSpecialCodeDialog(activity: MainActivity, isBn: Boolean, onUpdated: (String) -> Unit = {}) {
        val saved = getSpecialCode(activity)
        showDarkNumpadDialog(
            activity,
            if (isBn) "বর্তমান পিন দিন" else "Enter Current PIN",
            saved.isEmpty(),
            isBn
        ) { cur, d1, err ->
            if (saved.isNotEmpty() && cur != saved) {
                err(if (isBn) "ভুল পিন" else "Wrong PIN")
                return@showDarkNumpadDialog
            }
            d1.dismiss()
            showDarkNumpadDialog(
                activity,
                if (isBn) "নতুন ৪-ডিজিট পিন" else "New 4-Digit PIN",
                true,
                isBn
            ) { nw, d2, err2 ->
                if (nw.length < 4) {
                    err2(if (isBn) "কমপক্ষে ৪ ডিজিট" else "Min 4 digits")
                    return@showDarkNumpadDialog
                }
                saveSpecialCode(activity, nw)
                onUpdated(nw)
                d2.dismiss()
                Toast.makeText(activity, if (isBn) "পিন আপডেট হয়েছে" else "PIN updated", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun shouldBlockAd(host: String?): Boolean {
        if (!isAdBlockEnabled || host.isNullOrEmpty()) return false
        val h = host.lowercase()
        return adDomains.any { h == it || h.endsWith(".$it") }
    }

    fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    fun injectSmartWebScripts(
        webView: WebView?,
        isWebApp: Boolean,
        isDesktop: Boolean,
        lastCopied: String,
        enableZoom: Boolean = false
    ) {
        val wv = webView ?: return
        val vpContent = when {
            isDesktop -> "width=1280"
            isWebApp && !enableZoom -> "width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover"
            else -> "width=device-width, initial-scale=1.0, viewport-fit=cover"
        }
                val vp = "var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';(document.head||document.documentElement).appendChild(m);}m.content='$vpContent';"
        val pwaSpoof = if (isWebApp) {
            "try{" +
                "Object.defineProperty(navigator,'standalone',{get:function(){return true;},configurable:true});" +
                "var _origMM=window.matchMedia;" +
                "window.matchMedia=function(q){if(q&&q.indexOf('display-mode')!==-1&&(q.indexOf('standalone')!==-1||q.indexOf('fullscreen')!==-1)){return{matches:true,media:q,onchange:null,addListener:function(){},removeListener:function(){},addEventListener:function(){},removeEventListener:function(){},dispatchEvent:function(){return false;}};}return _origMM?_origMM.call(window,q):{matches:false,media:q};};" +
                "window.addEventListener('beforeinstallprompt',function(e){e.preventDefault();e.stopImmediatePropagation();},true);" +
            "}catch(e){}"
        } else ""
        val bgAudio = if (isWebApp) {
            "try{Object.defineProperty(document,'hidden',{get:function(){return false;},configurable:true});Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';},configurable:true});document.addEventListener('visibilitychange',function(e){e.stopImmediatePropagation();},true);}catch(e){}"
        } else ""
        val adHide = if (isAdBlockEnabled) {
            "document.querySelectorAll('ins.adsbygoogle,.ad-banner,.adsbox,[id^=\"google_ads_\"],[class*=\"ad-container\"]').forEach(function(e){e.remove();});"
        } else ""
        val appCss = if (isWebApp) {
            "if(!document.getElementById('sw_app_css')){var s=document.createElement('style');s.id='sw_app_css';s.textContent='html,body{-webkit-tap-highlight-color:transparent;overscroll-behavior-y:contain;}';(document.head||document.documentElement).appendChild(s);}"
        } else ""
        wv.evaluateJavascript("(function(){try{$vp $pwaSpoof $bgAudio $adHide $appCss}catch(e){}})();", null)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, isNightMode)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            wv.settings.forceDark = if (isNightMode) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
        }
    }

    fun pasteAtCursorOrFocused(webView: WebView?, text: String, relX: Float, relY: Float, autoEnter: Boolean) {
        if (webView == null || text.isEmpty()) return
        val d = webView.resources.displayMetrics.density
        val cssX = (relX / d).toInt()
        val cssY = (relY / d).toInt()
        val safe = JSONObject.quote(text)
        val enterJs = if (autoEnter) {
            "el.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',keyCode:13,which:13,bubbles:true}));" +
                "el.dispatchEvent(new KeyboardEvent('keyup',{key:'Enter',keyCode:13,which:13,bubbles:true}));" +
                "if(el.form){try{el.form.requestSubmit?el.form.requestSubmit():el.form.submit();}catch(e){}}"
        } else ""
        val js = "(function(){var el=document.activeElement;" +
            "if(!el||(el.tagName!=='INPUT'&&el.tagName!=='TEXTAREA'&&!el.isContentEditable)){" +
            "var h=document.elementFromPoint($cssX,$cssY);" +
            "if(h){el=h.closest('input,textarea,[contenteditable=\"true\"]')||h;if(el&&el.focus)el.focus();}}" +
            "if(!el)return;" +
            "if(el.tagName==='INPUT'||el.tagName==='TEXTAREA'){" +
            "var proto=el.tagName==='INPUT'?HTMLInputElement.prototype:HTMLTextAreaElement.prototype;" +
            "var desc=Object.getOwnPropertyDescriptor(proto,'value');" +
            "var s=el.selectionStart,e=el.selectionEnd,cur=el.value||'';" +
            "var next=(typeof s==='number'&&typeof e==='number'&&cur.length>0&&s!==e)?(cur.slice(0,s)+$safe+cur.slice(e)):$safe;" +
            "if(desc&&desc.set){desc.set.call(el,next);}else{el.value=next;}" +
            "el.dispatchEvent(new Event('input',{bubbles:true}));" +
            "el.dispatchEvent(new Event('change',{bubbles:true}));" +
            "}else if(el.isContentEditable){el.innerText=$safe;el.dispatchEvent(new Event('input',{bubbles:true}));}$enterJs})();"
        webView.evaluateJavascript(js, null)
    }

    fun saveSiteSetting(context: Context, url: String, key: String, value: String) {
        val host = try { Uri.parse(url).host } catch (_: Exception) { null } ?: return
        context.getSharedPreferences("smartweb_site_profiles", Context.MODE_PRIVATE)
            .edit().putString("${host}_$key", value).commit()
    }

    fun getSiteSetting(context: Context, url: String, key: String, defaultVal: String): String {
        val host = try { Uri.parse(url).host } catch (_: Exception) { null } ?: return defaultVal
        return context.getSharedPreferences("smartweb_site_profiles", Context.MODE_PRIVATE)
            .getString("${host}_$key", defaultVal) ?: defaultVal
    }

    fun showAccordionPanel(
        activity: MainActivity,
        title: String,
        groups: List<Triple<String, List<String>, Int>>,
        onPick: (groupIdx: Int, itemIdx: Int) -> Unit
    ) {
        val pal = palette(activity)
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val d = activity.resources.displayMetrics.density
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = makeCard(pal.surface, 22 * d, pal.border, (1.2f * d).toInt())
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
        }
        card.addView(TextView(activity).apply {
            text = title
            setTextColor(pal.accent)
            textSize = 15.5f
            setPadding((6 * d).toInt(), 0, 0, (10 * d).toInt())
        })
        val subLists = mutableListOf<LinearLayout>()
        val chevrons = mutableListOf<TextView>()
        groups.forEachIndexed { gIdx, (gTitle, items, selIdx) ->
            val hdr = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((12 * d).toInt(), (11 * d).toInt(), (10 * d).toInt(), (11 * d).toInt())
                background = makeCard(Color.parseColor("#0DFFFFFF"), 14 * d, pal.border, (1 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (5 * d).toInt() }
            }
            val chev = TextView(activity).apply {
                text = "›"
                gravity = Gravity.CENTER
                setTextColor(pal.textSecondary)
                textSize = 15f
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#14FFFFFF"))
                }
                layoutParams = LinearLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt())
            }
            hdr.addView(TextView(activity).apply {
                text = gTitle
                setTextColor(pal.textPrimary)
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            hdr.addView(chev)
            val sub = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                setPadding((16 * d).toInt(), (2 * d).toInt(), 0, (6 * d).toInt())
            }
            items.forEachIndexed { iIdx, label ->
                val isSel = iIdx == selIdx
                sub.addView(TextView(activity).apply {
                    text = label
                    setTextColor(if (isSel) pal.accentText else pal.textPrimary)
                    textSize = 13f
                    background = if (isSel) makeAccentPill(activity, 12 * d)
                    else makeCard(Color.TRANSPARENT, 12 * d, null)
                    setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (3 * d).toInt() }
                    setOnClickListener { dlg.dismiss(); onPick(gIdx, iIdx) }
                })
            }
            hdr.setOnClickListener {
                val willOpen = sub.visibility != View.VISIBLE
                subLists.forEach { it.visibility = View.GONE }
                chevrons.forEach {
                    it.animate().rotation(0f).setDuration(200).start()
                    it.setTextColor(pal.textSecondary)
                    it.background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#14FFFFFF"))
                    }
                }
                if (willOpen) {
                    sub.visibility = View.VISIBLE
                    chev.animate().rotation(90f).setDuration(200).start()
                    chev.setTextColor(pal.accentText)
                    chev.background = makeAccentPill(activity, 99 * d)
                }
            }
            subLists.add(sub); chevrons.add(chev)
            card.addView(hdr); card.addView(sub)
        }
        dlg.setContentView(ScrollView(activity).apply { addView(card) })
        dlg.window?.setLayout((activity.resources.displayMetrics.widthPixels * 0.90f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dlg.show()
    }

    fun showDarkOptionSheet(
        activity: MainActivity,
        title: String,
        items: List<String>,
        selectedIdx: Int,
        onSelect: (Int) -> Unit
    ) {
        val pal = palette(activity)
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val d = activity.resources.displayMetrics.density
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = makeCard(pal.surface, 22 * d, pal.border, (1.2f * d).toInt())
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
        }
        card.addView(TextView(activity).apply {
            text = title
            setTextColor(pal.accent)
            textSize = 15.5f
            setPadding((6 * d).toInt(), 0, 0, (10 * d).toInt())
        })
        items.forEachIndexed { idx, label ->
            val isSel = idx == selectedIdx
            card.addView(TextView(activity).apply {
                text = label
                setTextColor(if (isSel) pal.accentText else pal.textPrimary)
                textSize = 13.5f
                background = if (isSel) makeAccentPill(activity, 99 * d)
                else makeCard(Color.parseColor("#0DFFFFFF"), 99 * d, pal.border, (1 * d).toInt())
                setPadding((16 * d).toInt(), (11 * d).toInt(), (16 * d).toInt(), (11 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (6 * d).toInt() }
                setOnClickListener { dlg.dismiss(); onSelect(idx) }
            })
        }
        dlg.setContentView(ScrollView(activity).apply { addView(card) })
        dlg.window?.setLayout((activity.resources.displayMetrics.widthPixels * 0.90f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dlg.show()
    }

    fun showProxyDialog(activity: MainActivity, onSaved: () -> Unit) {
        val pal = palette(activity)
        val d = activity.resources.displayMetrics.density
        val isBn = isBn(activity)
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((18 * d).toInt(), (10 * d).toInt(), (18 * d).toInt(), (4 * d).toInt())
        }
        val etHost = EditText(activity).apply {
            hint = if (isBn) "Proxy Host / IP (ফাঁকা রাখলে অফ)" else "Proxy Host / IP (blank = Off)"
            setText(proxyHost)
            isSingleLine = true
        }
        val etPort = EditText(activity).apply {
            hint = "Port (e.g. 8080)"
            setText(if (proxyPort > 0) proxyPort.toString() else "")
            isSingleLine = true
        }
        box.addView(etHost)
        box.addView(etPort)
        AlertDialog.Builder(activity)
            .setTitle(if (isBn) "HTTP Proxy সেটআপ" else "HTTP Proxy Setup")
            .setView(box)
            .setPositiveButton(if (isBn) "সেভ" else "Save") { _, _ ->
                proxyHost = etHost.text.toString().trim()
                proxyPort = etPort.text.toString().trim().toIntOrNull() ?: 0
                saveBrowserSetting(activity) {
                    it.putString("pref_proxy_host", proxyHost)
                    it.putInt("pref_proxy_port", proxyPort)
                }
                onSaved()
            }
            .setNeutralButton(if (isBn) "বন্ধ করুন" else "Clear") { _, _ ->
                proxyHost = ""
                proxyPort = 0
                saveBrowserSetting(activity) {
                    it.putString("pref_proxy_host", "")
                    it.putInt("pref_proxy_port", 0)
                }
                onSaved()
            }
            .setNegativeButton(if (isBn) "বাতিল" else "Cancel", null)
            .show()
    }

    fun showGlobalHomeSettings(
        activity: MainActivity,
        isBn: Boolean,
        onPickWallpaper: () -> Unit,
        onChanged: () -> Unit
    ) {
        init(activity)
        val groups = listOf(
            Triple(
                if (isBn) "সিকিউরিটি ও ক্লাউড" else "Security & Cloud",
                listOf(
                    if (isBn) "৪-ডিজিট পিন পরিবর্তন" else "Change 4-Digit PIN",
                    if (isBn) "ক্লাউড ব্যাকআপ" else "Cloud Backup"
                ),
                -1
            ),
            Triple(
                if (isBn) "থিম ও ডিজাইন" else "Display & Theme",
                palettes.map { it.name },
                currentThemeIndex
            ),
            Triple(
                if (isBn) "ওয়ালপেপার ও ভাষা" else "Wallpaper & Language",
                listOf(
                    if (isBn) "গ্যালারি থেকে ছবি" else "Pick Gallery Photo",
                    "English",
                    "বাংলা (Bangla)"
                ),
                if (isBn) 2 else 1
            ),
            Triple(
                if (isBn) "ব্রাউজার সেটিংস" else "Browser Settings",
                listOf(
                    if (isBn) "সার্চ ইঞ্জিন: ${searchEngines[currentSearchEngine].first}" else "Search Engine: ${searchEngines[currentSearchEngine].first}",
                    if (isBn) "অ্যাড-ব্লকার: ${if (isAdBlockEnabled) "ON" else "OFF"}" else "AdBlocker: ${if (isAdBlockEnabled) "ON" else "OFF"}",
                    if (isBn) "নাইট মোড: ${if (isNightMode) "ON" else "OFF"}" else "Night Web Mode: ${if (isNightMode) "ON" else "OFF"}",
                    if (isBn) "DoH DNS: ${dohProviders[dohMode].first}" else "DoH DNS: ${dohProviders[dohMode].first}",
                    if (isBn) "প্রক্সি ও সম্পূর্ণ সেটিংস" else "Full Browser Settings"
                ),
                -1
            )
        )
        showAccordionPanel(activity, if (isBn) "অ্যাপ সেটিংস" else "App Settings", groups) { g, i ->
            when (g) {
                0 -> if (i == 0) {
                    showChangeSpecialCodeDialog(activity, isBn) { newPin ->
                        activity.syncUpdatedPinToCloud(newPin)
                    }
                } else {
                    SmartCloudBackup.showCloudBackupSheet(activity, isBn) {
                        init(activity)
                        activity.refreshAfterBackupRestore()
                        onChanged()
                    }
                }
                1 -> {
                    setThemeByIndex(activity, i)
                    activity.applyAppThemeEverywhere()
                    onChanged()
                }
                2 -> when (i) {
                    0 -> onPickWallpaper()
                    1 -> if (isBn) activity.toggleGlobalLanguageFromSettings()
                    2 -> if (!isBn) activity.toggleGlobalLanguageFromSettings()
                }
                3 -> when (i) {
                    0 -> {
                        val next = (currentSearchEngine + 1) % searchEngines.size
                        currentSearchEngine = next
                        saveBrowserSetting(activity) { it.putInt("pref_search_engine", next) }
                        onChanged()
                    }
                    1 -> {
                        isAdBlockEnabled = !isAdBlockEnabled
                        saveBrowserSetting(activity) { it.putBoolean("pref_adblock", isAdBlockEnabled) }
                        onChanged()
                    }
                    2 -> {
                        isNightMode = !isNightMode
                        saveBrowserSetting(activity) { it.putBoolean("pref_night", isNightMode) }
                        onChanged()
                    }
                    3 -> {
                        dohMode = (dohMode + 1) % dohProviders.size
                        saveBrowserSetting(activity) { it.putInt("pref_doh_mode", dohMode) }
                        onChanged()
                    }
                    4 -> activity.openBrowserSettingsDialog()
                }
            }
        }
    }
}
