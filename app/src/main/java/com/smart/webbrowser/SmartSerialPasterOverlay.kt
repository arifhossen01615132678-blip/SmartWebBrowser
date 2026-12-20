package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.webkit.WebView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Edge-docked floating Serial Paster (side handle style like a hidden navigation bar).
 * Allows importing lines directly from Smart Note folders/boxes (100-item groups) or manual input,
 * and pasting them sequentially one by one into the focused input box on each tap.
 */
class SmartSerialPasterOverlay(
    private val activity: Activity,
    private val root: FrameLayout,
    private val getActiveWebView: () -> WebView?,
    private val runNoteJs: (js: String, onResult: ((String?) -> Unit)?) -> Unit
) {
    private val prefs = activity.getSharedPreferences("smart_serial_paster_prefs", Context.MODE_PRIVATE)
    private val d = activity.resources.displayMetrics.density

    private val queue = mutableListOf<String>()
    private var currentIndex = 0
    private var edgeSide = "right" // "left" | "right"
    private var edgeYFraction = 0.45f
    private var loopEnabled = false
    private var autoEnterEnabled = false
    private var autoHideSeconds = 4 // 0 = Off, 3, 4, 5
    private var hasCustomPanelPos = false
    private var panelXFrac = 0.2f
    private var panelYFrac = 0.35f
    private var panelExpanded = false
    private var isVisibleAllowed = false
    private var activeDialogCount = 0

    private val uiHandler = Handler(Looper.getMainLooper())
    private val autoHideRunnable = Runnable {
        if (panelExpanded && activeDialogCount == 0) {
            togglePanel(false)
        }
    }

    private var handleView: FrameLayout? = null
    private var handlePill: View? = null
    private var handleBadge: TextView? = null
    private var panelView: LinearLayout? = null

    // Panel dynamic refs
    private var tvProgress: TextView? = null
    private var tvCurrent: TextView? = null
    private var tvNext: TextView? = null
    private var btnPasteNow: TextView? = null

    private data class NoteLineItem(
        val text: String,
        val marked: Boolean
    )

    private data class NoteFolderSummary(
        val id: String,
        val title: String,
        val hidden: Boolean,
        val items: List<NoteLineItem>
    )

    init {
        loadState()
        buildViews()
    }

    private fun isBn(): Boolean = SmartProFeatures.isBn(activity)

    private fun loadState() {
        queue.clear()
        try {
            val raw = prefs.getString("queue_json", "[]") ?: "[]"
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val s = arr.optString(i)
                if (s.isNotEmpty()) queue.add(s)
            }
        } catch (_: Exception) {}
        currentIndex = prefs.getInt("current_index", 0)
        if (queue.isEmpty()) currentIndex = 0
        else currentIndex = currentIndex.coerceIn(0, queue.size - 1)
        edgeSide = prefs.getString("edge_side", "right") ?: "right"
        edgeYFraction = prefs.getFloat("edge_y_frac", 0.45f).coerceIn(0.12f, 0.85f)
        loopEnabled = prefs.getBoolean("loop_enabled", false)
        autoEnterEnabled = prefs.getBoolean("auto_enter", false)
        autoHideSeconds = prefs.getInt("auto_hide_seconds", 4).let {
            if (it == 0 || it == 3 || it == 4 || it == 5) it else 4
        }
        hasCustomPanelPos = prefs.getBoolean("has_custom_panel_pos", false)
        panelXFrac = prefs.getFloat("panel_x_frac", 0.2f).coerceIn(0f, 1f)
        panelYFrac = prefs.getFloat("panel_y_frac", 0.35f).coerceIn(0f, 1f)
    }

    private fun saveState() {
        val arr = JSONArray()
        queue.forEach { arr.put(it) }
        prefs.edit()
            .putString("queue_json", arr.toString())
            .putInt("current_index", currentIndex)
            .putString("edge_side", edgeSide)
            .putFloat("edge_y_frac", edgeYFraction)
            .putBoolean("loop_enabled", loopEnabled)
            .putBoolean("auto_enter", autoEnterEnabled)
            .putInt("auto_hide_seconds", autoHideSeconds)
            .putBoolean("has_custom_panel_pos", hasCustomPanelPos)
            .putFloat("panel_x_frac", panelXFrac)
            .putFloat("panel_y_frac", panelYFrac)
            .apply()
    }

    private fun cancelAutoHide() {
        uiHandler.removeCallbacks(autoHideRunnable)
    }

    private fun scheduleAutoHide() {
        cancelAutoHide()
        if (panelExpanded && autoHideSeconds > 0 && activeDialogCount == 0) {
            uiHandler.postDelayed(autoHideRunnable, autoHideSeconds * 1000L)
        }
    }

    fun setVisibleAllowed(allowed: Boolean) {
        isVisibleAllowed = allowed
        if (!allowed) {
            cancelAutoHide()
            panelExpanded = false
            panelView?.animate()?.cancel()
            panelView?.visibility = View.GONE
            handleView?.visibility = View.GONE
        } else {
            handleView?.visibility = View.VISIBLE
            handleView?.bringToFront()
            if (panelExpanded) {
                panelView?.visibility = View.VISIBLE
                panelView?.bringToFront()
            } else {
                panelView?.visibility = View.GONE
            }
            positionHandle()
            refreshUi()
        }
    }

    fun refreshTheme() {
        val pal = SmartProFeatures.palette(activity)
        handlePill?.background = GradientDrawable().apply {
            cornerRadius = 99f * d
            setColor(pal.accent)
        }
        handleBadge?.apply {
            setTextColor(pal.accentText)
            background = GradientDrawable().apply {
                cornerRadius = 99f * d
                setColor(pal.accentEnd)
            }
        }
        handleView?.background = buildHandleBg(pal)
        panelView?.background = GradientDrawable().apply {
            cornerRadius = 18f * d
            setColor(Color.argb(242, Color.red(pal.surface), Color.green(pal.surface), Color.blue(pal.surface)))
            setStroke((1.2f * d).toInt().coerceAtLeast(1), Color.argb(120, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)))
        }
        btnPasteNow?.apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(pal.accent, pal.accentEnd)
            ).apply { cornerRadius = 12f * d }
            setTextColor(pal.accentText)
        }
        refreshUi()
    }

    private fun buildHandleBg(pal: SmartProFeatures.ThemePalette): GradientDrawable {
        val r = 14f * d
        val radii = if (edgeSide == "left") {
            floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
        } else {
            floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
        }
        return GradientDrawable().apply {
            cornerRadii = radii
            setColor(Color.argb(215, Color.red(pal.surface), Color.green(pal.surface), Color.blue(pal.surface)))
            setStroke(
                (1.1f * d).toInt().coerceAtLeast(1),
                Color.argb(155, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent))
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildViews() {
        val pal = SmartProFeatures.palette(activity)

        // Slim edge-docked handle (like a hidden navigation bar pill along the screen edge)
        val handle = FrameLayout(activity).apply {
            visibility = View.GONE
            elevation = 22f * d
            isClickable = true
            isFocusable = false
            layoutParams = FrameLayout.LayoutParams((22 * d).toInt(), (78 * d).toInt())
            background = buildHandleBg(pal)
        }

        val pill = View(activity).apply {
            layoutParams = FrameLayout.LayoutParams((4 * d).toInt(), (38 * d).toInt(), Gravity.CENTER)
            background = GradientDrawable().apply {
                cornerRadius = 99f * d
                setColor(pal.accent)
            }
        }

        val badge = TextView(activity).apply {
            textSize = 8.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(pal.accentText)
            setPadding((2 * d).toInt(), 0, (2 * d).toInt(), 0)
            background = GradientDrawable().apply {
                cornerRadius = 99f * d
                setColor(pal.accentEnd)
            }
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                (14 * d).toInt(),
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply {
                topMargin = (4 * d).toInt()
            }
        }

        handle.addView(pill)
        handle.addView(badge)

        var downRawX = 0f
        var downRawY = 0f
        var startY = 0f
        var moved = false
        var longPressTriggered = false
        val longPressRunnable = Runnable {
            longPressTriggered = true
            if (queue.isNotEmpty()) {
                pasteNextItem()
            } else {
                togglePanel(true)
            }
        }

        handle.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startY = v.y
                    moved = false
                    longPressTriggered = false
                    v.postDelayed(longPressRunnable, 420L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downRawX
                    val dy = ev.rawY - downRawY
                    if (abs(dx) > 8f * d || abs(dy) > 8f * d) {
                        moved = true
                        v.removeCallbacks(longPressRunnable)
                    }
                    if (moved) {
                        val maxY = (root.height - v.height - 24f * d).coerceAtLeast(10f * d)
                        val minY = 32f * d
                        v.y = (startY + dy).coerceIn(minY, maxY)
                        if (ev.rawX < root.width * 0.3f && edgeSide != "left") {
                            edgeSide = "left"
                            v.background = buildHandleBg(SmartProFeatures.palette(activity))
                            positionHandleX()
                        } else if (ev.rawX > root.width * 0.7f && edgeSide != "right") {
                            edgeSide = "right"
                            v.background = buildHandleBg(SmartProFeatures.palette(activity))
                            positionHandleX()
                        }
                        if (panelExpanded) positionPanel()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.removeCallbacks(longPressRunnable)
                    if (moved) {
                        if (root.height > 0) {
                            edgeYFraction = (v.y / root.height.toFloat()).coerceIn(0.12f, 0.85f)
                        }
                        saveState()
                        positionHandle()
                        if (panelExpanded) positionPanel()
                    } else if (!longPressTriggered) {
                        togglePanel(!panelExpanded)
                    }
                    true
                }
                else -> false
            }
        }

        // Compact floating control panel beside the edge handle
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = 24f * d
            setPadding((12 * d).toInt(), (11 * d).toInt(), (12 * d).toInt(), (11 * d).toInt())
            layoutParams = FrameLayout.LayoutParams((236 * d).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            background = GradientDrawable().apply {
                cornerRadius = 18f * d
                setColor(Color.argb(242, Color.red(pal.surface), Color.green(pal.surface), Color.blue(pal.surface)))
                setStroke((1.2f * d).toInt().coerceAtLeast(1), Color.argb(120, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)))
            }
        }

        // Header row (drag handle for moving the pop-up anywhere on screen)
        val hdr = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (1 * d).toInt(), 0, (2 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * d).toInt() }
        }
        var pDownRawX = 0f
        var pDownRawY = 0f
        var pStartX = 0f
        var pStartY = 0f
        var pMoved = false
        hdr.setOnTouchListener { _, ev ->
            val p = panelView ?: return@setOnTouchListener false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    pDownRawX = ev.rawX
                    pDownRawY = ev.rawY
                    pStartX = p.x
                    pStartY = p.y
                    pMoved = false
                    cancelAutoHide()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - pDownRawX
                    val dy = ev.rawY - pDownRawY
                    if (abs(dx) > 5f * d || abs(dy) > 5f * d) {
                        pMoved = true
                    }
                    if (pMoved) {
                        val rw = root.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
                        val rh = root.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
                        val pw = p.width.takeIf { it > 0 } ?: p.layoutParams.width
                        val ph = p.height.takeIf { it > 0 } ?: (195 * d).toInt()
                        val minX = 6f * d
                        val maxX = (rw - pw - 6f * d).coerceAtLeast(minX)
                        val minY = 28f * d
                        val maxY = (rh - ph - 20f * d).coerceAtLeast(minY)
                        p.x = (pStartX + dx).coerceIn(minX, maxX)
                        p.y = (pStartY + dy).coerceIn(minY, maxY)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (pMoved) {
                        val rw = root.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
                        val rh = root.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
                        hasCustomPanelPos = true
                        panelXFrac = (p.x / rw.toFloat()).coerceIn(0f, 1f)
                        panelYFrac = (p.y / rh.toFloat()).coerceIn(0f, 1f)
                        saveState()
                    }
                    scheduleAutoHide()
                    true
                }
                else -> false
            }
        }
        val gripTv = TextView(activity).apply {
            text = "⋮⋮ "
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#94A3B8"))
        }
        val titleTv = TextView(activity).apply {
            text = if (isBn()) "সিরিয়াল পেস্ট" else "Serial Paster"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.accent)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val progressTv = TextView(activity).apply {
            text = "0/0"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding((7 * d).toInt(), (2 * d).toInt(), (7 * d).toInt(), (2 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 8f * d
                setColor(Color.parseColor("#26FFFFFF"))
            }
        }
        val btnSettings = makeMiniIconBtn("⚙") {
            openSettingsDialog()
        }
        val btnClose = makeMiniIconBtn("✕") {
            togglePanel(false)
        }
        hdr.addView(gripTv)
        hdr.addView(titleTv)
        hdr.addView(progressTv)
        hdr.addView(btnSettings, LinearLayout.LayoutParams((28 * d).toInt(), (26 * d).toInt()).apply { leftMargin = (5 * d).toInt() })
        hdr.addView(btnClose, LinearLayout.LayoutParams((28 * d).toInt(), (26 * d).toInt()).apply { leftMargin = (4 * d).toInt() })
        panel.addView(hdr)

        // Current & next preview box
        val previewCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((9 * d).toInt(), (7 * d).toInt(), (9 * d).toInt(), (7 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 11f * d
                setColor(Color.parseColor("#1DFFFFFF"))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * d).toInt() }
            setOnClickListener { openQueuePreviewDialog() }
        }
        val currentTv = TextView(activity).apply {
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        val nextTv = TextView(activity).apply {
            textSize = 10.5f
            setTextColor(Color.parseColor("#94A3B8"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, (3 * d).toInt(), 0, 0)
        }
        previewCard.addView(currentTv)
        previewCard.addView(nextTv)
        panel.addView(previewCard)

        // Big Paste Next button
        val pasteBtn = TextView(activity).apply {
            text = if (isBn()) "পেস্ট করুন (পরবর্তী)" else "Paste Next"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(pal.accentText)
            setPadding(0, (10 * d).toInt(), 0, (10 * d).toInt())
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(pal.accent, pal.accentEnd)
            ).apply { cornerRadius = 12f * d }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (7 * d).toInt() }
            setOnClickListener {
                if (queue.isEmpty()) {
                    openSettingsDialog()
                } else {
                    pasteNextItem()
                }
            }
        }
        panel.addView(pasteBtn)

        // Secondary controls row: Prev | Skip | Reset | List
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val btnPrev = makeSmallActionBtn(if (isBn()) "◀" else "◀") { stepIndex(-1) }
        val btnSkip = makeSmallActionBtn(if (isBn()) "▶" else "▶") { stepIndex(1) }
        val btnReset = makeSmallActionBtn(if (isBn()) "রিসেট" else "Reset") {
            currentIndex = 0
            saveState()
            refreshUi()
            toast(if (isBn()) "১ নম্বর থেকে শুরু হবে" else "Reset to #1")
        }
        val btnList = makeSmallActionBtn(if (isBn()) "লিস্ট" else "List") {
            openQueuePreviewDialog()
        }
        val gap = (5 * d).toInt()
        row.addView(btnPrev, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f).apply { rightMargin = gap })
        row.addView(btnSkip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f).apply { rightMargin = gap })
        row.addView(btnReset, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f).apply { rightMargin = gap })
        row.addView(btnList, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f))
        panel.addView(row)

        handleView = handle
        handlePill = pill
        handleBadge = badge
        panelView = panel
        tvProgress = progressTv
        tvCurrent = currentTv
        tvNext = nextTv
        btnPasteNow = pasteBtn

        root.addView(handle)
        root.addView(panel)
        root.post {
            positionHandle()
            refreshUi()
        }
    }

    private fun makeMiniIconBtn(label: String, onClick: () -> Unit): TextView =
        TextView(activity).apply {
            text = label
            textSize = 12.5f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = 8f * d
                setColor(Color.parseColor("#24FFFFFF"))
            }
            setOnClickListener { onClick() }
        }

    private fun makeSmallActionBtn(label: String, onClick: () -> Unit): TextView =
        TextView(activity).apply {
            text = label
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(0, (7 * d).toInt(), 0, (7 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 9f * d
                setColor(Color.parseColor("#20FFFFFF"))
            }
            setOnClickListener { onClick() }
        }

    private fun positionHandleX() {
        val h = handleView ?: return
        val w = root.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        val hw = h.layoutParams.width
        h.x = if (edgeSide == "left") 0f else (w - hw).toFloat()
    }

    private fun positionHandle() {
        val h = handleView ?: return
        val rh = root.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
        val hh = h.layoutParams.height
        positionHandleX()
        h.y = (rh * edgeYFraction).coerceIn(32f * d, (rh - hh - 32f * d).coerceAtLeast(32f * d))
    }

    private fun positionPanel() {
        val h = handleView ?: return
        val p = panelView ?: return
        val rw = root.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        val rh = root.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
        val pw = p.width.takeIf { it > 0 } ?: p.layoutParams.width
        val estH = if (p.height > 0) p.height else (195 * d).toInt()
        if (hasCustomPanelPos) {
            val minX = 6f * d
            val maxX = (rw - pw - 6f * d).coerceAtLeast(minX)
            val minY = 28f * d
            val maxY = (rh - estH - 20f * d).coerceAtLeast(minY)
            p.x = (panelXFrac * rw).coerceIn(minX, maxX)
            p.y = (panelYFrac * rh).coerceIn(minY, maxY)
            return
        }
        val margin = 8f * d
        p.x = if (edgeSide == "left") {
            (h.layoutParams.width + margin).coerceAtMost((rw - pw - margin).coerceAtLeast(0f))
        } else {
            (rw - h.layoutParams.width - pw - margin).coerceAtLeast(margin)
        }
        val desiredY = h.y - estH * 0.25f
        p.y = desiredY.coerceIn(40f * d, (rh - estH - 84f * d).coerceAtLeast(40f * d))
    }

    private fun togglePanel(show: Boolean) {
        val p = panelView ?: return
        p.animate().cancel()
        if (show && isVisibleAllowed) {
            val wasExpanded = panelExpanded && p.visibility == View.VISIBLE
            panelExpanded = true
            refreshUi()
            p.visibility = View.VISIBLE
            p.bringToFront()
            handleView?.bringToFront()
            p.post { positionPanel() }
            positionPanel()
            if (!wasExpanded) {
                val offsetX = if (edgeSide == "left") -18f * d else 18f * d
                p.pivotX = if (edgeSide == "left") 0f else p.layoutParams.width.toFloat()
                p.pivotY = (if (p.height > 0) p.height else (195 * d).toInt()) * 0.45f
                p.alpha = 0f
                p.scaleX = 0.84f
                p.scaleY = 0.84f
                p.translationX = offsetX
                p.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationX(0f)
                    .setDuration(220L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            } else {
                p.alpha = 1f
                p.scaleX = 1f
                p.scaleY = 1f
                p.translationX = 0f
            }
            scheduleAutoHide()
        } else {
            cancelAutoHide()
            if (!panelExpanded && p.visibility == View.GONE) return
            panelExpanded = false
            val offsetX = if (edgeSide == "left") -16f * d else 16f * d
            p.pivotX = if (edgeSide == "left") 0f else p.layoutParams.width.toFloat()
            p.pivotY = (if (p.height > 0) p.height else (195 * d).toInt()) * 0.45f
            p.animate()
                .alpha(0f)
                .scaleX(0.86f)
                .scaleY(0.86f)
                .translationX(offsetX)
                .setDuration(170L)
                .setInterpolator(AccelerateInterpolator())
                .withEndAction {
                    if (!panelExpanded) {
                        p.visibility = View.GONE
                        p.alpha = 1f
                        p.scaleX = 1f
                        p.scaleY = 1f
                        p.translationX = 0f
                    }
                }
                .start()
        }
    }

    private fun stepIndex(delta: Int) {
        if (queue.isEmpty()) return
        val next = currentIndex + delta
        currentIndex = when {
            next < 0 -> if (loopEnabled) queue.size - 1 else 0
            next >= queue.size -> if (loopEnabled) 0 else queue.size - 1
            else -> next
        }
        saveState()
        refreshUi()
        scheduleAutoHide()
    }

    private fun refreshUi() {
        if (queue.isEmpty()) {
            tvProgress?.text = "0/0"
            tvCurrent?.text = if (isBn()) "কোনো লিস্ট নেই" else "Queue is empty"
            tvNext?.text = if (isBn()) "⚙ সেটিংসে গিয়ে নোট বা টেক্সট ইমপোর্ট করুন" else "Tap ⚙ to import from Smart Note or paste a list"
            btnPasteNow?.text = if (isBn()) "লিস্ট অ্যাড / ইমপোর্ট করুন" else "Add / Import List"
            handleBadge?.visibility = View.GONE
        } else {
            currentIndex = currentIndex.coerceIn(0, queue.size - 1)
            val cur = queue[currentIndex]
            val nxt = if (currentIndex + 1 < queue.size) {
                queue[currentIndex + 1]
            } else if (loopEnabled && queue.size > 1) {
                queue[0] + " (loop)"
            } else {
                if (isBn()) "শেষ" else "End of queue"
            }
            tvProgress?.text = "${currentIndex + 1}/${queue.size}"
            tvCurrent?.text = cur
            tvNext?.text = (if (isBn()) "এরপর: " else "Next: ") + nxt
            btnPasteNow?.text = if (isBn()) "পেস্ট করুন (${currentIndex + 1}/${queue.size})" else "Paste Next (${currentIndex + 1}/${queue.size})"
            handleBadge?.visibility = View.VISIBLE
            handleBadge?.text = "${queue.size - currentIndex}"
        }
    }

    private fun pasteNextItem() {
        if (queue.isEmpty()) {
            toast(if (isBn()) "আগে লিস্ট অ্যাড করুন" else "Add items first")
            return
        }
        val text = queue[currentIndex]
        val usedIndex = currentIndex

        // Always copy to clipboard as reliable backup
        try {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("SerialPaster", text))
        } catch (_: Exception) {}

        // Try direct paste into focused Android EditText first (outside WebView): clear all then paste
        val focusedView = activity.currentFocus
        if (focusedView is EditText) {
            focusedView.setText(text)
            focusedView.setSelection(text.length.coerceAtMost(focusedView.text?.length ?: 0))
            if (autoEnterEnabled) {
                focusedView.onEditorAction(EditorInfo.IME_ACTION_DONE)
            }
            advanceAfterPaste(usedIndex, text)
            return
        }

        // Otherwise clear existing text and paste into focused input/textarea/contenteditable inside active WebView
        val wv = getActiveWebView()
        if (wv != null) {
            val qText = JSONObject.quote(text)
            val autoEnterJs = if (autoEnterEnabled) "true" else "false"
            val js = """
                (function(){
                  try {
                    var val = $qText;
                    var el = document.activeElement;
                    if (!el || el === document.body || el === document.documentElement) {
                      el = window.__swLastFocusedInput || document.querySelector('input:not([type=hidden]):not([type=button]):not([type=submit]):not([type=checkbox]):not([type=radio]), textarea, [contenteditable="true"]');
                    }
                    if (!el) return 'copied_only';
                    el.focus();
                    var tag = (el.tagName || '').toLowerCase();
                    if (tag === 'input' || tag === 'textarea') {
                      var proto = tag === 'textarea' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
                      var setter = Object.getOwnPropertyDescriptor(proto, 'value');
                      if (setter && setter.set) { setter.set.call(el, ''); }
                      else { el.value = ''; }
                      el.dispatchEvent(new Event('input', { bubbles: true }));
                      if (setter && setter.set) { setter.set.call(el, val); }
                      else { el.value = val; }
                      if (typeof el.setSelectionRange === 'function') {
                        try { el.setSelectionRange(val.length, val.length); } catch(_) {}
                      }
                      el.dispatchEvent(new Event('input', { bubbles: true }));
                      el.dispatchEvent(new Event('change', { bubbles: true }));
                    } else if (el.isContentEditable) {
                      try {
                        document.execCommand('selectAll', false, null);
                        document.execCommand('delete', false, null);
                        document.execCommand('insertText', false, val);
                      } catch (_) {
                        el.textContent = val;
                      }
                      el.dispatchEvent(new Event('input', { bubbles: true }));
                      el.dispatchEvent(new Event('change', { bubbles: true }));
                    } else {
                      return 'copied_only';
                    }
                    if ($autoEnterJs) {
                      var opts = { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true };
                      el.dispatchEvent(new KeyboardEvent('keydown', opts));
                      el.dispatchEvent(new KeyboardEvent('keypress', opts));
                      el.dispatchEvent(new KeyboardEvent('keyup', opts));
                      if (el.form && typeof el.form.requestSubmit === 'function') {
                        try { el.form.requestSubmit(); } catch(_) {}
                      }
                    }
                    return 'pasted';
                  } catch (err) {
                    return 'copied_only';
                  }
                })();
            """.trimIndent()
            wv.evaluateJavascript(js) { res ->
                val status = res?.trim()?.trim('"') ?: ""
                if (status != "pasted") {
                    toast((if (isBn()) "ক্লিপবোর্ডে কপি হয়েছে: " else "Copied to clipboard: ") + text.take(28))
                }
            }
            advanceAfterPaste(usedIndex, text)
            return
        }

        toast((if (isBn()) "ক্লিপবোর্ডে কপি হয়েছে: " else "Copied to clipboard: ") + text.take(28))
        advanceAfterPaste(usedIndex, text)
    }

    private fun advanceAfterPaste(usedIndex: Int, pastedText: String) {
        if (usedIndex + 1 < queue.size) {
            currentIndex = usedIndex + 1
        } else if (loopEnabled) {
            currentIndex = 0
            toast(if (isBn()) "লিস্ট শেষ — আবার ১ নম্বর থেকে শুরু!" else "Finished — looped back to #1")
        } else {
            currentIndex = queue.size - 1
            toast((if (isBn()) "সবগুলো পেস্ট শেষ! (" else "Last item pasted! (") + pastedText.take(20) + ")")
        }
        saveState()
        refreshUi()
        scheduleAutoHide()
    }

    private fun toast(msg: String) {
        Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
    }

    private fun buildDarkDialog(title: String): Pair<Dialog, LinearLayout> {
        val pal = SmartProFeatures.palette(activity)
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt(), (14 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 20f * d
                setColor(pal.surface)
                setStroke((1 * d).toInt().coerceAtLeast(1), Color.argb(110, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)))
            }
        }
        val hdr = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12 * d).toInt() }
        }
        val tTv = TextView(activity).apply {
            text = title
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.accent)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val close = makeMiniIconBtn("✕") { dlg.dismiss() }
        hdr.addView(tTv)
        hdr.addView(close, LinearLayout.LayoutParams((32 * d).toInt(), (30 * d).toInt()))
        wrap.addView(hdr)
        dlg.setContentView(wrap)
        dlg.setOnShowListener {
            activeDialogCount++
            cancelAutoHide()
        }
        dlg.setOnDismissListener {
            activeDialogCount = (activeDialogCount - 1).coerceAtLeast(0)
            if (activeDialogCount == 0) scheduleAutoHide()
        }
        dlg.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((activity.resources.displayMetrics.widthPixels * 0.92f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        return dlg to wrap
    }

    private fun makeDialogBtn(text: String, primary: Boolean, onClick: () -> Unit): TextView {
        val pal = SmartProFeatures.palette(activity)
        return TextView(activity).apply {
            this.text = text
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
            if (primary) {
                setTextColor(pal.accentText)
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(pal.accent, pal.accentEnd)
                ).apply { cornerRadius = 11f * d }
            } else {
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    cornerRadius = 11f * d
                    setColor(Color.parseColor("#22FFFFFF"))
                }
            }
            setOnClickListener { onClick() }
        }
    }

    private fun openSettingsDialog() {
        val (dlg, wrap) = buildDarkDialog(if (isBn()) "সিরিয়াল পেস্ট সেটিংস" else "Serial Paster Settings")

        val btnImportNote = makeDialogBtn(
            if (isBn()) "📂 স্মার্ট নোট থেকে ইমপোর্ট (ফোল্ডার / বক্স)" else "📂 Import from Smart Note (Folders / Boxes)",
            true
        ) {
            dlg.dismiss()
            openSmartNoteImporter()
        }
        wrap.addView(btnImportNote, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = (8 * d).toInt() })

        val btnManual = makeDialogBtn(
            if (isBn()) "✎ ম্যানুয়াল লিস্ট পেস্ট / এডিট" else "✎ Manual List Paste / Edit",
            false
        ) {
            dlg.dismiss()
            openManualInputDialog()
        }
        wrap.addView(btnManual, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = (10 * d).toInt() })

        val btnSide = makeDialogBtn(
            (if (isBn()) "বাটন সাইড: " else "Handle Side: ") +
                (if (edgeSide == "left") (if (isBn()) "বাম (Left)" else "Left") else (if (isBn()) "ডান (Right)" else "Right")),
            false
        ) {
            edgeSide = if (edgeSide == "left") "right" else "left"
            saveState()
            handleView?.background = buildHandleBg(SmartProFeatures.palette(activity))
            positionHandle()
            if (panelExpanded) positionPanel()
            dlg.dismiss()
            openSettingsDialog()
        }
        wrap.addView(btnSide, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = (8 * d).toInt() })

        val autoHideLabel = TextView(activity).apply {
            text = if (isBn()) "অটো হাইড টাইমার:" else "Auto Hide Timer:"
            textSize = 12f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, (4 * d).toInt(), 0, (6 * d).toInt())
        }
        wrap.addView(autoHideLabel)

        val autoHideRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * d).toInt() }
        }
        val pal = SmartProFeatures.palette(activity)
        val hideOptions = listOf(0, 3, 4, 5)
        hideOptions.forEachIndexed { idx, sec ->
            val selected = autoHideSeconds == sec
            val chipLabel = if (sec == 0) (if (isBn()) "বন্ধ" else "Off") else "${sec}s"
            val chip = TextView(activity).apply {
                text = chipLabel
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt())
                setTextColor(if (selected) pal.accentText else Color.WHITE)
                background = GradientDrawable().apply {
                    cornerRadius = 10f * d
                    setColor(if (selected) pal.accent else Color.parseColor("#20FFFFFF"))
                }
                setOnClickListener {
                    autoHideSeconds = sec
                    saveState()
                    dlg.dismiss()
                    openSettingsDialog()
                }
            }
            autoHideRow.addView(
                chip,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < hideOptions.lastIndex) rightMargin = (5 * d).toInt()
                }
            )
        }
        wrap.addView(autoHideRow)

        val swLoop = Switch(activity).apply {
            text = if (isBn()) "লিস্ট শেষ হলে আবার শুরু থেকে (Loop)" else "Repeat / Loop from #1 when finished"
            setTextColor(Color.WHITE)
            textSize = 12.5f
            isChecked = loopEnabled
            setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
            setOnCheckedChangeListener { _, checked ->
                loopEnabled = checked
                saveState()
                refreshUi()
            }
        }
        wrap.addView(swLoop)

        val swEnter = Switch(activity).apply {
            text = if (isBn()) "পেস্টের পর অটো Enter চাপবে" else "Press Enter automatically after paste"
            setTextColor(Color.WHITE)
            textSize = 12.5f
            isChecked = autoEnterEnabled
            setPadding(0, (4 * d).toInt(), 0, (10 * d).toInt())
            setOnCheckedChangeListener { _, checked ->
                autoEnterEnabled = checked
                saveState()
            }
        }
        wrap.addView(swEnter)

        val btnClear = makeDialogBtn(
            if (isBn()) "সব লিস্ট ক্লিয়ার করুন (${queue.size})" else "Clear Queue (${queue.size})",
            false
        ) {
            queue.clear()
            currentIndex = 0
            saveState()
            refreshUi()
            dlg.dismiss()
            toast(if (isBn()) "লিস্ট ক্লিয়ার করা হয়েছে" else "Queue cleared")
        }
        wrap.addView(btnClear, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        dlg.show()
    }

    private fun openManualInputDialog() {
        val (dlg, wrap) = buildDarkDialog(if (isBn()) "নাম্বার / নাম লিস্ট দিন" else "Enter Numbers / Names")

        val hint = TextView(activity).apply {
            text = if (isBn()) "প্রতি লাইনে একটি করে নাম্বার বা নাম লিখুন / পেস্ট করুন:" else "Paste or type one item per line:"
            textSize = 11.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, 0, 0, (6 * d).toInt())
        }
        wrap.addView(hint)

        val et = EditText(activity).apply {
            minLines = 6
            maxLines = 10
            gravity = Gravity.TOP or Gravity.START
            setText(queue.joinToString("\n"))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            this.hint = "017xxxxxxxx\n018xxxxxxxx\nRahim\nKarim"
            textSize = 12.5f
            setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 12f * d
                setColor(Color.parseColor("#1AFFFFFF"))
            }
        }
        wrap.addView(et, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = (10 * d).toInt() })

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val btnReplace = makeDialogBtn(if (isBn()) "রিপ্লেস করুন" else "Replace Queue", true) {
            val lines = parseLines(et.text.toString())
            applyImportedLines(lines, append = false)
            dlg.dismiss()
        }
        val btnAppend = makeDialogBtn(if (isBn()) "যোগ করুন (Append)" else "Append", false) {
            val lines = parseLines(et.text.toString())
            applyImportedLines(lines, append = true)
            dlg.dismiss()
        }
        row.addView(btnReplace, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = (6 * d).toInt() })
        row.addView(btnAppend, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        wrap.addView(row)
        dlg.show()
    }

    private fun parseLines(raw: String): List<String> =
        raw.split(Regex("\\r?\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    private fun applyImportedLines(lines: List<String>, append: Boolean) {
        if (lines.isEmpty()) {
            toast(if (isBn()) "কোনো লাইন পাওয়া যায়নি" else "No lines found")
            return
        }
        if (append) {
            queue.addAll(lines)
        } else {
            queue.clear()
            queue.addAll(lines)
            currentIndex = 0
        }
        saveState()
        refreshUi()
        toast(
            if (isBn()) "${lines.size} টি লাইন ইমপোর্ট হয়েছে (মোট: ${queue.size})"
            else "Imported ${lines.size} lines (Total: ${queue.size})"
        )
    }

    private fun openQueuePreviewDialog() {
        val (dlg, wrap) = buildDarkDialog(
            if (isBn()) "সিরিয়াল লিস্ট (${queue.size})" else "Queue Items (${queue.size})"
        )
        if (queue.isEmpty()) {
            wrap.addView(TextView(activity).apply {
                text = if (isBn()) "কোনো আইটেম নেই। সেটিংস থেকে ইমপোর্ট করুন।" else "No items yet. Import from Settings."
                setTextColor(Color.parseColor("#CBD5E1"))
                textSize = 12.5f
                setPadding(0, (8 * d).toInt(), 0, (12 * d).toInt())
            })
            wrap.addView(makeDialogBtn(if (isBn()) "ইমপোর্ট করুন" else "Open Settings", true) {
                dlg.dismiss()
                openSettingsDialog()
            })
            dlg.show()
            return
        }

        val pal = SmartProFeatures.palette(activity)
        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (activity.resources.displayMetrics.heightPixels * 0.45f).toInt()
            ).apply { bottomMargin = (10 * d).toInt() }
        }
        val listCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        queue.forEachIndexed { idx, value ->
            val isCur = idx == currentIndex
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
                background = GradientDrawable().apply {
                    cornerRadius = 10f * d
                    setColor(if (isCur) Color.argb(65, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)) else Color.parseColor("#14FFFFFF"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (5 * d).toInt() }
                setOnClickListener {
                    currentIndex = idx
                    saveState()
                    refreshUi()
                    dlg.dismiss()
                }
            }
            val numTv = TextView(activity).apply {
                text = "${idx + 1}."
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (isCur) pal.accent else Color.parseColor("#94A3B8"))
                setPadding(0, 0, (8 * d).toInt(), 0)
            }
            val valTv = TextView(activity).apply {
                text = value
                textSize = 12f
                setTextColor(Color.WHITE)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            row.addView(numTv)
            row.addView(valTv)
            listCol.addView(row)
        }
        scroll.addView(listCol)
        wrap.addView(scroll)

        wrap.addView(makeDialogBtn(if (isBn()) "⚙ ইমপোর্ট / সেটিংস" else "⚙ Import / Settings", false) {
            dlg.dismiss()
            openSettingsDialog()
        })
        dlg.show()
    }

    private fun openSmartNoteImporter() {
        val js = """
            (function(){
              try {
                var arr = (typeof notes !== 'undefined' && Array.isArray(notes))
                  ? notes
                  : JSON.parse(localStorage.getItem('smartCopyNotes') || '[]');
                if (!Array.isArray(arr)) return JSON.stringify([]);
                var out = arr.map(function(n){
                  var items = Array.isArray(n.items) ? n.items.map(function(it){
                    return { text: String((it && it.text) || ''), marked: !!(it && it.marked) };
                  }) : [];
                  return {
                    id: String(n.id || ''),
                    title: String(n.title || 'Untitled'),
                    hidden: !!(n.hidden),
                    items: items
                  };
                });
                return JSON.stringify(out);
              } catch(e) {
                return JSON.stringify([]);
              }
            })();
        """.trimIndent()

        toast(if (isBn()) "স্মার্ট নোট লোড হচ্ছে..." else "Loading Smart Note folders...")
        runNoteJs(js) { rawResult ->
            activity.runOnUiThread {
                val folders = parseFoldersFromEvaluateResult(rawResult)
                if (folders.isEmpty()) {
                    toast(if (isBn()) "স্মার্ট নোটে কোনো ফোল্ডার পাওয়া যায়নি" else "No folders found in Smart Note")
                    return@runOnUiThread
                }
                showFolderPickerDialog(folders)
            }
        }
    }

    private fun parseFoldersFromEvaluateResult(raw: String?): List<NoteFolderSummary> {
        if (raw.isNullOrBlank() || raw == "null") return emptyList()
        return try {
            // evaluateJavascript returns a JSON-quoted string; unwrap it cleanly
            val unwrapped = if (raw.startsWith("\"") && raw.endsWith("\"")) {
                org.json.JSONTokener(raw).nextValue().toString()
            } else raw
            val arr = JSONArray(unwrapped)
            val result = mutableListOf<NoteFolderSummary>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val itemsArr = o.optJSONArray("items") ?: JSONArray()
                val items = mutableListOf<NoteLineItem>()
                for (j in 0 until itemsArr.length()) {
                    val itObj = itemsArr.optJSONObject(j) ?: continue
                    items.add(
                        NoteLineItem(
                            text = itObj.optString("text", ""),
                            marked = itObj.optBoolean("marked", false)
                        )
                    )
                }
                result.add(
                    NoteFolderSummary(
                        id = o.optString("id", ""),
                        title = o.optString("title", "Untitled"),
                        hidden = o.optBoolean("hidden", false),
                        items = items
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun showFolderPickerDialog(allFolders: List<NoteFolderSummary>) {
        var showHidden = false
        val (dlg, wrap) = buildDarkDialog(
            if (isBn()) "ফোল্ডার সিলেক্ট করুন" else "Select Smart Note Folder"
        )
        val pal = SmartProFeatures.palette(activity)

        val hiddenCount = allFolders.count { it.hidden }
        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (activity.resources.displayMetrics.heightPixels * 0.45f).toInt()
            ).apply { bottomMargin = (8 * d).toInt() }
        }
        val listCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        fun renderFolders() {
            listCol.removeAllViews()
            val visible = allFolders.filter { showHidden || !it.hidden }
            if (visible.isEmpty()) {
                listCol.addView(TextView(activity).apply {
                    text = if (isBn()) "কোনো দৃশ্যমান ফোল্ডার নেই" else "No visible folders"
                    setTextColor(Color.parseColor("#CBD5E1"))
                    textSize = 12.5f
                    setPadding(0, (12 * d).toInt(), 0, (12 * d).toInt())
                })
                return
            }
            visible.forEach { folder ->
                val boxCount = maxOf(1, (folder.items.size + 99) / 100)
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding((12 * d).toInt(), (11 * d).toInt(), (12 * d).toInt(), (11 * d).toInt())
                    background = GradientDrawable().apply {
                        cornerRadius = 12f * d
                        setColor(Color.parseColor("#1AFFFFFF"))
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (6 * d).toInt() }
                    setOnClickListener {
                        dlg.dismiss()
                        showBoxPickerDialog(folder, allFolders)
                    }
                }
                val info = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                info.addView(TextView(activity).apply {
                    text = (if (folder.hidden) "🔒 " else "📁 ") + folder.title
                    textSize = 13.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                info.addView(TextView(activity).apply {
                    text = if (isBn()) "${folder.items.size} টি লাইন • $boxCount টি বক্স"
                    else "${folder.items.size} lines • $boxCount box(es)"
                    textSize = 11f
                    setTextColor(Color.parseColor("#94A3B8"))
                })
                val arrow = TextView(activity).apply {
                    text = "›"
                    textSize = 20f
                    setTextColor(pal.accent)
                    setPadding((8 * d).toInt(), 0, 0, 0)
                }
                row.addView(info)
                row.addView(arrow)
                listCol.addView(row)
            }
        }

        if (hiddenCount > 0) {
            val swHidden = Switch(activity).apply {
                text = if (isBn()) "হাইড/সিক্রেট ফোল্ডার দেখাও ($hiddenCount)" else "Show hidden/secret folders ($hiddenCount)"
                setTextColor(Color.parseColor("#CBD5E1"))
                textSize = 11.5f
                isChecked = false
                setPadding(0, 0, 0, (8 * d).toInt())
                setOnCheckedChangeListener { _, checked ->
                    showHidden = checked
                    renderFolders()
                }
            }
            wrap.addView(swHidden)
        }

        renderFolders()
        scroll.addView(listCol)
        wrap.addView(scroll)
        dlg.show()
    }

    private fun showBoxPickerDialog(folder: NoteFolderSummary, allFolders: List<NoteFolderSummary>) {
        val (dlg, wrap) = buildDarkDialog(folder.title)
        val total = folder.items.size
        if (total == 0) {
            wrap.addView(TextView(activity).apply {
                text = if (isBn()) "এই ফোল্ডারে কোনো লাইন নেই।" else "This folder is empty."
                setTextColor(Color.parseColor("#CBD5E1"))
                textSize = 12.5f
                setPadding(0, (8 * d).toInt(), 0, (12 * d).toInt())
            })
            wrap.addView(makeDialogBtn(if (isBn()) "← ফিরে যান" else "← Back", false) {
                dlg.dismiss()
                showFolderPickerDialog(allFolders)
            })
            dlg.show()
            return
        }

        val totalBoxes = (total + 99) / 100
        val selectedBoxes = mutableSetOf<Int>()
        // Pre-select the first box for one-tap convenience if there is only 1 box
        if (totalBoxes == 1) selectedBoxes.add(0)

        var skipMarked = false
        var splitMultiLine = true
        val checkboxes = mutableListOf<CheckBox>()

        // Controls bar: Select All | Clear | Back
        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * d).toInt() }
        }
        val btnBack = makeSmallActionBtn(if (isBn()) "← ফোল্ডার" else "← Folders") {
            dlg.dismiss()
            showFolderPickerDialog(allFolders)
        }
        val btnAll = makeSmallActionBtn(if (isBn()) "সব সিলেক্ট" else "Select All") {
            selectedBoxes.clear()
            for (g in 0 until totalBoxes) selectedBoxes.add(g)
            checkboxes.forEach { it.isChecked = true }
        }
        val btnNone = makeSmallActionBtn(if (isBn()) "ক্লিয়ার" else "None") {
            selectedBoxes.clear()
            checkboxes.forEach { it.isChecked = false }
        }
        topRow.addView(btnBack, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = (5 * d).toInt() })
        topRow.addView(btnAll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = (5 * d).toInt() })
        topRow.addView(btnNone, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f))
        wrap.addView(topRow)

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (activity.resources.displayMetrics.heightPixels * 0.36f).toInt()
            ).apply { bottomMargin = (8 * d).toInt() }
        }
        val boxCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        for (g in 0 until totalBoxes) {
            val start = g * 100
            val end = minOf(start + 100, total)
            val slice = folder.items.subList(start, end)
            val markedCount = slice.count { it.marked }
            val firstPreview = slice.firstOrNull { it.text.isNotBlank() }?.text?.replace("\n", " ")?.take(36).orEmpty()

            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((8 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
                background = GradientDrawable().apply {
                    cornerRadius = 11f * d
                    setColor(Color.parseColor("#19FFFFFF"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (6 * d).toInt() }
            }
            val cb = CheckBox(activity).apply {
                isChecked = selectedBoxes.contains(g)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedBoxes.add(g) else selectedBoxes.remove(g)
                }
            }
            checkboxes.add(cb)
            val info = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            info.addView(TextView(activity).apply {
                text = if (isBn()) "বক্স ${g + 1} (${start + 1}-${end})  •  ${slice.size} টি লাইন"
                else "Box ${g + 1} (${start + 1}-${end})  •  ${slice.size} lines"
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            info.addView(TextView(activity).apply {
                val markTag = if (markedCount > 0) (if (isBn()) "মার্কড: $markedCount  •  " else "Marked: $markedCount  •  ") else ""
                text = markTag + firstPreview
                textSize = 10.5f
                setTextColor(Color.parseColor("#94A3B8"))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            row.setOnClickListener { cb.isChecked = !cb.isChecked }
            row.addView(cb)
            row.addView(info)
            boxCol.addView(row)
        }
        scroll.addView(boxCol)
        wrap.addView(scroll)

        val swMarked = Switch(activity).apply {
            text = if (isBn()) "মার্ক করা (✓) লাইনগুলো বাদ দাও" else "Skip marked (✓) lines"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11.5f
            isChecked = false
            setOnCheckedChangeListener { _, checked -> skipMarked = checked }
        }
        wrap.addView(swMarked)

        val swSplit = Switch(activity).apply {
            text = if (isBn()) "এক বক্সে একাধিক লাইন থাকলে আলাদা করো" else "Split multi-line entries"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11.5f
            isChecked = true
            setPadding(0, 0, 0, (10 * d).toInt())
            setOnCheckedChangeListener { _, checked -> splitMultiLine = checked }
        }
        wrap.addView(swSplit)

        fun collectSelectedLines(): List<String> {
            val out = mutableListOf<String>()
            selectedBoxes.sorted().forEach { g ->
                val start = g * 100
                val end = minOf(start + 100, total)
                for (i in start until end) {
                    val item = folder.items[i]
                    if (skipMarked && item.marked) continue
                    if (splitMultiLine) {
                        item.text.split(Regex("\\r?\\n"))
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .forEach { out.add(it) }
                    } else {
                        val t = item.text.trim()
                        if (t.isNotEmpty()) out.add(t)
                    }
                }
            }
            return out
        }

        val actionRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val btnReplace = makeDialogBtn(if (isBn()) "ইমপোর্ট (নতুন)" else "Import (Replace)", true) {
            if (selectedBoxes.isEmpty()) {
                toast(if (isBn()) "অন্তত একটি বক্স সিলেক্ট করুন" else "Select at least one box")
                return@makeDialogBtn
            }
            val lines = collectSelectedLines()
            if (lines.isEmpty()) {
                toast(if (isBn()) "সিলেক্ট করা বক্সে কোনো লাইন পাওয়া যায়নি" else "No lines found in selected boxes")
                return@makeDialogBtn
            }
            applyImportedLines(lines, append = false)
            dlg.dismiss()
        }
        val btnAppend = makeDialogBtn(if (isBn()) "যোগ করুন" else "Append", false) {
            if (selectedBoxes.isEmpty()) {
                toast(if (isBn()) "অন্তত একটি বক্স সিলেক্ট করুন" else "Select at least one box")
                return@makeDialogBtn
            }
            val lines = collectSelectedLines()
            if (lines.isEmpty()) {
                toast(if (isBn()) "সিলেক্ট করা বক্সে কোনো লাইন পাওয়া যায়নি" else "No lines found in selected boxes")
                return@makeDialogBtn
            }
            applyImportedLines(lines, append = true)
            dlg.dismiss()
        }
        actionRow.addView(btnReplace, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f).apply { rightMargin = (6 * d).toInt() })
        actionRow.addView(btnAppend, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f))
        wrap.addView(actionRow)

        dlg.show()
    }
}
