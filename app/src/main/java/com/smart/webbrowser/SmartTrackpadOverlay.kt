package com.smart.webbrowser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.*
import android.webkit.WebView
import android.widget.*
import org.json.JSONArray

object SmartTrackpadOverlay {

    private var speedMultiplier = 1.6f
    private var sizeStage = 0
    private var autoHideSeconds = 0 // 0 = Off, 5, 10, 15
    private val autoPasteQueue = mutableListOf<String>()
    private var autoPasteIndex = 0
    private val uiHandler = Handler(Looper.getMainLooper())
    private var hideRunnable: Runnable? = null
    private var btnPasteLabelRef: TextView? = null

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

    private fun resetAutoHideTimer(trackpadBox: View, pointerView: View) {
        hideRunnable?.let { uiHandler.removeCallbacks(it) }
        if (autoHideSeconds > 0 && trackpadBox.visibility == View.VISIBLE) {
            hideRunnable = Runnable {
                trackpadBox.visibility = View.GONE
                pointerView.visibility = View.GONE
            }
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
        val d = activity.resources.displayMetrics.density
        trackpadBox.layoutParams = (trackpadBox.layoutParams as FrameLayout.LayoutParams).apply {
            width = (220 * d).toInt()
            height = (225 * d).toInt()
        }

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

        // ডান কলাম: + (Size/Settings), সাদা স্ক্রল বার, এবং - (Manual Hide)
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
            text = "−"; setTextColor(Color.parseColor("#FF9800")); textSize = 16f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (34 * d).toInt())
        }
        rightCol.addView(btnPlus); rightCol.addView(scrollStrip); rightCol.addView(btnMinus)

