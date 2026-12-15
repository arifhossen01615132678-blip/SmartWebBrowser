package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.ClipboardManager
import android.content.Context
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.*
import android.webkit.WebView
import android.widget.*
import androidx.core.graphics.PathParser
import org.json.JSONArray

object SmartTrackpadOverlay {
    private const val PREF = "smartweb_trackpad_prefs"
    private var speedMultiplier = 1.6f
    private var autoHideSeconds = 0
    private var cursorSizeStage = 1
    private var cursorDesign = 0
    var clickAreaRadiusPx = 12f
    private val autoPasteQueue = mutableListOf<String>()
    private var autoPasteIndex = 0
    private val uiHandler = Handler(Looper.getMainLooper())
    private var hideRunnable: Runnable? = null
    private var btnPasteLabelRef: TextView? = null
    private var cursorEdgeLine: FrameLayout? = null

    private fun loadSaved(context: Context, box: View) {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val d = context.resources.displayMetrics.density
        speedMultiplier = p.getFloat("speed", 1.6f)
        autoHideSeconds = p.getInt("auto_hide", 0)
        cursorSizeStage = p.getInt("c_size", 1)
        cursorDesign = p.getInt("c_design", 0)
        clickAreaRadiusPx = p.getFloat("c_radius", 12f)
        box.layoutParams = box.layoutParams.apply {
            width = p.getInt("w", (220 * d).toInt())
            height = p.getInt("h", (225 * d).toInt())
        }
        val sx = p.getFloat("x", -1f)
        val sy = p.getFloat("y", -1f)
        if (sx >= 0f) box.x = sx
        if (sy >= 0f) box.y = sy

        autoPasteQueue.clear()
        try {
            val arr = JSONArray(p.getString("paste_queue", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val s = arr.optString(i)
                if (s.isNotBlank()) autoPasteQueue.add(s)
            }
        } catch (_: Exception) {}
        autoPasteIndex = p.getInt("paste_idx", 0).coerceIn(0, autoPasteQueue.size.coerceAtLeast(1) - 1)
        if (autoPasteQueue.isEmpty()) autoPasteIndex = 0
    }

    private fun saveState(context: Context, box: View) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putFloat("speed", speedMultiplier)
            .putInt("auto_hide", autoHideSeconds)
            .putInt("c_size", cursorSizeStage)
            .putInt("c_design", cursorDesign)
            .putFloat("c_radius", clickAreaRadiusPx)
            .putInt("w", box.width)
            .putInt("h", box.height)
            .putFloat("x", box.x)
            .putFloat("y", box.y)
            .commit()
    }

    private fun savePasteQueue(context: Context) {
        val arr = JSONArray()
        autoPasteQueue.forEach { arr.put(it) }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("paste_queue", arr.toString())
            .putInt("paste_idx", autoPasteIndex)
            .commit()
    }

