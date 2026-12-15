package com.smart.webbrowser

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

object SmartVpnHelper {
    const val WARP_PKG = "com.cloudflare.onedotonedotonedotone"
    private val handler = Handler(Looper.getMainLooper())

    @Volatile var isAutoTogglePending = false
    @Volatile var warpTapped = false
    @Volatile var isClosingExternal = false
    @Volatile var trackedExternalPkg = ""
    @Volatile var trackedExternalLabel = ""
    @Volatile var externalOpenedAt = 0L

    private var initialVpnState = false
    private var pollStartAt = 0L
    private var statusCallback: (() -> Unit)? = null

    fun isVpnActive(ctx: Context): Boolean {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        } catch (_: Exception) {
            false
        }
    }

    fun isAccessibilityEnabled(ctx: Context): Boolean {
        return try {
            val enabled = Settings.Secure.getString(
                ctx.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            enabled.contains(ctx.packageName) && enabled.contains("SmartWarpAutoService")
        } catch (_: Exception) {
            false
        }
    }

    fun resetRuntimeFlags() {
        isAutoTogglePending = false
        warpTapped = false
        isClosingExternal = false
        trackedExternalPkg = ""
        trackedExternalLabel = ""
        externalOpenedAt = 0L
        statusCallback = null
        handler.removeCallbacksAndMessages(null)
    }

    fun launchExternalWithOverlay(
        activity: Activity,
        pkg: String,
        label: String,
        intent: Intent
    ) {
        trackedExternalPkg = pkg
        trackedExternalLabel = label.ifBlank { pkg }
        externalOpenedAt = System.currentTimeMillis()
        val svc = SmartWarpAutoService.instance
        if (svc != null) {
            SmartOverlayManager.showOverlay(svc, "Opening")
            handler.postDelayed({
                if (trackedExternalPkg == pkg) SmartOverlayManager.hideOverlay()
            }, 3200L)
        }
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(intent)
        } catch (_: Exception) {
            trackedExternalPkg = ""
            SmartOverlayManager.hideOverlay()
        }
    }

    fun toggle1111VpnInvisible(
        activity: Activity,
        isBn: Boolean,
        onStatusChanged: () -> Unit
    ) {
        val li = activity.packageManager.getLaunchIntentForPackage(WARP_PKG)
        if (li == null) {
            Toast.makeText(
                activity,
                if (isBn) "1.1.1.1 WARP অ্যাপ ইনস্টল নেই। বিল্ট-ইন DoH ব্রাউজার সেটিংসে ব্যবহার করতে পারেন।"
                else "1.1.1.1 WARP not installed. You can use Built-in DoH in Browser Settings.",
                Toast.LENGTH_LONG
            ).show()
            try {
                activity.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$WARP_PKG"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {}
            return
        }
        if (!isAccessibilityEnabled(activity)) {
            Toast.makeText(
                activity,
                if (isBn) "অ্যাক্সেসিবিলিটি থেকে SmartWeb চালু করুন" else "Enable SmartWeb in Accessibility",
                Toast.LENGTH_SHORT
            ).show()
            try {
                activity.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {}
            return
        }
        initialVpnState = isVpnActive(activity)
        isAutoTogglePending = true
        warpTapped = false
        pollStartAt = System.currentTimeMillis()
        statusCallback = onStatusChanged

        SmartWarpAutoService.instance?.let { svc ->
            SmartOverlayManager.showOverlay(svc, if (initialVpnState) "Disconnecting" else "Connecting")
        }
        li.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                Intent.FLAG_ACTIVITY_NO_HISTORY or
                Intent.FLAG_ACTIVITY_NO_ANIMATION
        )
        activity.startActivity(li)
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(0, 0)
        pollVpnChange(activity)
    }

    private fun pollVpnChange(ctx: Context) {
        if (!isAutoTogglePending) return
        val changed = isVpnActive(ctx) != initialVpnState
        val timedOut = System.currentTimeMillis() - pollStartAt > 7500L
        if (changed || timedOut) {
            isAutoTogglePending = false
            warpTapped = false
            val svc = SmartWarpAutoService.instance
            if (svc != null) {
                if (changed) {
                    SmartOverlayManager.showSuccessful {
                        finishVpnReturn(ctx)
                    }
                } else {
                    SmartOverlayManager.showFailed("Timed Out") {
                        finishVpnReturn(ctx)
                    }
                }
            } else {
                finishVpnReturn(ctx)
            }
        } else {
            handler.postDelayed({ pollVpnChange(ctx) }, 240L)
        }
    }

    private fun finishVpnReturn(ctx: Context) {
        SmartOverlayManager.hideOverlay()
        val back = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        try { ctx.startActivity(back) } catch (_: Exception) {}
        statusCallback?.invoke()
        statusCallback = null
    }
}

class SmartWarpAutoService : AccessibilityService() {
    companion object {
        @Volatile var instance: SmartWarpAutoService? = null
    }

