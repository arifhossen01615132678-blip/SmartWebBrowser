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
}
