package com.smart.webbrowser

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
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
import com.google.android.material.bottomsheet.BottomSheetDialog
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
        Triple("Obsidian Dark", "#0D0F14", "#38BDF8"),
        Triple("AMOLED Pure Black", "#000000", "#10B981"),
        Triple("Midnight Slate", "#0F172A", "#60A5FA")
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

    fun makeMinimalCard(bgHex: String, radiusDp: Float = 16f, strokeHex: String? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * 2.5f
            setColor(Color.parseColor(bgHex))
            if (strokeHex != null) setStroke(2, Color.parseColor(strokeHex))
        }

    fun requireSpecialCodeOnLaunch(activity: MainActivity, isBn: Boolean, onUnlocked: () -> Unit) {
        val saved = getSpecialCode(activity)
        showDarkNumpadDialog(
            activity = activity,
            title = if (saved.isEmpty()) "Set Special Code" else "Unlock App",
            subtitle = if (saved.isEmpty()) "Tap below to set 4+ digits" else "Tap below to enter Special Code"
        ) { code, dlg, errView ->
            if (saved.isEmpty()) {
                if (code.length < 4) errView.text = "Enter at least 4 digits"
                else { saveSpecialCode(activity, code); dlg.dismiss(); onUnlocked() }
            } else {
                if (code == saved) { dlg.dismiss(); onUnlocked() }
                else errView.text = "Incorrect Special Code"
            }
        }
    }
    fun showDarkNumpadDialog(
        activity: MainActivity,
        title: String,
        subtitle: String,
        onSubmit: (String, Dialog, TextView) -> Unit
    ) {
        val dlg = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.setCancelable(false)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.parseColor("#090D16")))
        val d = activity.resources.displayMetrics.density

        val root = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#090D16"))
        }
        val topBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = (130 * d).toInt() }
        }
        topBox.addView(TextView(activity).apply {
            text = title; setTextColor(Color.WHITE); textSize = 22f
        })
        topBox.addView(TextView(activity).apply {
            text = subtitle; setTextColor(Color.parseColor("#94A3B8")); textSize = 13f
            setPadding(0, 8, 0, 24)
        })
        val dots = TextView(activity).apply {
            text = "○   ○   ○   ○"; setTextColor(Color.parseColor("#38BDF8")); textSize = 22f
            gravity = Gravity.CENTER
            background = makeMinimalCard("#131A29", 14f, "#334155")
            setPadding((36 * d).toInt(), (14 * d).toInt(), (36 * d).toInt(), (14 * d).toInt())
        }
        val err = TextView(activity).apply {
            text = ""; setTextColor(Color.parseColor("#F87171")); textSize = 12.5f
            setPadding(0, 10, 0, 0)
        }
        topBox.addView(dots); topBox.addView(err)

        val kbSheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111622"))
            setPadding((8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt(), (18 * d).toInt())
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }
        dots.setOnClickListener { kbSheet.visibility = View.VISIBLE }
        root.setOnClickListener { kbSheet.visibility = View.GONE }

        val buf = StringBuilder()
        fun refreshDots() {
            val total = maxOf(4, buf.length)
            dots.text = (0 until total).joinToString("   ") { if (it < buf.length) "●" else "○" }
        }
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("DEL", "0", "OK"))
        rows.forEach { r ->
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            r.forEach { key ->
                val bg = if (key == "OK") "#2563EB" else if (key == "DEL") "#2B1D24" else "#1B2230"
                row.addView(TextView(activity).apply {
                    text = key; setTextColor(Color.WHITE); textSize = 16f; gravity = Gravity.CENTER
                    background = makeMinimalCard(bg, 10f)
                    layoutParams = LinearLayout.LayoutParams(0, (52 * d).toInt(), 1f).apply { setMargins(6, 6, 6, 6) }
                    setOnClickListener {
                        err.text = ""
                        when (key) {
                            "DEL" -> if (buf.isNotEmpty()) buf.deleteCharAt(buf.length - 1)
                            "OK" -> onSubmit(buf.toString(), dlg, err)
                            else -> if (buf.length < 10) buf.append(key)
                        }
                        refreshDots()
                    }
                })
            }
            kbSheet.addView(row)
        }
        root.addView(topBox); root.addView(kbSheet)
        dlg.setContentView(root); dlg.show()
    }
    fun showChangeSpecialCodeDialog(activity: MainActivity, isBn: Boolean) {
        val saved = getSpecialCode(activity)
        showDarkNumpadDialog(activity, "Current Special Code", "Tap box below to verify") { cur, d1, e1 ->
            if (saved.isNotEmpty() && cur != saved) { e1.text = "Incorrect code"; return@showDarkNumpadDialog }
            d1.dismiss()
            showDarkNumpadDialog(activity, "New Special Code", "Tap box below (min 4 digits)") { nw, d2, e2 ->
                if (nw.length < 4) { e2.text = "Minimum 4 digits"; return@showDarkNumpadDialog }
                saveSpecialCode(activity, nw)
                d2.dismiss()
                Toast.makeText(activity, "Special Code updated", Toast.LENGTH_SHORT).show()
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
        val vp = if (isDesktop) "var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}m.content='width=1280';" else ""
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
        context.getSharedPreferences("smartweb_site_profiles", Context.MODE_PRIVATE).edit().putString("${host}_$key", value).apply()
    }

    fun getSiteSetting(context: Context, url: String, key: String, defaultVal: String): String {
        val host = Uri.parse(url).host ?: return defaultVal
        return context.getSharedPreferences("smartweb_site_profiles", Context.MODE_PRIVATE).getString("${host}_$key", defaultVal) ?: defaultVal
    }

    fun showDarkOptionSheet(activity: MainActivity, title: String, items: List<String>, selectedIdx: Int, onSelect: (Int) -> Unit) {
        val openedAt = System.currentTimeMillis()
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111622"))
            setPadding(28, 26, 28, 30)
        }
        root.addView(TextView(activity).apply { text = title; setTextColor(Color.WHITE); textSize = 16.5f; setPadding(4, 0, 0, 18) })
        items.forEachIndexed { idx, label ->
            val isSel = idx == selectedIdx
            root.addView(TextView(activity).apply {
                text = if (isSel) "✓  $label" else label
                setTextColor(if (isSel) Color.parseColor("#38BDF8") else Color.parseColor("#F1F5F9"))
                textSize = 14f
                background = makeMinimalCard(if (isSel) "#1E293B" else "#19202E", 13f)
                setPadding(26, 22, 26, 22)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                setOnClickListener {
                    if (System.currentTimeMillis() - openedAt < 350) return@setOnClickListener
                    dialog.dismiss()
                    onSelect(idx)
                }
            })
        }
        dialog.setContentView(ScrollView(activity).apply { addView(root) })
        dialog.show()
    }

    fun showGlobalHomeSettings(activity: MainActivity, isBn: Boolean, onPickWallpaper: () -> Unit, onChanged: () -> Unit) {
        val opts = listOf("Change Special Code", "Cloud Backup", "Wallpaper", "Theme Color", "Language")
        showDarkOptionSheet(activity, "App Settings", opts, -1) { w ->
            when (w) {
                0 -> showChangeSpecialCodeDialog(activity, isBn)
                1 -> SmartCloudBackup.showCloudBackupSheet(activity, isBn) { onChanged() }
                2 -> onPickWallpaper()
                3 -> showDarkOptionSheet(activity, "Select Theme", themes.map { it.first }, currentThemeIndex) { t ->
                    currentThemeIndex = t; onChanged()
                }
                4 -> showDarkOptionSheet(activity, "Select Language", listOf("English", "Bangla"), if (isBn) 1 else 0) { l ->
                    if ((l == 1) != isBn) activity.toggleGlobalLanguageFromSettings()
                }
            }
        }
    }
}
