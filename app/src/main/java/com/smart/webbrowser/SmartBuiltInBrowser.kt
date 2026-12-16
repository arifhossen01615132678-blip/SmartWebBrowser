package com.smart.webbrowser

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.PopupWindow

import android.webkit.CookieManager
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.PathParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

object SmartBuiltInBrowser {

    data class BrowserChromeCallbacks(
        val onNavigate: (String) -> Unit,
        val onBack: () -> Unit,
                val onGoHome: () -> Unit = {},

        val onForward: () -> Unit,
        val onReload: () -> Unit,
        val onOpenTabs: () -> Unit,
        val onNewTab: (Boolean) -> Unit,
        val onToggleDesktop: () -> Unit,
        val onToggleTrackpad: () -> Unit,
        val onClearSiteData: () -> Unit,
        val onPickExternalBrowser: () -> Unit,
        val onSettingsChanged: () -> Unit,
        val onShareUrl: (String) -> Unit,
        val getCurrentTabInfo: () -> Triple<String, String, Boolean>, // url, title, isIncognito
        val getCurrentWebView: () -> WebView?,
        val getTabCount: () -> Int,
        val onChromeBarVisibilityChanged: (Boolean, Int) -> Unit = { _, _ -> }
    )

    private fun boldNavVector(
        ctx: Context,
        pathData: String,
        strokeColor: Int,
        strokeW: Float = 2.7f,
        fillColor: Int? = null
    ): BitmapDrawable {
        val bmp = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.scale(3f, 3f)
        val path = PathParser.createPathFromPathData(pathData)
        if (fillColor != null) {
            val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                style = Paint.Style.FILL
            }
            cv.drawPath(path, fp)
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = strokeColor
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        cv.drawPath(path, p)
        return BitmapDrawable(ctx.resources, bmp)
    }