        btnMinus.setOnClickListener {
            trackpadBox.visibility = View.GONE
            pointerView.visibility = View.GONE
        }
        val plusDetector = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                val lp = trackpadBox.layoutParams
                sizeStage = (sizeStage + 1) % 3
                when (sizeStage) {
                    1 -> { lp.width = (265 * d).toInt(); lp.height = (270 * d).toInt() }
                    2 -> { lp.width = (180 * d).toInt(); lp.height = (185 * d).toInt() }
                    else -> { lp.width = (220 * d).toInt(); lp.height = (225 * d).toInt() }
                }
                trackpadBox.layoutParams = lp
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val opts = listOf(
                    "Cursor Speed (Current: ${speedMultiplier}x)",
                    "Auto-Hide Timer (Current: ${if (autoHideSeconds == 0) "Off" else "${autoHideSeconds}s"})",
                    "Load 50-Line Auto-Paste List",
                    "Toggle 1.1.1.1 WARP VPN"
                )
                SmartProFeatures.showDarkOptionSheet(activity, "Trackpad & Auto-Paster Settings", opts, -1) { w ->
                    when (w) {
                        0 -> speedMultiplier = if (speedMultiplier == 1.6f) 2.4f else if (speedMultiplier == 2.4f) 3.3f else 1.6f
                        1 -> autoHideSeconds = when (autoHideSeconds) { 0 -> 5; 5 -> 10; 10 -> 15; else -> 0 }
                        2 -> showPasteQueueSetupDialog(activity, isBn)
                        3 -> SmartVpnHelper.toggle1111VpnInvisible(activity, isBn)
                    }
                    resetAutoHideTimer(trackpadBox, pointerView)
                }
                return true
            }
        })
        btnPlus.setOnTouchListener { _, ev -> plusDetector.onTouchEvent(ev); resetAutoHideTimer(trackpadBox, pointerView); true }

        var wheelY = 0f
        rightCol.setOnTouchListener { _, ev ->
            resetAutoHideTimer(trackpadBox, pointerView)
            val wv = getActiveWebView() ?: return@setOnTouchListener false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { wheelY = ev.rawY; true }
                MotionEvent.ACTION_MOVE -> { wv.scrollBy(0, ((wheelY - ev.rawY) * 2.5f).toInt()); wheelY = ev.rawY; true }
                else -> false
            }
        }

        // মাঝখানের বড় ফাঁকা জায়গা: আঙুল ঘোরালে কার্সর মুভ, ১ ট্যাপে Left Click, ডাবল-ট্যাপে Right Click
        val mainCursorArea = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        var lastX = 0f; var lastY = 0f
        val areaDetector = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                onDispatchClick(pointerView.x, pointerView.y, false)
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                onDispatchClick(pointerView.x, pointerView.y, true)
                return true
            }
        })
        mainCursorArea.setOnTouchListener { _, ev ->
            areaDetector.onTouchEvent(ev)
            resetAutoHideTimer(trackpadBox, pointerView)
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { lastX = ev.x; lastY = ev.y; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.x - lastX) * speedMultiplier
                    val dy = (ev.y - lastY) * speedMultiplier
                    pointerView.x = (pointerView.x + dx).coerceIn(0f, (rootContainer.width - 24).toFloat().coerceAtLeast(0f))
                    pointerView.y = (pointerView.y + dy).coerceIn(0f, (rootContainer.height - 24).toFloat().coerceAtLeast(0f))
                    lastX = ev.x; lastY = ev.y; true
                }
                else -> true
            }
        }
        // নিচের ৩টি বাটন: বামে ↔ (Zoom/Pan), মাঝে Paste (1/50), ডানে ✥ (Move)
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
        btnPasteLabelRef = btnPaste
        updatePasteButtonText()

        val btnMove = TextView(activity).apply {
            text = "✥"; setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        bottomRow.addView(btnZoomPan); bottomRow.addView(btnPaste); bottomRow.addView(btnMove)

        var panX = 0f; var panY = 0f; var isZoomedIn = false
        val zoomDetector = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val wv = getActiveWebView() ?: return true
                isZoomedIn = !isZoomedIn
                if (isZoomedIn) wv.zoomIn() else wv.zoomOut()
                return true
            }
        })
        btnZoomPan.setOnTouchListener { _, ev ->
            zoomDetector.onTouchEvent(ev)
            resetAutoHideTimer(trackpadBox, pointerView)
            val wv = getActiveWebView() ?: return@setOnTouchListener false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { panX = ev.rawX; panY = ev.rawY; true }
                MotionEvent.ACTION_MOVE -> { wv.scrollBy(((panX - ev.rawX) * 2.5f).toInt(), ((panY - ev.rawY) * 2.5f).toInt()); panX = ev.rawX; panY = ev.rawY; true }
                else -> true
            }
        }

        btnPaste.setOnClickListener {
            resetAutoHideTimer(trackpadBox, pointerView)
            val wv = getActiveWebView() ?: return@setOnClickListener
            if (autoPasteQueue.isNotEmpty() && autoPasteIndex < autoPasteQueue.size) {
                val line = autoPasteQueue[autoPasteIndex]
                SmartProFeatures.pasteIntoFocusedWebInput(wv, line)
                autoPasteIndex++
                if (autoPasteIndex >= autoPasteQueue.size) {
                    Toast.makeText(activity, if (isBn) "সবগুলো লাইন পেস্ট শেষ!" else "All lines pasted!", Toast.LENGTH_SHORT).show()
                    autoPasteQueue.clear(); autoPasteIndex = 0
                }
                updatePasteButtonText()
            } else {
                val cb = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = cb.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                SmartProFeatures.pasteIntoFocusedWebInput(wv, clip)
            }
        }
        btnPaste.setOnLongClickListener {
            showPasteQueueSetupDialog(activity, isBn)
            true
        }

        var moveDx = 0f; var moveDy = 0f
        btnMove.setOnTouchListener { _, ev ->
            resetAutoHideTimer(trackpadBox, pointerView)
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { moveDx = trackpadBox.x - ev.rawX; moveDy = trackpadBox.y - ev.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    trackpadBox.x = (ev.rawX + moveDx).coerceIn(0f, (rootContainer.width - trackpadBox.width).toFloat().coerceAtLeast(0f))
                    trackpadBox.y = (ev.rawY + moveDy).coerceIn(0f, (rootContainer.height - trackpadBox.height).toFloat().coerceAtLeast(0f)); true
                }
                else -> true
            }
        }

        leftCol.addView(mainCursorArea); leftCol.addView(bottomRow)
        outerRow.addView(leftCol); outerRow.addView(rightCol)
        trackpadBox.addView(outerRow)
        resetAutoHideTimer(trackpadBox, pointerView)
    }

    fun showPasteQueueSetupDialog(activity: MainActivity, isBn: Boolean) {
        val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 24, 40, 12) }
        val etLines = EditText(activity).apply {
            hint = if (isBn) "৫০টি বা যত খুশি লাইন পেস্ট করুন (প্রতি লাইনে ১টি)..." else "Paste 50+ lines here (one per line)..."
            minLines = 5; maxLines = 10
        }
        box.addView(etLines)
        android.app.AlertDialog.Builder(activity)
            .setTitle(if (isBn) "Sequential Auto-Paste লিস্ট সেট করুন" else "Set Sequential Auto-Paste List")
            .setView(box)
            .setPositiveButton(if (isBn) "সেট করুন" else "Start Queue") { _, _ ->
                val lines = etLines.text.toString().lines()
                setSequentialPasteLines(lines)
                Toast.makeText(activity, "${autoPasteQueue.size} lines ready!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(if (isBn) "বাতিল" else "Cancel", null)
            .show()
    }
}