    private val svcHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg.isEmpty()) return

        if (SmartVpnHelper.isAutoTogglePending && pkg == SmartVpnHelper.WARP_PKG) {
            val rootNode = rootInActiveWindow ?: return
            try {
                if (clickOkDialog(rootNode, 0)) return
                if (!SmartVpnHelper.warpTapped && hasWarpHomeLoaded(rootNode, 0)) {
                    SmartVpnHelper.warpTapped = true
                    svcHandler.postDelayed({ tapWarpSwitchNode() }, 360L)
                }
            } finally {
                @Suppress("DEPRECATION")
                rootNode.recycle()
            }
            return
        }

        val tracked = SmartVpnHelper.trackedExternalPkg
        if (tracked.isNotEmpty() && pkg == tracked) {
            svcHandler.postDelayed({ SmartOverlayManager.hideOverlay() }, 300L)
            return
        }

        val elapsed = System.currentTimeMillis() - SmartVpnHelper.externalOpenedAt
        if (tracked.isNotEmpty() && pkg == packageName &&
            elapsed > 1400L && !SmartVpnHelper.isClosingExternal
        ) {
            val label = SmartVpnHelper.trackedExternalLabel
            SmartVpnHelper.isClosingExternal = true
            SmartVpnHelper.trackedExternalPkg = ""
            SmartOverlayManager.showOverlay(this, "Returning")

            performGlobalAction(GLOBAL_ACTION_RECENTS)
            svcHandler.postDelayed({
                val x = findCardCenterX(label)
                if (x != null) {
                    swipeUpCard(x)
                }
                svcHandler.postDelayed({
                    if (x == null) {
                        val back = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                        }
                        try { startActivity(back) } catch (_: Exception) {}
                    }
                    SmartOverlayManager.hideOverlay()
                    SmartVpnHelper.isClosingExternal = false
                }, 380L)
            }, 460L)
        }
    }

    private fun clickOkDialog(node: AccessibilityNodeInfo, depth: Int): Boolean {
        if (depth > 14) return false
        val txt = node.text?.toString()?.trim()?.lowercase().orEmpty()
        if ((txt == "ok" || txt == "allow" || txt == "accept" || txt == "continue") && node.isClickable) {
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        for (i in 0 until node.childCount) {
            val ch = node.getChild(i) ?: continue
            val clicked = try {
                clickOkDialog(ch, depth + 1)
            } finally {
                @Suppress("DEPRECATION")
                ch.recycle()
            }
            if (clicked) return true
        }
        return false
    }

    private fun hasWarpHomeLoaded(node: AccessibilityNodeInfo, depth: Int): Boolean {
        if (depth > 14) return false
        val cls = node.className?.toString().orEmpty()
        val txt = node.text?.toString()?.trim()?.lowercase().orEmpty()
        if (cls.contains("Switch") || cls.contains("CompoundButton") ||
            txt == "disconnected" || txt == "connected"
        ) {
            return true
        }
        for (i in 0 until node.childCount) {
            val ch = node.getChild(i) ?: continue
            val found = try {
                hasWarpHomeLoaded(ch, depth + 1)
            } finally {
                @Suppress("DEPRECATION")
                ch.recycle()
            }
            if (found) return true
        }
        return false
    }

    private fun tapWarpSwitchNode() {
        val rootNode = rootInActiveWindow
        var tapped = false
        if (rootNode != null) {
            try {
                val target = findWarpSwitchNode(rootNode, 0)
                if (target != null) {
                    val r = Rect()
                    target.getBoundsInScreen(r)
                    if (target.isClickable) {
                        tapped = target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    }
                    if (!tapped && !r.isEmpty) {
                        tapPoint(r.exactCenterX(), r.exactCenterY())
                        tapped = true
                    }
                    @Suppress("DEPRECATION")
                    target.recycle()
                }
            } finally {
                @Suppress("DEPRECATION")
                rootNode.recycle()
            }
        }
        if (!tapped) {
            val dm = resources.displayMetrics
            tapPoint(dm.widthPixels * 0.5f, dm.heightPixels * 0.44f)
        }
    }

    private fun findWarpSwitchNode(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 14) return null
        val cls = node.className?.toString().orEmpty()
        val id = node.viewIdResourceName.orEmpty().lowercase()
        if (cls.contains("Switch") || cls.contains("CompoundButton") ||
            (node.isClickable && (id.contains("switch") || id.contains("toggle") || id.contains("connect")))
        ) {
            return AccessibilityNodeInfo.obtain(node)
        }
        for (i in 0 until node.childCount) {
            val ch = node.getChild(i) ?: continue
            val res = try {
                findWarpSwitchNode(ch, depth + 1)
            } finally {
                @Suppress("DEPRECATION")
                ch.recycle()
            }
            if (res != null) return res
        }
        return null
    }

    private fun findCardCenterX(label: String): Float? {
        val rootNode = rootInActiveWindow ?: return null
        val target = label.trim().lowercase()
        fun search(node: AccessibilityNodeInfo, depth: Int): Float? {
            if (depth > 14) return null
            val txt = (node.text?.toString() ?: node.contentDescription?.toString()).orEmpty().lowercase()
            if (target.isNotEmpty() && txt.contains(target)) {
                val r = Rect()
                node.getBoundsInScreen(r)
                if (!r.isEmpty) return r.exactCenterX()
            }
            for (i in 0 until node.childCount) {
                val ch = node.getChild(i) ?: continue
                val res = try {
                    search(ch, depth + 1)
                } finally {
                    @Suppress("DEPRECATION")
                    ch.recycle()
                }
                if (res != null) return res
            }
            return null
        }
        return try {
            search(rootNode, 0)
        } finally {
            @Suppress("DEPRECATION")
            rootNode.recycle()
        }
    }

    private fun tapPoint(x: Float, y: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        val p = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(p, 0L, 65L)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun swipeUpCard(x: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        val h = resources.displayMetrics.heightPixels.toFloat()
        val p = Path().apply {
            moveTo(x, h * 0.58f)
            lineTo(x, h * 0.14f)
        }
        val stroke = GestureDescription.StrokeDescription(p, 0L, 150L)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    override fun onInterrupt() {
        svcHandler.removeCallbacksAndMessages(null)
        SmartVpnHelper.resetRuntimeFlags()
        SmartOverlayManager.hideOverlay()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        svcHandler.removeCallbacksAndMessages(null)
        SmartVpnHelper.resetRuntimeFlags()
        SmartOverlayManager.hideOverlay()
        instance = null
        return super.onUnbind(intent)
    }
}
