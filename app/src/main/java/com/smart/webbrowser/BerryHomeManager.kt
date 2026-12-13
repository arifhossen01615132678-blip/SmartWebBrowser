package com.smart.webbrowser

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class BerryHomeManager(
    private val activity: Activity,
    private val grid: GridLayout,
    private val onItemClick: (String) -> Unit
) {
    private val homeItems = listOf(
        Pair("Bookmarks", android.R.drawable.btn_star_big_on),
        Pair("History", android.R.drawable.ic_menu_recent_history),
        Pair("Downloads", android.R.drawable.stat_sys_download),
        Pair("Smart Note", android.R.drawable.ic_menu_edit),
        Pair("Apps", android.R.drawable.ic_dialog_dialer),
        Pair("WebApps", android.R.drawable.ic_menu_compass),
        Pair("Social", android.R.drawable.ic_menu_share),
        Pair("Settings", android.R.drawable.ic_menu_preferences)
    )
       fun render() {
        grid.removeAllViews()
        homeItems.forEach { (title, iconRes) ->
            val cell = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(8, 16, 8, 16)
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = ViewGroup.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
                setOnClickListener { onItemClick(title) }
            }
            val icon = ImageView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(110, 110)
                setPadding(24, 24, 24, 24)
                setImageResource(iconRes)
                setColorFilter(Color.parseColor("#374151"))
            }
            val label = TextView(activity).apply {
                text = title
                setTextColor(Color.parseColor("#374151"))
                textSize = 11.5f
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(0, 6, 0, 0)
            }
            cell.addView(icon)
            cell.addView(label)
            grid.addView(cell)
        }
    }
 
}
