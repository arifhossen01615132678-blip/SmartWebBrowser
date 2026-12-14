package com.smart.webbrowser

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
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
    private val mainHandler = Handler(Looper.getMainLooper())
    private var returnCallback: (() -> Unit)? = null
    private var fallbackReturn: Runnable? = null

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
            mainHandler.postDelayed({ onDone() }, 550)
        }
        fallbackReturn?.let { mainHandler.removeCallbacks(it) }
        fallbackReturn = Runnable { if (isAutoTogglePending) finishAndReturn() }
        mainHandler.postDelayed(fallbackReturn!!, 3200)
        launch.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                Intent.FLAG_ACTIVITY_NO_HISTORY or
                Intent.FLAG_ACTIVITY_NO_ANIMATION
        )
        activity.startActivity(launch)
        activity.overridePendingTransition(0, 0)
    }

    fun finishAndReturn() {
        if (!isAutoTogglePending) return
        isAutoTogglePending = false
        fallbackReturn?.let { mainHandler.removeCallbacks(it) }
        mainHandler.postDelayed({
            returnCallback?.invoke()
            returnCallback = null
        }, 280)
    }
}

class SmartWarpAutoService : AccessibilityService() {
    private var tapped = false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!SmartVpnHelper.isAutoTogglePending) { tapped = false; return }
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != SmartVpnHelper.WARP_PKG) return
        if (!tapped && hasWarpHomeLoaded(root)) {
            tapped = true
            val dm = resources.displayMetrics
            val path = Path().apply { moveTo(dm.widthPixels * 0.5f, dm.heightPixels * 0.44f) }
            val stroke = GestureDescription.StrokeDescription(path, 0, 70)
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
            SmartVpnHelper.finishAndReturn()
        }
    }

    private fun hasWarpHomeLoaded(node: AccessibilityNodeInfo): Boolean {
        val txt = "${node.text ?: ""} ${node.contentDescription ?: ""}".lowercase()
        if (txt.contains("disconnected") || txt.contains("connected") || txt.contains("connecting")) {
            return true
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (hasWarpHomeLoaded(child)) return true
        }
        return false
    }

    override fun onInterrupt() {}
}
