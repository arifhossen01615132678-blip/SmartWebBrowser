package com.smart.webbrowser

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

object SmartVpnHelper {
    const val WARP_PKG = "com.cloudflare.onedotonedotonedotone"
    var isAutoTogglePending = false
    private var returnCallback: (() -> Unit)? = null

    fun isVpnActive(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        val exp = "${context.packageName}/${SmartWarpAutoService::class.java.canonicalName}"
        val en = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return en.contains(exp)
    }
    fun toggle1111VpnInvisible(activity: MainActivity, isBn: Boolean, onDone: () -> Unit = {}) {
        val launch = activity.packageManager.getLaunchIntentForPackage(WARP_PKG)
        if (launch == null) {
            Toast.makeText(activity, "Install 1.1.1.1 WARP first", Toast.LENGTH_LONG).show()
            try {
                val mkt = Uri.Builder().scheme("market").authority("details")
                    .appendQueryParameter("id", WARP_PKG).build()
                activity.startActivity(Intent(Intent.ACTION_VIEW, mkt))
            } catch (_: Exception) {}
            return
        }
        if (!isAccessibilityEnabled(activity)) {
            Toast.makeText(activity, "Enable SmartWeb Accessibility first", Toast.LENGTH_LONG).show()
            activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        isAutoTogglePending = true
        returnCallback = {
            val back = Intent(activity, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            activity.startActivity(back)
            activity.overridePendingTransition(0, 0)
            Handler(Looper.getMainLooper()).postDelayed({ onDone() }, 600)
        }
        launch.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                Intent.FLAG_ACTIVITY_NO_HISTORY or
                Intent.FLAG_ACTIVITY_NO_ANIMATION
        )
        activity.startActivity(launch)
        activity.overridePendingTransition(0, 0)
    }

    fun onWarpToggled() {
        isAutoTogglePending = false
        Handler(Looper.getMainLooper()).postDelayed({
            returnCallback?.invoke()
            returnCallback = null
        }, 120)
    }
}

class SmartWarpAutoService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!SmartVpnHelper.isAutoTogglePending) return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != SmartVpnHelper.WARP_PKG) return
        if (findAndClickWarpSwitch(root)) SmartVpnHelper.onWarpToggled()
    }

    private fun findAndClickWarpSwitch(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val cls = node.className?.toString() ?: ""
        val hint = "${node.text ?: ""} ${node.contentDescription ?: ""}".lowercase()
        val match = cls.contains("Switch") || cls.contains("Toggle") || node.isCheckable ||
            hint.contains("connect") || hint.contains("disconnect") || hint.contains("warp")
        if (node.isClickable && match) {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            return true
        }
        for (i in 0 until node.childCount) {
            if (findAndClickWarpSwitch(node.getChild(i))) return true
        }
        return false
    }

    override fun onInterrupt() {}
}
