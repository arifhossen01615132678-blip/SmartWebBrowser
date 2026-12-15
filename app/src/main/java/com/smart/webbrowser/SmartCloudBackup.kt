package com.smart.webbrowser

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object SmartCloudBackup {
    private const val PREF = "smartweb_pro_prefs"

    private val stringKeys = listOf(
        "pro_webapps",
        "pro_bookmarks",
        "pro_history_v1",
        "selected_browser_pkg",
        "selected_browser_name",
        "lang",
        "home_th",
        "home_tm",
        "home_bx",
        "home_bt",
        "home_ly",
        "home_dr",
        "dock_ic",
        "dock_br",
        "dock_sd",
        "pref_proxy_host"
    )

    private val intKeys = listOf(
        "home_ts",
        "home_rd",
        "dock_bh_int",
        "dock_bw_int",
        "pref_text_zoom",
        "pref_search_engine",
        "pref_doh_mode",
        "pref_proxy_port"
    )

    private val boolKeys = listOf(
        "pref_adblock",
        "pref_desktop",
        "pref_night",
        "pref_js",
        "pref_block_popups",
        "pref_clear_exit",
        "pref_bar_bottom"
    )

    private fun hashKey(secret: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(("smartweb_v2:" + secret.trim()).toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(28)
    }

    private fun backupUrl(secret: String): String {
        val base = "https://smart-note-e5e60-default-rtdb.asia-southeast1.firebasedatabase.app"
        return "$base/browser_backup/users/${hashKey(secret)}.json"
    }

    fun uploadBackup(
        activity: Activity,
        passphrase: String,
        onDone: (Boolean) -> Unit = {}
    ) {
        if (passphrase.isBlank()) {
            onDone(false)
            return
        }
        val prefs = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val payload = JSONObject()
        stringKeys.forEach { k ->
            if (prefs.contains(k)) payload.put(k, prefs.getString(k, ""))
        }
        intKeys.forEach { k ->
            if (prefs.contains(k)) payload.put(k, prefs.getInt(k, 0))
        }
        boolKeys.forEach { k ->
            if (prefs.contains(k)) payload.put(k, prefs.getBoolean(k, false))
        }
        Thread {
            var ok = false
            try {
                val conn = (URL(backupUrl(passphrase)).openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"
                    doOutput = true
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("Content-Type", "application/json")
                }
                conn.outputStream.use { it.write(payload.toString().toByteArray()) }
                ok = conn.responseCode in 200..299
                conn.disconnect()
            } catch (_: Exception) {}
            activity.runOnUiThread {
                Toast.makeText(
                    activity,
                    if (ok) "Cloud backup saved" else "Cloud backup failed",
                    Toast.LENGTH_SHORT
                ).show()
                onDone(ok)
            }
        }.start()
    }

    fun restoreBackup(
        activity: Activity,
        passphrase: String,
        onDone: (Boolean) -> Unit = {}
    ) {
        if (passphrase.isBlank()) {
            onDone(false)
            return
        }
        val prefs = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        Thread {
            var ok = false
            try {
                val raw = URL(backupUrl(passphrase)).readText().trim()
                if (raw.isNotEmpty() && raw != "null") {
                    val obj = JSONObject(raw)
                    val ed = prefs.edit()
                    stringKeys.forEach { k ->
                        if (obj.has(k)) ed.putString(k, obj.optString(k))
                    }
                    intKeys.forEach { k ->
                        if (obj.has(k)) ed.putInt(k, obj.optInt(k))
                    }
                    boolKeys.forEach { k ->
                        if (obj.has(k)) ed.putBoolean(k, obj.optBoolean(k))
                    }
                    ed.commit()
                    ok = true
                }
            } catch (_: Exception) {}
            activity.runOnUiThread {
                Toast.makeText(
                    activity,
                    if (ok) "Cloud backup restored" else "No backup found",
                    Toast.LENGTH_SHORT
                ).show()
                onDone(ok)
            }
        }.start()
    }

    fun showCloudBackupSheet(
        activity: Activity,
        isBn: Boolean,
        onRestored: () -> Unit = {}
    ) {
        val et = android.widget.EditText(activity).apply {
            hint = if (isBn) "ব্যাকআপ পাসওয়ার্ড লিখুন" else "Enter backup passphrase"
            isSingleLine = true
        }
        AlertDialog.Builder(activity)
            .setTitle(if (isBn) "ক্লাউড ব্যাকআপ" else "Cloud Backup")
            .setView(et)
            .setPositiveButton(if (isBn) "ব্যাকআপ" else "Backup") { _, _ ->
                uploadBackup(activity, et.text.toString())
            }
            .setNeutralButton(if (isBn) "রিস্টোর" else "Restore") { _, _ ->
                restoreBackup(activity, et.text.toString()) { ok ->
                    if (ok) onRestored()
                }
            }
            .setNegativeButton(if (isBn) "বাতিল" else "Cancel", null)
            .show()
    }
}
