package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.*
import android.webkit.WebView
import android.widget.*

object SmartTrackpadOverlay {
    private const val PREF = "smartweb_trackpad_prefs"
    private var speedMultiplier = 1.6f
    private var autoHideSeconds = 0
    private val autoPasteQueue = mutableListOf<String>()
    private var autoPasteIndex = 0
    private val uiHandler = Handler(Looper.getMainLooper())
    private var hideRunnable: Runnable? = null
    private var btnPasteLabelRef: TextView? = null
    private var sideEdgeTab: TextView? = null

    private fun loadSaved(context: Context, box: View) {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val d = context.resources.displayMetrics.density
        speedMultiplier = p.getFloat("speed", 1.6f)
        autoHideSeconds = p.getInt("auto_hide", 0)
        box.layoutParams = box.layoutParams.apply {
            width = p.getInt("w", (220 * d).toInt())
            height = p.getInt("h", (225 * d).toInt())
        }
        val sx = p.getFloat("x", -1f)
        val sy = p.getFloat("y", -1f)
        if (sx >= 0f) box.x = sx
        if (sy >= 0f) box.y = sy
    }
    private fun saveState(context: Context, box: View) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putFloat("speed", speedMultiplier)
            .putInt("auto_hide", autoHideSeconds)
            .putInt("w", box.width)
            .putInt("h", box.height)
            .putFloat("x", box.x)
            .putFloat("y", box.y)
            .apply()
    }

    fun setSequentialPasteLines(lines: List<String>) {
        autoPasteQueue.clear()
        autoPasteQueue.addAll(lines.map { it.trim() }.filter { it.isNotEmpty() })
        autoPasteIndex = 0
        updatePasteButtonText()
    }

    private fun updatePasteButtonText() {
        btnPasteLabelRef?.text = if (autoPasteQueue.isNotEmpty()) {
            "Paste (${autoPasteIndex + 1}/${autoPasteQueue.size})"
        } else "Paste"
    }

    private fun minimizeToEdge(root: ViewGroup, box: View, pointer: View) {
        box.visibility = View.GONE
        pointer.visibility = View.GONE
        if (sideEdgeTab == null) {
            val d = root.resources.displayMetrics.density
            sideEdgeTab = TextView(root.context).apply {
                text = "<"
                setTextColor(Color.parseColor("#38BDF8"))
                textSize = 14f
                gravity = Gravity.CENTER
                background = SmartProFeatures.makeMinimalCard("#CC0F172A", 14f, "#38BDF8")
                layoutParams = FrameLayout.LayoutParams((28 * d).toInt(), (54 * d).toInt(), Gravity.END or Gravity.CENTER_VERTICAL)
                setOnClickListener {
                    visibility = View.GONE
                    box.visibility = View.VISIBLE
                    pointer.visibility = View.VISIBLE
                    resetAutoHideTimer(root, box, pointer)
                }
            }
            root.addView(sideEdgeTab)
        }
        sideEdgeTab?.visibility = View.VISIBLE
    }
    private fun resetAutoHideTimer(root: ViewGroup, box: View, pointer: View) {
        hideRunnable?.let { uiHandler.removeCallbacks(it) }
        if (autoHideSeconds > 0 && box.visibility == View.VISIBLE) {
            hideRunnable = Runnable { minimizeToEdge(root, box, pointer) }
            uiHandler.postDelayed(hideRunnable!!, autoHideSeconds * 1000L)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachToBox(
        activity: MainActivity,
        isBn: Boolean,
        rootContainer: ViewGroup,
        trackpadBox: LinearLayout,
        pointerView: View,
        getActiveWebView: () -> WebView?,
        onDispatchClick: (x: Float, y: Float, isRightClick: Boolean) -> Unit
    ) {
        trackpadBox.removeAllViews()
        trackpadBox.setBackgroundColor(Color.TRANSPARENT)
        loadSaved(activity, trackpadBox)
        val d = activity.resources.displayMetrics.density
        val outerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0D0F172A"))
                cornerRadius = 14 * d
                setStroke((1.5f * d).toInt(), Color.parseColor("#6638BDF8"))
            }
        }
        val leftCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        val rightCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams((36 * d).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#260F172A"))
                setStroke((1 * d).toInt(), Color.parseColor("#8838BDF8"))
            }
        }
        val btnPlus = TextView(activity).apply {
            text = "+"; setTextColor(Color.parseColor("#38BDF8")); textSize = 16f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (34 * d).toInt())
        }
        val scrollStrip = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams((4 * d).toInt(), 0, 1f).apply { setMargins(0, 6, 0, 6) }
            setBackgroundColor(Color.parseColor("#E2E8F0"))
        }
        val btnMinus = TextView(activity).apply {
            text = "-"; setTextColor(Color.parseColor("#FF9800")); textSize = 16f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (34 * d).toInt())
        }
        rightCol.addView(btnPlus); rightCol.addView(scrollStrip); rightCol.addView(btnMinus)
        btnMinus.setOnClickListener { minimizeToEdge(rootContainer, trackpadBox, pointerView) }

        var rStartX = 0f; var rStartY = 0f; var rStartW = 0; var rStartH = 0
        val plusDetector = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val curUrl = getActiveWebView()?.url ?: ""
                val autoEnterOn = SmartProFeatures.getSiteSetting(activity, curUrl, "auto_enter", "0") == "1"
                val opts = listOf("Cursor Speed", "Auto-Hide Timer", "Site Auto-Enter", "Auto-Paste List", "1.1.1.1 VPN")
                SmartProFeatures.showDarkOptionSheet(activity, "Trackpad Settings", opts, -1) { w ->
                    when (w) {
                        0 -> {
                            val sp = listOf(1.6f, 2.4f, 3.3f)
                            SmartProFeatures.showDarkOptionSheet(activity, "Cursor Speed", listOf("1.6x", "2.4x", "3.3x"), sp.indexOf(speedMultiplier)) { i ->
                                speedMultiplier = sp[i]; saveState(activity, trackpadBox)
                            }
                        }
                        1 -> {
                            val tm = listOf(0, 5, 10, 15)
                            SmartProFeatures.showDarkOptionSheet(activity, "Auto-Hide Timer", listOf("Off", "5s", "10s", "15s"), tm.indexOf(autoHideSeconds)) { i ->
                                autoHideSeconds = tm[i]; saveState(activity, trackpadBox); resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
                            }
                        }
                        2 -> SmartProFeatures.showDarkOptionSheet(activity, "Site Auto-Enter", listOf("OFF", "ON"), if (autoEnterOn) 1 else 0) { i ->
                            SmartProFeatures.saveSiteSetting(activity, curUrl, "auto_enter", if (i == 1) "1" else "0")
                        }
                        3 -> showPasteQueueSetupDialog(activity, isBn)
                        4 -> SmartVpnHelper.toggle1111VpnInvisible(activity, isBn)
                    }
                }
                return true
            }
        })
        btnPlus.setOnTouchListener { _, ev ->
            plusDetector.onTouchEvent(ev); resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
            val lp = trackpadBox.layoutParams
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { rStartX = ev.rawX; rStartY = ev.rawY; rStartW = trackpadBox.width; rStartH = trackpadBox.height; true }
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
        val mainCursorArea = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        var lastX = 0f; var lastY = 0f
        val areaDetector = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean { onDispatchClick(pointerView.x, pointerView.y, false); return true }
            override fun onDoubleTap(e: MotionEvent): Boolean { onDispatchClick(pointerView.x, pointerView.y, true); return true }
        })
        mainCursorArea.setOnTouchListener { _, ev ->
            areaDetector.onTouchEvent(ev); resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { lastX = ev.x; lastY = ev.y; true }
                MotionEvent.ACTION_MOVE -> {
                    pointerView.x = (pointerView.x + (ev.x - lastX) * speedMultiplier).coerceIn(0f, (rootContainer.width - 24).toFloat().coerceAtLeast(0f))
                    pointerView.y = (pointerView.y + (ev.y - lastY) * speedMultiplier).coerceIn(0f, (rootContainer.height - 24).toFloat().coerceAtLeast(0f))
                    lastX = ev.x; lastY = ev.y; true
                }
                else -> true
            }
        }
        val bottomRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (34 * d).toInt())
            background = GradientDrawable().apply { setStroke((1 * d).toInt(), Color.parseColor("#8838BDF8")) }
        }
        val btnZoomPan = TextView(activity).apply {
            text = "↔"; setTextColor(Color.parseColor("#94A3B8")); textSize = 13f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        val btnPaste = TextView(activity).apply {
            text = "Paste"; setTextColor(Color.parseColor("#38BDF8")); textSize = 11.5f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.5f)
            background = GradientDrawable().apply { setStroke((1 * d).toInt(), Color.parseColor("#6638BDF8")) }
        }
        btnPasteLabelRef = btnPaste; updatePasteButtonText()
        val btnMove = TextView(activity).apply {
            text = "✥"; setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        bottomRow.addView(btnZoomPan); bottomRow.addView(btnPaste); bottomRow.addView(btnMove)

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
            zDet.onTouchEvent(ev); resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
            val wv = getActiveWebView() ?: return@setOnTouchListener false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { panX = ev.rawX; panY = ev.rawY; true }
                MotionEvent.ACTION_MOVE -> { wv.scrollBy(((panX - ev.rawX) * 2.5f).toInt(), ((panY - ev.rawY) * 2.5f).toInt()); panX = ev.rawX; panY = ev.rawY; true }
                else -> true
            }
        }
        btnPaste.setOnClickListener {
            resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
            val wv = getActiveWebView() ?: return@setOnClickListener
            val autoEnter = SmartProFeatures.getSiteSetting(activity, wv.url ?: "", "auto_enter", "0") == "1"
            val loc = IntArray(2); wv.getLocationOnScreen(loc)
            val rx = pointerView.x - loc[0]; val ry = pointerView.y - loc[1]
            if (autoPasteQueue.isNotEmpty() && autoPasteIndex < autoPasteQueue.size) {
                SmartProFeatures.pasteAtCursorOrFocused(wv, autoPasteQueue[autoPasteIndex], rx, ry, autoEnter)
                autoPasteIndex++
                if (autoPasteIndex >= autoPasteQueue.size) { autoPasteQueue.clear(); autoPasteIndex = 0 }
                updatePasteButtonText()
            } else {
                val clip = (activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                SmartProFeatures.pasteAtCursorOrFocused(wv, clip, rx, ry, autoEnter)
            }
        }
        btnPaste.setOnLongClickListener { showPasteQueueSetupDialog(activity, isBn); true }
        var moveDx = 0f; var moveDy = 0f
        btnMove.setOnTouchListener { _, ev ->
            resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { moveDx = trackpadBox.x - ev.rawX; moveDy = trackpadBox.y - ev.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    trackpadBox.x = (ev.rawX + moveDx).coerceIn(0f, (rootContainer.width - trackpadBox.width).toFloat().coerceAtLeast(0f))
                    trackpadBox.y = (ev.rawY + moveDy).coerceIn(0f, (rootContainer.height - trackpadBox.height).toFloat().coerceAtLeast(0f)); true
                }
                MotionEvent.ACTION_UP -> { saveState(activity, trackpadBox); true }
                else -> true
            }
        }
        leftCol.addView(mainCursorArea); leftCol.addView(bottomRow)
        outerRow.addView(leftCol); outerRow.addView(rightCol)
        trackpadBox.addView(outerRow)
        resetAutoHideTimer(rootContainer, trackpadBox, pointerView)
    }

    fun showPasteQueueSetupDialog(activity: MainActivity, isBn: Boolean) {
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartProFeatures.makeMinimalCard("#111622", 18f, "#38BDF8")
            setPadding(34, 30, 34, 28)
        }
        card.addView(TextView(activity).apply { text = "Auto-Paste List"; setTextColor(Color.WHITE); textSize = 16.5f; setPadding(0, 0, 0, 12) })
        val et = EditText(activity).apply {
            hint = "Paste one item per line..."
            setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#64748B"))
            background = SmartProFeatures.makeMinimalCard("#19202E", 12f)
            setPadding(20, 18, 20, 18); minLines = 5; maxLines = 10
        }
        card.addView(et)
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 18, 0, 0) }
        row.addView(TextView(activity).apply {
            text = "Cancel"; setTextColor(Color.parseColor("#94A3B8")); gravity = Gravity.CENTER; setPadding(16, 18, 16, 18)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 10 }
            background = SmartProFeatures.makeMinimalCard("#1B2230", 12f)
            setOnClickListener { dlg.dismiss() }
        })
        row.addView(TextView(activity).apply {
            text = "Start Queue"; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(16, 18, 16, 18)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            background = SmartProFeatures.makeMinimalCard("#2563EB", 12f)
            setOnClickListener { setSequentialPasteLines(et.text.toString().lines()); dlg.dismiss() }
        })
        card.addView(row); dlg.setContentView(card); dlg.show()
    }
}
