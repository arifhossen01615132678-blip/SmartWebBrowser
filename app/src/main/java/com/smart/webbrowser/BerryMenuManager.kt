package com.smart.webbrowser

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

class BerryMenuManager(
    private val activity: Activity,
    private val onAction: (String) -> Unit
) {
    private val menuItems = listOf(
        Pair("Windows / Desktop Mode", android.R.drawable.ic_menu_view),
        Pair("Find in page", android.R.drawable.ic_menu_search),
        Pair("Translate Page", android.R.drawable.ic_menu_sort_alphabetically),
        Pair("Scan Screen Text (OCR)", android.R.drawable.ic_menu_camera),
        Pair("Save Page as PDF", android.R.drawable.ic_menu_save),
        Pair("History", android.R.drawable.ic_menu_recent_history),
        Pair("Downloads", android.R.drawable.stat_sys_download),
        Pair("Bookmarks", android.R.drawable.btn_star_big_on),
        Pair("Smart Note", android.R.drawable.ic_menu_edit),
        Pair("Proxy & IP Changer", android.R.drawable.ic_menu_compass),
        Pair("Settings", android.R.drawable.ic_menu_preferences)
    )
        fun showMenu(anchor: View) {
        val view = LayoutInflater.from(activity).inflate(R.layout.layout_berry_menu, null)
        val popup = PopupWindow(view, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        popup.elevation = 16f

        view.findViewById<ImageButton>(R.id.menuBtnBack).setOnClickListener { popup.dismiss(); onAction("Back") }
        view.findViewById<ImageButton>(R.id.menuBtnForward).setOnClickListener { popup.dismiss(); onAction("Forward") }
        view.findViewById<ImageButton>(R.id.menuBtnReload).setOnClickListener { popup.dismiss(); onAction("Reload") }
        view.findViewById<ImageButton>(R.id.menuBtnShare).setOnClickListener { popup.dismiss(); onAction("Share") }

        val container = view.findViewById<LinearLayout>(R.id.menuItemsContainer)
        menuItems.forEach { (title, iconRes) ->
            val row = TextView(activity).apply {
                text = title
                setTextColor(Color.parseColor("#F1F5F9"))
                textSize = 14f
                gravity = Gravity.CENTER_VERTICAL
                compoundDrawablePadding = 28
                setCompoundDrawablesWithIntrinsicBounds(iconRes, 0, 0, 0)
                setPadding(16, 22, 16, 22)
                setOnClickListener { popup.dismiss(); onAction(title) }
            }
            container.addView(row)
        }
        popup.showAtLocation(anchor, Gravity.BOTTOM or Gravity.END, 24, 130)
    }


}
