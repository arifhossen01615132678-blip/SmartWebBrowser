package com.smart.webbrowser

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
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
    var initialVpnState = false
    var trackedExternalPkg: String? = null
    var trackedExternalLabel: String = ""
    var externalOpenedAt = 0L
    var isExternalOpening = false
    var isClosingExternal = false
    var mainAppPkg = "com.smart.webbrowser"
    private val mainHandler = Handler(Looper.getMainLooper())
    private var statusCallback: (() -> Unit)? = null
    private var vpnWatchdog: Runnable? = null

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
    fun launchExternalWithOverlay(
        activity: MainActivity,
        pkg: String,
        label: String,
        intent: Intent
    ) {
        mainAppPkg = activity.packageName
        trackedExternalPkg = pkg
        trackedExternalLabel = label
        externalOpenedAt = System.currentTimeMillis()
        isExternalOpening = true
        isClosingExternal = false
        SmartWarpAutoService.instance?.let {
            SmartOverlayManager.showOverlay(it, "Opening")
            mainHandler.postDelayed({
                if (isExternalOpening) {
                    isExternalOpening = false
                    SmartOverlayManager.hideOverlay()
                }
            }, 3500)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activity.startActivity(intent)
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
        mainAppPkg = activity.packageName
        initialVpnState = isVpnActive(activity)
        isAutoTogglePending = true
        statusCallback = onDone
        SmartWarpAutoService.instance?.let { SmartOverlayManager.showOverlay(it, "Connecting") }
        startVpnPoll(activity.applicationContext)
        launch.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                Intent.FLAG_ACTIVITY_NO_HISTORY or
                Intent.FLAG_ACTIVITY_NO_ANIMATION
        )
        activity.startActivity(launch)
        activity.overridePendingTransition(0, 0)
    }

    private fun startVpnPoll(ctx: Context) {
        vpnWatchdog?.let { mainHandler.removeCallbacks(it) }
        val started = System.currentTimeMillis()
        val poll = object : Runnable {
            override fun run() {
                if (!isAutoTogglePending) return
                val changed = isVpnActive(ctx) != initialVpnState
                val timedOut = System.currentTimeMillis() - started > 5200L
                if (changed || timedOut) {
                    isAutoTogglePending = false
                    SmartOverlayManager.showSuccessful {
                        SmartWarpAutoService.instance?.returnToMainApp()
                        SmartOverlayManager.hideOverlay()
                        statusCallback?.invoke()
                        statusCallback = null
                    }
                    return
                }
                mainHandler.postDelayed(this, 220)
            }
        }
        vpnWatchdog = poll
        mainHandler.postDelayed(poll, 600)
    }
}
class SmartWarpAutoService : AccessibilityService() {
    companion object {
        var instance: SmartWarpAutoService? = null
    }
    private val svcHandler = Handler(Looper.getMainLooper())
    private var warpTapped = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: rootInActiveWindow?.packageName?.toString() ?: return
        if (SmartVpnHelper.isAutoTogglePending) {
            val root = rootInActiveWindow ?: return
            if (clickOkDialog(root)) return
            if (pkg == SmartVpnHelper.WARP_PKG && !warpTapped && hasWarpHomeLoaded(root)) {
                warpTapped = true
                svcHandler.postDelayed({
                    val dm = resources.displayMetrics
                    val p = Path().apply { moveTo(dm.widthPixels * 0.5f, dm.heightPixels * 0.44f) }
                    val st = GestureDescription.StrokeDescription(p, 0, 70)
                    dispatchGesture(GestureDescription.Builder().addStroke(st).build(), null, null)
                }, 420)
            }
            return
        }
        val ext = SmartVpnHelper.trackedExternalPkg
        if (ext != null && SmartVpnHelper.isExternalOpening && pkg == ext) {
            SmartVpnHelper.isExternalOpening = false
            svcHandler.postDelayed({ SmartOverlayManager.hideOverlay() }, 320)
            return
        }
        val elapsed = System.currentTimeMillis() - SmartVpnHelper.externalOpenedAt
        if (ext != null && !SmartVpnHelper.isClosingExternal && elapsed > 1400L && pkg == SmartVpnHelper.mainAppPkg) {
            SmartVpnHelper.isClosingExternal = true
            clearExternalFromRecents(SmartVpnHelper.trackedExternalLabel)
        }
    }

    private fun clearExternalFromRecents(label: String) {
        SmartOverlayManager.showOverlay(this, "Closing")
        performGlobalAction(GLOBAL_ACTION_RECENTS)
        svcHandler.postDelayed({
            val dm = resources.displayMetrics
            val targetX = findCardCenterX(rootInActiveWindow, label) ?: (dm.widthPixels * 0.88f)
            val up = Path().apply {
                moveTo(targetX, dm.heightPixels * 0.58f)
                lineTo(targetX, dm.heightPixels * 0.14f)
            }
            val swipe = GestureDescription.StrokeDescription(up, 0, 150)
            dispatchGesture(GestureDescription.Builder().addStroke(swipe).build(), null, null)
            svcHandler.postDelayed({
                SmartVpnHelper.trackedExternalPkg = null
                SmartVpnHelper.isClosingExternal = false
                warpTapped = false
                returnToMainApp()
                SmartOverlayManager.hideOverlay()
            }, 420)
        }, 520)
    }

    private fun findCardCenterX(node: AccessibilityNodeInfo?, label: String): Float? {
        if (node == null || label.isBlank()) return null
        val txt = "${node.text ?: ""} ${node.contentDescription ?: ""}".lowercase()
        if (txt.contains(label.lowercase())) {
            val r = Rect()
            node.getBoundsInScreen(r)
            if (r.width() > 0) return r.centerX().toFloat()
        }
        for (i in 0 until node.childCount) {
            val hit = findCardCenterX(node.getChild(i), label)
            if (hit != null) return hit
        }
        return null
    }

    private fun clickOkDialog(node: AccessibilityNodeInfo): Boolean {
        val txt = node.text?.toString()?.trim()?.lowercase() ?: ""
        if (node.isClickable && (txt == "ok" || txt == "allow")) {
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        for (i in 0 until node.childCount) {
            val ch = node.getChild(i) ?: continue
            if (clickOkDialog(ch)) return true
        }
        return false
    }

    private fun hasWarpHomeLoaded(node: AccessibilityNodeInfo): Boolean {
        val txt = "${node.text ?: ""} ${node.contentDescription ?: ""}".lowercase()
        if (txt.contains("disconnected") || txt.contains("connected") || txt.contains("connecting")) return true
        for (i in 0 until node.childCount) {
            val ch = node.getChild(i) ?: continue
            if (hasWarpHomeLoaded(ch)) return true
        }
        return false
    }

    fun returnToMainApp() {
        warpTapped = false
        val intent = packageManager.getLaunchIntentForPackage(SmartVpnHelper.mainAppPkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            startActivity(intent)
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {}
}
