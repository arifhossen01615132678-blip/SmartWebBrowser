package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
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

    data class RecentEntry(
        val id: String,
        val name: String,
        val url: String,
        var locked: Boolean,
        val thumb: Bitmap?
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
        "glow" to "Champagne Glow",
        "split" to "Split Capsule",
        "frost" to "Frosted Bar",
        "neon" to "Neon Edge",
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

    @SuppressLint("ClickableViewAccessibility")
    fun attachDock(
        activity: Activity,
        root: FrameLayout,
        onAction: (String) -> Unit
    ): View {
        val prefs = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val d = activity.resources.displayMetrics.density
        val actions = listOf("menu", "home", "recents", "note", "hide")

        val dockWrap = FrameLayout(activity).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = (4 * d).toInt() }
        }
        val dockRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnViews = mutableListOf<ImageView>()

        val edgeHandle = View(activity).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams((7 * d).toInt(), (68 * d).toInt())
        }

        fun applyDockStyle() {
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
                    setColor(Color.parseColor("#8F101218"))
                    setStroke((1 * d).toInt(), Color.parseColor("#6BFFFFFF"))
                }
                "rim" -> GradientDrawable().apply {
                    cornerRadius = 99 * d
                    setColor(Color.parseColor("#99101218"))
                    setStroke((2 * d).toInt(), Color.parseColor("#94F3EBDA"))
                }
                "glow" -> GradientDrawable().apply {
                    cornerRadius = 99 * d
                    setColor(Color.parseColor("#A3181614"))
                    setStroke((1.5f * d).toInt(), Color.parseColor("#ADF3EBDA"))
                }
                "frost" -> GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.parseColor("#38FFFFFF"), Color.parseColor("#7A181C26"))
                ).apply {
                    cornerRadius = 99 * d
                    setStroke((1 * d).toInt(), Color.parseColor("#94FFFFFF"))
                }
                "neon" -> GradientDrawable().apply {
                    cornerRadius = 99 * d
                    setColor(Color.parseColor("#B80C1018"))
                    setStroke((1.5f * d).toInt(), Color.parseColor("#BF5EEAD4"))
                }
                "ribbon" -> GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.parseColor("#B81E1A18"), Color.parseColor("#A3121620"))
                ).apply {
                    cornerRadii = floatArrayOf(22 * d, 22 * d, 8 * d, 8 * d, 22 * d, 22 * d, 8 * d, 8 * d)
                    setStroke((1 * d).toInt(), Color.parseColor("#80F3EBDA"))
                }
                else -> GradientDrawable().apply {
                    cornerRadius = 99 * d
                    setColor(Color.parseColor("#8F101218"))
                    setStroke((1 * d).toInt(), Color.parseColor("#6BFFFFFF"))
                }
            }
            val paths = iconPacks[ic]?.second ?: iconPacks["classic"]!!.second
            btnViews.forEachIndexed { idx, iv ->
                iv.setImageDrawable(vectorDrawable(activity, paths[idx], Color.WHITE))
                iv.background = GradientDrawable().apply {
                    cornerRadius = (if (br == "split") 13 else 99) * d
                    setColor(Color.parseColor(if (br == "split") "#A3101218" else "#73101218"))
                    setStroke((1 * d).toInt(), Color.parseColor("#6BFFFFFF"))
                }
            }
            edgeHandle.background = GradientDrawable().apply {
                val r = 99 * d
                cornerRadii = if (sd == "left") {
                    floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
                } else {
                    floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
                }
                setColor(Color.parseColor("#E0F3EBDA"))
                setStroke((1 * d).toInt(), Color.parseColor("#85FFFFFF"))
            }
            val maxW = (root.width.takeIf { it > 0 } ?: screenW) - (7 * d).toInt()
            edgeHandle.x = if (sd == "left") 0f else maxW.toFloat()
            if (edgeHandle.y <= 0f) {
                edgeHandle.y = activity.resources.displayMetrics.heightPixels * 0.72f
            }
        }
        val mi = ActivityManager.MemoryInfo()
        (activity.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
        val free = String.format(Locale.US, "%.1f", mi.availMem / (1024.0 * 1024.0 * 1024.0))
        val total = String.format(Locale.US, "%.1f", mi.totalMem / (1024.0 * 1024.0 * 1024.0))
        wrap.addView(TextView(activity).apply {
            text = "$free GB of $total GB available"
            setTextColor(Color.parseColor("#B8F3F2EE"))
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
            setPadding((52 * d).toInt(), (42 * d).toInt(), (52 * d).toInt(), (72 * d).toInt())
        }
        val cardW = (activity.resources.displayMetrics.widthPixels * 0.58f)
            .toInt().coerceAtMost((250 * d).toInt())
        val cardH = (cardW * 19f / 9f)
            .toInt().coerceAtMost((activity.resources.displayMetrics.heightPixels * 0.60f).toInt())

        if (entries.isEmpty()) {
            wrap.addView(TextView(activity).apply {
                text = "No recent tabs"
                setTextColor(Color.parseColor("#8CF3F2EE"))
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
                col.addView(TextView(activity).apply {
                    text = item.name
                    setTextColor(Color.parseColor("#F3F2EE"))
                    textSize = 13f
                    maxLines = 1
                    setPadding((4 * d).toInt(), 0, 0, (8 * d).toInt())
                })
                val box = FrameLayout(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(cardW, cardH)
                    background = GradientDrawable().apply {
                        cornerRadius = 26 * d
                        setColor(Color.parseColor("#11141C"))
                        setStroke(
                            (1.5f * d).toInt(),
                            Color.parseColor(if (item.locked) "#9EF3EBDA" else "#33FFFFFF")
                        )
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
                }
                val pinTv = TextView(activity).apply {
                    text = if (item.locked) "★" else "☆"
                    gravity = Gravity.CENTER
                    textSize = 14f
                    setTextColor(Color.parseColor(if (item.locked) "#141519" else "#F3F2EE"))
                    background = if (item.locked) SmartOverlayManager.champagnePill(99f)
                    else SmartProFeatures.makeMinimalCard("#AD0C0F16", 99f, "#57FFFFFF")
                    layoutParams = FrameLayout.LayoutParams(
                        (30 * d).toInt(),
                        (30 * d).toInt(),
                        Gravity.TOP or Gravity.END
                    ).apply { setMargins(0, (10 * d).toInt(), (10 * d).toInt(), 0) }
                    setOnClickListener {
                        item.locked = !item.locked
                        text = if (item.locked) "★" else "☆"
                        setTextColor(Color.parseColor(if (item.locked) "#141519" else "#F3F2EE"))
                        background = if (item.locked) SmartOverlayManager.champagnePill(99f)
                        else SmartProFeatures.makeMinimalCard("#AD0C0F16", 99f, "#57FFFFFF")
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
            wrap.addView(HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            })
        }

        wrap.addView(TextView(activity).apply {
            text = "×"
            gravity = Gravity.CENTER
            textSize = 24f
            setTextColor(Color.parseColor("#F3F2EE"))
            background = SmartProFeatures.makeMinimalCard("#1FFFFFFF", 99f, "#38FFFFFF")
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
