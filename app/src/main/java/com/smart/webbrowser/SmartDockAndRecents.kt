package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.PathParser
import java.util.Locale

object SmartDockAndRecents {
    private const val PREF = "smartweb_pro_prefs"
    private var dockStyleRef: (() -> Unit)? = null
    private var dockVisRef: ((Boolean) -> Unit)? = null
    private var dockOffsetRef: ((Float, Boolean) -> Unit)? = null
    private var dockBaseTranslationY = 0f

    data class RecentEntry(
        val id: String,
        val name: String,
        val url: String,
        var locked: Boolean,
        val isWebApp: Boolean,
        val thumb: Bitmap?,
        val kindLabel: String = if (isWebApp) "App" else "Tab"
    )

    private val iconPacks = linkedMapOf(
        "classic" to Pair("Classic", listOf(
            "M4 7h16M4 12h16M4 17h16",
            "m3 10 9-7 9 7M5 10v10h14V10",
            "M6 6h12v12H6z",
            "M12 20h9M16.5 3.5a2 2 0 0 1 3 3L7 19l-4 1 1-4Z",
            "m6 9 6 6 6-6"
        )),
        "round" to Pair("Rounded", listOf(
            "M5 8h8M5 12h14M11 16h8",
            "M12 3a7 7 0 0 1 7 7v8a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-8a7 7 0 0 1 7-7Z",
            "M12 5a7 7 0 1 0 0 14 7 7 0 0 0 0-14Z",
            "M6 4h12v16l-6-4-6 4Z",
            "M12 6v12m-5-5 5 5 5-5"
        )),
        "geo" to Pair("Minimal Geo", listOf(
            "M5 7h4v4H5zM15 7h4v4h-4zM5 15h4v4H5zM15 15h4v4h-4z",
            "M12 4 4 12l8 8 8-8Z",
            "M4 7h11v11H4zM9 4h11v11",
            "M4 5h16M4 11h16M4 17h10",
            "M6 8h12l-6 9Z"
        )),
        "sharp" to Pair("Tech Sharp", listOf(
            "M3 6h18l-3 6H6l-3 6h18",
            "M12 3 3 11h3v9h12v-9h3L12 3Z",
            "M5 5h6v6H5zM13 13h6v6h-6zM13 5h6M5 19h6",
            "M4 4h12l4 4v12H4V4Zm4 10h8",
            "M5 8h14l-7 8-7-8Z"
        )),
        "soft" to Pair("Soft Loop", listOf(
            "M6 8a2 2 0 1 0 0 .1M12 8a2 2 0 1 0 0 .1M6 16h12",
            "M5 11c0-4 3-7 7-7s7 3 7 7v6a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3v-6Z",
            "M7 8a4 4 0 0 1 4-4h2a4 4 0 0 1 4 4v8a4 4 0 0 1-4 4h-2a4 4 0 0 1-4-4Z",
            "M7 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H9l-4 2V8a2 2 0 0 1 2-2Z",
            "M7 10c2 3 8 3 10 0"
        )),
        "mini" to Pair("Compact Line", listOf(
            "M6 9h12M6 15h8",
            "M5 12 12 6l7 6M8 10v8h8v-8",
            "M8 8h8v8H8z",
            "M7 17 17 7M12 17h5",
            "M8 10l4 4 4-4"
        ))
    )

    private val barStyles = listOf(
        "pill" to "Glass Pill",
        "icons" to "Icons Only",
        "box" to "Sleek Box",
        "rim" to "Double Rim",
        "glow" to "Theme Glow",
        "split" to "Split Capsule",
        "frost" to "Frosted Bar",
        "neon" to "Accent Edge",
        "ribbon" to "Glass Ribbon"
    )

