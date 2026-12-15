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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SmartHomeScreen {
    private const val PREF = "smartweb_pro_prefs"
    private var cachedWall: BitmapDrawable? = null
    private var cachedWallStamp = -1L

    private fun resolveInputToUrl(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        if (s.startsWith("http://", true) || s.startsWith("https://", true)) return s
        if (!s.contains(" ") && s.contains(".")) return "https://$s"
        val eng = SmartProFeatures.searchEngines
            .getOrElse(SmartProFeatures.currentSearchEngine) { SmartProFeatures.searchEngines[0] }
        return eng.third + Uri.encode(s)
    }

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
    @SuppressLint("ClickableViewAccessibility")
    fun buildHomeView(
        activity: MainActivity,
        onOpenBrowser: (String) -> Unit,
        onOpenWebApp: (String, String) -> Unit,
        onToggleVpn: (() -> Unit) -> Unit,
        onLaunchApp: (String, String) -> Unit,
        onPickWallpaper: () -> Unit
    ): View {
        val prefs = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val d = activity.resources.displayMetrics.density
        val isBn = prefs.getString("lang", "en") == "bn"

        val stage = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * d).toInt(), (26 * d).toInt(), (16 * d).toInt(), (16 * d).toInt())
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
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
        val tvTime = TextView(activity).apply { setTextColor(Color.parseColor("#F3F2EE")) }
        val tvDate = TextView(activity).apply {
            setTextColor(Color.parseColor("#CCF3F2EE"))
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

        fun makeInputRow(hintText: String, onGo: (String) -> Unit): Pair<LinearLayout, EditText> {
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
                hint = hintText
                setTextColor(Color.parseColor("#F3F2EE"))
                setHintTextColor(Color.parseColor("#6BF3F2EE"))
                textSize = 14f
                background = null
                isSingleLine = true
                imeOptions = EditorInfo.IME_ACTION_DONE
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnEditorActionListener { _, actionId, _ ->
                    if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                        val u = resolveInputToUrl(text.toString())
                        if (u.isNotEmpty()) onGo(u)
                        true
                    } else false
                }
            }
            val goPill = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((13 * d).toInt(), 0, (6 * d).toInt(), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    (36 * d).toInt()
                )
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.parseColor("#FF252830"), Color.parseColor("#FF15171C"))
                ).apply {
                    cornerRadius = 99 * d
                    setStroke((1 * d).toInt(), Color.parseColor("#2EFFFFFF"))
                }
                addView(TextView(activity).apply {
                    text = "Go"
                    setTextColor(Color.parseColor("#F6F4EF"))
                    textSize = 13f
                    setPadding(0, 0, (7 * d).toInt(), 0)
                })
                addView(TextView(activity).apply {
                    text = "↗"
                    gravity = Gravity.CENTER
                    textSize = 12f
                    setTextColor(Color.parseColor("#141519"))
                    background = SmartOverlayManager.champagnePill(99f)
                    layoutParams = LinearLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt())
                })
                setOnClickListener {
                    val u = resolveInputToUrl(et.text.toString())
                    if (u.isNotEmpty()) onGo(u)
                }
            }
            row.addView(et)
            row.addView(goPill)
            return Pair(row, et)
        }

        val (browserRow, browserEt) = makeInputRow(if (isBn) "ব্রাউজার" else "Browser") { u ->
            onOpenBrowser(u)
        }
        lateinit var webAppEt: EditText
        val (webAppRow, webAppInput) = makeInputRow(if (isBn) "ওয়েবঅ্যাপ" else "WebApp") { u ->
            webAppEt.setText("")
            onOpenWebApp(u, "")
        }
        webAppEt = webAppInput

        val doubleTapDet = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                showBrowserPicker(activity)
                return true
            }
        })
        browserEt.setOnTouchListener { _, ev ->
            doubleTapDet.onTouchEvent(ev)
            false
        }

        val btnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (42 * d).toInt()
            )
        }
        fun makeActionBtn(label: String, endGap: Int): TextView = TextView(activity).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 13f
            setTextColor(Color.parseColor("#F3F2EE"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = endGap
            }
        }
        val btnVpn = makeActionBtn(
            if (SmartVpnHelper.isVpnActive(activity)) "1.1.1.1 ON" else "1.1.1.1 OFF",
            (8 * d).toInt()
        )
        val btnApps = makeActionBtn(if (isBn) "অ্যাপস" else "Apps", (8 * d).toInt())
        val btnSave = makeActionBtn(if (isBn) "লিংক সেভ" else "Save Link", 0)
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
            val th = prefs.getString("home_th", "base") ?: "base"
            val tm = prefs.getString("home_tm", "thin") ?: "thin"
            val bx = prefs.getString("home_bx", "box") ?: "box"
            val bt = prefs.getString("home_bt", "fill") ?: "fill"
            val ly = prefs.getString("home_ly", "bot") ?: "bot"
            val ts = prefs.getInt("home_ts", 44).coerceIn(26, 76)
            val rd = prefs.getInt("home_rd", 22).coerceIn(0, 26)

            val wall = loadSavedWallpaper(activity)
            if (wall != null) {
                stage.background = wall
            } else {
                val colors = when (th) {
                    "neon" -> intArrayOf(Color.parseColor("#FF0D2538"), Color.parseColor("#FF060A12"))
                    "classic" -> intArrayOf(Color.parseColor("#FF2A231B"), Color.parseColor("#FF14110E"))
                    "modern" -> intArrayOf(Color.parseColor("#FF211C3D"), Color.parseColor("#FF0D101D"))
                    else -> intArrayOf(Color.parseColor("#FF1B2230"), Color.parseColor("#FF0B0E15"))
                }
                stage.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors)
            }

            tvTime.textSize = ts.toFloat()
            tvTime.setTextColor(Color.parseColor(if (tm == "neon") "#38F9D7" else "#F3F2EE"))
            tvTime.typeface = when (tm) {
                "bold", "neon" -> Typeface.DEFAULT_BOLD
                "serif" -> Typeface.SERIF
                else -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            }
            if (tm == "card") {
                clockBox.setPadding((22 * d).toInt(), (10 * d).toInt(), (22 * d).toInt(), (10 * d).toInt())
                clockBox.background = SmartProFeatures.makeMinimalCard("#B80E1015", 20f, "#38FFFFFF")
            } else {
                clockBox.setPadding((8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt())
                clockBox.background = null
            }

            listOf(browserRow, webAppRow).forEach { r ->
                r.background = if (bx == "line") {
                    GradientDrawable().apply {
                        setColor(Color.TRANSPARENT)
                        setStroke((1 * d).toInt(), Color.parseColor("#38FFFFFF"))
                    }
                } else {
                    GradientDrawable().apply {
                        cornerRadius = rd * d
                        setColor(Color.parseColor("#0DFFFFFF"))
                        setStroke((1 * d).toInt(), Color.parseColor("#24FFFFFF"))
                    }
                }
            }
            listOf(btnVpn, btnApps, btnSave).forEach { b ->
                if (bt == "out") {
                    b.setTextColor(Color.parseColor("#F3EBDA"))
                    b.background = GradientDrawable().apply {
                        cornerRadius = rd * d
                        setColor(Color.TRANSPARENT)
                        setStroke((1 * d).toInt(), Color.parseColor("#FFF3EBDA"))
                    }
                } else {
                    b.setTextColor(Color.parseColor("#F3F2EE"))
                    b.background = GradientDrawable().apply {
                        cornerRadius = rd * d
                        setColor(Color.parseColor("#C20E1015"))
                        setStroke((1 * d).toInt(), Color.parseColor("#38FFFFFF"))
                    }
                }
            }
            if (ly == "card") {
                controls.setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
                controls.background = SmartProFeatures.makeMinimalCard("#D10E1015", 22f, "#29FFFFFF")
            } else {
                controls.setPadding(0, 0, 0, 0)
                controls.background = null
            }
            stage.gravity = if (ly == "mid") Gravity.CENTER else Gravity.TOP
            spacer.visibility = if (ly == "mid") View.GONE else View.VISIBLE
            (controls.layoutParams as LinearLayout.LayoutParams).topMargin =
                if (ly == "mid") (24 * d).toInt() else 0
        }

        btnVpn.setOnClickListener {
            onToggleVpn {
                btnVpn.text = if (SmartVpnHelper.isVpnActive(activity)) "1.1.1.1 ON" else "1.1.1.1 OFF"
            }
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
        applyHomeStyle()
        return stage
    }
    private fun showBrowserPicker(activity: Activity) {
        val prefs = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
        val browsers = activity.packageManager.queryIntentActivities(probe, 0)
            .filter { it.activityInfo.packageName != activity.packageName }
            .distinctBy { it.activityInfo.packageName }
        val labels = browsers.map { it.loadLabel(activity.packageManager).toString() }
        val curPkg = prefs.getString("selected_browser_pkg", "") ?: ""
        val selIdx = browsers.indexOfFirst { it.activityInfo.packageName == curPkg }
        SmartProFeatures.showDarkOptionSheet(
            activity as MainActivity,
            "Select Browser",
            labels,
            selIdx
        ) { idx ->
            val ri = browsers[idx]
            prefs.edit()
                .putString("selected_browser_pkg", ri.activityInfo.packageName)
                .putString("selected_browser_name", labels[idx])
                .apply()
        }
    }

    private fun showSaveLinkDialog(
        activity: Activity,
        onOpenWebApp: (String, String) -> Unit,
        onOpenBrowser: (String) -> Unit
    ) {
        val prefs = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val d = activity.resources.displayMetrics.density
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartOverlayManager.glassCard("#F20E1015", 22f, "#28FFFFFF")
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
        }
        val etName = EditText(activity).apply {
            hint = "Link name..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            isSingleLine = true
        }
        val etUrl = EditText(activity).apply {
            hint = "Paste link..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            isSingleLine = true
        }
        val listBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        fun reloadList() {
            listBox.removeAllViews()
            val arr = JSONArray(prefs.getString("pro_webapps", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val nm = obj.optString("name")
                val url = obj.optString("url")
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
                }
                row.addView(TextView(activity).apply {
                    text = nm
                    setTextColor(Color.parseColor("#F3F2EE"))
                    textSize = 13f
                    maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(TextView(activity).apply {
                    text = "WebApp"
                    setTextColor(Color.parseColor("#F3EBDA"))
                    textSize = 11f
                    setPadding((9 * d).toInt(), (5 * d).toInt(), (9 * d).toInt(), (5 * d).toInt())
                    background = SmartProFeatures.makeMinimalCard("#1B2230", 99f, "#33FFFFFF")
                    setOnClickListener { dlg.dismiss(); onOpenWebApp(url, nm) }
                })
                row.addView(TextView(activity).apply {
                    text = "Browser"
                    setTextColor(Color.parseColor("#F3F2EE"))
                    textSize = 11f
                    setPadding((9 * d).toInt(), (5 * d).toInt(), (9 * d).toInt(), (5 * d).toInt())
                    background = SmartProFeatures.makeMinimalCard("#1B2230", 99f, "#33FFFFFF")
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = (5 * d).toInt() }
                    setOnClickListener { dlg.dismiss(); onOpenBrowser(url) }
                })
                row.addView(TextView(activity).apply {
                    text = "×"
                    setTextColor(Color.parseColor("#F87171"))
                    textSize = 14f
                    setPadding((8 * d).toInt(), (3 * d).toInt(), (4 * d).toInt(), (3 * d).toInt())
                    setOnClickListener {
                        val next = JSONArray()
                        for (j in 0 until arr.length()) {
                            if (j != i) next.put(arr.getJSONObject(j))
                        }
                        prefs.edit().putString("pro_webapps", next.toString()).apply()
                        reloadList()
                    }
                })
                listBox.addView(row)
            }
        }

        val btnAdd = TextView(activity).apply {
            text = "Save"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#141519"))
            background = SmartOverlayManager.champagnePill(99f)
            setPadding(0, (9 * d).toInt(), 0, (9 * d).toInt())
            setOnClickListener {
                val raw = etUrl.text.toString().trim()
                if (raw.isEmpty() || raw.startsWith("javascript:", true)) return@setOnClickListener
                val u = resolveInputToUrl(raw)
                val arr = JSONArray(prefs.getString("pro_webapps", "[]") ?: "[]")
                var dup = false
                for (i in 0 until arr.length()) {
                    if (arr.getJSONObject(i).optString("url").equals(u, true)) dup = true
                }
                if (!dup) {
                    val nm = etName.text.toString().trim().ifEmpty { Uri.parse(u).host ?: u }
                    arr.put(JSONObject().put("name", nm).put("url", u))
                    prefs.edit().putString("pro_webapps", arr.toString()).apply()
                    etName.setText("")
                    etUrl.setText("")
                    reloadList()
                }
            }
        }
        reloadList()
        card.addView(etName)
        card.addView(etUrl)
        card.addView(btnAdd)
        card.addView(ScrollView(activity).apply { addView(listBox) })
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
        val d = activity.resources.displayMetrics.density
        val mode = prefs.getString("home_dr", "c4") ?: "c4"
        val cols = when (mode) { "c3" -> 3; "lst" -> 1; else -> 4 }
        val dlg = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#090B10"))
            setPadding((14 * d).toInt(), (36 * d).toInt(), (14 * d).toInt(), (18 * d).toInt())
        }
        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val etSearch = EditText(activity).apply {
            hint = if (showPhoneApps) "Search phone apps..." else "Search WebApps..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnClose = TextView(activity).apply {
            text = "Close"
            setTextColor(Color.parseColor("#F3EBDA"))
            setPadding((12 * d).toInt(), (7 * d).toInt(), (12 * d).toInt(), (7 * d).toInt())
            background = SmartProFeatures.makeMinimalCard("#14FFFFFF", 99f, "#33FFFFFF")
            setOnClickListener { dlg.dismiss() }
        }
        topRow.addView(etSearch)
        topRow.addView(btnClose)
        val grid = GridLayout(activity).apply { columnCount = cols }

        fun loadFavicon(url: String, iv: ImageView, fallback: TextView) {
            val host = try { Uri.parse(url).host.orEmpty() } catch (_: Exception) { "" }
            if (host.isEmpty()) return
            Thread {
                try {
                    val base = "https://google.com" + "/s2/favicons?sz=128&domain="

                    val iconUrl = base + Uri.encode(host)
                    val bmp: Bitmap? = URL(iconUrl).openStream().use {
                        BitmapFactory.decodeStream(it)
                    }
                    if (bmp != null) {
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
                val cell = LinearLayout(activity).apply {
                    orientation = if (mode == "lst") LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding((8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt())
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = 0
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    }
                    setOnClickListener { dlg.dismiss(); onClick() }
                }
                val box = FrameLayout(activity).apply {
                    layoutParams = LinearLayout.LayoutParams((48 * d).toInt(), (48 * d).toInt())
                    background = SmartProFeatures.makeMinimalCard("#16FFFFFF", 14f, "#2EFFFFFF")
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
                    setTextColor(Color.parseColor("#F3EBDA"))
                    textSize = 16f
                    visibility = if (iconDrawable == null) View.VISIBLE else View.GONE
                }
                box.addView(iv)
                box.addView(tv)
                if (favUrl != null) loadFavicon(favUrl, iv, tv)
                cell.addView(box)
                cell.addView(TextView(activity).apply {
                    text = label
                    setTextColor(Color.parseColor("#F3F2EE"))
                    textSize = 11.5f
                    maxLines = 1
                    gravity = Gravity.CENTER
                    setPadding((6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), 0)
                })
                grid.addView(cell)
            }
            if (!showPhoneApps) {
                if (q.isEmpty()) {
                    addCell("All Apps", null, null) {
                        showAppsDrawer(activity, onOpenWebApp, onLaunchApp, showPhoneApps = true)
                    }
                }
                val arr = JSONArray(prefs.getString("pro_webapps", "[]") ?: "[]")
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val nm = o.optString("name")
                    val u = o.optString("url")
                    if (q.isEmpty() || nm.lowercase(Locale.US).contains(q)) {
                        addCell(nm, null, u) { onOpenWebApp(u, nm) }
                    }
                }
            } else {
                val probe = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                activity.packageManager.queryIntentActivities(probe, 0)
                    .filter { it.activityInfo.packageName != activity.packageName }
                    .sortedBy { it.loadLabel(activity.packageManager).toString().lowercase(Locale.US) }
                    .forEach { ri ->
                        val nm = ri.loadLabel(activity.packageManager).toString()
                        if (q.isEmpty() || nm.lowercase(Locale.US).contains(q)) {
                            addCell(nm, ri.loadIcon(activity.packageManager), null) {
                                onLaunchApp(ri.activityInfo.packageName, nm)
                            }
                        }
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
        val d = activity.resources.displayMetrics.density
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartOverlayManager.glassCard("#F20E1015", 22f, "#28FFFFFF")
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
        }
        val previewTv = TextView(activity).apply {
            gravity = Gravity.CENTER
            setPadding((12 * d).toInt(), (16 * d).toInt(), (12 * d).toInt(), (16 * d).toInt())
            background = SmartProFeatures.makeMinimalCard("#EB0B0E15", 16f, "#47F3EBDA")
        }
        fun refreshPreview() {
            val th = prefs.getString("home_th", "base") ?: "base"
            val ts = prefs.getInt("home_ts", 44).coerceIn(26, 76)
            val rd = prefs.getInt("home_rd", 22).coerceIn(0, 26)
            val dr = prefs.getString("home_dr", "c4") ?: "c4"
            previewTv.text = "Live Preview • $th • ${ts}px • R:$rd • $dr"
            previewTv.setTextColor(Color.parseColor(if (th == "neon") "#38F9D7" else "#F3EBDA"))
            previewTv.textSize = 12.5f
        }
        refreshPreview()
        card.addView(previewTv)

        val ts = prefs.getInt("home_ts", 44).coerceIn(26, 76)
        val lblTs = TextView(activity).apply {
            text = "Clock Size: ${ts}px"
            setTextColor(Color.parseColor("#DCDAD3"))
            textSize = 12f
            setPadding(0, (8 * d).toInt(), 0, 0)
        }
        val sbTs = SeekBar(activity).apply {
            max = 50
            progress = ts - 26
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    val v = p + 26
                    lblTs.text = "Clock Size: ${v}px"
                    prefs.edit().putInt("home_ts", v).apply()
                    refreshPreview()
                    onChanged()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        val rd = prefs.getInt("home_rd", 22).coerceIn(0, 26)
        val lblRd = TextView(activity).apply {
            text = "Corner: ${rd}px"
            setTextColor(Color.parseColor("#DCDAD3"))
            textSize = 12f
        }
        val sbRd = SeekBar(activity).apply {
            max = 26
            progress = rd
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    lblRd.text = "Corner: ${p}px"
                    prefs.edit().putInt("home_rd", p).apply()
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
                setTextColor(Color.parseColor("#F3EBDA"))
                textSize = 12f
                setPadding(0, (8 * d).toInt(), 0, (4 * d).toInt())
            })
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val chips = mutableListOf<Pair<String, TextView>>()
            fun paintChips() {
                val cur = prefs.getString(key, defVal) ?: defVal
                chips.forEach { (k, tv) ->
                    val sel = k == cur
                    tv.setTextColor(Color.parseColor(if (sel) "#141519" else "#DCDAD3"))
                    tv.background = if (sel) SmartOverlayManager.champagnePill(99f)
                    else SmartProFeatures.makeMinimalCard("#14FFFFFF", 99f, "#24FFFFFF")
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
                        prefs.edit().putString(key, k).apply()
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

        addRow("Theme", "home_th", "base", listOf("base" to "Obsidian Pearl", "neon" to "Cyber Neon", "classic" to "Classic Gold", "modern" to "Modern Aurora"))
        addRow("Clock Style", "home_tm", "thin", listOf("thin" to "Thin", "bold" to "Bold", "serif" to "Classic Serif", "neon" to "Neon Glow", "card" to "Glass Card"))
        addRow("Box Style", "home_bx", "box", listOf("box" to "Full Border", "line" to "Bottom Line"))
        addRow("Button Style", "home_bt", "fill", listOf("fill" to "Solid", "out" to "Outline"))
        addRow("Layout", "home_ly", "bot", listOf("bot" to "Bottom", "mid" to "Center", "card" to "Wrapped Card"))
        addRow("Drawer View", "home_dr", "c4", listOf("c3" to "3-Column", "c4" to "4-Column", "lst" to "List View"))

        card.addView(TextView(activity).apply {
            text = "Pick Gallery Photo"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#F3EBDA"))
            setPadding(0, (10 * d).toInt(), 0, (10 * d).toInt())
            background = SmartProFeatures.makeMinimalCard("#1B2230", 99f, "#33FFFFFF")
            setOnClickListener { dlg.dismiss(); onPickWallpaper() }
        })
        card.addView(TextView(activity).apply {
            text = "App Settings (PIN, Cloud, Language)"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#141519"))
            setPadding(0, (10 * d).toInt(), 0, (10 * d).toInt())
            background = SmartOverlayManager.champagnePill(99f)
            setOnClickListener {
                dlg.dismiss()
                val isBn = prefs.getString("lang", "en") == "bn"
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
