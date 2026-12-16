package com.smart.webbrowser

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

class SmartWebAppAutoSave(
    private val activity: MainActivity,
    private val root: FrameLayout,
    private val getCurrentScreen: () -> String,
    private val getActiveWebAppWebView: (tabId: String) -> WebView?,
    private val runNoteJs: (js: String, onResult: ((String?) -> Unit)?) -> Unit,
    private val openNoteAtLine: (folderId: String, lineIndex: Int) -> Unit
) {
    private enum class Phase {
        NONE,
        POPUP_CARD,
        SCANNING_CIRCLE,
        EXTENDED_EDGE,
        SUCCESS_TICK,
        WARNING_EDGE,
        EDIT_CARD
    }

    private data class PendingRegistration(
        val tabId: String,
        val username: String,
        val referralUrl: String,
        val submitUrl: String,
        val timestampMs: Long
    )

    private data class SavedRecord(
        val tabId: String,
        val folderId: String,
        val folderName: String,
        var lineIndex: Int,
        var username: String,
        val regUrl: String
    )

    private val handler = Handler(Looper.getMainLooper())
    private val pendingByTab = mutableMapOf<String, PendingRegistration>()
    private val initialUrlByTab = mutableMapOf<String, String>()
    private val twoPartSuffixSecondLabels = setOf("co", "com", "net", "org", "edu", "gov", "ac", "ne", "or")

    private var phase = Phase.NONE
    private var activeRecord: SavedRecord? = null
    private var scanStartUrl = ""
    private var urlChangedDuringScan = false
    private var topInsetPx = 0

    private var overlayContainer: FrameLayout? = null
    private var pulseAnimator: ObjectAnimator? = null
    private var collapseRunnable: Runnable? = null
    private var scanPollRunnable: Runnable? = null
    private var phaseTimeoutRunnable: Runnable? = null
    private var hideSuccessRunnable: Runnable? = null

    fun setTopInset(topPx: Int) {
        if (topInsetPx != topPx) {
            topInsetPx = topPx
            if (phase == Phase.POPUP_CARD || phase == Phase.EDIT_CARD) {
                renderCurrentPhase()
            }
        }
    }

    fun handleBack(): Boolean {
        if (getCurrentScreen() == "webapp" && phase == Phase.EDIT_CARD) {
            enterRedWarningEdge()
            return true
        }
        return false
    }

    fun destroy() {
        cancelTimers()
        pendingByTab.clear()
        initialUrlByTab.clear()
        activeRecord = null
        phase = Phase.NONE
        overlayContainer = null
    }

    fun onScreenChanged(screen: String) {
        val box = overlayContainer ?: return
        box.visibility = if (screen == "webapp" && phase != Phase.NONE) View.VISIBLE else View.GONE
    }

    fun onTabOpened(tabId: String, rootUrl: String) {
        if (rootUrl.isNotBlank()) {
            initialUrlByTab[tabId] = rootUrl
        }
    }

    fun onTabClosed(tabId: String) {
        pendingByTab.remove(tabId)
        initialUrlByTab.remove(tabId)
        if (activeRecord?.tabId == tabId) {
            clearVerification()
        }
    }

    fun attachBridge(webView: WebView, getTabId: () -> String, getTabRootUrl: () -> String) {
        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun onPendingRegistration(username: String?, regUrl: String?, submitUrl: String?) {
                val u = username?.trim().orEmpty()
                if (u.isEmpty()) return
                val tid = getTabId()
                val rootU = getTabRootUrl()
                handler.post {
                    val chosenRegUrl = regUrl?.trim().takeIf { !it.isNullOrBlank() }
                        ?: initialUrlByTab[tid]
                        ?: rootU
                    pendingByTab[tid] = PendingRegistration(
                        tabId = tid,
                        username = u,
                        referralUrl = chosenRegUrl,
                        submitUrl = submitUrl?.trim().orEmpty(),
                        timestampMs = SystemClock.elapsedRealtime()
                    )
                }
            }

            @JavascriptInterface
            fun onSpaUrlChanged(newUrl: String?) {
                val u = newUrl?.trim().orEmpty()
                if (u.isEmpty() || u.startsWith("file://")) return
                val tid = getTabId()
                handler.post {
                    handleUrlObserved(tid, u, fromSpa = true)
                }
            }
        }, "AndroidWebAppAutoSave")
    }

    fun onPageStarted(tabId: String, url: String?) {
        if (url.isNullOrBlank() || url.startsWith("file://")) return
        if (!initialUrlByTab.containsKey(tabId)) {
            initialUrlByTab[tabId] = url
        }
        trackScanUrlChange(tabId, url)
    }

    fun onUrlVisited(tabId: String, url: String?) {
        if (url.isNullOrBlank() || url.startsWith("file://")) return
        trackScanUrlChange(tabId, url)
    }

    fun onPageFinished(tabId: String, webView: WebView?, url: String?, rootUrl: String) {
        if (webView == null || url.isNullOrBlank() || url.startsWith("file://")) return
        if (!initialUrlByTab.containsKey(tabId)) {
            initialUrlByTab[tabId] = rootUrl.ifBlank { url }
        }
        injectDetectorJs(webView, tabId, initialUrlByTab[tabId] ?: rootUrl)
        handleUrlObserved(tabId, url, fromSpa = false)
        if ((phase == Phase.SCANNING_CIRCLE || phase == Phase.EXTENDED_EDGE) && activeRecord?.tabId == tabId) {
            trackScanUrlChange(tabId, url)
            handler.postDelayed({ runSingleScreenTextCheck() }, 350L)
        }
    }

    private fun trackScanUrlChange(tabId: String, currentUrl: String) {
        if ((phase == Phase.SCANNING_CIRCLE || phase == Phase.EXTENDED_EDGE) && activeRecord?.tabId == tabId) {
            if (scanStartUrl.isNotEmpty() && !sameUrlIgnoringFragmentSlash(scanStartUrl, currentUrl)) {
                urlChangedDuringScan = true
            }
        }
    }

    private fun sameUrlIgnoringFragmentSlash(a: String, b: String): Boolean {
        val na = a.trim().trimEnd('/')
        val nb = b.trim().trimEnd('/')
        return na.equals(nb, ignoreCase = true)
    }

    private fun handleUrlObserved(tabId: String, newUrl: String, fromSpa: Boolean) {
        val pending = pendingByTab[tabId] ?: return
        if (SystemClock.elapsedRealtime() - pending.timestampMs > 90_000L) {
            pendingByTab.remove(tabId)
            return
        }
        if (pending.submitUrl.isNotBlank() && !sameUrlIgnoringFragmentSlash(pending.submitUrl, newUrl)) {
            pendingByTab.remove(tabId)
            val delayMs = if (fromSpa) 600L else 150L
            handler.postDelayed({
                commitRegistrationToSmartNote(pending, landedUrl = newUrl)
            }, delayMs)
        } else {
            trackScanUrlChange(tabId, newUrl)
        }
    }

    private fun extractFolderName(rawUrl: String): String {
        val host = try {
            Uri.parse(rawUrl).host.orEmpty().lowercase().trim().substringBefore(":")
        } catch (_: Exception) {
            ""
        }
        if (host.isBlank()) return "webapp"
        val parts = host.split(".").filter { it.isNotBlank() }
        if (parts.isEmpty()) return "webapp"
        if (parts.size == 1) return parts[0]
        if (parts.size >= 3 && parts.last().length == 2 && parts[parts.size - 2] in twoPartSuffixSecondLabels) {
            return parts[parts.size - 3]
        }
        return parts[parts.size - 2]
    }

    private fun commitRegistrationToSmartNote(pending: PendingRegistration, landedUrl: String) {
        val folderName = extractFolderName(pending.referralUrl.ifBlank { landedUrl })
        val js = buildSmartNoteUpsertJs(folderName, pending.referralUrl, pending.username)
        runNoteJs(js) { rawRes ->
            handler.post {
                val parsed = parseJsonResult(rawRes)
                if (parsed?.optBoolean("ok", false) == true) {
                    val folderId = parsed.optString("folderId")
                    val savedTitle = parsed.optString("folderTitle", folderName).ifBlank { folderName }
                    val lineIdx = parsed.optInt("lineIndex", 1)
                    startVerificationFlow(
                        SavedRecord(
                            tabId = pending.tabId,
                            folderId = folderId,
                            folderName = savedTitle,
                            lineIndex = lineIdx,
                            username = pending.username,
                            regUrl = pending.referralUrl
                        ),
                        landedUrl = landedUrl
                    )
                }
            }
        }
    }

    private fun parseJsonResult(raw: String?): JSONObject? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return try {
            var s = raw.trim()
            if (s.startsWith("\"") && s.endsWith("\"")) {
                s = JSONObject("{\"v\":$s}").getString("v")
            }
            JSONObject(s)
        } catch (_: Exception) {
            null
        }
    }

    private fun startVerificationFlow(record: SavedRecord, landedUrl: String) {
        cancelTimers()
        activeRecord = record
        scanStartUrl = landedUrl
        urlChangedDuringScan = false
        phase = Phase.POPUP_CARD
        renderCurrentPhase()

        val collapse = Runnable {
            if (phase == Phase.POPUP_CARD) {
                enterPhase1ScanningCircle()
            }
        }
        collapseRunnable = collapse
        handler.postDelayed(collapse, 3500L)
    }

    private fun enterPhase1ScanningCircle() {
        cancelTimers()
        val rec = activeRecord ?: return
        val curWv = getActiveWebAppWebView(rec.tabId)
        scanStartUrl = curWv?.url?.takeIf { it.isNotBlank() } ?: scanStartUrl
        urlChangedDuringScan = false
        phase = Phase.SCANNING_CIRCLE
        renderCurrentPhase()
        startPollingScreenText()

        val phase1End = Runnable {
            if (phase != Phase.SCANNING_CIRCLE) return@Runnable
            if (urlChangedDuringScan) {
                enterRedWarningEdge()
            } else {
                enterPhase2ExtendedEdge()
            }
        }
        phaseTimeoutRunnable = phase1End
        handler.postDelayed(phase1End, 30_000L)
    }

    private fun enterPhase2ExtendedEdge() {
        cancelTimers()
        phase = Phase.EXTENDED_EDGE
        renderCurrentPhase()
        startPollingScreenText()

        val phase2End = Runnable {
            if (phase == Phase.EXTENDED_EDGE) {
                enterRedWarningEdge()
            }
        }
        phaseTimeoutRunnable = phase2End
        handler.postDelayed(phase2End, 60_000L)
    }

    private fun enterSuccessTick() {
        cancelTimers()
        phase = Phase.SUCCESS_TICK
        renderCurrentPhase()
        val hide = Runnable {
            clearVerification()
        }
        hideSuccessRunnable = hide
        handler.postDelayed(hide, 2000L)
    }

    private fun enterRedWarningEdge() {
        cancelTimers()
        phase = Phase.WARNING_EDGE
        renderCurrentPhase()
    }

    private fun enterEditCard() {
        cancelTimers()
        phase = Phase.EDIT_CARD
        renderCurrentPhase()
    }

    private fun clearVerification() {
        cancelTimers()
        phase = Phase.NONE
        activeRecord = null
        overlayContainer?.let { box ->
            box.animate().alpha(0f).setDuration(220).withEndAction {
                try {
                    (box.parent as? ViewGroup)?.removeView(box)
                } catch (_: Exception) {}
                overlayContainer = null
            }.start()
        }
    }

    private fun cancelTimers() {
        collapseRunnable?.let { handler.removeCallbacks(it) }
        scanPollRunnable?.let { handler.removeCallbacks(it) }
        phaseTimeoutRunnable?.let { handler.removeCallbacks(it) }
        hideSuccessRunnable?.let { handler.removeCallbacks(it) }
        collapseRunnable = null
        scanPollRunnable = null
        phaseTimeoutRunnable = null
        hideSuccessRunnable = null
        pulseAnimator?.cancel()
        pulseAnimator = null
    }

    private fun startPollingScreenText() {
        runSingleScreenTextCheck()
        val poll = object : Runnable {
            override fun run() {
                if (phase != Phase.SCANNING_CIRCLE && phase != Phase.EXTENDED_EDGE) return
                runSingleScreenTextCheck()
                handler.postDelayed(this, if (phase == Phase.SCANNING_CIRCLE) 1200L else 1500L)
            }
        }
        scanPollRunnable = poll
        handler.postDelayed(poll, 1200L)
    }

    private fun runSingleScreenTextCheck() {
        if (phase != Phase.SCANNING_CIRCLE && phase != Phase.EXTENDED_EDGE) return
        val rec = activeRecord ?: return
        val wv = getActiveWebAppWebView(rec.tabId) ?: return
        if (getCurrentScreen() != "webapp") return
        val curUrl = wv.url.orEmpty()
        if (curUrl.isNotBlank()) trackScanUrlChange(rec.tabId, curUrl)
        val qUser = JSONObject.quote(rec.username)
        val checkJs = "(function(){try{" +
            "var u=$qUser.toLowerCase();if(!u)return '0';" +
            "var body=document.body;if(!body)return '0';" +
            "var txt=(body.innerText||body.textContent||'').toLowerCase();" +
            "if(txt.indexOf(u)!==-1)return '1';" +
            "var ins=document.querySelectorAll('input,textarea');" +
            "for(var i=0;i<ins.length;i++){" +
            "var el=ins[i];if(el.type==='password'||el.type==='hidden')continue;" +
            "if((el.value||'').toLowerCase().indexOf(u)!==-1)return '1';}" +
            "return '0';}catch(e){return '0';}})();"
        wv.evaluateJavascript(checkJs) { res ->
            if (res?.contains("1") == true && (phase == Phase.SCANNING_CIRCLE || phase == Phase.EXTENDED_EDGE)) {
                handler.post { enterSuccessTick() }
            }
        }
    }

    private fun ensureOverlayContainer(): FrameLayout {
        overlayContainer?.let { existing ->
            if (existing.parent == null) root.addView(existing)
            existing.animate().cancel()
            existing.alpha = 1f
            existing.visibility = if (getCurrentScreen() == "webapp") View.VISIBLE else View.GONE
            return existing
        }
        val box = FrameLayout(activity).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            visibility = if (getCurrentScreen() == "webapp") View.VISIBLE else View.GONE
        }
        root.addView(box)
        overlayContainer = box
        return box
    }

    private fun renderCurrentPhase() {
        val rec = activeRecord ?: return
        if (phase == Phase.NONE) return
        val container = ensureOverlayContainer()
        container.removeAllViews()
        pulseAnimator?.cancel()
        pulseAnimator = null

        val d = activity.resources.displayMetrics.density
        val isBn = SmartProFeatures.isBn(activity)

        when (phase) {
            Phase.POPUP_CARD -> {
                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding((12 * d).toInt(), (9 * d).toInt(), (14 * d).toInt(), (9 * d).toInt())
                    elevation = 10 * d
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 15 * d
                        setColor(Color.parseColor("#F2181C26"))
                        setStroke((1.3f * d).toInt(), Color.parseColor("#E6F59E0B"))
                    }
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    ).apply {
                        topMargin = topInsetPx + (10 * d).toInt()
                        leftMargin = (18 * d).toInt()
                        rightMargin = (18 * d).toInt()
                    }
                }

                val iconWrap = FrameLayout(activity).apply {
                    layoutParams = LinearLayout.LayoutParams((32 * d).toInt(), (32 * d).toInt()).apply {
                        marginEnd = (10 * d).toInt()
                    }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 9 * d
                        setColor(Color.parseColor("#29F59E0B"))
                        setStroke((1 * d).toInt(), Color.parseColor("#66F59E0B"))
                    }
                    addView(ImageView(activity).apply {
                        setImageDrawable(noteBadgeIcon(Color.parseColor("#FBBF24")))
                        layoutParams = FrameLayout.LayoutParams((18 * d).toInt(), (18 * d).toInt(), Gravity.CENTER)
                    })
                }

                val textCol = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }

                val lineOne = TextView(activity).apply {
                    text = "\uD83D\uDCC1 Folder: ${rec.folderName} • Line #${rec.lineIndex + 1}"
                    setTextColor(Color.parseColor("#E2E8F0"))
                    textSize = 11.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    maxWidth = (235 * d).toInt()
                }
                val lineTwo = TextView(activity).apply {
                    text = "\uD83D\uDC64 User: ${rec.username}"
                    setTextColor(Color.parseColor("#FCD34D"))
                    textSize = 13.5f
                    setTypeface(typeface, Typeface.BOLD)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    maxWidth = (235 * d).toInt()
                }

                textCol.addView(lineOne)
                textCol.addView(lineTwo)
                card.addView(iconWrap)
                card.addView(textCol)
                card.setOnClickListener {
                    val fid = rec.folderId
                    val lIdx = rec.lineIndex
                    clearVerification()
                    openNoteAtLine(fid, lIdx)
                }

                card.alpha = 0f
                card.translationY = -18 * d
                container.addView(card)
                card.animate().alpha(1f).translationY(0f).setDuration(240).start()
            }

            Phase.SCANNING_CIRCLE -> {
                val bubble = FrameLayout(activity).apply {
                    elevation = 10 * d
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#F2181C26"))
                        setStroke((2f * d).toInt(), Color.parseColor("#FFF59E0B"))
                    }
                    layoutParams = FrameLayout.LayoutParams(
                        (46 * d).toInt(),
                        (46 * d).toInt(),
                        Gravity.END or Gravity.CENTER_VERTICAL
                    ).apply {
                        marginEnd = (10 * d).toInt()
                    }
                }
                val icon = ImageView(activity).apply {
                    setImageDrawable(searchIcon(Color.parseColor("#FBBF24")))
                    layoutParams = FrameLayout.LayoutParams((22 * d).toInt(), (22 * d).toInt(), Gravity.CENTER)
                }
                bubble.addView(icon)
                bubble.setOnClickListener {
                    Toast.makeText(
                        activity,
                        if (isBn) "স্ক্রিনে '${rec.username}' খোঁজা হচ্ছে..." else "Scanning screen for '${rec.username}'...",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                bubble.scaleX = 0.5f
                bubble.scaleY = 0.5f
                bubble.alpha = 0f
                container.addView(bubble)
                bubble.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(260).withEndAction {
                    startPulse(bubble, 1.0f, 1.09f)
                }.start()
            }

            Phase.EXTENDED_EDGE -> {
                val pill = FrameLayout(activity).apply {
                    elevation = 10 * d
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadii = floatArrayOf(16 * d, 16 * d, 0f, 0f, 0f, 0f, 16 * d, 16 * d)
                        setColor(Color.parseColor("#F2181C26"))
                        setStroke((1.8f * d).toInt(), Color.parseColor("#FF38BDF8"))
                    }
                    layoutParams = FrameLayout.LayoutParams(
                        (30 * d).toInt(),
                        (64 * d).toInt(),
                        Gravity.END or Gravity.CENTER_VERTICAL
                    )
                }
                val icon = ImageView(activity).apply {
                    setImageDrawable(searchIcon(Color.parseColor("#38BDF8")))
                    layoutParams = FrameLayout.LayoutParams((18 * d).toInt(), (18 * d).toInt(), Gravity.CENTER)
                }
                pill.addView(icon)
                pill.setOnClickListener {
                    Toast.makeText(
                        activity,
                        if (isBn) "অতিরিক্ত স্ক্যানিং চলছে (১ মি.)..." else "Extended scanning active (1m)...",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                container.addView(pill)
                startPulse(icon, 0.88f, 1.15f)
            }

            Phase.SUCCESS_TICK -> {
                val badge = FrameLayout(activity).apply {
                    elevation = 10 * d
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#F216A34A"))
                        setStroke((2f * d).toInt(), Color.parseColor("#FF86EFAC"))
                    }
                    layoutParams = FrameLayout.LayoutParams(
                        (44 * d).toInt(),
                        (44 * d).toInt(),
                        Gravity.END or Gravity.CENTER_VERTICAL
                    ).apply {
                        marginEnd = (10 * d).toInt()
                    }
                }
                val check = ImageView(activity).apply {
                    setImageDrawable(checkIcon(Color.WHITE))
                    layoutParams = FrameLayout.LayoutParams((22 * d).toInt(), (22 * d).toInt(), Gravity.CENTER)
                }
                badge.addView(check)
                badge.scaleX = 0.7f
                badge.scaleY = 0.7f
                container.addView(badge)
                badge.animate().scaleX(1.06f).scaleY(1.06f).setDuration(200).start()
            }

            Phase.WARNING_EDGE -> {
                val pill = FrameLayout(activity).apply {
                    elevation = 10 * d
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadii = floatArrayOf(15 * d, 15 * d, 0f, 0f, 0f, 0f, 15 * d, 15 * d)
                        setColor(Color.parseColor("#F5DC2626"))
                        setStroke((1.6f * d).toInt(), Color.parseColor("#FFFCA5A5"))
                    }
                    layoutParams = FrameLayout.LayoutParams(
                        (26 * d).toInt(),
                        (68 * d).toInt(),
                        Gravity.END or Gravity.CENTER_VERTICAL
                    )
                }
                val bang = TextView(activity).apply {
                    text = "!"
                    setTextColor(Color.WHITE)
                    textSize = 16f
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                pill.addView(bang)
                pill.setOnClickListener { enterEditCard() }
                container.addView(pill)
                startPulse(pill, 0.94f, 1.04f)
            }

            Phase.EDIT_CARD -> {
                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding((14 * d).toInt(), (11 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
                    elevation = 12 * d
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 16 * d
                        setColor(Color.parseColor("#F5181C26"))
                        setStroke((1.4f * d).toInt(), Color.parseColor("#E6EF4444"))
                    }
                    layoutParams = FrameLayout.LayoutParams(
                        (310 * d).toInt(),
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    ).apply {
                        topMargin = topInsetPx + (12 * d).toInt()
                    }
                }

                val hdrRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                val hdrTxt = TextView(activity).apply {
                    text = "\uD83D\uDCC1 Folder: ${rec.folderName} • Line #${rec.lineIndex + 1}"
                    setTextColor(Color.parseColor("#FCA5A5"))
                    textSize = 12f
                    setTypeface(typeface, Typeface.BOLD)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val closeBtn = TextView(activity).apply {
                    text = "✕"
                    setTextColor(Color.parseColor("#94A3B8"))
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setPadding((8 * d).toInt(), (2 * d).toInt(), (4 * d).toInt(), (2 * d).toInt())
                    setOnClickListener { enterRedWarningEdge() }
                }
                hdrRow.addView(hdrTxt)
                hdrRow.addView(closeBtn)

                val subHint = TextView(activity).apply {
                    text = if (isBn) "স্ক্রিনে ইউজারনেম মেলেনি — প্রয়োজনে সংশোধন করে সেভ করুন:" else "Username not found on screen — edit & save:"
                    setTextColor(Color.parseColor("#CBD5E1"))
                    textSize = 11f
                    setPadding(0, (3 * d).toInt(), 0, (8 * d).toInt())
                }

                val inputRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }

                val et = EditText(activity).apply {
                    setText(rec.username)
                    setSelection(rec.username.length)
                    setTextColor(Color.WHITE)
                    setHintTextColor(Color.parseColor("#64748B"))
                    hint = if (isBn) "নতুন ইউজারনেম" else "Username"
                    textSize = 13.5f
                    isSingleLine = true
                    imeOptions = EditorInfo.IME_ACTION_DONE
                    setPadding((10 * d).toInt(), (7 * d).toInt(), (10 * d).toInt(), (7 * d).toInt())
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 10 * d
                        setColor(Color.parseColor("#1FFFFFFF"))
                        setStroke((1 * d).toInt(), Color.parseColor("#44FFFFFF"))
                    }
                    layoutParams = LinearLayout.LayoutParams(0, (38 * d).toInt(), 1f).apply {
                        marginEnd = (8 * d).toInt()
                    }
                }

                val saveBtn = TextView(activity).apply {
                    text = if (isBn) "Save" else "Save"
                    setTextColor(Color.parseColor("#0F172A"))
                    textSize = 12.5f
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setPadding((14 * d).toInt(), 0, (14 * d).toInt(), 0)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 10 * d
                        setColor(Color.parseColor("#22C55E"))
                    }
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (38 * d).toInt())
                }

                fun performEditSave() {
                    val updated = et.text.toString().trim()
                    if (updated.isEmpty()) {
                        Toast.makeText(
                            activity,
                            if (isBn) "ইউজারনেম খালি রাখা যাবে না" else "Enter a username",
                            Toast.LENGTH_SHORT
                        ).show()
                        return
                    }
                    try {
                        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.hideSoftInputFromWindow(et.windowToken, 0)
                    } catch (_: Exception) {}

                    val oldUser = rec.username
                    val editJs = buildSmartNoteEditJs(rec.folderId, rec.lineIndex, oldUser, updated)
                    runNoteJs(editJs) { rawRes ->
                        handler.post {
                            val parsed = parseJsonResult(rawRes)
                            if (parsed?.optBoolean("ok", false) == true) {
                                rec.username = updated
                                rec.lineIndex = parsed.optInt("lineIndex", rec.lineIndex)
                                Toast.makeText(
                                    activity,
                                    if (isBn) "Smart Note-এ আপডেট হয়েছে" else "Updated in Smart Note",
                                    Toast.LENGTH_SHORT
                                ).show()
                                clearVerification()
                            } else {
                                Toast.makeText(
                                    activity,
                                    if (isBn) "আপডেট করা যায়নি" else "Could not update",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                }

                saveBtn.setOnClickListener { performEditSave() }
                et.setOnEditorActionListener { _, actionId, _ ->
                    if (actionId == EditorInfo.IME_ACTION_DONE) {
                        performEditSave()
                        true
                    } else false
                }

                inputRow.addView(et)
                inputRow.addView(saveBtn)
                card.addView(hdrRow)
                card.addView(subHint)
                card.addView(inputRow)
                container.addView(card)
            }

            Phase.NONE -> Unit
        }
    }

    private fun startPulse(target: View, minScale: Float, maxScale: Float) {
        pulseAnimator?.cancel()
        pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
            target,
            PropertyValuesHolder.ofFloat(View.SCALE_X, minScale, maxScale),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, minScale, maxScale)
        ).apply {
            duration = 850L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }

    private fun noteBadgeIcon(color: Int): Drawable = object : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 2f * activity.resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            canvas.save()
            canvas.translate(b.left.toFloat(), b.top.toFloat())
            val path = Path().apply {
                moveTo(w * 0.22f, h * 0.14f)
                lineTo(w * 0.72f, h * 0.14f)
                lineTo(w * 0.82f, h * 0.26f)
                lineTo(w * 0.82f, h * 0.86f)
                lineTo(w * 0.22f, h * 0.86f)
                close()
                moveTo(w * 0.36f, h * 0.42f); lineTo(w * 0.68f, h * 0.42f)
                moveTo(w * 0.36f, h * 0.60f); lineTo(w * 0.68f, h * 0.60f)
            }
            canvas.drawPath(path, p)
            canvas.restore()
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private fun searchIcon(color: Int): Drawable = object : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 2.1f * activity.resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            canvas.save()
            canvas.translate(b.left.toFloat(), b.top.toFloat())
            canvas.drawCircle(w * 0.44f, h * 0.44f, w * 0.27f, p)
            canvas.drawLine(w * 0.64f, h * 0.64f, w * 0.86f, h * 0.86f, p)
            canvas.restore()
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private fun checkIcon(color: Int): Drawable = object : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 2.6f * activity.resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            canvas.save()
            canvas.translate(b.left.toFloat(), b.top.toFloat())
            val path = Path().apply {
                moveTo(w * 0.18f, h * 0.52f)
                lineTo(w * 0.42f, h * 0.76f)
                lineTo(w * 0.84f, h * 0.26f)
            }
            canvas.drawPath(path, p)
            canvas.restore()
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private fun injectDetectorJs(webView: WebView, tabId: String, initialRootUrl: String) {
        val qRoot = JSONObject.quote(initialRootUrl)
        val js = "(function(){" +
            "if(!window.AndroidWebAppAutoSave)return;" +
            "if(window.__swAutoRegInstalled)return;" +
            "window.__swAutoRegInstalled=true;" +
            "var TAB_ROOT=$qRoot;" +
            "var activeRegUrl='';" +
            "var lastTypedUser='';" +
            "function isRegUrl(u){" +
            "if(!u)return false;var low=String(u).toLowerCase();" +
            "if(/[?&](r|ref|invite|register|signup|join)=/i.test(low))return true;" +
            "if(/\\b(invite|register|signup|sign-up|sign_up|join)\\b/i.test(low))return true;" +
            "var qi=low.indexOf('?');if(qi!==-1&&qi<low.length-1){var qp=low.slice(qi+1).split('#')[0].trim();if(qp.length>0)return true;}" +
            "var hi=low.indexOf('#');if(hi!==-1){var hq=low.slice(hi+1);var hqi=hq.indexOf('?');if(hqi!==-1&&hqi<hq.length-1)return true;}" +
            "return false;}" +
            "function isLoginPath(u){return /\\b(login|signin|sign-in|sign_in)\\b/i.test(String(u||''));}" +
            "function refreshTrackedRegUrl(){var cur=location.href||'';if(isRegUrl(cur))activeRegUrl=cur;else if(!activeRegUrl&&isRegUrl(TAB_ROOT))activeRegUrl=TAB_ROOT;}" +
            "refreshTrackedRegUrl();" +
            "function isVis(el){if(!el||el.disabled)return false;var st=getComputedStyle(el);" +
            "if(st.display==='none'||st.visibility==='hidden'||parseFloat(st.opacity)===0)return false;" +
            "var r=el.getBoundingClientRect();return r.width>4&&r.height>4;}" +
            "function getVisiblePasswords(scope){var res=[];var list=(scope||document).querySelectorAll('input[type=\"password\"]');" +
            "for(var i=0;i<list.length;i++){if(isVis(list[i]))res.push(list[i]);}return res;}" +
            "function isRegContext(scope){" +
            "refreshTrackedRegUrl();" +
            "var pws=getVisiblePasswords(scope);if(pws.length===0&&scope&&scope!==document)pws=getVisiblePasswords(document);" +
            "if(pws.length===0)return{ok:false,pws:pws};" +
            "var cur=location.href||'';" +
            "if(isRegUrl(cur))return{ok:true,pws:pws,url:cur};" +
            "if(pws.length>=2)return{ok:true,pws:pws,url:(activeRegUrl||cur)};" +
            "if(pws.length===1){if(isRegUrl(TAB_ROOT)&&!isLoginPath(cur))return{ok:true,pws:pws,url:(activeRegUrl||TAB_ROOT)};return{ok:false,pws:pws};}" +
            "return{ok:false,pws:pws};}" +
            "function findFirstInputBefore(scope,firstPw){" +
            "var list=(scope||document).querySelectorAll('input');" +
            "for(var i=0;i<list.length;i++){var el=list[i];var tp=(el.type||'text').toLowerCase();" +
            "if(tp==='password'||tp==='hidden'||tp==='checkbox'||tp==='radio'||tp==='submit'||tp==='button'||tp==='reset'||tp==='file'||tp==='image')continue;" +
            "if(el.readOnly||!isVis(el))continue;" +
            "if(firstPw&&!(el.compareDocumentPosition(firstPw)&4))continue;" +
            "return el;}return null;}" +
            "function captureFromScope(scope){" +
            "var ctx=isRegContext(scope);if(!ctx.ok||!ctx.pws.length)return null;" +
            "var firstIn=findFirstInputBefore(scope,ctx.pws[0]);" +
            "if(!firstIn&&scope!==document)firstIn=findFirstInputBefore(document,ctx.pws[0]);" +
            "var val=firstIn?(firstIn.value||'').trim():'';" +
            "if(!val&&lastTypedUser)val=lastTypedUser;" +
            "if(!val)return null;" +
            "return{user:val,regUrl:(ctx.url||activeRegUrl||TAB_ROOT||location.href)};}" +
            "document.addEventListener('input',function(e){var t=e.target;if(!t||t.tagName!=='INPUT')return;" +
            "var scope=t.form||document;var ctx=isRegContext(scope);if(!ctx.ok||!ctx.pws.length)return;" +
            "var firstIn=findFirstInputBefore(scope,ctx.pws[0]);" +
            "if(firstIn===t){lastTypedUser=(t.value||'').trim();}},true);" +
            "document.addEventListener('submit',function(e){" +
            "var form=e.target;var cap=captureFromScope(form||document);" +
            "if(cap){window.AndroidWebAppAutoSave.onPendingRegistration(cap.user,cap.regUrl,location.href);}},true);" +
            "document.addEventListener('click',function(e){" +
            "var el=e.target;if(!el||!el.closest)return;" +
            "if(el.tagName==='INPUT'&&el.type!=='submit'&&el.type!=='button')return;" +
            "if(el.tagName==='SELECT'||el.tagName==='TEXTAREA'||el.tagName==='LABEL')return;" +
            "var btn=el.closest('button,input[type=\"submit\"],input[type=\"button\"],[role=\"button\"],a,.btn,.submit,[class*=\"submit\"],[class*=\"btn\"]');" +
            "if(!btn)return;" +
            "var txt=((btn.innerText||btn.value||btn.getAttribute('aria-label')||'')+' '+(btn.className||'')).toLowerCase();" +
            "if(/\\b(eye|toggle|show|hide|clear|close|cancel|back|forgot|login|signin|sign-in|sign_in|privacy|terms)\\b/.test(txt))return;" +
            "var scope=btn.form||btn.closest('form')||document;" +
            "var ctx=isRegContext(scope);if(!ctx.ok||!ctx.pws.length)return;" +
            "var hasPw=false;for(var i=0;i<ctx.pws.length;i++){if((ctx.pws[i].value||'').length>0){hasPw=true;break;}}" +
            "if(!hasPw&&btn.type!=='submit'&&btn.tagName!=='BUTTON'&&btn.tagName!=='INPUT')return;" +
            "var cap=captureFromScope(scope);" +
            "if(cap){window.AndroidWebAppAutoSave.onPendingRegistration(cap.user,cap.regUrl,location.href);}},true);" +
            "document.addEventListener('keydown',function(e){if(e.key!=='Enter')return;var t=e.target;" +
            "if(!t||t.tagName!=='INPUT')return;var scope=t.form||t.closest('form')||document;" +
            "var ctx=isRegContext(scope);if(!ctx.ok||!ctx.pws.length)return;" +
            "var hasPw=false;for(var i=0;i<ctx.pws.length;i++){if((ctx.pws[i].value||'').length>0){hasPw=true;break;}}" +
            "if(!hasPw)return;var cap=captureFromScope(scope);" +
            "if(cap){window.AndroidWebAppAutoSave.onPendingRegistration(cap.user,cap.regUrl,location.href);}},true);" +
            "function notifyUrl(){refreshTrackedRegUrl();try{window.AndroidWebAppAutoSave.onSpaUrlChanged(location.href);}catch(e){}}" +
            "var op=history.pushState;history.pushState=function(){var r=op.apply(this,arguments);notifyUrl();return r;};" +
            "var or=history.replaceState;history.replaceState=function(){var r=or.apply(this,arguments);notifyUrl();return r;};" +
            "window.addEventListener('hashchange',notifyUrl);" +
            "window.addEventListener('popstate',notifyUrl);" +
            "})();"
        webView.evaluateJavascript(js, null)
    }

    private fun buildSmartNoteUpsertJs(folderTitle: String, regUrl: String, username: String): String {
        val qFolder = JSONObject.quote(folderTitle)
        val qUrl = JSONObject.quote(regUrl)
        val qUser = JSONObject.quote(username)
        return "(function(){try{" +
            "var folderTitle=$qFolder;" +
            "var regUrl=$qUrl;" +
            "var username=$qUser;" +
            "var stamp=(typeof getNowStamp==='function')?getNowStamp():new Date().toLocaleString();" +
            "function normUrl(u){u=String(u||'').trim();if(u.endsWith('/')&&u.indexOf('?')===-1&&u.indexOf('#')===-1)u=u.slice(0,-1);return u;}" +
            "var targetNorm=normUrl(regUrl);" +
            "var note=null;" +
            "for(var i=0;i<notes.length;i++){if((notes[i].title||'').trim().toLowerCase()===folderTitle.toLowerCase()){note=notes[i];break;}}" +
            "var targetIdx=0;" +
            "if(!note){" +
            "note={id:String(Date.now()),title:folderTitle,pinned:false,hidden:false,items:[" +
            "{text:regUrl,marked:false,boxPin:true,folderPin:false,emoji:'',note:'',time:stamp}," +
            "{text:username,marked:false,boxPin:false,folderPin:false,emoji:'',note:'',time:stamp}" +
            "]};" +
            "notes.unshift(note);targetIdx=1;" +
            "}else{" +
            "if(!Array.isArray(note.items))note.items=[];" +
            "var linkIdx=-1;" +
            "for(var j=0;j<note.items.length;j++){if(normUrl(note.items[j].text)===targetNorm){linkIdx=j;break;}}" +
            "if(linkIdx!==-1){" +
            "var insIdx=linkIdx+1;" +
            "while(insIdx<note.items.length){var it=note.items[insIdx];var txt=String((it&&it.text)||'').trim();" +
            "if(it.boxPin||/^https?:\\/\\/\\S+/i.test(txt))break;insIdx++;}" +
            "note.items.splice(insIdx,0,{text:username,marked:false,boxPin:false,folderPin:false,emoji:'',note:'',time:stamp});" +
            "targetIdx=insIdx;" +
            "}else{" +
            "note.items.push({text:regUrl,marked:false,boxPin:true,folderPin:false,emoji:'',note:'',time:stamp});" +
            "note.items.push({text:username,marked:false,boxPin:false,folderPin:false,emoji:'',note:'',time:stamp});" +
            "targetIdx=note.items.length-1;" +
            "}}" +
            "if(typeof saveAll==='function')saveAll();else localStorage.setItem('smartCopyNotes',JSON.stringify(notes));" +
            "localStorage.setItem('smartNoteResumeState',JSON.stringify({noteId:String(note.id),slide:Math.floor(targetIdx/100),scrollY:0,draft:'',inBrowser:false,browserUrl:''}));" +
            "if(typeof currentNoteId!=='undefined'&&currentNoteId===note.id&&typeof renderNoteItems==='function'){renderNoteItems(targetIdx);}" +
            "else if(typeof renderHome==='function'){renderHome();}" +
            "return JSON.stringify({ok:true,folderId:String(note.id),folderTitle:String(note.title),lineIndex:targetIdx});" +
            "}catch(e){return JSON.stringify({ok:false,err:String(e)});}})();"
    }

    private fun buildSmartNoteEditJs(folderId: String, lineIndex: Int, oldUser: String, newUser: String): String {
        val qFolderId = JSONObject.quote(folderId)
        val qOld = JSONObject.quote(oldUser)
        val qNew = JSONObject.quote(newUser)
        return "(function(){try{" +
            "var folderId=$qFolderId;var lineIdx=$lineIndex;var oldUser=$qOld;var newUser=$qNew;" +
            "var note=null;" +
            "for(var i=0;i<notes.length;i++){if(String(notes[i].id)===String(folderId)){note=notes[i];break;}}" +
            "if(!note||!Array.isArray(note.items))return JSON.stringify({ok:false});" +
            "var idx=lineIdx;" +
            "if(idx<0||idx>=note.items.length||String(note.items[idx].text||'').trim()!==oldUser){" +
            "var found=-1;for(var k=note.items.length-1;k>=0;k--){if(String(note.items[k].text||'').trim()===oldUser){found=k;break;}}" +
            "if(found!==-1)idx=found;}" +
            "if(idx>=0&&idx<note.items.length){" +
            "note.items[idx].text=newUser;" +
            "if(typeof saveAll==='function')saveAll();else localStorage.setItem('smartCopyNotes',JSON.stringify(notes));" +
            "if(typeof currentNoteId!=='undefined'&&currentNoteId===note.id&&typeof renderNoteItems==='function'){renderNoteItems(idx);}" +
            "else if(typeof renderHome==='function'){renderHome();}" +
            "return JSON.stringify({ok:true,lineIndex:idx});}" +
            "return JSON.stringify({ok:false});" +
            "}catch(e){return JSON.stringify({ok:false});}})();"
    }
}