    fun buildBrowserContainer(
        activity: MainActivity,
        callbacks: BrowserChromeCallbacks,
        onChromeReady: (
            webHost: FrameLayout,
            updateHeader: (url: String, title: String, isIncognito: Boolean, canBack: Boolean, canFwd: Boolean, progress: Int) -> Unit,
            showDetectedVideo: (DetectedVideo) -> Unit,
            openMenu: () -> Unit,
            setBarVisible: (Boolean) -> Unit,
            setBarBottomOffset: (offsetPx: Int, animate: Boolean) -> Unit
        ) -> Unit
    ): View {
        val d = activity.resources.displayMetrics.density
        val isBn = SmartProFeatures.isBn(activity)
        val pal = SmartProFeatures.palette(activity)

        val root = FrameLayout(activity).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val webStack = FrameLayout(activity).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val webHost = FrameLayout(activity).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Find in Page Bar
        val findBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = SmartProFeatures.makeCard(pal.surface, 16 * d, pal.border, (1 * d).toInt())
            setPadding((10 * d).toInt(), (6 * d).toInt(), (10 * d).toInt(), (6 * d).toInt())
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (48 * d).toInt(),
                Gravity.TOP
            ).apply {
                setMargins(
                    (10 * d).toInt(),
                    if (SmartProFeatures.browserBarBottom) (8 * d).toInt() else (62 * d).toInt(),
                    (10 * d).toInt(),
                    0
                )
            }
        }
        val etFind = EditText(activity).apply {
            hint = if (isBn) "পেজে খুঁজুন..." else "Find in page..."
            setTextColor(pal.textPrimary)
            setHintTextColor(pal.textSecondary)
            textSize = 13f
            background = null
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tvFindCount = TextView(activity).apply {
            text = "0/0"
            setTextColor(pal.textSecondary)
            textSize = 11.5f
            setPadding((6 * d).toInt(), 0, (6 * d).toInt(), 0)
        }
        fun makeFindBtn(label: String, onTap: () -> Unit): TextView = TextView(activity).apply {
            text = label
            setTextColor(pal.accent)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding((9 * d).toInt(), (5 * d).toInt(), (9 * d).toInt(), (5 * d).toInt())
            setOnClickListener { onTap() }
        }
        findBar.addView(etFind)
        findBar.addView(tvFindCount)
        findBar.addView(makeFindBtn("▲") { callbacks.getCurrentWebView()?.findNext(false) })
        findBar.addView(makeFindBtn("▼") { callbacks.getCurrentWebView()?.findNext(true) })
        findBar.addView(makeFindBtn("✕") {
            callbacks.getCurrentWebView()?.clearMatches()
            etFind.setText("")
            findBar.visibility = View.GONE
        })
        etFind.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {
                val q = s?.toString().orEmpty()
                val wv = callbacks.getCurrentWebView() ?: return
                if (q.isEmpty()) {
                    wv.clearMatches()
                    tvFindCount.text = "0/0"
                } else {
                    wv.setFindListener { active, total, _ ->
                        tvFindCount.text = if (total == 0) "0/0" else "${active + 1}/$total"
                    }
                    wv.findAllAsync(q)
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        // Floating Video Sniffer Badge
        var latestVideo: DetectedVideo? = null
        val videoBadge = TextView(activity).apply {
            visibility = View.GONE
            text = if (isBn) "ভিডিও পাওয়া গেছে" else "Video Ready"
            setTextColor(pal.accentText)
            textSize = 12f
            background = SmartProFeatures.makeAccentPill(activity, 99 * d)
            setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            ).apply {
                setMargins(
                    0,
                    0,
                    (14 * d).toInt(),
                    if (SmartProFeatures.browserBarBottom) (70 * d).toInt() else (14 * d).toInt()
                )
            }
            setOnClickListener {
                val vid = latestVideo ?: return@setOnClickListener
                showVideoActionSheet(activity, vid, isBn)
            }
        }

        webStack.addView(webHost)
        webStack.addView(findBar)
        webStack.addView(videoBadge)

        // Browser Top/Bottom Floating Chrome Bar
        val chromeBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartProFeatures.makeCard(pal.surface, 0f, null)
            setPadding((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                if (SmartProFeatures.browserBarBottom) Gravity.BOTTOM else Gravity.TOP
            )
        }

        val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (2.5f * d).toInt()).apply {
                bottomMargin = (4 * d).toInt()
            }
        }

        val addressRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (42 * d).toInt())
        }

        val tvStatusBadge = TextView(activity).apply {
            text = "●"
            setTextColor(pal.accent)
            textSize = 11.5f
            gravity = Gravity.CENTER
            setPadding((7 * d).toInt(), 0, (4 * d).toInt(), 0)
        }

        val etUrl = EditText(activity).apply {
            hint = if (isBn) "সার্চ / লিংক..." else "Search or URL..."
            setTextColor(pal.textPrimary)
            setHintTextColor(pal.textSecondary)
            textSize = 13f
            background = null
            isSingleLine = true
            setSelectAllOnFocus(true)
            setPadding((2 * d).toInt(), 0, (6 * d).toInt(), 0)
            imeOptions = EditorInfo.IME_ACTION_GO
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            setOnEditorActionListener { v, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.hideSoftInputFromWindow(v.windowToken, 0)
                    val q = text.toString().trim()
                    if (q.isNotEmpty()) {
                        clearFocus()
                        callbacks.onNavigate(q)
                    }
                    true
                } else false
            }
        }

        val urlPill = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = SmartProFeatures.makeCard(Color.parseColor("#12FFFFFF"), 99 * d, pal.border, (1 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, (38 * d).toInt(), 1f)
            addView(tvStatusBadge)
            addView(etUrl)
        }

        val starPath = "M12 3l2.9 5.9 6.5.9-4.7 4.6 1.1 6.5L12 17.8l-5.8 3.1 1.1-6.5L2.6 9.8l6.5-.9Z"
        val reloadPath = "M20 12a8 8 0 1 1-2.34-5.66M20 4v5h-5"
        val backPath = "M15.5 5l-7 7 7 7"
        val homePath = "M3 10.5L12 3l9 7.5M5 9.5V20h14V9.5"
        val fwdPath = "M8.5 5l7 7-7 7"

        fun boldIconBtn(path: String, wDp: Int = 27, padDp: Int = 5, marginStartDp: Int = 0, marginEndDp: Int = 0, onTap: ImageView.() -> Unit) =
            ImageView(activity).apply {
                setImageDrawable(boldNavVector(activity, path, Color.WHITE, 2.7f))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding((padDp * d).toInt(), (padDp * d).toInt(), (padDp * d).toInt(), (padDp * d).toInt())
                layoutParams = LinearLayout.LayoutParams((wDp * d).toInt(), (36 * d).toInt()).apply {
                    marginStart = (marginStartDp * d).toInt()
                    marginEnd = (marginEndDp * d).toInt()
                }
                setOnClickListener { this.onTap() }
            }

        val btnBackMini = boldIconBtn(backPath, wDp = 26, padDp = 5) { callbacks.onBack() }
        val btnHomeMini = boldIconBtn(homePath, wDp = 27, padDp = 5) { callbacks.onGoHome() }
        val btnFwdMini = boldIconBtn(fwdPath, wDp = 26, padDp = 5, marginEndDp = 4) { callbacks.onForward() }

        val btnStar = boldIconBtn(starPath, wDp = 32, padDp = 6, marginStartDp = 6) {
            val (u, t, _) = callbacks.getCurrentTabInfo()
            if (u.isNotBlank()) {
                val added = SmartProFeatures.toggleBookmark(activity, t, u)
                val curPal = SmartProFeatures.palette(activity)
                setImageDrawable(
                    if (added) boldNavVector(activity, starPath, curPal.accent, 2.5f, curPal.accent)
                    else boldNavVector(activity, starPath, Color.WHITE, 2.6f)
                )
                Toast.makeText(
                    activity,
                    if (added) (if (isBn) "বুকমার্ক সেভ হয়েছে" else "Bookmarked")
                    else (if (isBn) "বুকমার্ক সরানো হয়েছে" else "Bookmark removed"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        val btnReloadInline = boldIconBtn(reloadPath, wDp = 32, padDp = 6, marginStartDp = 4) {
            callbacks.onReload()
        }

        val btnTabCount = TextView(activity).apply {
            text = "1"
            setTextColor(Color.WHITE)
            textSize = 12.5f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            background = SmartProFeatures.makeCard(pal.card, 9 * d, pal.border, (1.5f * d).toInt())
            layoutParams = LinearLayout.LayoutParams((28 * d).toInt(), (28 * d).toInt()).apply {
                marginStart = (6 * d).toInt()
            }
            setOnClickListener { callbacks.onOpenTabs() }
        }

        val btnMenuMini = TextView(activity).apply {
            text = "⋮"
            setTextColor(pal.accent)
            textSize = 20f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams((30 * d).toInt(), (36 * d).toInt()).apply {
                marginStart = (6 * d).toInt()
            }
        }

        addressRow.addView(btnBackMini)
        addressRow.addView(btnHomeMini)
        addressRow.addView(btnFwdMini)
        addressRow.addView(urlPill)
        addressRow.addView(btnStar)
        addressRow.addView(btnReloadInline)
        addressRow.addView(btnTabCount)
        addressRow.addView(btnMenuMini)
        chromeBox.addView(progressBar)
        chromeBox.addView(addressRow)

        root.addView(webStack)
        root.addView(chromeBox)

        fun openBrowserMenu() {
            showBrowserMenuSheet(
                activity = activity,
                anchorView = btnMenuMini,
                callbacks = callbacks,
                onOpenFind = {
                    findBar.visibility = View.VISIBLE
                    etFind.requestFocus()
                }
            )
        }

        btnMenuMini.setOnClickListener { openBrowserMenu() }

        fun stableChromeHeightPx(): Int {
            val pbExtra = if (progressBar.visibility == View.VISIBLE) progressBar.height + (4 * d).toInt() else 0
            return (chromeBox.height - pbExtra).takeIf { it > 0 } ?: (54 * d).toInt()
        }

        var currentBottomOffsetPx = 0
        var isBarHidden = false

        fun setBarBottomOffset(offsetPx: Int, animate: Boolean) {
            if (currentBottomOffsetPx == offsetPx) return
            currentBottomOffsetPx = offsetPx
            if (!SmartProFeatures.browserBarBottom) return
            val lp = chromeBox.layoutParams as? FrameLayout.LayoutParams ?: return
            lp.bottomMargin = offsetPx
            chromeBox.layoutParams = lp
            val vlp = videoBadge.layoutParams as? FrameLayout.LayoutParams
            if (vlp != null) {
                vlp.bottomMargin = (70 * d).toInt() + offsetPx
                videoBadge.layoutParams = vlp
            }
        }

        fun setChromeBarVisible(show: Boolean) {
            if (isBarHidden == !show) return
            isBarHidden = !show
            val dir = if (SmartProFeatures.browserBarBottom) 1f else -1f
            val h = stableChromeHeightPx()
            val extra = if (SmartProFeatures.browserBarBottom) currentBottomOffsetPx else 0
            val dist = (h + extra + (20 * d).toInt()).toFloat() * dir
            chromeBox.animate().cancel()
            if (show) {
                chromeBox.visibility = View.VISIBLE
                chromeBox.animate().translationY(0f).alpha(1f).setDuration(200L).start()
            } else {
                chromeBox.animate().translationY(dist).alpha(0f).setDuration(180L).withEndAction {
                    if (isBarHidden) chromeBox.visibility = View.GONE
                }.start()
            }
            callbacks.onChromeBarVisibilityChanged(show, h)
        }
        chromeBox.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val newH = bottom - top
            val oldH = oldBottom - oldTop
            if (newH > 0 && newH != oldH && !isBarHidden) {
                callbacks.onChromeBarVisibilityChanged(true, stableChromeHeightPx())
            }
        }
        val updateHeader: (String, String, Boolean, Boolean, Boolean, Int) -> Unit =
            { url, _, isIncognito, canBack, canFwd, progress ->
                val curPal = SmartProFeatures.palette(activity)
                if (!etUrl.hasFocus() && url.isNotBlank()) etUrl.setText(url)
                btnTabCount.text = callbacks.getTabCount().toString()
                tvStatusBadge.text = if (isIncognito) "◆" else if (url.startsWith("https://")) "🔒" else "○"
                tvStatusBadge.setTextColor(if (isIncognito) Color.parseColor("#A855F7") else curPal.accent)
                val starred = SmartProFeatures.isBookmarked(activity, url)
                btnStar.setImageDrawable(
                    if (starred) boldNavVector(activity, starPath, curPal.accent, 2.5f, curPal.accent)
                    else boldNavVector(activity, starPath, Color.WHITE, 2.6f)
                )
                btnBackMini.alpha = if (canBack) 1f else 0.4f
                btnFwdMini.alpha = if (canFwd) 1f else 0.4f
                if (progress in 1..99) { progressBar.visibility = View.VISIBLE; progressBar.progress = progress } else progressBar.visibility = View.GONE
            }
        val showDetectedVideo: (DetectedVideo) -> Unit = { vid -> latestVideo = vid; videoBadge.visibility = View.VISIBLE }
        onChromeReady(webHost, updateHeader, showDetectedVideo, ::openBrowserMenu, ::setChromeBarVisible, ::setBarBottomOffset)
        return root
    }

    private fun showVideoActionSheet(activity: MainActivity, vid: DetectedVideo, isBn: Boolean) {
        val opts = listOf(
            if (isBn) "ভিডিও ডাউনলোড করুন" else "Download Video",
            if (isBn) "ভিডিও লিংক কপি করুন" else "Copy Stream URL",
            if (isBn) "এক্সটার্নাল প্লেয়ারে চালান" else "Open in External Player"
        )
        SmartProFeatures.showDarkOptionSheet(activity, vid.title.take(40), opts, -1) { idx ->
            when (idx) {
                0 -> SmartDownloadManager.startInAppDownload(activity, isBn, vid.url, null, vid.mimeType)
                1 -> {
                    val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("VideoURL", vid.url))
                    Toast.makeText(activity, if (isBn) "লিংক কপি হয়েছে" else "Stream URL copied", Toast.LENGTH_SHORT).show()
                }
                2 -> {
                    try {
                        val i = Intent(Intent.ACTION_VIEW, Uri.parse(vid.url)).apply {
                            setDataAndType(Uri.parse(vid.url), "video/*")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        activity.startActivity(i)
                    } catch (_: Exception) {
                        Toast.makeText(activity, "No video player found", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

        fun showBrowserMenuSheet(
        activity: MainActivity,
        anchorView: View,
        callbacks: BrowserChromeCallbacks,
        onOpenFind: () -> Unit
    ) {
        SmartProFeatures.init(activity)
        val pal = SmartProFeatures.palette(activity)
        val isBn = SmartProFeatures.isBn(activity)
        val d = activity.resources.displayMetrics.density
        val popupWidth = (activity.resources.displayMetrics.widthPixels * 0.86f).toInt().coerceAtMost((340 * d).toInt())

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartProFeatures.makeCard(pal.surface, 22 * d, pal.border, (1.2f * d).toInt())
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
            elevation = 16 * d
        }

        val popup = PopupWindow(card, popupWidth, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            elevation = 16 * d
        }
        val (curUrl, curTitle, isIncog) = callbacks.getCurrentTabInfo()

        // Top 4 Quick Actions
                val quickRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        listOf(
            (if (isBn) "‹ ব্যাক" else "‹ Back") to { callbacks.onBack() },
            (if (isBn) "ফরোয়ার্ড ›" else "Forward ›") to { callbacks.onForward() },
            (if (isBn) "↻ রিলোড" else "↻ Reload") to { callbacks.onReload() },
            (if (isBn) "↗ শেয়ার" else "↗ Share") to { callbacks.onShareUrl(curUrl) }
        ).forEachIndexed { idx, (label, act) ->
            quickRow.addView(TextView(activity).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(pal.textPrimary)
                textSize = 12f
                background = SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
                setPadding(0, (9 * d).toInt(), 0, (9 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 3) marginEnd = (6 * d).toInt()
                }
                setOnClickListener { popup.dismiss(); act() }
            })
        }
        card.addView(quickRow)



        // Grid of Browser Actions (Unified Glass Tiles)
        val items = listOf(
            (if (isBn) "+ নতুন ট্যাব" else "+ New Tab") to { callbacks.onNewTab(false) },
            (if (isBn) "প্রাইভেট ট্যাব" else "Incognito Tab") to { callbacks.onNewTab(true) },
            (if (SmartProFeatures.isDesktopMode) "Desktop: ON" else "Desktop: OFF") to { callbacks.onToggleDesktop() },
            (if (SmartProFeatures.isNightMode) "Night: ON" else "Night: OFF") to {
                SmartProFeatures.isNightMode = !SmartProFeatures.isNightMode
                SmartProFeatures.saveBrowserSetting(activity) { it.putBoolean("pref_night", SmartProFeatures.isNightMode) }
                callbacks.onSettingsChanged()
            },
            (if (SmartProFeatures.isAdBlockEnabled) "AdBlock: ON" else "AdBlock: OFF") to {
                SmartProFeatures.isAdBlockEnabled = !SmartProFeatures.isAdBlockEnabled
                SmartProFeatures.saveBrowserSetting(activity) { it.putBoolean("pref_adblock", SmartProFeatures.isAdBlockEnabled) }
                callbacks.onSettingsChanged()
            },
            (if (isBn) "পেজে খুঁজুন" else "Find in Page") to { onOpenFind() },
            (if (isBn) "পেজ অনুবাদ" else "Translate Page") to {
                if (curUrl.startsWith("http")) {
                    callbacks.onNavigate("https://translate.google.com/translate?sl=auto&tl=${if (isBn) "bn" else "en"}&u=${Uri.encode(curUrl)}")
                }
            },
            (if (isBn) "PDF সেভ করুন" else "Save as PDF") to {
                val wv = callbacks.getCurrentWebView()
                if (wv != null) {
                    try {
                        val pm = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
                        val jobName = (curTitle.ifBlank { "SmartWeb" }).take(28) + ".pdf"
                        pm.print(jobName, wv.createPrintDocumentAdapter(jobName), PrintAttributes.Builder().build())
                    } catch (_: Exception) {
                        Toast.makeText(activity, "Print service unavailable", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            (if (isBn) "স্ক্রিন OCR স্ক্যান" else "Scan Screen Text (OCR)") to {
                runScreenOcr(activity, callbacks.getCurrentWebView(), isBn)
            },
            (if (isBn) "বুকমার্কস" else "Bookmarks") to {
                showBookmarksSheet(activity, isBn) { url -> callbacks.onNavigate(url) }
            },
            (if (isBn) "হিস্ট্রি" else "History") to {
                showHistorySheet(activity, isBn) { url -> callbacks.onNavigate(url) }
            },
            (if (isBn) "ডাউনলোডস" else "Downloads") to {
                SmartDownloadManager.showDownloadManagerSheet(activity, isBn)
            },
            (if (isBn) "মাউস / ট্র্যাকপ্যাড" else "Mouse / Trackpad") to { callbacks.onToggleTrackpad() },
            (if (isBn) "সাইট ডেটা ক্লিয়ার" else "Clear Site Data") to { callbacks.onClearSiteData() }
        )

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (300 * d).toInt())
        }
        val listBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        var row: LinearLayout? = null
        items.forEachIndexed { idx, (label, act) ->
            if (idx % 2 == 0) {
                row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = (6 * d).toInt()
                    }
                }
                listBox.addView(row)
            }
            row?.addView(TextView(activity).apply {
                text = label
                setTextColor(pal.textPrimary)
                textSize = 12.5f
                maxLines = 1
                gravity = Gravity.CENTER_VERTICAL
                background = SmartProFeatures.makeCard(Color.parseColor("#0DFFFFFF"), 12 * d, pal.border, (1 * d).toInt())
                setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx % 2 == 0) marginEnd = (6 * d).toInt()
                }
                setOnClickListener { popup.dismiss(); act() }
            })
        }
        scroll.addView(listBox)
        card.addView(scroll)

        // Bottom Full Browser Settings Button
                card.addView(TextView(activity).apply {
            text = if (isBn) "সম্পূর্ণ ব্রাউজার সেটিংস ⚙" else "Full Browser Settings"
            gravity = Gravity.CENTER
            setTextColor(pal.accentText)
            textSize = 13.5f
            background = SmartProFeatures.makeAccentPill(activity, 99 * d)
            setPadding(0, (11 * d).toInt(), 0, (11 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (8 * d).toInt()
            }
            setOnClickListener { popup.dismiss(); showFullBrowserSettingsDialog(activity, callbacks) }
        })

        if (isIncog) {
            card.addView(TextView(activity).apply {
                text = if (isBn) "প্রাইভেট মোড: কোনো হিস্ট্রি সেভ হচ্ছে না" else "Incognito active: history is not recorded"
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#C084FC"))
                textSize = 11f
                setPadding(0, (6 * d).toInt(), 0, 0)
            })
        }

        card.measure(
            View.MeasureSpec.makeMeasureSpec(popupWidth, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(activity.resources.displayMetrics.heightPixels, View.MeasureSpec.AT_MOST)
        )
        val loc = IntArray(2)
        anchorView.getLocationOnScreen(loc)
        val xPos = (loc[0] + anchorView.width - popupWidth).coerceAtLeast((10 * d).toInt())
        val yPos = if (SmartProFeatures.browserBarBottom) {
            (loc[1] - card.measuredHeight - (8 * d).toInt()).coerceAtLeast((24 * d).toInt())
        } else {
            loc[1] + anchorView.height + (6 * d).toInt()
        }
        popup.showAtLocation(anchorView, Gravity.NO_GRAVITY, xPos, yPos)
    }



    fun showFullBrowserSettingsDialog(activity: MainActivity, callbacks: BrowserChromeCallbacks? = null) {
        SmartProFeatures.init(activity)
        val isBn = SmartProFeatures.isBn(activity)
        val pal = SmartProFeatures.palette(activity)
        val d = activity.resources.displayMetrics.density

        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartProFeatures.makeCard(pal.surface, 22 * d, pal.border, (1.2f * d).toInt())
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
        }

        val hdr = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        hdr.addView(TextView(activity).apply {
            text = if (isBn) "সম্পূর্ণ ব্রাউজার সেটিংস" else "Browser Settings"
            setTextColor(pal.accent)
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        hdr.addView(TextView(activity).apply {
            text = "Done"
            setTextColor(pal.accentText)
            textSize = 12f
            setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
            background = SmartProFeatures.makeAccentPill(activity, 99 * d)
            setOnClickListener { dlg.dismiss() }
        })
        card.addView(hdr)

        val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        fun addToggle(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
            var state = checked
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = SmartProFeatures.makeCard(Color.parseColor("#0DFFFFFF"), 14 * d, pal.border, (1 * d).toInt())
                setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (6 * d).toInt()
                }
            }
            val tvTitle = TextView(activity).apply {
                text = label
                setTextColor(pal.textPrimary)
                textSize = 13.5f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val pill = TextView(activity).apply {
                text = if (state) "ON" else "OFF"
                setTextColor(if (state) pal.accentText else pal.textSecondary)
                textSize = 11.5f
                setPadding((12 * d).toInt(), (5 * d).toInt(), (12 * d).toInt(), (5 * d).toInt())
                background = if (state) SmartProFeatures.makeAccentPill(activity, 99 * d)
                else SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
            }
            row.setOnClickListener {
                state = !state
                pill.text = if (state) "ON" else "OFF"
                pill.setTextColor(if (state) pal.accentText else pal.textSecondary)
                pill.background = if (state) SmartProFeatures.makeAccentPill(activity, 99 * d)
                else SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
                onToggle(state)
            }
            row.addView(tvTitle)
            row.addView(pill)
            content.addView(row)
        }

        fun addChoiceChips(title: String, options: List<String>, selectedIndex: Int, onPick: (Int) -> Unit) {
            content.addView(TextView(activity).apply {
                text = title
                setTextColor(pal.accent)
                textSize = 12f
                setPadding((2 * d).toInt(), (6 * d).toInt(), 0, (4 * d).toInt())
            })
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val chips = mutableListOf<TextView>()
            fun repaint(sel: Int) {
                chips.forEachIndexed { i, tv ->
                    val active = i == sel
                    tv.setTextColor(if (active) pal.accentText else pal.textSecondary)
                    tv.background = if (active) SmartProFeatures.makeAccentPill(activity, 99 * d)
                    else SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
                }
            }
            options.forEachIndexed { idx, label ->
                val chip = TextView(activity).apply {
                    text = label
                    textSize = 12f
                    setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = (6 * d).toInt()
                    }
                    setOnClickListener {
                        repaint(idx)
                        onPick(idx)
                    }
                }
                chips.add(chip)
                row.addView(chip)
            }
            repaint(selectedIndex)
            content.addView(HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (6 * d).toInt()
                }
                addView(row)
            })
        }

        // Search Engine
        addChoiceChips(
            if (isBn) "সার্চ ইঞ্জিন" else "Search Engine",
            SmartProFeatures.searchEngines.map { it.first },
            SmartProFeatures.currentSearchEngine
        ) { idx ->
            SmartProFeatures.currentSearchEngine = idx
            SmartProFeatures.saveBrowserSetting(activity) { it.putInt("pref_search_engine", idx) }
            callbacks?.onSettingsChanged()
        }

        // Text Zoom
        val zoomSteps = listOf(75, 90, 100, 115, 130, 150)
        addChoiceChips(
            if (isBn) "টেক্সট জুম" else "Text Size / Zoom",
            zoomSteps.map { "$it%" },
            zoomSteps.indexOf(SmartProFeatures.textZoom).let { if (it >= 0) it else 2 }
        ) { idx ->
            SmartProFeatures.textZoom = zoomSteps[idx]
            SmartProFeatures.saveBrowserSetting(activity) { it.putInt("pref_text_zoom", SmartProFeatures.textZoom) }
            callbacks?.onSettingsChanged()
        }

        // Address Bar Position
        addChoiceChips(
            if (isBn) "অ্যাড্রেস বারের অবস্থান" else "Address Bar Position",
            listOf(if (isBn) "উপরে (Top)" else "Top Bar", if (isBn) "নিচে (Bottom)" else "Bottom Bar"),
            if (SmartProFeatures.browserBarBottom) 1 else 0
        ) { idx ->
            SmartProFeatures.browserBarBottom = idx == 1
            SmartProFeatures.saveBrowserSetting(activity) { it.putBoolean("pref_bar_bottom", SmartProFeatures.browserBarBottom) }
            callbacks?.onSettingsChanged()
        }

        // DoH DNS
        addChoiceChips(
            if (isBn) "এনক্রিপ্টেড DNS (DoH)" else "Encrypted DNS (DoH)",
            SmartProFeatures.dohProviders.map { it.first },
            SmartProFeatures.dohMode
        ) { idx ->
            SmartProFeatures.dohMode = idx
            SmartProFeatures.saveBrowserSetting(activity) { it.putInt("pref_doh_mode", idx) }
            callbacks?.onSettingsChanged()
        }

        // Toggles
        addToggle(if (isBn) "অ্যাড-ব্লকার (AdBlock)" else "AdBlocker", SmartProFeatures.isAdBlockEnabled) { v ->
            SmartProFeatures.isAdBlockEnabled = v
            SmartProFeatures.saveBrowserSetting(activity) { it.putBoolean("pref_adblock", v) }
            callbacks?.onSettingsChanged()
        }
        addToggle(if (isBn) "নাইট / ডার্ক ওয়েব মোড" else "Night / Dark Web Mode", SmartProFeatures.isNightMode) { v ->
            SmartProFeatures.isNightMode = v
            SmartProFeatures.saveBrowserSetting(activity) { it.putBoolean("pref_night", v) }
            callbacks?.onSettingsChanged()
        }
        addToggle(if (isBn) "ডেস্কটপ মোড (Windows 11)" else "Desktop Mode (Windows 11)", SmartProFeatures.isDesktopMode) { v ->
            SmartProFeatures.isDesktopMode = v
            SmartProFeatures.saveBrowserSetting(activity) { it.putBoolean("pref_desktop", v) }
            callbacks?.onSettingsChanged()
        }
        addToggle("JavaScript", SmartProFeatures.isJsEnabled) { v ->
            SmartProFeatures.isJsEnabled = v
            SmartProFeatures.saveBrowserSetting(activity) { it.putBoolean("pref_js", v) }
            callbacks?.onSettingsChanged()
        }
        addToggle(if (isBn) "পপ-আপ ব্লক করুন" else "Block Popups", SmartProFeatures.isBlockPopups) { v ->
            SmartProFeatures.isBlockPopups = v
            SmartProFeatures.saveBrowserSetting(activity) { it.putBoolean("pref_block_popups", v) }
            callbacks?.onSettingsChanged()
        }
        addToggle(if (isBn) "এক্সিটে হিস্ট্রি ও ক্যাশ ক্লিয়ার" else "Clear History & Cache on Exit", SmartProFeatures.isClearOnExit) { v ->
            SmartProFeatures.isClearOnExit = v
            SmartProFeatures.saveBrowserSetting(activity) { it.putBoolean("pref_clear_exit", v) }
        }

        // Action rows: Custom Proxy, Default Browser, Clear All Cache
        fun addActionRow(label: String, onTap: () -> Unit) {
            content.addView(TextView(activity).apply {
                text = label
                setTextColor(pal.textPrimary)
                textSize = 13f
                background = SmartProFeatures.makeCard(pal.card, 14 * d, pal.border, (1 * d).toInt())
                setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (6 * d).toInt()
                }
                setOnClickListener { onTap() }
            })
        }

        val proxyTxt = if (SmartProFeatures.proxyHost.isNotBlank() && SmartProFeatures.proxyPort > 0)
            "${SmartProFeatures.proxyHost}:${SmartProFeatures.proxyPort}" else "Off"
        addActionRow(if (isBn) "HTTP প্রক্সি: $proxyTxt" else "Custom HTTP Proxy: $proxyTxt") {
            SmartProFeatures.showProxyDialog(activity) {
                dlg.dismiss()
                callbacks?.onSettingsChanged()
            }
        }
        addActionRow(if (isBn) "ডিফল্ট ব্রাউজার নির্বাচন (Built-in / External)" else "Select Default Browser (Built-in / External)") {
            dlg.dismiss()
            if (callbacks != null) callbacks.onPickExternalBrowser() else activity.openBrowserPickerFromOutside()
        }
        addActionRow(if (isBn) "সব ব্রাউজিং ডেটা ও কুকি ক্লিয়ার" else "Clear All Browsing Data & Cookies") {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            SmartProFeatures.clearHistory(activity)
            callbacks?.getCurrentWebView()?.clearCache(true)
            Toast.makeText(activity, if (isBn) "সব ডেটা ক্লিয়ার হয়েছে" else "Browsing data cleared", Toast.LENGTH_SHORT).show()
        }

        card.addView(ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (420 * d).toInt())
            addView(content)
        })
        dlg.setContentView(card)
        dlg.window?.setLayout((activity.resources.displayMetrics.widthPixels * 0.92f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dlg.show()
    }

    fun showBookmarksSheet(activity: MainActivity, isBn: Boolean, onOpenUrl: (String) -> Unit) {
        val pal = SmartProFeatures.palette(activity)
        val d = activity.resources.displayMetrics.density
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartProFeatures.makeCard(pal.surface, 22 * d, pal.border, (1.2f * d).toInt())
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
        }
        val hdr = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        hdr.addView(TextView(activity).apply {
            text = if (isBn) "বুকমার্কস" else "Bookmarks"
            setTextColor(pal.accent)
            textSize = 15.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        hdr.addView(TextView(activity).apply {
            text = "Close"
            setTextColor(pal.textPrimary)
            textSize = 12f
            setPadding((10 * d).toInt(), (5 * d).toInt(), (10 * d).toInt(), (5 * d).toInt())
            background = SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
            setOnClickListener { dlg.dismiss() }
        })
        card.addView(hdr)

        val listBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        fun reload() {
            listBox.removeAllViews()
            val list = SmartProFeatures.getBookmarks(activity)
            if (list.isEmpty()) {
                listBox.addView(TextView(activity).apply {
                    text = if (isBn) "কোনো বুকমার্ক নেই" else "No bookmarks yet"
                    setTextColor(pal.textSecondary)
                    textSize = 13.5f
                    gravity = Gravity.CENTER
                    setPadding(0, (30 * d).toInt(), 0, (30 * d).toInt())
                })
                return
            }
            list.forEach { (title, url) ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = SmartProFeatures.makeCard(Color.parseColor("#0DFFFFFF"), 12 * d, pal.border, (1 * d).toInt())
                    setPadding((12 * d).toInt(), (9 * d).toInt(), (10 * d).toInt(), (9 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = (6 * d).toInt()
                    }
                    setOnClickListener { dlg.dismiss(); onOpenUrl(url) }
                }
                val col = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                col.addView(TextView(activity).apply {
                    text = title; setTextColor(pal.textPrimary); textSize = 13f; maxLines = 1
                })
                col.addView(TextView(activity).apply {
                    text = url; setTextColor(pal.textSecondary); textSize = 11f; maxLines = 1
                })
                row.addView(col)
                row.addView(TextView(activity).apply {
                    text = "×"
                    setTextColor(Color.parseColor("#F87171"))
                    textSize = 16f
                    setPadding((10 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), (4 * d).toInt())
                    setOnClickListener { SmartProFeatures.removeBookmark(activity, url); reload() }
                })
                listBox.addView(row)
            }
        }
        reload()
        card.addView(ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (340 * d).toInt())
            addView(listBox)
        })
        dlg.setContentView(card)
        dlg.window?.setLayout((activity.resources.displayMetrics.widthPixels * 0.90f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dlg.show()
    }

    fun showHistorySheet(activity: MainActivity, isBn: Boolean, onOpenUrl: (String) -> Unit) {
        val pal = SmartProFeatures.palette(activity)
        val d = activity.resources.displayMetrics.density
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartProFeatures.makeCard(pal.surface, 22 * d, pal.border, (1.2f * d).toInt())
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
        }
        val hdr = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        hdr.addView(TextView(activity).apply {
            text = if (isBn) "ব্রাউজিং হিস্ট্রি" else "History"
            setTextColor(pal.accent)
            textSize = 15.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val listBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        hdr.addView(TextView(activity).apply {
            text = if (isBn) "সব মুছুন" else "Clear"
            setTextColor(Color.parseColor("#F87171"))
            textSize = 12f
            setPadding((10 * d).toInt(), (5 * d).toInt(), (10 * d).toInt(), (5 * d).toInt())
            background = SmartProFeatures.makeCard(Color.parseColor("#18F87171"), 99 * d, Color.parseColor("#44F87171"), (1 * d).toInt())
            setOnClickListener {
                SmartProFeatures.clearHistory(activity)
                dlg.dismiss()
            }
        })
        hdr.addView(TextView(activity).apply {
            text = "✕"
            setTextColor(pal.textPrimary)
            textSize = 12f
            setPadding((10 * d).toInt(), (5 * d).toInt(), (10 * d).toInt(), (5 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = (6 * d).toInt()
            }
            background = SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
            setOnClickListener { dlg.dismiss() }
        })
        card.addView(hdr)

        val items = SmartProFeatures.getHistory(activity)
        if (items.isEmpty()) {
            listBox.addView(TextView(activity).apply {
                text = if (isBn) "কোনো হিস্ট্রি নেই" else "No browsing history"
                setTextColor(pal.textSecondary)
                textSize = 13.5f
                gravity = Gravity.CENTER
                setPadding(0, (30 * d).toInt(), 0, (30 * d).toInt())
            })
        } else {
            items.forEach { (title, url, _) ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = SmartProFeatures.makeCard(Color.parseColor("#0DFFFFFF"), 12 * d, pal.border, (1 * d).toInt())
                    setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = (6 * d).toInt()
                    }
                    setOnClickListener { dlg.dismiss(); onOpenUrl(url) }
                }
                row.addView(TextView(activity).apply {
                    text = title; setTextColor(pal.textPrimary); textSize = 13f; maxLines = 1
                })
                row.addView(TextView(activity).apply {
                    text = url; setTextColor(pal.textSecondary); textSize = 11f; maxLines = 1
                })
                listBox.addView(row)
            }
        }
        card.addView(ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (340 * d).toInt())
            addView(listBox)
        })
        dlg.setContentView(card)
        dlg.window?.setLayout((activity.resources.displayMetrics.widthPixels * 0.90f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dlg.show()
    }

    private fun runScreenOcr(activity: MainActivity, wv: WebView?, isBn: Boolean) {
        if (wv == null || wv.width <= 0 || wv.height <= 0) {
            Toast.makeText(activity, if (isBn) "স্ক্যান করার মতো পেজ নেই" else "No page to scan", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val bmp = Bitmap.createBitmap(wv.width, wv.height, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bmp)
            wv.draw(cv)
            val image = InputImage.fromBitmap(bmp, 0)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    val txt = result.text.trim()
                    if (txt.isEmpty()) {
                        Toast.makeText(activity, if (isBn) "কোনো লেখা পাওয়া যায়নি" else "No text found", Toast.LENGTH_SHORT).show()
                    } else {
                        showOcrResultDialog(activity, txt, isBn)
                    }
                }
                .addOnFailureListener {
                    Toast.makeText(activity, if (isBn) "OCR স্ক্যান ব্যর্থ হয়েছে" else "OCR scan failed", Toast.LENGTH_SHORT).show()
                }
        } catch (_: Exception) {
            Toast.makeText(activity, "OCR error", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showOcrResultDialog(activity: MainActivity, extractedText: String, isBn: Boolean) {
        val pal = SmartProFeatures.palette(activity)
        val d = activity.resources.displayMetrics.density
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartProFeatures.makeCard(pal.surface, 22 * d, pal.border, (1.2f * d).toInt())
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
        }
        card.addView(TextView(activity).apply {
            text = if (isBn) "স্ক্যান করা লেখা (OCR)" else "Extracted Screen Text"
            setTextColor(pal.accent)
            textSize = 15.5f
            setPadding(0, 0, 0, (8 * d).toInt())
        })
        val et = EditText(activity).apply {
            setText(extractedText)
            setTextColor(pal.textPrimary)
            textSize = 13f
            background = SmartProFeatures.makeCard(Color.parseColor("#0DFFFFFF"), 12 * d, pal.border, (1 * d).toInt())
            setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
            maxLines = 12
        }
        card.addView(et)
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (10 * d).toInt(), 0, 0)
        }
        row.addView(TextView(activity).apply {
            text = if (isBn) "কপি করুন" else "Copy All"
            gravity = Gravity.CENTER
            setTextColor(pal.accentText)
            background = SmartProFeatures.makeAccentPill(activity, 99 * d)
            setPadding(0, (9 * d).toInt(), 0, (9 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * d).toInt()
            }
            setOnClickListener {
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("OCRText", et.text.toString()))
                Toast.makeText(activity, if (isBn) "কপি হয়েছে" else "Copied", Toast.LENGTH_SHORT).show()
                dlg.dismiss()
            }
        })
        row.addView(TextView(activity).apply {
            text = "Close"
            gravity = Gravity.CENTER
            setTextColor(pal.textPrimary)
            background = SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
            setPadding(0, (9 * d).toInt(), 0, (9 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { dlg.dismiss() }
        })
        card.addView(row)
        dlg.setContentView(card)
        dlg.window?.setLayout((activity.resources.displayMetrics.widthPixels * 0.90f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dlg.show()
    }
}
