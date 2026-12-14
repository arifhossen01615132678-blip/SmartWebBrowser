package com.smart.webbrowser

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
import android.widget.*
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.io.ByteArrayInputStream

object SmartProFeatures {
    const val WINDOWS_11_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0"
    var isAdBlockEnabled = true
    var isDesktopMode = false
    var isNightMode = false
    var currentThemeIndex = 0
    var currentSearchEngine = 0
    val searchEngines = listOf(
        Triple("Google", "G", Uri.Builder().scheme("https").authority("google.com").appendPath("search").build().toString() + "?q="),
        Triple("DuckDuckGo", "D", Uri.Builder().scheme("https").authority("duckduckgo.com").build().toString() + "/?q="),
        Triple("Bing", "B", Uri.Builder().scheme("https").authority("bing.com").appendPath("search").build().toString() + "?q=")
    )
    val themes = listOf(
        Triple("Obsidian Pearl", "#0B0E15", "#F3EBDA"),
        Triple("Cyber Neon", "#060A12", "#38F9D7"),
        Triple("Classic Gold", "#14110E", "#E6C786"),
        Triple("Modern Aurora", "#0D101D", "#A5B4FC")
    )
    private val adDomains = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adnxs.com", "taboola.com", "outbrain.com", "popads.net", "adsterra.com"
    )
    fun getSpecialCode(context: Context): String =
        context.getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE)
            .getString("special_backup_code", "") ?: ""

    fun saveSpecialCode(context: Context, code: String) {
        val clean = code.trim()
        context.getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE).edit()
            .putString("special_backup_code", clean)
            .putString("user_backup_email", "$clean@smartbackup.app")
            .apply()
    }

    fun makeMinimalCard(bgHex: String, radiusDp: Float = 22f, strokeHex: String? = "#22FFFFFF"): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * 2.5f
            setColor(Color.parseColor(bgHex))
            if (strokeHex != null) setStroke(2, Color.parseColor(strokeHex))
        }

    fun requireSpecialCodeOnLaunch(activity: MainActivity, isBn: Boolean, onUnlocked: () -> Unit) {
        val saved = getSpecialCode(activity)
        val isSetup = saved.isEmpty()
        showDarkNumpadDialog(
            activity = activity,
            title = if (isSetup) "Set 4-Digit PIN" else "Enter the PIN",
            isSetup = isSetup
        ) { code, dlg, onError ->
            if (isSetup) {
                if (code.length < 4) onError("Min 4 digits")
                else { saveSpecialCode(activity, code); dlg.dismiss(); onUnlocked() }
            } else {
                if (code == saved) { dlg.dismiss(); onUnlocked() }
                else onError("Wrong PIN")
            }
        }
    }
    fun showDarkNumpadDialog(
        activity: MainActivity,
        title: String,
        isSetup: Boolean = false,
        onSubmit: (String, Dialog, (String) -> Unit) -> Unit
    ) {
        val dlg = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.setCancelable(false)
        val bgGrad = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#161E2E"), Color.parseColor("#090C13"))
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
            setTextColor(Color.parseColor("#F3EBDA"))
            textSize = 20f
            setPadding(0, 0, 0, (16 * d).toInt())
        }
        val pinBox = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (58 * d).toInt())
            background = makeMinimalCard("#00000000", 18f, "#29FFFFFF")
        }
        val dotViews = List(4) {
            View(activity).apply {
                layoutParams = LinearLayout.LayoutParams((13 * d).toInt(), (13 * d).toInt()).apply {
                    setMargins((11 * d).toInt(), 0, (11 * d).toInt(), 0)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setStroke((1.5f * d).toInt(), Color.parseColor("#94F3EBDA"))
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
            translationY = 420 * d
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }
        pinBox.setOnClickListener {
            pinBox.background = makeMinimalCard("#00000000", 18f, "#6BF3EBDA")
            padSheet.animate().translationY(0f).alpha(1f).setDuration(260).start()
        }
        val buf = StringBuilder()
        fun syncDots() {
            dotViews.forEachIndexed { i, v ->
                val fill = i < buf.length
                v.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (fill) setColor(Color.parseColor("#F3EBDA"))
                    else setStroke((1.5f * d).toInt(), Color.parseColor("#94F3EBDA"))
                }
                v.animate().scaleX(if (fill) 1.2f else 1f).scaleY(if (fill) 1.2f else 1f).setDuration(140).start()
            }
        }
        fun triggerCheck() {
            if (buf.isEmpty()) return
            onSubmit(buf.toString(), dlg) { msg ->
                titleTv.text = msg
                pinBox.background = makeMinimalCard("#00000000", 18f, "#BFF87171")
                pinBox.animate().translationX(-16f).setDuration(55).withEndAction {
                    pinBox.animate().translationX(16f).setDuration(55).withEndAction {
                        pinBox.animate().translationX(0f).setDuration(55).start()
                    }.start()
                }.start()
                h.postDelayed({
                    titleTv.text = title
                    pinBox.background = makeMinimalCard("#00000000", 18f, "#6BF3EBDA")
                    buf.clear()
                    syncDots()
                }, 380)
            }
        }
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("×", "0", "OK"))
        rows.forEach { r ->
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            r.forEach { key ->
                val isAct = key == "×" || key == "OK"
                val btn = TextView(activity).apply {
                    text = key
                    setTextColor(Color.parseColor(if (isAct) "#F3EBDA" else "#F3F2EE"))
                    textSize = if (isAct) 14f else 21f
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#12FFFFFF"))
                        setStroke((1 * d).toInt(), Color.parseColor("#1FFFFFFF"))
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
                                    pinBox.background = makeMinimalCard("#00000000", 18f, "#B35EEAD4")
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
    fun showChangeSpecialCodeDialog(activity: MainActivity, isBn: Boolean) {
        val saved = getSpecialCode(activity)
        showDarkNumpadDialog(activity, "Enter the PIN", saved.isEmpty()) { cur, d1, err ->
            if (saved.isNotEmpty() && cur != saved) { err("Wrong PIN"); return@showDarkNumpadDialog }
            d1.dismiss()
            showDarkNumpadDialog(activity, "New 4-Digit PIN", true) { nw, d2, err2 ->
                if (nw.length < 4) { err2("Min 4 digits"); return@showDarkNumpadDialog }
                saveSpecialCode(activity, nw)
                d2.dismiss()
                Toast.makeText(activity, "PIN updated", Toast.LENGTH_SHORT).show()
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

    fun injectSmartWebScripts(webView: WebView?, isWebApp: Boolean, isDesktop: Boolean, lastCopied: String) {
        val wv = webView ?: return
        val vpContent = if (isDesktop) "width=1280" else "width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"
        val vp = "var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}m.content='$vpContent';"
        val bgAudio = "try{Object.defineProperty(document,'hidden',{get:function(){return false;},configurable:true});Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';},configurable:true});document.addEventListener('visibilitychange',function(e){e.stopImmediatePropagation();},true);}catch(e){}"
        val adHide = if (isAdBlockEnabled) "document.querySelectorAll('ins.adsbygoogle,.ad-banner,.adsbox').forEach(function(e){e.remove();});" else ""
        wv.evaluateJavascript("(function(){try{$vp $bgAudio $adHide}catch(e){}})();", null)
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
        val enterJs = if (autoEnter) "el.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',keyCode:13,which:13,bubbles:true}));if(el.form){try{el.form.submit();}catch(e){}}" else ""
        val js = "(function(){var el=document.activeElement;if(!el||(el.tagName!=='INPUT'&&el.tagName!=='TEXTAREA'&&!el.isContentEditable)){var h=document.elementFromPoint($cssX,$cssY);if(h){el=h.closest('input,textarea,[contenteditable=\"true\"]')||h;if(el&&el.focus)el.focus();}}if(!el)return;if(el.tagName==='INPUT'||el.tagName==='TEXTAREA'){el.value=$safe;el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));}else if(el.isContentEditable){el.innerText=$safe;el.dispatchEvent(new Event('input',{bubbles:true}));}$enterJs})();"
        webView.evaluateJavascript(js, null)
    }

    fun saveSiteSetting(context: Context, url: String, key: String, value: String) {
        val host = Uri.parse(url).host ?: return
        context.getSharedPreferences("smartweb_site_profiles", Context.MODE_PRIVATE)
            .edit().putString("${host}_$key", value).apply()
    }

    fun getSiteSetting(context: Context, url: String, key: String, defaultVal: String): String {
        val host = Uri.parse(url).host ?: return defaultVal
        return context.getSharedPreferences("smartweb_site_profiles", Context.MODE_PRIVATE)
            .getString("${host}_$key", defaultVal) ?: defaultVal
    }
    fun showAccordionPanel(
        activity: MainActivity,
        title: String,
        groups: List<Triple<String, List<String>, Int>>,
        onPick: (groupIdx: Int, itemIdx: Int) -> Unit
    ) {
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val d = activity.resources.displayMetrics.density
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartOverlayManager.glassCard("#F20E1015", 22f, "#24FFFFFF")
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
        }
        card.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.parseColor("#F3EBDA"))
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
                background = makeMinimalCard("#0AFFFFFF", 14f, "#14FFFFFF")
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (5 * d).toInt() }
            }
            val chev = TextView(activity).apply {
                text = "›"
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#B0F3F2EE"))
                textSize = 15f
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#14FFFFFF"))
                }
                layoutParams = LinearLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt())
            }
            hdr.addView(TextView(activity).apply {
                text = gTitle
                setTextColor(Color.parseColor("#F3F2EE"))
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
                    setTextColor(Color.parseColor(if (isSel) "#141519" else "#D6F3F2EE"))
                    textSize = 13f
                    background = if (isSel) SmartOverlayManager.champagnePill(12f)
                    else makeMinimalCard("#00000000", 12f, null)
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
                    it.animate().rotation(0f).setDuration(220).start()
                    it.setTextColor(Color.parseColor("#B0F3F2EE"))
                    it.background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#14FFFFFF"))
                    }
                }
                if (willOpen) {
                    sub.visibility = View.VISIBLE
                    chev.animate().rotation(90f).setDuration(220).start()
                    chev.setTextColor(Color.parseColor("#141519"))
                    chev.background = SmartOverlayManager.champagnePill(99f)
                }
            }
            subLists.add(sub); chevrons.add(chev)
            card.addView(hdr); card.addView(sub)
        }
        dlg.setContentView(ScrollView(activity).apply { addView(card) })
        dlg.window?.setLayout((activity.resources.displayMetrics.widthPixels * 0.90f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dlg.show()
    }

    fun showDarkOptionSheet(activity: MainActivity, title: String, items: List<String>, selectedIdx: Int, onSelect: (Int) -> Unit) {
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val d = activity.resources.displayMetrics.density
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartOverlayManager.glassCard("#F20E1015", 22f, "#24FFFFFF")
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
        }
        card.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.parseColor("#F3EBDA"))
            textSize = 15.5f
            setPadding((6 * d).toInt(), 0, 0, (10 * d).toInt())
        })
        items.forEachIndexed { idx, label ->
            val isSel = idx == selectedIdx
            card.addView(TextView(activity).apply {
                text = label
                setTextColor(Color.parseColor(if (isSel) "#141519" else "#F3F2EE"))
                textSize = 13.5f
                background = if (isSel) SmartOverlayManager.champagnePill(99f)
                else makeMinimalCard("#0AFFFFFF", 99f, "#18FFFFFF")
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

    fun showGlobalHomeSettings(activity: MainActivity, isBn: Boolean, onPickWallpaper: () -> Unit, onChanged: () -> Unit) {
        val groups = listOf(
            Triple("Security & Cloud", listOf("Change 4-Digit PIN", "Cloud Backup"), -1),
            Triple("Display & Theme", themes.map { it.first }, currentThemeIndex),
            Triple("Wallpaper & Language", listOf("Pick Gallery Photo", "English", "Bangla"), if (isBn) 2 else 1)
        )
        showAccordionPanel(activity, "App Settings", groups) { g, i ->
            when (g) {
                0 -> if (i == 0) showChangeSpecialCodeDialog(activity, isBn)
                else SmartCloudBackup.showCloudBackupSheet(activity, isBn) { onChanged() }
                1 -> { currentThemeIndex = i; onChanged() }
                2 -> when (i) {
                    0 -> onPickWallpaper()
                    1 -> if (isBn) activity.toggleGlobalLanguageFromSettings()
                    2 -> if (!isBn) activity.toggleGlobalLanguageFromSettings()
                }
            }
        }
    }
}
