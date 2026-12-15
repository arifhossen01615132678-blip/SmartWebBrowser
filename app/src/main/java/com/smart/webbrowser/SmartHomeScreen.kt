package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SmartHomeScreen {
    private const val PREF = "smartweb_pro_prefs"

    private fun normalizeUrl(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        return if (s.startsWith("http://", true) || s.startsWith("https://", true)) s else "https://$s"
    }

    private fun loadSavedWallpaper(ctx: Context): BitmapDrawable? {
        val f = File(ctx.filesDir, "home_wallpaper.jpg")
        if (!f.exists()) return null
        val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return null
        return BitmapDrawable(ctx.resources, bmp)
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
        val tvTime = TextView(activity).apply {
            text = SimpleDateFormat("hh:mm", Locale.US).format(Date())
            setTextColor(Color.parseColor("#F3F2EE"))
        }
        val tvDate = TextView(activity).apply {
            text = SimpleDateFormat("EEE, MMM dd", Locale.US).format(Date())
            setTextColor(Color.parseColor("#CCF3F2EE"))
            textSize = 13f
            setPadding(0, (4 * d).toInt(), 0, 0)
        }
        clockBox.addView(tvTime)
        clockBox.addView(tvDate)

        val spacer = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        }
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
                        val u = normalizeUrl(text.toString())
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
                    val u = normalizeUrl(et.text.toString())
                    if (u.isNotEmpty()) onGo(u)
                }
            }
            row.addView(et)
            row.addView(goPill)
            return Pair(row, et)
        }

        val (browserRow, browserEt) = makeInputRow("Browser") { u -> onOpenBrowser(u) }
        val (webAppRow, webAppEt) = makeInputRow("WebApp") { u ->
            webAppEt.setText("")
            onOpenWebApp(u, "")
        }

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
        val btnApps = makeActionBtn("Apps", (8 * d).toInt())
        val btnSave = makeActionBtn("Save Link", 0)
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

        val holdRun = Runnable {
            showHomeCustomizeDialog(activity, onPickWallpaper) { applyHomeStyle() }
        }
        stage.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { stage.postDelayed(holdRun, 450L); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { stage.removeCallbacks(holdRun); true }
                else -> false
            }
        }
        applyHomeStyle()
        return stage
    }
        card.addView(lblTs)
        card.addView(sbTs)
        card.addView(lblRd)
        card.addView(sbRd)

        fun addRow(
            title: String,
            key: String,
            defVal: String,
            opts: List<Pair<String, String>>
        ) {
            card.addView(TextView(activity).apply {
                text = title
                setTextColor(Color.parseColor("#F3EBDA"))
                textSize = 12f
                setPadding(0, (8 * d).toInt(), 0, (4 * d).toInt())
            })
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val cur = prefs.getString(key, defVal) ?: defVal
            opts.forEach { (k, label) ->
                val sel = k == cur
                row.addView(TextView(activity).apply {
                    text = label
                    textSize = 11.5f
                    setTextColor(Color.parseColor(if (sel) "#141519" else "#DCDAD3"))
                    setPadding((11 * d).toInt(), (6 * d).toInt(), (11 * d).toInt(), (6 * d).toInt())
                    background = if (sel) SmartOverlayManager.champagnePill(99f)
                    else SmartProFeatures.makeMinimalCard("#14FFFFFF", 99f, "#24FFFFFF")
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = (6 * d).toInt() }
                    setOnClickListener {
                        prefs.edit().putString(key, k).apply()
                        onChanged()
                        dlg.dismiss()
                        showHomeCustomizeDialog(activity, onPickWallpaper, onChanged)
                    }
                })
            }
            card.addView(HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            })
        }
        addRow(
            "Theme",
            "home_th",
            "base",
            listOf(
                "base" to "Obsidian Pearl",
                "neon" to "Cyber Neon",
                "classic" to "Classic Gold",
                "modern" to "Modern Aurora"
            )
        )
        addRow(
            "Clock Style",
            "home_tm",
            "thin",
            listOf(
                "thin" to "Thin",
                "bold" to "Bold",
                "serif" to "Classic Serif",
                "neon" to "Neon Glow",
                "card" to "Glass Card"
            )
        )
        addRow("Box Style", "home_bx", "box", listOf("box" to "Full Border", "line" to "Bottom Line"))
        addRow("Button Style", "home_bt", "fill", listOf("fill" to "Solid", "out" to "Outline"))
        addRow("Layout", "home_ly", "bot", listOf("bot" to "Bottom", "mid" to "Center", "card" to "Wrapped Card"))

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