    private fun vectorDrawable(ctx: Context, pathData: String, strokeColor: Int): BitmapDrawable {
        val bmp = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.scale(3f, 3f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = strokeColor
            style = Paint.Style.STROKE
            strokeWidth = 2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        cv.drawPath(PathParser.createPathFromPathData(pathData), p)
        return BitmapDrawable(ctx.resources, bmp)
    }

    fun isDockHidden(context: Context): Boolean =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("dock_hidden", false)

    fun refreshDock() {
        dockStyleRef?.invoke()
    }

    fun estimatedDockClearancePx(context: Context): Int {
        if (isDockHidden(context)) return 0
        val d = context.resources.displayMetrics.density
        val bh = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("dock_bh_int", 6).coerceIn(2, 22)
        return ((48 + bh * 2 + 6) * d).toInt()
    }

    fun setDockOffsetY(offsetY: Float, animate: Boolean = true) {
        dockBaseTranslationY = offsetY
        dockOffsetRef?.invoke(offsetY, animate)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachDock(
        activity: Activity,
        root: FrameLayout,
        onDockVisibilityChanged: (visible: Boolean) -> Unit,
        onAction: (String) -> Unit
    ): View {
        val prefs = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val d = activity.resources.displayMetrics.density
        val actions = listOf("menu", "home", "recents", "note", "hide")

        val dockWrap = FrameLayout(activity).apply {
            isClickable = false
            isFocusable = false
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = (4 * d).toInt() }
        }
        val dockRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = false
            isFocusable = false
        }
        val btnViews = mutableListOf<ImageView>()

        val edgeHandle = View(activity).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams((7 * d).toInt(), (68 * d).toInt())
        }

