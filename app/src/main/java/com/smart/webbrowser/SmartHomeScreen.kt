package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.DateFormat
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object SmartHomeScreen {
    private const val PREF = "smartweb_pro_prefs"
    private const val BUILTIN_BROWSER_PKG = "__builtin__"
    private var cachedWall: BitmapDrawable? = null
    private var cachedWallStamp = -1L
    private val faviconCache = ConcurrentHashMap<String, Bitmap>()
        private data class CachedAppItem(val pkg: String, val name: String, val icon: android.graphics.drawable.Drawable)
    @Volatile private var cachedPhoneApps: List<CachedAppItem>? = null
    @Volatile private var isLoadingPhoneApps = false
    private var homeInsetsRef: ((Int, Int) -> Unit)? = null

    fun applyHomeInsets(topPx: Int, bottomPx: Int) {
        homeInsetsRef?.invoke(topPx, bottomPx)
    }


    private fun resolveInputToUrl(context: Context, raw: String): String =
        SmartProFeatures.resolveQueryOrUrl(context, raw)

    private fun loadSavedWallpaper(ctx: Context): BitmapDrawable? {
        val f = File(ctx.filesDir, "home_wallpaper.jpg")
        if (!f.exists()) {
            cachedWall = null
            cachedWallStamp = -1L
            return null
        }
        val stamp = f.lastModified()
        if (cachedWall != null && cachedWallStamp == stamp) return cachedWall
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, bounds)
        val reqW = ctx.resources.displayMetrics.widthPixels.coerceAtLeast(720)
        var sample = 1
        while (bounds.outWidth / sample > reqW * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeFile(f.absolutePath, opts) ?: return null
        cachedWall = BitmapDrawable(ctx.resources, bmp)
        cachedWallStamp = stamp
        return cachedWall
    }

    fun refreshHomeState(homeView: View?) {
        @Suppress("UNCHECKED_CAST")
        (homeView?.tag as? (() -> Unit))?.invoke()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun buildHomeView(
        activity: MainActivity,
        onOpenBrowser: (String) -> Unit,
        onOpenWebApp: (String, String) -> Unit,
        onToggleVpn: (() -> Unit) -> Unit,
        onLaunchApp: (String, String) -> Unit,
        onPickWallpaper: () -> Unit
    ): View {
        SmartProFeatures.init(activity)
        val prefs = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val d = activity.resources.displayMetrics.density

        val stage = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * d).toInt(), (18 * d).toInt(), (16 * d).toInt(), (16 * d).toInt())
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        homeInsetsRef = { topPx, bottomPx ->
            stage.setPadding(
                (16 * d).toInt(),
                (18 * d).toInt() + topPx,
                (16 * d).toInt(),
                (16 * d).toInt() + bottomPx
            )
        }

        val clockBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        val tvTime = TextView(activity)
        val tvDate = TextView(activity).apply {
            textSize = 13f
            setPadding(0, (4 * d).toInt(), 0, 0)
        }

        fun updateClock() {
            val fmt = if (DateFormat.is24HourFormat(activity)) "HH:mm" else "hh:mm"
            tvTime.text = SimpleDateFormat(fmt, Locale.US).format(Date())
            tvDate.text = SimpleDateFormat("EEE, MMM dd", Locale.US).format(Date())
        }
        updateClock()
        val clockTick = object : Runnable {
            override fun run() {
                updateClock()
                tvTime.postDelayed(this, 2000L)
            }
        }
        tvTime.postDelayed(clockTick, 2000L)
        stage.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                tvTime.removeCallbacks(clockTick)
            }
        })
        clockBox.addView(tvTime)
        clockBox.addView(tvDate)

        val spacer = View(activity).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) }
        val controls = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val goPillArrows = mutableListOf<TextView>()
        val goPillBoxes = mutableListOf<LinearLayout>()
        val goPillLabels = mutableListOf<TextView>()

        fun makeInputRow(onGo: (String) -> Unit): Pair<LinearLayout, EditText> {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((16 * d).toInt(), (5 * d).toInt(), (5 * d).toInt(), (5 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (48 * d).toInt()
                ).apply { bottomMargin = (10 * d).toInt() }
            }
            val et = EditText(activity).apply {
                textSize = 14f
                background = null
                isSingleLine = true
                imeOptions = EditorInfo.IME_ACTION_GO
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnEditorActionListener { _, actionId, _ ->
                    if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                        val u = resolveInputToUrl(activity, text.toString())
                        if (u.isNotEmpty()) {
                            clearFocus()
                            onGo(u)
                        }
                        true
                    } else false
                }
            }
            val goLabel = TextView(activity).apply {
                text = "Go"
                textSize = 13f
                setPadding(0, 0, (7 * d).toInt(), 0)
            }
            val arrowBadge = TextView(activity).apply {
                text = "↗"
                gravity = Gravity.CENTER
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt())
            }
            val goPill = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((13 * d).toInt(), 0, (6 * d).toInt(), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    (36 * d).toInt()
                )
                addView(goLabel)
                addView(arrowBadge)
                setOnClickListener {
                    val u = resolveInputToUrl(activity, et.text.toString())
                    if (u.isNotEmpty()) {
                        et.clearFocus()
                        onGo(u)
                    }
                }
            }
            goPillLabels.add(goLabel)
            goPillArrows.add(arrowBadge)
            goPillBoxes.add(goPill)
            row.addView(et)
            row.addView(goPill)
            return Pair(row, et)
        }

        lateinit var browserEt: EditText
        val (browserRow, bInput) = makeInputRow { u ->
            browserEt.setText("")
            onOpenBrowser(u)
        }
        browserEt = bInput

        lateinit var webAppEt: EditText
        val (webAppRow, wInput) = makeInputRow { u ->
            webAppEt.setText("")
            onOpenWebApp(u, "")
        }
        webAppEt = wInput

        val btnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (42 * d).toInt()
            )
        }
        fun makeActionBtn(endGap: Int): TextView = TextView(activity).apply {
            gravity = Gravity.CENTER
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = endGap
            }
        }
        val btnVpn = makeActionBtn((8 * d).toInt())
        val btnApps = makeActionBtn((8 * d).toInt())
        val btnSave = makeActionBtn(0)
        btnRow.addView(btnVpn)
        btnRow.addView(btnApps)
        btnRow.addView(btnSave)
        controls.addView(browserRow)
        controls.addView(webAppRow)
        controls.addView(btnRow)
        stage.addView(clockBox)
        stage.addView(spacer)
        stage.addView(controls)

        fun applyHomeStyle() {
            SmartProFeatures.init(activity)
            val pal = SmartProFeatures.palette(activity)
            val isBn = SmartProFeatures.isBn(activity)
            val tm = prefs.getString("home_tm", "thin") ?: "thin"
            val bx = prefs.getString("home_bx", "box") ?: "box"
            val bt = prefs.getString("home_bt", "fill") ?: "fill"
            val ly = prefs.getString("home_ly", "bot") ?: "bot"
            val ts = prefs.getInt("home_ts", 44).coerceIn(26, 76)
            val rd = prefs.getInt("home_rd", 22).coerceIn(0, 26)

            val selPkg = prefs.getString("selected_browser_pkg", BUILTIN_BROWSER_PKG) ?: BUILTIN_BROWSER_PKG
            val selName = prefs.getString("selected_browser_name", "") ?: ""
            browserEt.hint = when {
                selPkg.isEmpty() || selPkg == BUILTIN_BROWSER_PKG ->
                    if (isBn) "স্মার্ট ব্রাউজার (বিল্ট-ইন)" else "Smart Browser (Built-in)"
                selName.isNotBlank() ->
                    if (isBn) "ব্রাউজার ($selName)" else "Browser ($selName)"
                else -> if (isBn) "ব্রাউজার" else "Browser"
            }
            webAppEt.hint = if (isBn) "ওয়েবঅ্যাপ লিংক..." else "WebApp URL..."
            btnVpn.text = if (SmartVpnHelper.isVpnActive(activity)) "1.1.1.1 ON" else "1.1.1.1 OFF"
            btnApps.text = if (isBn) "অ্যাপস" else "Apps"
            btnSave.text = if (isBn) "লিংক সেভ" else "Save Link"

            val wall = loadSavedWallpaper(activity)
            if (wall != null) {
                stage.background = wall
            } else {
                stage.background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(pal.bgTop, pal.bgBottom)
                )
            }

            tvTime.textSize = ts.toFloat()
            tvTime.setTextColor(if (tm == "neon") pal.accent else pal.textPrimary)
            tvDate.setTextColor(pal.textSecondary)
            tvTime.typeface = when (tm) {
                "bold", "neon" -> Typeface.DEFAULT_BOLD
                "serif" -> Typeface.SERIF
                else -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            }
            if (tm == "card") {
                clockBox.setPadding((22 * d).toInt(), (10 * d).toInt(), (22 * d).toInt(), (10 * d).toInt())
                clockBox.background = SmartProFeatures.makeCard(pal.surface, 20 * d, pal.border, (1.2f * d).toInt())
            } else {
                clockBox.setPadding((8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt())
                clockBox.background = null
            }

            listOf(browserEt, webAppEt).forEach { et ->
                et.setTextColor(pal.textPrimary)
                et.setHintTextColor(pal.textSecondary)
            }
            goPillLabels.forEach { it.setTextColor(pal.textPrimary) }
            goPillArrows.forEach {
                it.setTextColor(pal.accentText)
                it.background = SmartProFeatures.makeAccentPill(activity, 99 * d)
            }
            goPillBoxes.forEach {
                it.background = SmartProFeatures.makeCard(pal.surface, 99 * d, pal.border, (1 * d).toInt())
            }

            listOf(browserRow, webAppRow).forEach { r ->
                r.background = if (bx == "line") {
                    GradientDrawable().apply {
                        setColor(Color.TRANSPARENT)
                        setStroke((1 * d).toInt(), pal.border)
                    }
                } else {
                    SmartProFeatures.makeCard(pal.card, rd * d, pal.border, (1 * d).toInt())
                }
            }
            listOf(btnVpn, btnApps, btnSave).forEach { b ->
                if (bt == "out") {
                    b.setTextColor(pal.accent)
                    b.background = SmartProFeatures.makeCard(Color.TRANSPARENT, rd * d, pal.accent, (1.2f * d).toInt())
                } else {
                    b.setTextColor(pal.textPrimary)
                    b.background = SmartProFeatures.makeCard(pal.surface, rd * d, pal.border, (1 * d).toInt())
                }
            }
            if (ly == "card") {
                controls.setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
                controls.background = SmartProFeatures.makeCard(pal.surface, 22 * d, pal.border, (1.2f * d).toInt())
            } else {
                controls.setPadding(0, 0, 0, 0)
                controls.background = null
            }
            stage.gravity = if (ly == "mid") Gravity.CENTER else Gravity.TOP
            spacer.visibility = if (ly == "mid") View.GONE else View.VISIBLE
            (controls.layoutParams as LinearLayout.LayoutParams).topMargin =
                if (ly == "mid") (24 * d).toInt() else 0
            updateClock()
        }

        val doubleTapDet = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                showBrowserPicker(activity) { applyHomeStyle() }
                return true
            }
        })
        browserEt.setOnTouchListener { _, ev ->
            doubleTapDet.onTouchEvent(ev)
            false
        }

        btnVpn.setOnClickListener {
            val bn = SmartProFeatures.isBn(activity)
            onToggleVpn {
                btnVpn.text = if (SmartVpnHelper.isVpnActive(activity)) "1.1.1.1 ON" else "1.1.1.1 OFF"
            }
            if (bn) Unit
        }
        btnApps.setOnClickListener {
            showAppsDrawer(activity, onOpenWebApp, onLaunchApp)
        }
        btnSave.setOnClickListener {
            showSaveLinkDialog(activity, onOpenWebApp, onOpenBrowser)
        }

        var downX = 0f
        var downY = 0f
        val holdRun = Runnable {
            showHomeCustomizeDialog(activity, onPickWallpaper) { applyHomeStyle() }
        }
        stage.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    stage.postDelayed(holdRun, 450L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (Math.abs(ev.rawX - downX) > 10f * d || Math.abs(ev.rawY - downY) > 10f * d) {
                        stage.removeCallbacks(holdRun)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    stage.removeCallbacks(holdRun)
                    true
                }
                else -> false
            }
        }
        stage.tag = { applyHomeStyle() }
        applyHomeStyle()
        return stage
    }

    fun showBrowserPicker(activity: Activity, onSelected: () -> Unit = {}) {
        val prefs = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val isBn = SmartProFeatures.isBn(activity)
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
        val browsers = activity.packageManager.queryIntentActivities(probe, 0)
            .filter { it.activityInfo.packageName != activity.packageName }
            .distinctBy { it.activityInfo.packageName }

        val entries = mutableListOf<Pair<String, String>>()
        entries.add(BUILTIN_BROWSER_PKG to if (isBn) "Smart Browser (বিল্ট-ইন)" else "Smart Browser (Built-in)")
        browsers.forEach { ri ->
            entries.add(ri.activityInfo.packageName to ri.loadLabel(activity.packageManager).toString())
        }

        val curPkg = prefs.getString("selected_browser_pkg", BUILTIN_BROWSER_PKG) ?: BUILTIN_BROWSER_PKG
        val selIdx = entries.indexOfFirst { it.first == curPkg }.let { if (it >= 0) it else 0 }

        SmartProFeatures.showDarkOptionSheet(
            activity as MainActivity,
            if (isBn) "ব্রাউজার নির্বাচন করুন" else "Select Browser",
            entries.map { it.second },
            selIdx
        ) { idx ->
            val chosen = entries[idx]
            prefs.edit()
                .putString("selected_browser_pkg", chosen.first)
                .putString("selected_browser_name", if (chosen.first == BUILTIN_BROWSER_PKG) "Built-in" else chosen.second)
                .commit()
            onSelected()
        }
    }

    private fun showSaveLinkDialog(
        activity: Activity,
        onOpenWebApp: (String, String) -> Unit,
        onOpenBrowser: (String) -> Unit
    ) {
        val prefs = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val pal = SmartProFeatures.palette(activity)
        val isBn = SmartProFeatures.isBn(activity)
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
            text = if (isBn) "লিংক সেভ ও ওয়েবঅ্যাপস" else "Saved Links & WebApps"
            setTextColor(pal.accent)
            textSize = 15.5f
            setPadding(0, 0, 0, (8 * d).toInt())
        })
        val etName = EditText(activity).apply {
            hint = if (isBn) "নাম লিখুন..." else "Link name..."
            setTextColor(pal.textPrimary)
            setHintTextColor(pal.textSecondary)
            textSize = 13.5f
            isSingleLine = true
            background = SmartProFeatures.makeCard(pal.card, 12 * d, pal.border, (1 * d).toInt())
            setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (6 * d).toInt()
            }
        }
        val etUrl = EditText(activity).apply {
            hint = if (isBn) "লিংক পেস্ট করুন..." else "Paste URL..."
            setTextColor(pal.textPrimary)
            setHintTextColor(pal.textSecondary)
            textSize = 13.5f
            isSingleLine = true
            background = SmartProFeatures.makeCard(pal.card, 12 * d, pal.border, (1 * d).toInt())
            setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (8 * d).toInt()
            }
        }
        val listBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        var editingIndex = -1
        lateinit var btnAdd: TextView

        fun reloadList() {
            listBox.removeAllViews()
            val arr = try { JSONArray(prefs.getString("pro_webapps", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
            if (arr.length() == 0) {
                listBox.addView(TextView(activity).apply {
                    text = if (isBn) "কোনো সেভ করা লিংক নেই" else "No saved links yet"
                    setTextColor(pal.textSecondary)
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setPadding(0, (18 * d).toInt(), 0, (12 * d).toInt())
                })
                return
            }
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val nm = obj.optString("name")
                val url = obj.optString("url")
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = SmartProFeatures.makeCard(Color.parseColor("#0DFFFFFF"), 12 * d, pal.border, (1 * d).toInt())
                    setPadding((10 * d).toInt(), (7 * d).toInt(), (8 * d).toInt(), (7 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = (6 * d).toInt()
                    }
                }
                row.addView(TextView(activity).apply {
                    text = nm
                    setTextColor(pal.textPrimary)
                    textSize = 13f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(TextView(activity).apply {
                    text = "WebApp"
                    setTextColor(pal.accent)
                    textSize = 11f
                    setPadding((8 * d).toInt(), (5 * d).toInt(), (8 * d).toInt(), (5 * d).toInt())
                    background = SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
                    setOnClickListener { dlg.dismiss(); onOpenWebApp(url, nm) }
                })
                row.addView(TextView(activity).apply {
                    text = "Browser"
                    setTextColor(pal.textPrimary)
                    textSize = 11f
                    setPadding((8 * d).toInt(), (5 * d).toInt(), (8 * d).toInt(), (5 * d).toInt())
                    background = SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = (4 * d).toInt() }
                    setOnClickListener { dlg.dismiss(); onOpenBrowser(url) }
                })
                row.addView(TextView(activity).apply {
                    text = "✎"
                    setTextColor(pal.textSecondary)
                    textSize = 13.5f
                    setPadding((7 * d).toInt(), (3 * d).toInt(), (4 * d).toInt(), (3 * d).toInt())
                    setOnClickListener {
                        editingIndex = i
                        etName.setText(nm)
                        etUrl.setText(url)
                        btnAdd.text = if (isBn) "আপডেট" else "Update"
                    }
                })
                row.addView(TextView(activity).apply {
                    text = "×"
                    setTextColor(Color.parseColor("#F87171"))
                    textSize = 15f
                    setPadding((6 * d).toInt(), (3 * d).toInt(), (4 * d).toInt(), (3 * d).toInt())
                    setOnClickListener {
                        val next = JSONArray()
                        for (j in 0 until arr.length()) {
                            if (j != i) next.put(arr.getJSONObject(j))
                        }
                        prefs.edit().putString("pro_webapps", next.toString()).commit()
                        if (editingIndex == i) {
                            editingIndex = -1
                            etName.setText("")
                            etUrl.setText("")
                            btnAdd.text = if (isBn) "সেভ" else "Save"
                        }
                        reloadList()
                    }
                })
                listBox.addView(row)
            }
        }

        btnAdd = TextView(activity).apply {
            text = if (isBn) "সেভ" else "Save"
            gravity = Gravity.CENTER
            setTextColor(pal.accentText)
            background = SmartProFeatures.makeAccentPill(activity, 99 * d)
            setPadding(0, (10 * d).toInt(), 0, (10 * d).toInt())
            setOnClickListener {
                val raw = etUrl.text.toString().trim()
                if (raw.isEmpty() || raw.startsWith("javascript:", true)) {
                    Toast.makeText(activity, if (isBn) "সঠিক লিংক লিখুন" else "Enter a valid URL", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val u = resolveInputToUrl(activity, raw)
                val arr = try { JSONArray(prefs.getString("pro_webapps", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
                val nm = etName.text.toString().trim().ifEmpty { Uri.parse(u).host ?: u }
                if (editingIndex in 0 until arr.length()) {
                    arr.put(editingIndex, JSONObject().put("name", nm).put("url", u))
                    editingIndex = -1
                    text = if (isBn) "সেভ" else "Save"
                } else {
                    var dup = false
                    for (i in 0 until arr.length()) {
                        if (arr.getJSONObject(i).optString("url").equals(u, true)) dup = true
                    }
                    if (dup) {
                        Toast.makeText(activity, if (isBn) "এই লিংক আগেই সেভ আছে" else "Link already saved", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    arr.put(JSONObject().put("name", nm).put("url", u))
                }
                prefs.edit().putString("pro_webapps", arr.toString()).commit()
                etName.setText("")
                etUrl.setText("")
                reloadList()
            }
        }
        reloadList()
        card.addView(etName)
        card.addView(etUrl)
        card.addView(btnAdd)
        card.addView(ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (260 * d).toInt()).apply {
                topMargin = (6 * d).toInt()
            }
            addView(listBox)
        })
        dlg.setContentView(card)
        dlg.window?.setLayout(
            (activity.resources.displayMetrics.widthPixels * 0.90f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dlg.show()
    }

    private fun showAppsDrawer(
        activity: Activity,
        onOpenWebApp: (String, String) -> Unit,
        onLaunchApp: (String, String) -> Unit,
        showPhoneApps: Boolean = false
    ) {
        val prefs = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val pal = SmartProFeatures.palette(activity)
        val isBn = SmartProFeatures.isBn(activity)
        val d = activity.resources.displayMetrics.density
        val mode = prefs.getString("home_dr", "c4") ?: "c4"
        val cols = when (mode) { "c3" -> 3; "lst" -> 1; else -> 4 }
        val dlg = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(pal.bgTop, pal.bgBottom)
            )
            setPadding((14 * d).toInt(), (36 * d).toInt(), (14 * d).toInt(), (18 * d).toInt())
        }
        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        val etSearch = EditText(activity).apply {
            hint = if (showPhoneApps) (if (isBn) "ফোনের অ্যাপ খুঁজুন..." else "Search phone apps...")
            else (if (isBn) "ওয়েবঅ্যাপ খুঁজুন..." else "Search WebApps...")
            setTextColor(pal.textPrimary)
            setHintTextColor(pal.textSecondary)
            isSingleLine = true
            background = SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
            setPadding((14 * d).toInt(), (9 * d).toInt(), (14 * d).toInt(), (9 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * d).toInt()
            }
        }
        val btnClose = TextView(activity).apply {
            text = if (isBn) "বন্ধ" else "Close"
            setTextColor(pal.accentText)
            setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            background = SmartProFeatures.makeAccentPill(activity, 99 * d)
            setOnClickListener { dlg.dismiss() }
        }
        topRow.addView(etSearch)
        topRow.addView(btnClose)
        val grid = GridLayout(activity).apply { columnCount = cols }

        fun loadFavicon(url: String, iv: ImageView, fallback: TextView) {
            val host = try { Uri.parse(url).host.orEmpty() } catch (_: Exception) { "" }
            if (host.isEmpty()) return
            val cached = faviconCache[host]
            if (cached != null) {
                fallback.visibility = View.GONE
                iv.setImageBitmap(cached)
                iv.visibility = View.VISIBLE
                return
            }
            Thread {
                try {
                    val iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=" + Uri.encode(host)
                    val bmp: Bitmap? = URL(iconUrl).openStream().use { BitmapFactory.decodeStream(it) }
                    if (bmp != null) {
                        faviconCache[host] = bmp
                        activity.runOnUiThread {
                            fallback.visibility = View.GONE
                            iv.setImageBitmap(bmp)
                            iv.visibility = View.VISIBLE
                        }
                    }
                } catch (_: Exception) {}
            }.start()
        }

        fun renderItems(filter: String) {
            grid.removeAllViews()
            val q = filter.trim().lowercase(Locale.US)
            fun addCell(
                label: String,
                iconDrawable: android.graphics.drawable.Drawable?,
                favUrl: String?,
                onClick: () -> Unit
            ) {
                val isList = mode == "lst"
                val cell = LinearLayout(activity).apply {
                    orientation = if (isList) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                    gravity = if (isList) (Gravity.CENTER_VERTICAL or Gravity.START) else Gravity.CENTER
                    setPadding((8 * d).toInt(), (9 * d).toInt(), (8 * d).toInt(), (9 * d).toInt())
                    if (isList) {
                        background = SmartProFeatures.makeCard(Color.parseColor("#0DFFFFFF"), 14 * d, pal.border, (1 * d).toInt())
                    }
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = if (isList) ViewGroup.LayoutParams.MATCH_PARENT else 0
                        if (!isList) columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                        if (isList) bottomMargin = (6 * d).toInt()
                    }
                    setOnClickListener { dlg.dismiss(); onClick() }
                }
                val box = FrameLayout(activity).apply {
                    val sz = if (isList) (42 * d).toInt() else (50 * d).toInt()
                    layoutParams = LinearLayout.LayoutParams(sz, sz)
                    background = SmartProFeatures.makeCard(pal.card, 14 * d, pal.border, (1 * d).toInt())
                }
                val iv = ImageView(activity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    if (iconDrawable != null) setImageDrawable(iconDrawable) else visibility = View.GONE
                }
                val tv = TextView(activity).apply {
                    text = label.take(1).uppercase(Locale.US)
                    gravity = Gravity.CENTER
                    setTextColor(pal.accent)
                    textSize = 16f
                    visibility = if (iconDrawable == null) View.VISIBLE else View.GONE
                }
                box.addView(iv)
                box.addView(tv)
                if (favUrl != null) loadFavicon(favUrl, iv, tv)
                cell.addView(box)
                cell.addView(TextView(activity).apply {
                    text = label
                    setTextColor(pal.textPrimary)
                    textSize = if (isList) 13.5f else 11.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    gravity = if (isList) (Gravity.CENTER_VERTICAL or Gravity.START) else Gravity.CENTER
                    if (isList) setPadding((12 * d).toInt(), 0, (6 * d).toInt(), 0)
                    else setPadding((4 * d).toInt(), (5 * d).toInt(), (4 * d).toInt(), 0)
                })
                grid.addView(cell)
            }
            if (!showPhoneApps) {
                if (q.isEmpty()) {
                    addCell(if (isBn) "সব অ্যাপস" else "Phone Apps", null, null) {
                        showAppsDrawer(activity, onOpenWebApp, onLaunchApp, showPhoneApps = true)
                    }
                }
                val arr = try { JSONArray(prefs.getString("pro_webapps", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val nm = o.optString("name")
                    val u = o.optString("url")
                    if (q.isEmpty() || nm.lowercase(Locale.US).contains(q)) {
                        addCell(nm, null, u) { onOpenWebApp(u, nm) }
                    }
                }
                        } else {
                val cached = cachedPhoneApps
                if (cached != null) {
                    cached.forEach { app ->
                        if (q.isEmpty() || app.name.lowercase(Locale.US).contains(q)) {
                            addCell(app.name, app.icon, null) { onLaunchApp(app.pkg, app.name) }
                        }
                    }
                } else if (!isLoadingPhoneApps) {
                    isLoadingPhoneApps = true
                    Thread {
                        val probe = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        val list = activity.packageManager.queryIntentActivities(probe, 0)
                            .filter { it.activityInfo.packageName != activity.packageName }
                            .map { CachedAppItem(it.activityInfo.packageName, it.loadLabel(activity.packageManager).toString(), it.loadIcon(activity.packageManager)) }
                            .sortedBy { it.name.lowercase(Locale.US) }
                        cachedPhoneApps = list
                        isLoadingPhoneApps = false
                        activity.runOnUiThread { if (dlg.isShowing) renderItems(etSearch.text.toString()) }
                    }.start()
                }
            }

        }
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {
                renderItems(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        renderItems("")
        root.addView(topRow)
        root.addView(ScrollView(activity).apply { addView(grid) })
        dlg.setContentView(root)
        dlg.show()
    }

    private fun showHomeCustomizeDialog(
        activity: MainActivity,
        onPickWallpaper: () -> Unit,
        onChanged: () -> Unit
    ) {
        val prefs = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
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
        val previewTv = TextView(activity).apply {
            gravity = Gravity.CENTER
            setPadding((12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt())
        }
        fun refreshPreview() {
            val curPal = SmartProFeatures.palette(activity)
            val ts = prefs.getInt("home_ts", 44).coerceIn(26, 76)
            val rd = prefs.getInt("home_rd", 22).coerceIn(0, 26)
            val dr = prefs.getString("home_dr", "c4") ?: "c4"
            previewTv.background = SmartProFeatures.makeCard(curPal.bgBottom, 16 * d, curPal.accent, (1 * d).toInt())
            previewTv.text = "${curPal.name} • ${ts}px • R:$rd • $dr"
            previewTv.setTextColor(curPal.accent)
            previewTv.textSize = 12.5f
        }
        refreshPreview()
        card.addView(previewTv)

        val ts = prefs.getInt("home_ts", 44).coerceIn(26, 76)
        val lblTs = TextView(activity).apply {
            text = if (isBn) "ঘড়ির সাইজ: ${ts}px" else "Clock Size: ${ts}px"
            setTextColor(pal.textPrimary)
            textSize = 12f
            setPadding(0, (8 * d).toInt(), 0, 0)
        }
        val sbTs = SeekBar(activity).apply {
            max = 50
            progress = ts - 26
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    val v = p + 26
                    lblTs.text = if (isBn) "ঘড়ির সাইজ: ${v}px" else "Clock Size: ${v}px"
                    prefs.edit().putInt("home_ts", v).commit()
                    refreshPreview()
                    onChanged()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        val rd = prefs.getInt("home_rd", 22).coerceIn(0, 26)
        val lblRd = TextView(activity).apply {
            text = if (isBn) "কর্নার রেডিয়াস: ${rd}px" else "Corner: ${rd}px"
            setTextColor(pal.textPrimary)
            textSize = 12f
        }
        val sbRd = SeekBar(activity).apply {
            max = 26
            progress = rd
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    lblRd.text = if (isBn) "কর্নার রেডিয়াস: ${p}px" else "Corner: ${p}px"
                    prefs.edit().putInt("home_rd", p).commit()
                    refreshPreview()
                    onChanged()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        card.addView(lblTs)
        card.addView(sbTs)
        card.addView(lblRd)
        card.addView(sbRd)

        fun addRow(title: String, key: String, defVal: String, opts: List<Pair<String, String>>) {
            card.addView(TextView(activity).apply {
                text = title
                setTextColor(pal.accent)
                textSize = 12f
                setPadding(0, (8 * d).toInt(), 0, (4 * d).toInt())
            })
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val chips = mutableListOf<Pair<String, TextView>>()
            fun paintChips() {
                val cur = prefs.getString(key, defVal) ?: defVal
                val curPal = SmartProFeatures.palette(activity)
                chips.forEach { (k, tv) ->
                    val sel = k == cur
                    tv.setTextColor(if (sel) curPal.accentText else curPal.textSecondary)
                    tv.background = if (sel) SmartProFeatures.makeAccentPill(activity, 99 * d)
                    else SmartProFeatures.makeCard(curPal.card, 99 * d, curPal.border, (1 * d).toInt())
                }
            }
            opts.forEach { (k, label) ->
                val chip = TextView(activity).apply {
                    text = label
                    textSize = 11.5f
                    setPadding((11 * d).toInt(), (6 * d).toInt(), (11 * d).toInt(), (6 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = (6 * d).toInt() }
                    setOnClickListener {
                        if (key == "home_th") {
                            SmartProFeatures.setThemeByKey(activity, k)
                            activity.applyAppThemeEverywhere()
                        } else {
                            prefs.edit().putString(key, k).commit()
                        }
                        paintChips()
                        refreshPreview()
                        onChanged()
                    }
                }
                chips.add(k to chip)
                row.addView(chip)
            }
            paintChips()
            card.addView(HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            })
        }

        addRow(if (isBn) "থিম" else "Theme", "home_th", "base", listOf("base" to "Obsidian Pearl", "neon" to "Cyber Neon", "classic" to "Classic Gold", "modern" to "Modern Aurora"))
        addRow(if (isBn) "ঘড়ির স্টাইল" else "Clock Style", "home_tm", "thin", listOf("thin" to "Thin", "bold" to "Bold", "serif" to "Classic Serif", "neon" to "Neon Glow", "card" to "Glass Card"))
        addRow(if (isBn) "বক্স স্টাইল" else "Box Style", "home_bx", "box", listOf("box" to "Full Border", "line" to "Bottom Line"))
        addRow(if (isBn) "বাটন স্টাইল" else "Button Style", "home_bt", "fill", listOf("fill" to "Solid", "out" to "Outline"))
        addRow(if (isBn) "লেআউট" else "Layout", "home_ly", "bot", listOf("bot" to "Bottom", "mid" to "Center", "card" to "Wrapped Card"))
        addRow(if (isBn) "ড্রয়ার ভিউ" else "Drawer View", "home_dr", "c4", listOf("c3" to "3-Column", "c4" to "4-Column", "lst" to "List View"))

        val wallRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (10 * d).toInt()
            }
        }
        wallRow.addView(TextView(activity).apply {
            text = if (isBn) "গ্যালারি ছবি" else "Gallery Photo"
            gravity = Gravity.CENTER
            setTextColor(pal.accent)
            setPadding(0, (10 * d).toInt(), 0, (10 * d).toInt())
            background = SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { dlg.dismiss(); onPickWallpaper() }
        })
        if (File(activity.filesDir, "home_wallpaper.jpg").exists()) {
            wallRow.addView(TextView(activity).apply {
                text = if (isBn) "ওয়ালপেপার মুছুন" else "Clear Photo"
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#F87171"))
                setPadding(0, (10 * d).toInt(), 0, (10 * d).toInt())
                background = SmartProFeatures.makeCard(Color.parseColor("#18F87171"), 99 * d, Color.parseColor("#44F87171"), (1 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (6 * d).toInt()
                }
                setOnClickListener {
                    File(activity.filesDir, "home_wallpaper.jpg").delete()
                    cachedWall = null
                    cachedWallStamp = -1L
                    onChanged()
                    dlg.dismiss()
                }
            })
        }
        card.addView(wallRow)

        card.addView(TextView(activity).apply {
            text = if (isBn) "অ্যাপ সেটিংস (PIN, ক্লাউড, ব্রাউজার)" else "App Settings (PIN, Cloud, Browser)"
            gravity = Gravity.CENTER
            setTextColor(pal.accentText)
            setPadding(0, (10 * d).toInt(), 0, (10 * d).toInt())
            background = SmartProFeatures.makeAccentPill(activity, 99 * d)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (8 * d).toInt()
            }
            setOnClickListener {
                dlg.dismiss()
                SmartProFeatures.showGlobalHomeSettings(activity, isBn, onPickWallpaper, onChanged)
            }
        })
        dlg.setContentView(ScrollView(activity).apply { addView(card) })
        dlg.window?.setLayout(
            (activity.resources.displayMetrics.widthPixels * 0.90f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dlg.show()
    }
}
