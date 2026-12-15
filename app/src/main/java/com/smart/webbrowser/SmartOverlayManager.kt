package com.smart.webbrowser

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

object SmartOverlayManager {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var overlayRoot: FrameLayout? = null
    private var lettersRow: LinearLayout? = null
    private var barTrack: FrameLayout? = null
    private var barFill: View? = null
    private var letterLoop: Runnable? = null
    private var barLoop: Runnable? = null
    private var colorIdx = 0
    private val cycleColors = intArrayOf(
        Color.parseColor("#38BDF8"),
        Color.parseColor("#22C55E"),
        Color.parseColor("#A855F7"),
        Color.parseColor("#F97316")
    )

    fun glassCard(
        bgHex: String = "#F00E1015",
        radiusDp: Float = 22f,
        strokeHex: String = "#22FFFFFF"
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp * 2.5f
        setColor(Color.parseColor(bgHex))
        setStroke(2, Color.parseColor(strokeHex))
    }

    fun champagnePill(radiusDp: Float = 99f): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.parseColor("#F3EBDA"), Color.parseColor("#D8CBB2"))
    ).apply { cornerRadius = radiusDp * 2.5f }

    fun showOverlay(serviceContext: Context, word: String) {
        mainHandler.post {
            if (overlayRoot == null) buildView(serviceContext)
            val root = overlayRoot ?: return@post
            val pal = SmartProFeatures.palette(serviceContext)
            root.setBackgroundColor(pal.bgBottom)
            root.animate().cancel()
            root.alpha = 1f
            root.visibility = View.VISIBLE
            startLetters(word, pal.textPrimary)
            startMultiColorBar()
        }
    }

    fun showSuccessful(onDone: (() -> Unit)? = null) {
        showResult("Successful", "#22C55E", onDone)
    }

    fun showFailed(msg: String = "Timed Out", onDone: (() -> Unit)? = null) {
        showResult(msg, "#F87171", onDone)
    }

    private fun showResult(label: String, colorHex: String, onDone: (() -> Unit)?) {
        mainHandler.post {
            letterLoop?.let { mainHandler.removeCallbacks(it) }
            barLoop?.let { mainHandler.removeCallbacks(it) }
            val row = lettersRow ?: return@post
            row.removeAllViews()
            row.addView(TextView(row.context).apply {
                text = label
                setTextColor(Color.parseColor(colorHex))
                textSize = 24f
            })
            val fill = barFill ?: return@post
            val track = barTrack ?: return@post
            fill.animate().cancel()
            fill.translationX = 0f
            fill.layoutParams = fill.layoutParams.apply { width = track.width.coerceAtLeast(220) }
            fill.background = GradientDrawable().apply {
                cornerRadius = 99f
                setColor(Color.parseColor(colorHex))
            }
            mainHandler.postDelayed({ onDone?.invoke() }, 450)
        }
    }

    fun hideOverlay() {
        mainHandler.post {
            letterLoop?.let { mainHandler.removeCallbacks(it) }
            barLoop?.let { mainHandler.removeCallbacks(it) }
            val root = overlayRoot ?: return@post
            root.animate().alpha(0f).setDuration(260).withEndAction {
                try { wm?.removeView(root) } catch (_: Exception) {}
                overlayRoot = null
                lettersRow = null
                barTrack = null
                barFill = null
            }.start()
        }
    }

    private fun buildView(ctx: Context) {
        val d = ctx.resources.displayMetrics.density
        val manager = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm = manager
        val pal = SmartProFeatures.palette(ctx)
        val root = FrameLayout(ctx).apply {
            setBackgroundColor(pal.bgBottom)
        }
        val centerCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, (18 * d).toInt())
        }
        val track = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams((225 * d).toInt(), (4.5f * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 99f
                setColor(Color.parseColor("#1FFFFFFF"))
            }
        }
        val fill = View(ctx).apply {
            layoutParams = FrameLayout.LayoutParams((102 * d).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
        }
        track.addView(fill)
        centerCol.addView(row)
        centerCol.addView(track)
        root.addView(centerCol)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        manager.addView(root, lp)
        overlayRoot = root
        lettersRow = row
        barTrack = track
        barFill = fill
    }

    private fun startLetters(word: String, textColor: Int) {
        letterLoop?.let { mainHandler.removeCallbacks(it) }
        val run = object : Runnable {
            override fun run() {
                val row = lettersRow ?: return
                row.removeAllViews()
                word.forEachIndexed { idx, ch ->
                    val tv = TextView(row.context).apply {
                        text = ch.toString()
                        setTextColor(textColor)
                        textSize = 26f
                        alpha = 0f
                        translationY = 18f
                    }
                    row.addView(tv)
                    tv.animate().alpha(1f).translationY(0f)
                        .setStartDelay(idx * 90L).setDuration(300).start()
                }
                mainHandler.postDelayed(this, word.length * 90L + 820L)
            }
        }
        letterLoop = run
        mainHandler.post(run)
    }

    private fun startMultiColorBar() {
        barLoop?.let { mainHandler.removeCallbacks(it) }
        val run = object : Runnable {
            override fun run() {
                val fill = barFill ?: return
                val track = barTrack ?: return
                val tw = track.width.takeIf { it > 0 } ?: 540
                val col = cycleColors[colorIdx % cycleColors.size]
                colorIdx++
                fill.background = GradientDrawable().apply { cornerRadius = 99f; setColor(col) }
                fill.translationX = -fill.layoutParams.width.toFloat()
                fill.animate().translationX(tw.toFloat()).setDuration(1100).start()
                mainHandler.postDelayed(this, 1120)
            }
        }
        barLoop = run
        mainHandler.post(run)
    }
}