        fun applyDockStyle() {
            val pal = SmartProFeatures.palette(activity)
            val bh = prefs.getInt("dock_bh_int", 6).coerceIn(2, 22)
            val bw = prefs.getInt("dock_bw_int", 92).coerceIn(58, 98)
            val ic = prefs.getString("dock_ic", "classic") ?: "classic"
            val br = prefs.getString("dock_br", "pill") ?: "pill"
            val sd = prefs.getString("dock_sd", "right") ?: "right"
            val screenW = activity.resources.displayMetrics.widthPixels
            val targetW = ((screenW * (bw / 100f)).toInt()).coerceIn((245 * d).toInt(), (440 * d).toInt())
            dockRow.layoutParams = FrameLayout.LayoutParams(targetW, ViewGroup.LayoutParams.WRAP_CONTENT)
            dockRow.setPadding((10 * d).toInt(), (bh * d).toInt(), (10 * d).toInt(), (bh * d).toInt())
            dockRow.background = when (br) {
                "icons", "split" -> ColorDrawable(Color.TRANSPARENT)
                "box" -> GradientDrawable().apply {
                    cornerRadius = 14 * d
                    setColor(pal.surface)
                    setStroke((1 * d).toInt(), pal.border)
                }
                "rim" -> GradientDrawable().apply {
                    cornerRadius = 99 * d
                    setColor(pal.surface)
                    setStroke((2 * d).toInt(), pal.accent)
                }
                "glow" -> GradientDrawable().apply {
                    cornerRadius = 99 * d
                    setColor(pal.surface)
                    setStroke((1.5f * d).toInt(), pal.accentEnd)
                }
                "frost" -> GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(pal.card, pal.surface)
                ).apply {
                    cornerRadius = 99 * d
                    setStroke((1 * d).toInt(), pal.border)
                }
                "neon" -> GradientDrawable().apply {
                    cornerRadius = 99 * d
                    setColor(pal.bgBottom)
                    setStroke((1.6f * d).toInt(), pal.accent)
                }
                "ribbon" -> GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(pal.bgTop, pal.surface)
                ).apply {
                    cornerRadii = floatArrayOf(22 * d, 22 * d, 8 * d, 8 * d, 22 * d, 22 * d, 8 * d, 8 * d)
                    setStroke((1 * d).toInt(), pal.border)
                }
                else -> GradientDrawable().apply {
                    cornerRadius = 99 * d
                    setColor(pal.surface)
                    setStroke((1 * d).toInt(), pal.border)
                }
            }
            val paths = iconPacks[ic]?.second ?: iconPacks["classic"]!!.second
            btnViews.forEachIndexed { idx, iv ->
                iv.setImageDrawable(vectorDrawable(activity, paths[idx], pal.textPrimary))
                iv.background = GradientDrawable().apply {
                    cornerRadius = (if (br == "split") 13 else 99) * d
                    setColor(if (br == "split") pal.surface else pal.card)
                    setStroke((1 * d).toInt(), pal.border)
                }
            }
            edgeHandle.background = GradientDrawable().apply {
                val r = 99 * d
                cornerRadii = if (sd == "left") {
                    floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
                } else {
                    floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
                }
                setColor(pal.accent)
                setStroke((1 * d).toInt(), pal.border)
            }
            val maxW = (root.width.takeIf { it > 0 } ?: screenW) - (7 * d).toInt()
            edgeHandle.x = if (sd == "left") 0f else maxW.toFloat().coerceAtLeast(0f)
            val savedY = prefs.getFloat("dock_edge_y", -1f)
            edgeHandle.y = if (savedY > 0f) savedY else activity.resources.displayMetrics.heightPixels * 0.72f
        }

        dockStyleRef = { applyDockStyle() }
        dockOffsetRef = { offsetY, animate ->
            dockBaseTranslationY = offsetY
            if (dockWrap.visibility == View.VISIBLE && !isDockHidden(activity)) {
                dockWrap.animate().cancel()
                if (animate) {
                    dockWrap.animate().translationY(offsetY).alpha(1f).setDuration(180L).start()
                } else {
                    dockWrap.translationY = offsetY
                }
            }
        }
        dockVisRef = { visible ->
            prefs.edit().putBoolean("dock_hidden", !visible).commit()
            dockWrap.animate().cancel()
            if (visible) {
                edgeHandle.visibility = View.GONE
                dockWrap.visibility = View.VISIBLE
                dockWrap.bringToFront()
                dockWrap.animate().translationY(dockBaseTranslationY).alpha(1f).setDuration(240L).start()
            } else {
                val slideDist = (dockWrap.height.takeIf { it > 0 } ?: (84 * d).toInt()).toFloat() + 36f * d
                dockWrap.animate().translationY(slideDist).alpha(0f).setDuration(220L).withEndAction {
                    dockWrap.visibility = View.GONE
                    val curSide = prefs.getString("dock_sd", "right") ?: "right"
                    val screenW = root.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
                    val screenH = root.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
                    val handleW = (7 * d).toInt()
                    val handleH = (68 * d).toInt()
                    edgeHandle.x = if (curSide == "left") 0f else (screenW - handleW).toFloat().coerceAtLeast(0f)
                    val savedY = prefs.getFloat("dock_edge_y", -1f)
                    val maxH = (screenH - handleH - 16f * d).coerceAtLeast(16f * d)
                    edgeHandle.y = (if (savedY > 0f) savedY else screenH * 0.72f).coerceIn(16f * d, maxH)
                    edgeHandle.visibility = View.VISIBLE
                    edgeHandle.bringToFront()
                }.start()
            }
            onDockVisibilityChanged(visible)
        }



        edgeHandle.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val curSide = prefs.getString("dock_sd", "right") ?: "right"
            val w = (root.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels) - v.width
            v.x = if (curSide == "left") 0f else w.toFloat().coerceAtLeast(0f)
            val maxH = (root.height - v.height - 16f * d).coerceAtLeast(16f * d)
            if (v.y < 16f * d || v.y > maxH) {
                v.y = v.y.coerceIn(16f * d, maxH)
            }
        }

        actions.forEachIndexed { idx, act ->
            val btn = ImageView(activity).apply {
                val sz = (40 * d).toInt()
                setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(sz, sz)
            }
            var held = false
            val holdRun = Runnable {
                if (act != "hide") {
                    held = true
                    showBarSettingsDialog(activity) {
                        applyDockStyle()
                        onDockVisibilityChanged(!isDockHidden(activity))
                    }
                }
            }
            btn.setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        held = false
                        v.alpha = 0.55f
                        v.scaleX = 0.92f
                        v.scaleY = 0.92f
                        v.postDelayed(holdRun, 450L)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        v.removeCallbacks(holdRun)
                        v.alpha = 1f
                        v.scaleX = 1f
                        v.scaleY = 1f
                        if (!held) {
                            if (act == "hide") {
                                dockVisRef?.invoke(false)
                            } else {
                                onAction(act)
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        v.removeCallbacks(holdRun)
                        v.alpha = 1f
                        v.scaleX = 1f
                        v.scaleY = 1f
                        true
                    }
                    else -> true
                }
            }
            btnViews.add(btn)
            dockRow.addView(btn)
            if (idx < actions.lastIndex) {
                dockRow.addView(View(activity).apply {
                    isClickable = false
                    isFocusable = false
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
            }
        }

        var sx = 0f
        var sy = 0f
        var startY = 0f
        var moved = false
        edgeHandle.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = ev.rawX; sy = ev.rawY; startY = v.y; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (Math.abs(ev.rawX - sx) > 8 || Math.abs(ev.rawY - sy) > 8) moved = true
                    if (moved) {
                        val maxH = (root.height - v.height - (16 * d)).coerceAtLeast(16f)
                        v.y = (startY + (ev.rawY - sy)).coerceIn(16f * d, maxH)
                        val newSide = if (ev.rawX < root.width / 2f) "left" else "right"
                        prefs.edit().putString("dock_sd", newSide).putFloat("dock_edge_y", v.y).apply()
                        applyDockStyle()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        prefs.edit().putFloat("dock_edge_y", v.y).commit()
                    } else {
                        dockVisRef?.invoke(true)
                    }
                    true
                }
                else -> true
            }
        }

        dockWrap.addView(dockRow)
        root.addView(edgeHandle)
        applyDockStyle()
        return dockWrap
    }

    fun syncDockVisibility(activity: Context, showDockForScreen: Boolean) {
        if (!showDockForScreen) {
            dockVisRef?.invoke(false)
            return
        }
        val hidden = isDockHidden(activity)
        dockVisRef?.invoke(!hidden)
    }

    fun showBarSettingsDialog(activity: Activity, onChanged: () -> Unit) {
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
        val hdr = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        hdr.addView(TextView(activity).apply {
            text = if (isBn) "ডক বার সেটিংস" else "Bar Settings"
            setTextColor(pal.accent)
            textSize = 15.5f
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

        val curH = prefs.getInt("dock_bh_int", 6).coerceIn(2, 22)
        val lblH = TextView(activity).apply {
            text = if (isBn) "উচ্চতা: ${curH}px" else "Height: ${curH}px"
            setTextColor(pal.textPrimary)
            textSize = 12f
        }
        val sbH = SeekBar(activity).apply {
            max = 20
            progress = curH - 2
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + 2
                    lblH.text = if (isBn) "উচ্চতা: ${v}px" else "Height: ${v}px"
                    prefs.edit().putInt("dock_bh_int", v).commit()
                    onChanged()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        val curW = prefs.getInt("dock_bw_int", 92).coerceIn(58, 98)
        val lblW = TextView(activity).apply {
            text = if (isBn) "প্রস্থ: $curW%" else "Width: $curW%"
            setTextColor(pal.textPrimary)
            textSize = 12f
        }
        val sbW = SeekBar(activity).apply {
            max = 40
            progress = curW - 58
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + 58
                    lblW.text = if (isBn) "প্রস্থ: $v%" else "Width: $v%"
                    prefs.edit().putInt("dock_bw_int", v).commit()
                    onChanged()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        card.addView(lblH)
        card.addView(sbH)
        card.addView(lblW)
        card.addView(sbW)

        fun addChipSection(
            title: String,
            options: List<Pair<String, String>>,
            prefKey: String,
            defVal: String
        ) {
            card.addView(TextView(activity).apply {
                text = title
                setTextColor(pal.accent)
                textSize = 12.5f
                setPadding(0, (10 * d).toInt(), 0, (6 * d).toInt())
            })
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val chips = mutableListOf<Pair<String, TextView>>()
            fun paintChips() {
                val active = prefs.getString(prefKey, defVal) ?: defVal
                chips.forEach { (k, tv) ->
                    val sel = k == active
                    tv.setTextColor(if (sel) pal.accentText else pal.textSecondary)
                    tv.background = if (sel) SmartProFeatures.makeAccentPill(activity, 99 * d)
                    else SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
                }
            }
            options.forEach { (k, label) ->
                val chip = TextView(activity).apply {
                    text = label
                    textSize = 12f
                    setPadding((12 * d).toInt(), (7 * d).toInt(), (12 * d).toInt(), (7 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = (6 * d).toInt() }
                    setOnClickListener {
                        prefs.edit().putString(prefKey, k).commit()
                        paintChips()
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

        addChipSection(if (isBn) "আইকন স্টাইল" else "Icon Style", iconPacks.map { it.key to it.value.first }, "dock_ic", "classic")
        addChipSection(if (isBn) "বার স্টাইল" else "Bar Style", barStyles, "dock_br", "pill")
        addChipSection(
            if (isBn) "এজ লাইন অবস্থান" else "Navigation Edge",
            listOf("left" to if (isBn) "বাম পাশে" else "Left Edge", "right" to if (isBn) "ডান পাশে" else "Right Edge"),
            "dock_sd",
            "right"
        )

        dlg.setContentView(ScrollView(activity).apply { addView(card) })
        dlg.window?.setLayout(
            (activity.resources.displayMetrics.widthPixels * 0.90f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dlg.show()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun buildRecentsView(
        activity: Activity,
        entries: List<RecentEntry>,
        onOpen: (String) -> Unit,
                onPin: (String, Boolean) -> Unit,
        onCloseOne: (String) -> Unit,
        onClearUnlocked: () -> Unit,
        onDismissEmpty: () -> Unit = {}
    ): View {
        val pal = SmartProFeatures.palette(activity)
        val isBn = SmartProFeatures.isBn(activity)
        val d = activity.resources.displayMetrics.density
        val wrap = FrameLayout(activity).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(pal.bgTop, pal.bgBottom)
            )
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { onDismissEmpty() }
        }
        val mi = ActivityManager.MemoryInfo()
        (activity.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
        val free = String.format(Locale.US, "%.1f", mi.availMem / (1024.0 * 1024.0 * 1024.0))
        val total = String.format(Locale.US, "%.1f", mi.totalMem / (1024.0 * 1024.0 * 1024.0))
        wrap.addView(TextView(activity).apply {
            text = if (isBn) "$free GB / $total GB খালি" else "$free GB of $total GB available"

            setTextColor(pal.textSecondary)
            textSize = 12f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply { setMargins(0, (12 * d).toInt(), (18 * d).toInt(), 0) }
        })

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((42 * d).toInt(), (42 * d).toInt(), (42 * d).toInt(), (72 * d).toInt())
        }
        val cardW = (activity.resources.displayMetrics.widthPixels * 0.58f)
            .toInt().coerceAtMost((250 * d).toInt())
        val cardH = (cardW * 18.5f / 9f)
            .toInt().coerceAtMost((activity.resources.displayMetrics.heightPixels * 0.58f).toInt())

        if (entries.isEmpty()) {
            wrap.addView(TextView(activity).apply {
                text = if (isBn) "কোনো রিসেন্ট অ্যাপ বা ট্যাব নেই" else "No recent tabs or WebApps"
                setTextColor(pal.textSecondary)
                textSize = 14f
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            })
        } else {
            entries.forEach { item ->
                val col = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        cardW,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = (16 * d).toInt() }
                }
                val badge = item.name.trim().take(1).uppercase(Locale.US).ifEmpty { "W" }
                val kindTag = item.kindLabel
                col.addView(TextView(activity).apply {
                    text = "$badge • ${item.name}  [$kindTag]"
                    setTextColor(pal.textPrimary)
                    textSize = 12.5f
                    maxLines = 1
                    setPadding((4 * d).toInt(), 0, 0, (8 * d).toInt())
                })
                val box = FrameLayout(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(cardW, cardH)
                    background = SmartProFeatures.makeCard(
                        pal.surface,
                        26 * d,
                        if (item.locked) pal.accent else pal.border,
                        (1.5f * d).toInt()
                    )
                    clipToOutline = true
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, 26 * d)
                        }
                    }
                }
                if (item.thumb != null) {
                    box.addView(ImageView(activity).apply {
                        setImageBitmap(item.thumb)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    })
                } else {
                    box.addView(TextView(activity).apply {
                        text = item.name
                        gravity = Gravity.CENTER
                        setTextColor(pal.textSecondary)
                        textSize = 14f
                        setPadding((14 * d).toInt(), 0, (14 * d).toInt(), 0)
                    })
                }
                val pinTv = TextView(activity).apply {
                    text = if (item.locked) "★" else "☆"
                    gravity = Gravity.CENTER
                    textSize = 14f
                    setTextColor(if (item.locked) pal.accentText else pal.textPrimary)
                    background = if (item.locked) SmartProFeatures.makeAccentPill(activity, 99 * d)
                    else SmartProFeatures.makeCard(pal.surface, 99 * d, pal.border, (1 * d).toInt())
                    layoutParams = FrameLayout.LayoutParams(
                        (32 * d).toInt(),
                        (32 * d).toInt(),
                        Gravity.TOP or Gravity.END
                    ).apply { setMargins(0, (10 * d).toInt(), (10 * d).toInt(), 0) }
                    setOnClickListener {
                        item.locked = !item.locked
                        text = if (item.locked) "★" else "☆"
                        setTextColor(if (item.locked) pal.accentText else pal.textPrimary)
                        background = if (item.locked) SmartProFeatures.makeAccentPill(activity, 99 * d)
                        else SmartProFeatures.makeCard(pal.surface, 99 * d, pal.border, (1 * d).toInt())
                        box.background = SmartProFeatures.makeCard(
                            pal.surface,
                            26 * d,
                            if (item.locked) pal.accent else pal.border,
                            (1.5f * d).toInt()
                        )
                        onPin(item.id, item.locked)
                    }
                }
                box.addView(pinTv)
                var dy = 0f
                var downY = 0f
                box.setOnTouchListener { _, ev ->
                    when (ev.action) {
                        MotionEvent.ACTION_DOWN -> { downY = ev.rawY; dy = 0f; true }
                        MotionEvent.ACTION_MOVE -> {
                            val my = ev.rawY - downY
                            if (my < -10f * d) {
                                box.parent?.requestDisallowInterceptTouchEvent(true)
                            }
                            if (my < 0f) {
                                dy = if (item.locked) my * 0.2f else my
                                col.translationY = dy
                                col.alpha = if (item.locked) 1f else (1f + dy / (230f * d)).coerceIn(0.15f, 1f)
                            }
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            if (!item.locked && dy < -60f * d) {
                                row.removeView(col)
                                onCloseOne(item.id)
                            } else if (Math.abs(dy) < 10f * d) {
                                onOpen(item.id)
                            } else {
                                col.animate().translationY(0f).alpha(1f).setDuration(180).start()
                            }
                            true
                        }
                        else -> true
                    }
                }
                col.addView(box)
                row.addView(col)
            }
            val hsv = HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                isFillViewport = true
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                row.layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                addView(row)
            }
            var sawDown = false
            var tapDownX = 0f
            var tapDownY = 0f
            var tapMoved = false
            val touchSlop = android.view.ViewConfiguration.get(activity).scaledTouchSlop
            hsv.setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        sawDown = true
                        tapDownX = ev.rawX
                        tapDownY = ev.rawY
                        tapMoved = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!sawDown || Math.abs(ev.rawX - tapDownX) > touchSlop || Math.abs(ev.rawY - tapDownY) > touchSlop) {
                            tapMoved = true
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        if (sawDown && !tapMoved) {
                            onDismissEmpty()
                        }
                        sawDown = false
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        sawDown = false
                    }
                }
                false
            }
            wrap.addView(hsv)
        }

        wrap.addView(TextView(activity).apply {
            text = "×"
            gravity = Gravity.CENTER
            textSize = 24f
            setTextColor(pal.textPrimary)
            background = SmartProFeatures.makeCard(pal.surface, 99 * d, pal.border, (1.2f * d).toInt())
            layoutParams = FrameLayout.LayoutParams(
                (50 * d).toInt(),
                (50 * d).toInt(),
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = (14 * d).toInt() }
            setOnClickListener { onClearUnlocked() }
        })
        return wrap
    }
}
