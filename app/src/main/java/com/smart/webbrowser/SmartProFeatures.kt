package com.smart.webbrowser

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.InputType
import android.view.*
import android.webkit.*
import android.widget.*
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.graphics.PathParser
import androidx.webkit.*
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.InetAddress

object SmartProFeatures {
    const val WINDOWS_11_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0"
    var isAdBlockEnabled = true; var isDoHEnabled = true; var isDesktopMode = false; var isNightMode = false
    var isJavaScriptEnabled = true; var isCookiesEnabled = true; var isAppLockEnabled = false
    var isUseGoogleAsBrowserHome = false; var isPopupBlockEnabled = true; var webTextZoom = 100
    var currentSearchEngine = 0; var currentThemeIndex = 0; var appFontStyleIndex = 0
    var activeProxyHost = ""; var activeProxyPort = ""
    val searchEngines = listOf(
        Triple("Google", "G", Uri.Builder().scheme("https").authority("google.com").appendPath("search").build().toString() + "?q="),
        Triple("DuckDuckGo", "D", Uri.Builder().scheme("https").authority("duckduckgo.com").build().toString() + "/?q="),
        Triple("Bing", "B", Uri.Builder().scheme("https").authority("bing.com").appendPath("search").build().toString() + "?q=")
    )
    val themes = listOf(
        Triple("Obsidian Dark", "#121316", "#3B82F6"),
        Triple("AMOLED Pure Black", "#000000", "#10B981"),
        Triple("Midnight Slate", "#0F172A", "#38BDF8")
    )
    private val adDomains = setOf("doubleclick.net", "googlesyndication.com", "googleadservices.com", "adnxs.com", "taboola.com", "outbrain.com", "popads.net", "propellerads.com", "adsterra.com", "exoclick.com", "juicyads.com", "mgid.com")