    fun applyCursorAppearance(context: Context, pointer: ImageView) {
        val pal = SmartProFeatures.palette(context)
        val d = context.resources.displayMetrics.density
        val sizeDp = when (cursorSizeStage) { 0 -> 18; 2 -> 32; else -> 24 }
        val px = (sizeDp * d).toInt()
        pointer.layoutParams = pointer.layoutParams.apply { width = px; height = px }
        val bmp = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val pFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accent; style = Paint.Style.FILL }
        val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 4f }
        when (cursorDesign) {
            1 -> { c.drawCircle(36f, 36f, 24f, pStroke); c.drawCircle(36f, 36f, 10f, pFill) }
            2 -> {
                c.drawCircle(36f, 36f, 22f, pStroke)
                c.drawLine(36f, 6f, 36f, 66f, pStroke)
                c.drawLine(6f, 36f, 66f, 36f, pStroke)
            }
            3 -> { c.drawCircle(36f, 36f, 16f, pFill); c.drawCircle(36f, 36f, 16f, pStroke) }
            else -> {
                c.scale(3f, 3f)
                val path = PathParser.createPathFromPathData("M4,2 L20,12 L13,14 L17,21 L14,22 L10,15 L4,19 Z")
                c.drawPath(path, pFill); c.drawPath(path, pStroke)
            }
        }
        pointer.setImageDrawable(BitmapDrawable(context.resources, bmp))
    }

    private fun pointerHotspotOffset(pointer: View): Pair<Float, Float> {
        return if (cursorDesign == 0) 0f to 0f
        else (pointer.width * 0.5f) to (pointer.height * 0.5f)
    }

    fun setSequentialPasteLines(context: Context, lines: List<String>) {
        autoPasteQueue.clear()
        autoPasteQueue.addAll(lines.map { it.trim() }.filter { it.isNotEmpty() })
        autoPasteIndex = 0
        savePasteQueue(context)
        updatePasteButtonText()
    }

    private fun updatePasteButtonText() {
        btnPasteLabelRef?.text = if (autoPasteQueue.isNotEmpty()) {
            "Paste (${autoPasteIndex + 1}/${autoPasteQueue.size})"
        } else "Paste"
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun minimizeToEdge(root: ViewGroup, box: View, pointer: View) {
        val pal = SmartProFeatures.palette(root.context)
        box.animate().alpha(0f).scaleX(0.75f).scaleY(0.75f).setDuration(220).withEndAction {
            box.visibility = View.GONE
            box.alpha = 1f
            box.scaleX = 1f
            box.scaleY = 1f
            pointer.visibility = View.GONE
        }.start()
        val p = root.context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val d = root.resources.displayMetrics.density
        if (cursorEdgeLine == null) {
            val handle = FrameLayout(root.context).apply {
                layoutParams = FrameLayout.LayoutParams((7 * d).toInt(), (68 * d).toInt())
                addView(View(root.context).apply {
                    layoutParams = FrameLayout.LayoutParams((4 * d).toInt(), (4 * d).toInt(), Gravity.CENTER)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(pal.accentText)
                    }
                })
                x = p.getFloat("edge_x", (root.width - 7 * d).coerceAtLeast(0f))
                y = p.getFloat("edge_y", root.height * 0.42f)
            }
            var dx = 0f; var dy = 0f; var downX = 0f; var downY = 0f; var moved = false
            handle.setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.rawX; downY = ev.rawY
                        dx = v.x - ev.rawX; dy = v.y - ev.rawY
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (Math.abs(ev.rawX - downX) > 10 || Math.abs(ev.rawY - downY) > 10) moved = true
                        v.x = (ev.rawX + dx).coerceIn(0f, (root.width - v.width).toFloat().coerceAtLeast(0f))
                        v.y = (ev.rawY + dy).coerceIn(0f, (root.height - v.height).toFloat().coerceAtLeast(0f))
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val snapX = if (ev.rawX < root.width / 2f) 0f else (root.width - v.width).toFloat().coerceAtLeast(0f)
                        v.x = snapX
                        p.edit().putFloat("edge_x", snapX).putFloat("edge_y", v.y).commit()
                        if (!moved) {
                            v.visibility = View.GONE
                            showActivePadMode(root, box, pointer)
                        }
                        true
                    }
                    else -> true
                }
            }
            cursorEdgeLine = handle
            root.addView(handle)
        }
        cursorEdgeLine?.background = GradientDrawable().apply {
            cornerRadius = 99f
            setColor(pal.accent)
            setStroke(1, pal.border)
        }
        cursorEdgeLine?.visibility = View.VISIBLE
    }

    fun showActivePadMode(root: ViewGroup, box: View, pointer: View) {
        cursorEdgeLine?.visibility = View.GONE
        pointer.visibility = View.VISIBLE
        box.visibility = View.VISIBLE
        resetAutoHideTimer(root, box, pointer)
    }

    fun hideAll(box: View, pointer: View) {
        hideRunnable?.let { uiHandler.removeCallbacks(it) }
        box.visibility = View.GONE
        pointer.visibility = View.GONE
        cursorEdgeLine?.visibility = View.GONE
    }

    private fun resetAutoHideTimer(root: ViewGroup, box: View, pointer: View) {
        hideRunnable?.let { uiHandler.removeCallbacks(it) }
        if (autoHideSeconds > 0 && box.visibility == View.VISIBLE) {
            hideRunnable = Runnable { minimizeToEdge(root, box, pointer) }
            uiHandler.postDelayed(hideRunnable!!, autoHideSeconds * 1000L)
        }
    }

    fun openTrackpadSettingsSheet(
        activity: MainActivity,
        root: ViewGroup,
        box: LinearLayout,
        pointer: ImageView,
        getActiveWebView: () -> WebView?
    ) {
        val isBn = SmartProFeatures.isBn(activity)
        val curUrl = getActiveWebView()?.url ?: ""
        val autoEnterOn = SmartProFeatures.getSiteSetting(activity, curUrl, "auto_enter", "0") == "1"
        val sp = listOf(1.6f, 2.4f, 3.3f)
        val tm = listOf(0, 5, 10, 15)
        val rad = listOf(1f, 12f, 24f)
        val groups = listOf(
            Triple(if (isBn) "কার্সর স্পিড: ${speedMultiplier}x" else "Cursor Speed: ${speedMultiplier}x", listOf("1.6x", "2.4x", "3.3x"), sp.indexOf(speedMultiplier)),
            Triple(if (isBn) "অটো-হাইড: ${if (autoHideSeconds == 0) "Off" else "${autoHideSeconds}s"}" else "Auto-Hide: ${if (autoHideSeconds == 0) "Off" else "${autoHideSeconds}s"}", listOf("Off", "5s", "10s", "15s"), tm.indexOf(autoHideSeconds)),
            Triple(if (isBn) "কার্সর সাইজ: ${listOf("Small", "Medium", "Large")[cursorSizeStage]}" else "Cursor Size: ${listOf("Small", "Medium", "Large")[cursorSizeStage]}", listOf("Small", "Medium", "Large"), cursorSizeStage),
            Triple(if (isBn) "ক্লিক এরিয়া" else "Click Area", listOf("Precise (1px)", "Normal (12px)", "Wide (24px)"), rad.indexOf(clickAreaRadiusPx)),
            Triple(if (isBn) "কার্সর ডিজাইন" else "Cursor Design", listOf("Classic Arrow", "Neon Ring", "Crosshair", "Pointer Dot"), cursorDesign),
            Triple(if (isBn) "অ্যাকশন ও অটো-পেস্ট" else "Actions & Auto-Paste", listOf(
                if (isBn) "অটো-এন্টার: ${if (autoEnterOn) "ON" else "OFF"}" else "Site Auto-Enter: ${if (autoEnterOn) "ON" else "OFF"}",
                if (isBn) "অটো-পেস্ট লিস্ট (${autoPasteQueue.size})" else "Auto-Paste List (${autoPasteQueue.size})",
                if (isBn) "এজ লাইনে লুকান" else "Hide to Edge Line"
            ), -1)
        )
        SmartProFeatures.showAccordionPanel(activity, if (isBn) "ট্র্যাকপ্যাড সেটিংস" else "Trackpad Settings", groups) { g, i ->
            when (g) {
                0 -> { speedMultiplier = sp[i]; saveState(activity, box) }
                1 -> { autoHideSeconds = tm[i]; saveState(activity, box); resetAutoHideTimer(root, box, pointer) }
                2 -> { cursorSizeStage = i; applyCursorAppearance(activity, pointer); saveState(activity, box) }
                3 -> { clickAreaRadiusPx = rad[i]; saveState(activity, box) }
                4 -> { cursorDesign = i; applyCursorAppearance(activity, pointer); saveState(activity, box) }
                5 -> when (i) {
                    0 -> SmartProFeatures.saveSiteSetting(activity, curUrl, "auto_enter", if (autoEnterOn) "0" else "1")
                    1 -> showPasteQueueSetupDialog(activity, isBn)
                    2 -> minimizeToEdge(root, box, pointer)
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachToBox(
        activity: MainActivity,
        isBn: Boolean,
        rootContainer: ViewGroup,
        trackpadBox: LinearLayout,
        pointerView: ImageView,
        getActiveWebView: () -> WebView?,
        onDispatchClick: (x: Float, y: Float, isRightClick: Boolean) -> Unit
    ) {
        val pal = SmartProFeatures.palette(activity)
        trackpadBox.removeAllViews()
        trackpadBox.setBackgroundColor(Color.TRANSPARENT)
        loadSaved(activity, trackpadBox)
        applyCursorAppearance(activity, pointerView)
        val d = activity.resources.displayMetrics.density
        val outerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            background = SmartProFeatures.makeCard(pal.surface, 14 * d, pal.accent, (1.4f * d).toInt())
        }
        val leftCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        val rightCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams((36 * d).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
            background = SmartProFeatures.makeCard(pal.card, 0f, pal.border, (1 * d).toInt())
        }
        val btnPlus = TextView(activity).apply {
            text = "+"; setTextColor(pal.accent); textSize = 16f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (34 * d).toInt())
        }
        val scrollStrip = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams((4 * d).toInt(), 0, 1f).apply { setMargins(0, 6, 0, 6) }
            setBackgroundColor(pal.textSecondary)
        }
        val btnMinus = TextView(activity).apply {
            text = "-"; setTextColor(Color.parseColor("#F59E0B")); textSize = 16f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (34 * d).toInt())
        }
        rightCol.addView(btnPlus)
        rightCol.addView(scrollStrip)
        rightCol.addView(btnMinus)
        btnMinus.setOnClickListener { minimizeToEdge(rootContainer, trackpadBox, pointerView) }

        var rStartX = 0f; var rStartY = 0f; var rStartW = 0; var rStartH = 0
        val plusDet = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                openTrackpadSettingsSheet(activity, rootContainer, trackpadBox, pointerView, getActiveWebView)
                return true
            }
        })
        btnPlus.setOnTouchListener { _, ev ->
            plusDet.onTouchEvent(ev)
            resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
            val lp = trackpadBox.layoutParams
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    rStartX = ev.rawX; rStartY = ev.rawY; rStartW = trackpadBox.width; rStartH = trackpadBox.height; true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.width = (rStartW + (ev.rawX - rStartX)).toInt().coerceIn((140 * d).toInt(), (340 * d).toInt())
                    lp.height = (rStartH + (rStartY - ev.rawY)).toInt().coerceIn((140 * d).toInt(), (360 * d).toInt())
                    trackpadBox.layoutParams = lp; true
                }
                MotionEvent.ACTION_UP -> { saveState(activity, trackpadBox); true }
                else -> true
            }
        }
        var wheelY = 0f
        rightCol.setOnTouchListener { _, ev ->
            resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
            val wv = getActiveWebView() ?: return@setOnTouchListener false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { wheelY = ev.rawY; true }
                MotionEvent.ACTION_MOVE -> { wv.scrollBy(0, ((wheelY - ev.rawY) * 2.5f).toInt()); wheelY = ev.rawY; true }
                else -> false
            }
        }
        val mainArea = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        var lastX = 0f; var lastY = 0f
        val areaDet = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                val (ox, oy) = pointerHotspotOffset(pointerView)
                onDispatchClick(pointerView.x + ox, pointerView.y + oy, false)
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val (ox, oy) = pointerHotspotOffset(pointerView)
                onDispatchClick(pointerView.x + ox, pointerView.y + oy, true)
                return true
            }
        })
        mainArea.setOnTouchListener { _, ev ->
            areaDet.onTouchEvent(ev)
            resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { lastX = ev.x; lastY = ev.y; true }
                MotionEvent.ACTION_MOVE -> {
                    pointerView.x = (pointerView.x + (ev.x - lastX) * speedMultiplier)
                        .coerceIn(0f, (rootContainer.width - pointerView.width).toFloat().coerceAtLeast(0f))
                    pointerView.y = (pointerView.y + (ev.y - lastY) * speedMultiplier)
                        .coerceIn(0f, (rootContainer.height - pointerView.height).toFloat().coerceAtLeast(0f))
                    lastX = ev.x; lastY = ev.y; true
                }
                else -> true
            }
        }
        val bottomRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (34 * d).toInt())
            background = SmartProFeatures.makeCard(pal.card, 0f, pal.border, (1 * d).toInt())
        }
        val btnZoomPan = TextView(activity).apply {
            text = "↔"; setTextColor(pal.textSecondary); textSize = 13f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        val btnPaste = TextView(activity).apply {
            text = "Paste"; setTextColor(pal.accent); textSize = 11.5f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.5f)
            background = SmartProFeatures.makeCard(Color.TRANSPARENT, 0f, pal.border, (1 * d).toInt())
        }
        btnPasteLabelRef = btnPaste
        updatePasteButtonText()
        val btnMove = TextView(activity).apply {
            text = "✥"; setTextColor(pal.textPrimary); textSize = 13f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        bottomRow.addView(btnZoomPan)
        bottomRow.addView(btnPaste)
        bottomRow.addView(btnMove)

        var panX = 0f; var panY = 0f; var zoomed = false
        val zDet = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val wv = getActiveWebView() ?: return true
                zoomed = !zoomed
                if (zoomed) wv.zoomIn() else wv.zoomOut()
                return true
            }
        })
        btnZoomPan.setOnTouchListener { _, ev ->
            zDet.onTouchEvent(ev)
            resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
            val wv = getActiveWebView() ?: return@setOnTouchListener false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { panX = ev.rawX; panY = ev.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    wv.scrollBy(((panX - ev.rawX) * 2.5f).toInt(), ((panY - ev.rawY) * 2.5f).toInt())
                    panX = ev.rawX; panY = ev.rawY; true
                }
                else -> true
            }
        }
        btnPaste.setOnClickListener {
            resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
            val wv = getActiveWebView() ?: return@setOnClickListener
            val autoEnter = SmartProFeatures.getSiteSetting(activity, wv.url ?: "", "auto_enter", "0") == "1"
            val loc = IntArray(2); wv.getLocationOnScreen(loc)
            val (ox, oy) = pointerHotspotOffset(pointerView)
            val rx = (pointerView.x + ox) - loc[0]
            val ry = (pointerView.y + oy) - loc[1]
            if (autoPasteQueue.isNotEmpty() && autoPasteIndex < autoPasteQueue.size) {
                SmartProFeatures.pasteAtCursorOrFocused(wv, autoPasteQueue[autoPasteIndex], rx, ry, autoEnter)
                autoPasteIndex++
                if (autoPasteIndex >= autoPasteQueue.size) {
                    autoPasteQueue.clear()
                    autoPasteIndex = 0
                }
                savePasteQueue(activity)
                updatePasteButtonText()
            } else {
                val clip = (activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                SmartProFeatures.pasteAtCursorOrFocused(wv, clip, rx, ry, autoEnter)
            }
        }
        btnPaste.setOnLongClickListener { showPasteQueueSetupDialog(activity, SmartProFeatures.isBn(activity)); true }
        var moveDx = 0f; var moveDy = 0f
        btnMove.setOnTouchListener { _, ev ->
            resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { moveDx = trackpadBox.x - ev.rawX; moveDy = trackpadBox.y - ev.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    trackpadBox.x = (ev.rawX + moveDx).coerceIn(0f, (rootContainer.width - trackpadBox.width).toFloat().coerceAtLeast(0f))
                    trackpadBox.y = (ev.rawY + moveDy).coerceIn(0f, (rootContainer.height - trackpadBox.height).toFloat().coerceAtLeast(0f))
                    true
                }
                MotionEvent.ACTION_UP -> { saveState(activity, trackpadBox); true }
                else -> true
            }
        }
        leftCol.addView(mainArea)
        leftCol.addView(bottomRow)
        outerRow.addView(leftCol)
        outerRow.addView(rightCol)
        trackpadBox.addView(outerRow)
        resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
    }

    fun showPasteQueueSetupDialog(activity: MainActivity, isBn: Boolean) {
        val pal = SmartProFeatures.palette(activity)
        val d = activity.resources.displayMetrics.density
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartProFeatures.makeCard(pal.surface, 22 * d, pal.border, (1.2f * d).toInt())
            setPadding((16 * d).toInt(), (14 * d).toInt(), (16 * d).toInt(), (14 * d).toInt())
        }
        card.addView(TextView(activity).apply {
            text = if (isBn) "অটো-পেস্ট লিস্ট" else "Auto-Paste List"
            setTextColor(pal.accent)
            textSize = 16f
            setPadding(0, 0, 0, (10 * d).toInt())
        })
        val et = EditText(activity).apply {
            hint = if (isBn) "প্রতি লাইনে একটি করে আইটেম পেস্ট করুন..." else "Paste one item per line..."
            setText(autoPasteQueue.joinToString("\n"))
            setTextColor(pal.textPrimary)
            setHintTextColor(pal.textSecondary)
            background = SmartProFeatures.makeCard(pal.card, 14 * d, pal.border, (1 * d).toInt())
            setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
            minLines = 5
            maxLines = 10
        }
        card.addView(et)
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (12 * d).toInt(), 0, 0)
        }
        row.addView(TextView(activity).apply {
            text = if (isBn) "বাতিল" else "Cancel"
            setTextColor(pal.textSecondary)
            gravity = Gravity.CENTER
            setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (8 * d).toInt() }
            background = SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
            setOnClickListener { dlg.dismiss() }
        })
        row.addView(TextView(activity).apply {
            text = if (isBn) "শুরু করুন" else "Start Queue"
            setTextColor(pal.accentText)
            gravity = Gravity.CENTER
            setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            background = SmartProFeatures.makeAccentPill(activity, 99 * d)
            setOnClickListener {
                setSequentialPasteLines(activity, et.text.toString().lines())
                dlg.dismiss()
            }
        })
        card.addView(row)
        dlg.setContentView(card)
        dlg.window?.setLayout((activity.resources.displayMetrics.widthPixels * 0.90f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dlg.show()
    }
}
