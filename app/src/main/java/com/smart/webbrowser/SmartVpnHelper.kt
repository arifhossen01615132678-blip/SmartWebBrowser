package com.smart.webbrowser

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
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
    private var returnToAppCallback: (() -> Unit)? = null

    fun isAccessibilityEnabled(context: Context): Boolean {
        val expected = "${context.packageName}/${SmartWarpAutoService::class.java.canonicalName}"
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.contains(expected)
    }

    fun toggle1111VpnInvisible(activity: MainActivity, isBn: Boolean) {
        val launchIntent = activity.packageManager.getLaunchIntentForPackage(WARP_PKG)
        if (launchIntent == null) {
            Toast.makeText(activity, if (isBn) "আগে Play Store থেকে 1.1.1.1 অ্যাপ ইনস্টল করুন" else "Install 1.1.1.1 app first", Toast.LENGTH_LONG).show()
            try {
                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$WARP_PKG")))
            } catch (_: Exception) {}
            return
        }

        if (!isAccessibilityEnabled(activity)) {
            Toast.makeText(activity, if (isBn) "অটো-কানেক্টের জন্য SmartWeb Accessibility চালু করুন" else "Enable SmartWeb Accessibility for 1-Tap Auto-Connect", Toast.LENGTH_LONG).show()
            activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }

        isAutoTogglePending = true
        returnToAppCallback = {
            val backIntent = Intent(activity, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            activity.startActivity(backIntent)
            activity.overridePendingTransition(0, 0)
        }

        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
            Intent.FLAG_ACTIVITY_NO_ANIMATION
        )
        activity.startActivity(launchIntent)
        activity.overridePendingTransition(0, 0)
    }

    fun onWarpClickedAndReturn() {
        isAutoTogglePending = false
        Handler(Looper.getMainLooper()).postDelayed({
            returnToAppCallback?.invoke()
            returnToAppCallback = null
        }, 350)
    }
}

class SmartWarpAutoService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!SmartVpnHelper.isAutoTogglePending) return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != SmartVpnHelper.WARP_PKG) return

        if (clickSwitchNode(root)) {
            SmartVpnHelper.onWarpClickedAndReturn()
        }
    }

    private fun clickSwitchNode(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val cls = node.className?.toString() ?: ""
        if ((cls.contains("Switch") || cls.contains("Toggle") || node.isCheckable) && node.isClickable) {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            return true
        }
        for (i in 0 until node.childCount) {
            if (clickSwitchNode(node.getChild(i))) return true
        }
        return false
    }

    override fun onInterrupt() {}
}
a