    fun getSpecialCode(context: Context): String =
        context.getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE).getString("special_backup_code", "") ?: ""

    fun saveSpecialCode(context: Context, code: String) {
        val clean = code.trim()
        context.getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE).edit()
            .putString("special_backup_code", clean)
            .putString("user_backup_email", "$clean@smartbackup.app")
            .apply()
    }

    fun requireSpecialCodeOnLaunch(activity: MainActivity, isBn: Boolean, onUnlocked: () -> Unit) {
        val saved = getSpecialCode(activity)
        val isFirst = saved.isEmpty()
        val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 24, 44, 12) }
        val et = EditText(activity).apply {
            hint = if (isFirst) (if (isBn) "নতুন Special Code দিন (Firebase ব্যাকআপসহ)" else "Create Special Code (Firebase Sync)") else (if (isBn) "Special Code দিন" else "Enter Special Code")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; setSingleLine(true)
        }
        box.addView(et)
        val dlg = AlertDialog.Builder(activity)
            .setTitle(if (isFirst) (if (isBn) "Special Code সেটআপ" else "Setup Special Code") else (if (isBn) "অ্যাপ আনলক করুন" else "Unlock App"))
            .setView(box).setCancelable(false)
            .setPositiveButton(if (isFirst) "Save & Open" else "Unlock", null).create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val inp = et.text.toString().trim()
                if (isFirst && inp.length >= 4) { saveSpecialCode(activity, inp); dlg.dismiss(); onUnlocked() }
                else if (!isFirst && inp == saved) { dlg.dismiss(); onUnlocked() }
                else et.error = if (isBn) "সঠিক কোড দিন (কমপক্ষে ৪ অক্ষর)" else "Invalid Special Code"
            }
        }
        dlg.show()
    }

    fun showChangeSpecialCodeDialog(activity: MainActivity, isBn: Boolean) {
        val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 24, 44, 12) }
        val etOld = EditText(activity).apply { hint = if (isBn) "বর্তমান Special Code" else "Current Special Code"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        val etNew = EditText(activity).apply { hint = if (isBn) "নতুন Special Code" else "New Special Code"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        box.addView(etOld); box.addView(etNew)
        AlertDialog.Builder(activity).setTitle(if (isBn) "Special Code পরিবর্তন" else "Change Special Code").setView(box)
            .setPositiveButton("Update") { _, _ ->
                if (etOld.text.toString().trim() == getSpecialCode(activity) && etNew.text.toString().trim().length >= 3) {
                    saveSpecialCode(activity, etNew.text.toString().trim())
                    SmartCloudBackup.syncSelectedToFirebase(activity, isBn, false)
                    Toast.makeText(activity, "Special Code Updated!", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(activity, "Invalid Code!", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Cancel", null).show()
    }
    fun shouldBlockAd(host: String?): Boolean {
        if (!isAdBlockEnabled || host.isNullOrEmpty()) return false
        val h = host.lowercase()
        return adDomains.any { h == it || h.endsWith(".$it") }
    }

    fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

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
        val vp = if (isDesktop) "var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}m.content='width=1280';" else ""
        val adHide = if (isAdBlockEnabled) "document.querySelectorAll('ins.adsbygoogle,.ad-banner,.adsbox').forEach(function(e){e.remove();});" else ""
        wv.evaluateJavascript("(function(){try{$vp $adHide}catch(e){}})();", null)
        applyNativeDarkMode(wv, isNightMode)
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
    fun makeMinimalCard(bgHex: String, radiusDp: Float = 16f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * 2.5f
            setColor(Color.parseColor(bgHex))
        }

    fun showDarkOptionSheet(activity: MainActivity, title: String, items: List<String>, selectedIdx: Int, onSelect: (Int) -> Unit) {
        val openedAt = System.currentTimeMillis()
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#13151B"))
            setPadding(28, 26, 28, 30)
        }
        root.addView(TextView(activity).apply { text = title; setTextColor(Color.WHITE); textSize = 17f; setPadding(4, 0, 0, 18) })
        items.forEachIndexed { idx, label ->
            val isSel = idx == selectedIdx
            root.addView(TextView(activity).apply {
                text = if (isSel) "✓  $label" else label
                setTextColor(if (isSel) Color.parseColor("#38BDF8") else Color.parseColor("#F1F5F9"))
                textSize = 14.5f
                background = makeMinimalCard(if (isSel) "#1E293B" else "#1B1E26", 13f)
                setPadding(26, 22, 26, 22)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                setOnClickListener {
                    if (System.currentTimeMillis() - openedAt < 320) return@setOnClickListener
                    dialog.dismiss(); onSelect(idx)
                }
            })
        }
        dialog.setContentView(ScrollView(activity).apply { addView(root) })
        dialog.show()
    }

    fun showSoulBrowserContextMenu(activity: MainActivity, isBn: Boolean, targetUrl: String, isImage: Boolean, onOpenNewTab: (String, Boolean) -> Unit, onPreviewUrl: (String) -> Unit) {
        if (!targetUrl.startsWith("http")) return
        val opts = mutableListOf("Preview", "Open in New Tab", "Open in Incognito", "Copy URL")
        if (isImage) opts.add("Download Image")
        showDarkOptionSheet(activity, targetUrl.take(44), opts, -1) { idx ->
            when (idx) {
                0 -> onPreviewUrl(targetUrl)
                1 -> onOpenNewTab(targetUrl, false)
                2 -> onOpenNewTab(targetUrl, true)
                3 -> (activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("URL", targetUrl))
                4 -> SmartDownloadManager.startInAppDownload(activity, isBn, targetUrl, "", "image/jpeg")
            }
        }
    }

    fun showGlobalHomeSettings(activity: MainActivity, isBn: Boolean, onPickWallpaper: () -> Unit, onChanged: () -> Unit) {
        val opts = listOf("Change Special Code (4+ chars)", "Cloud Backup (Firebase)", "Wallpaper (Online / Gallery)", "Theme Color", "Language (BN / EN)")
        showDarkOptionSheet(activity, if (isBn) "অ্যাপ সেটিংস" else "App Settings", opts, -1) { w ->
            when (w) {
                0 -> showChangeSpecialCodeDialog(activity, isBn)
                1 -> SmartCloudBackup.showCloudBackupSheet(activity, isBn) { onChanged() }
                2 -> onPickWallpaper()
                3 -> { currentThemeIndex = (currentThemeIndex + 1) % themes.size; onChanged() }
                4 -> activity.toggleGlobalLanguageFromSettings()
            }
        }
    }
}
