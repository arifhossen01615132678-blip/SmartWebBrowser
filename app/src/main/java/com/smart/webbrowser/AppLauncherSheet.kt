package com.smart.webbrowser

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog

object AppLauncherSheet {

    fun showInstalledApps(activity: Activity) {
        val pm = activity.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#13151B"))
            setPadding(24, 24, 24, 24)
        }
        val grid = GridLayout(activity).apply { columnCount = 4 }
        apps.forEach { info ->
            val cell = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(8, 12, 8, 12)
                layoutParams = GridLayout.LayoutParams().apply { width = 0; columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f) }
                setOnClickListener {
                    dialog.dismiss()
                    pm.getLaunchIntentForPackage(info.activityInfo.packageName)?.let { activity.startActivity(it) }
                }
            }
            cell.addView(ImageView(activity).apply { layoutParams = LinearLayout.LayoutParams(105, 105); setImageDrawable(info.loadIcon(pm)) })
            cell.addView(TextView(activity).apply { text = info.loadLabel(pm); setTextColor(Color.WHITE); textSize = 11f; maxLines = 1; gravity = Gravity.CENTER })
            grid.addView(cell)
        }
        root.addView(ScrollView(activity).apply { addView(grid) })
        dialog.setContentView(root); dialog.show()
    }
        fun showWebApps(activity: Activity, onOpenUrl: (String) -> Unit) {
        val prefs = activity.getSharedPreferences("smartweb_pro_prefs", Activity.MODE_PRIVATE)
        val arr = org.json.JSONArray(prefs.getString("pro_webapps", "[]"))
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#13151B"))
            setPadding(28, 26, 28, 30)
        }
        root.addView(TextView(activity).apply {
            text = "+ Add New WebApp"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 15f
            setPadding(0, 0, 0, 16)
            setOnClickListener {
                dialog.dismiss()
                val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(44, 20, 44, 10) }
                val etN = android.widget.EditText(activity).apply { hint = "WebApp Name" }
                val etU = android.widget.EditText(activity).apply { hint = "https://..." }
                box.addView(etN); box.addView(etU)
                android.app.AlertDialog.Builder(activity).setTitle("Add WebApp").setView(box)
                    .setPositiveButton("Save") { _, _ ->
                        var u = etU.text.toString().trim()
                        if (u.isNotEmpty()) {
                            if (!u.startsWith("http")) u = "https://$u"
                            arr.put(org.json.JSONObject().put("name", etN.text.toString().ifEmpty { u }).put("url", u))
                            prefs.edit().putString("pro_webapps", arr.toString()).apply()
                            showWebApps(activity, onOpenUrl)
                        }
                    }.show()
            }
        })
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            root.addView(TextView(activity).apply {
                text = "🌐  ${obj.getString("name")}"
                setTextColor(Color.WHITE); textSize = 14.5f; setPadding(0, 18, 0, 18)
                setOnClickListener { dialog.dismiss(); onOpenUrl(obj.getString("url")) }
            })
        }
        dialog.setContentView(root); dialog.show()
    }

}
