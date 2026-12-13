package com.smart.webbrowser

import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import com.google.android.material.bottomsheet.BottomSheetDialog
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest

object SmartCloudBackup {

        private const val FB_DB_URL = "https://" + "smart-note-e5e60-default-rtdb.asia-southeast1.firebasedatabase.app"

    private val client = OkHttpClient()
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun sha256(str: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(str.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun syncSelectedToFirebase(context: Context, isBn: Boolean, showToast: Boolean = false, onDone: ((Boolean, String) -> Unit)? = null) {
        val prefs = context.getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE)
        val uKey = prefs.getString("cloud_ukey", "") ?: ""
        if (uKey.isEmpty()) {
            onDone?.invoke(false, if (isBn) "আগে Gmail দিয়ে লগইন করুন" else "Login with Gmail first")
            return
        }

        val payload = JSONObject()
        if (prefs.getBoolean("bk_bookmarks", true)) payload.put("bookmarks", prefs.getString("pro_bookmarks", "[]"))
        if (prefs.getBoolean("bk_home", true)) payload.put("home_pages", prefs.getString("home_pages_v2", "[]"))
        if (prefs.getBoolean("bk_webapps", true)) payload.put("webapps", prefs.getString("pro_webapps", "[]"))
        if (prefs.getBoolean("bk_social", true)) payload.put("social_apps", prefs.getString("social_folder_apps_v3", "[]"))
        if (prefs.getBoolean("bk_settings", true)) {
            payload.put("theme_idx", prefs.getInt("theme_idx", 0))
            payload.put("search_idx", prefs.getInt("search_idx", 0))
            payload.put("font_style", prefs.getInt("app_font_style", 0))
            payload.put("lang", prefs.getString("lang", "bn"))
        }

        Thread {
            try {
                val body = payload.toString().toRequestBody("application/json".toMediaType())
                val req = Request.Builder().url("$FB_DB_URL/browser_backup/$uKey/data.json").put(body).build()
                client.newCall(req).execute().close()
                mainHandler.post {
                    if (showToast) Toast.makeText(context, if (isBn) "ক্লাউড ব্যাকআপ সম্পন্ন!" else "Cloud Backup Saved!", Toast.LENGTH_SHORT).show()
                    onDone?.invoke(true, "Success")
                }
            } catch (_: Exception) {
                mainHandler.post { onDone?.invoke(false, if (isBn) "নেটওয়ার্ক সমস্যা!" else "Network Error") }
            }
        }.start()
    }
    fun loginAndRestore(activity: MainActivity, isBn: Boolean, emailRaw: String, passRaw: String, onRestored: () -> Unit) {
        val email = emailRaw.trim().lowercase()
        val pass = passRaw.trim()
        if (!email.contains("@") || pass.length < 4) {
            Toast.makeText(activity, if (isBn) "সঠিক Gmail ও পাসওয়ার্ড দিন" else "Enter valid Gmail & Password", Toast.LENGTH_SHORT).show()
            return
        }
        val uKey = email.replace(Regex("[^a-z0-9]"), "_")
        val passHash = sha256(pass)
        val prefs = activity.getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE)

        Thread {
            try {
                val getReq = Request.Builder().url("$FB_DB_URL/browser_backup/$uKey.json").build()
                val resStr = client.newCall(getReq).execute().body?.string() ?: "null"
                if (resStr == "null" || resStr.isEmpty()) {
                    val initObj = JSONObject().put("profile", JSONObject().put("email", email).put("pass", passHash))
                    val putReq = Request.Builder().url("$FB_DB_URL/browser_backup/$uKey.json")
                        .put(initObj.toString().toRequestBody("application/json".toMediaType())).build()
                    client.newCall(putReq).execute().close()
                    prefs.edit().putString("cloud_ukey", uKey).putString("cloud_email", email).apply()
                    syncSelectedToFirebase(activity, isBn, true)
                } else {
                    val root = JSONObject(resStr)
                    val savedPass = root.optJSONObject("profile")?.optString("pass", "") ?: ""
                    if (savedPass.isNotEmpty() && savedPass != passHash && savedPass != pass) {
                        mainHandler.post { Toast.makeText(activity, if (isBn) "পাসওয়ার্ড ভুল হয়েছে!" else "Wrong Password!", Toast.LENGTH_SHORT).show() }
                        return@Thread
                    }
                    prefs.edit().putString("cloud_ukey", uKey).putString("cloud_email", email).apply()
                    val data = root.optJSONObject("data")
                    if (data != null) {
                        val ed = prefs.edit()
                        if (data.has("bookmarks")) ed.putString("pro_bookmarks", data.getString("bookmarks"))
                        if (data.has("home_pages")) ed.putString("home_pages_v2", data.getString("home_pages"))
                        if (data.has("webapps")) ed.putString("pro_webapps", data.getString("webapps"))
                        if (data.has("social_apps")) ed.putString("social_folder_apps_v3", data.getString("social_apps"))
                        if (data.has("theme_idx")) ed.putInt("theme_idx", data.getInt("theme_idx"))
                        if (data.has("search_idx")) ed.putInt("search_idx", data.getInt("search_idx"))
                        if (data.has("font_style")) ed.putInt("app_font_style", data.getInt("font_style"))
                        if (data.has("lang")) ed.putString("lang", data.getString("lang"))
                        ed.apply()
                    }
                    mainHandler.post {
                        Toast.makeText(activity, if (isBn) "সব ডেটা সফলভাবে রিস্টোর হয়েছে!" else "All Data Restored!", Toast.LENGTH_SHORT).show()
                        onRestored()
                    }
                }
            } catch (_: Exception) {
                mainHandler.post { Toast.makeText(activity, if (isBn) "ইন্টারনেট সংযোগ চেক করুন" else "Check internet connection", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    fun showCloudBackupSheet(activity: MainActivity, isBn: Boolean, onRestored: () -> Unit) {
        val prefs = activity.getSharedPreferences("smartweb_pro_prefs", Context.MODE_PRIVATE)
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#13151C")); setPadding(28, 26, 28, 32)
        }
        val savedEmail = prefs.getString("cloud_email", "") ?: ""
        root.addView(TextView(activity).apply {
            text = if (isBn) "☁️ সিলেক্টিভ ক্লাউড ব্যাকআপ" else "☁️ Selective Cloud Backup"
            setTextColor(Color.WHITE); textSize = 17.5f; setPadding(0, 0, 0, 8)
        })
        root.addView(TextView(activity).apply {
            text = if (savedEmail.isNotEmpty()) "Connected: $savedEmail" else (if (isBn) "Clear Data বা Uninstall করলেও আপনার টিক দেওয়া ডেটা নিরাপদ থাকবে" else "Keep selected data safe across reinstalls")
            setTextColor(Color.parseColor("#38BDF8")); textSize = 12.5f; setPadding(0, 0, 0, 14)
        })

        fun addCheck(label: String, key: String) {
            val cb = CheckBox(activity).apply {
                text = label; setTextColor(Color.WHITE); textSize = 14f; isChecked = prefs.getBoolean(key, true)
                setOnCheckedChangeListener { _, isChecked -> prefs.edit().putBoolean(key, isChecked).apply() }
            }
            root.addView(cb)
        }
        addCheck(if (isBn) "Bookmarks (সেভ করা বুকমার্ক)" else "Bookmarks", "bk_bookmarks")
        addCheck(if (isBn) "Home Screen Pages & Pinned Apps" else "Home Screen Pages & Pinned Apps", "bk_home")
        addCheck(if (isBn) "Standalone WebApps" else "Standalone WebApps", "bk_webapps")
        addCheck(if (isBn) "Social Media Folder Apps" else "Social Media Folder Apps", "bk_social")
        addCheck(if (isBn) "App Theme, Font & Settings (History বাদে)" else "App Settings (Excludes History)", "bk_settings")

        val etEmail = EditText(activity).apply { hint = "Gmail Address"; setText(savedEmail); setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
        val etPass = EditText(activity).apply { hint = "Backup Password"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
        root.addView(etEmail); root.addView(etPass)

        val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 16, 0, 0) }
        val btnSync = TextView(activity).apply {
            text = if (isBn) "☁ Backup Now" else "☁ Backup Now"; setTextColor(Color.WHITE); textSize = 13.5f; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard("#2563EB", 12f); setPadding(14, 20, 14, 20)
            setOnClickListener {
                if (prefs.getString("cloud_ukey", "").isNullOrEmpty()) {
                    loginAndRestore(activity, isBn, etEmail.text.toString(), etPass.text.toString()) { dialog.dismiss(); onRestored() }
                } else syncSelectedToFirebase(activity, isBn, true)
            }
        }
        val btnRestore = TextView(activity).apply {
            text = if (isBn) "⬇ Login & Restore" else "⬇ Login & Restore"; setTextColor(Color.WHITE); textSize = 13.5f; gravity = Gravity.CENTER
            background = SmartProFeatures.makeMinimalCard("#059669", 12f); setPadding(14, 20, 14, 20)
            setOnClickListener { loginAndRestore(activity, isBn, etEmail.text.toString(), etPass.text.toString()) { dialog.dismiss(); onRestored() } }
        }
        btnRow.addView(btnSync, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 10 })
        btnRow.addView(btnRestore, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(btnRow); dialog.setContentView(root); dialog.show()
    }
}
