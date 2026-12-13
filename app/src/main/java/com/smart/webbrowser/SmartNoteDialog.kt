package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient

object SmartNoteDialog {

    @SuppressLint("SetJavaScriptEnabled")
    fun show(activity: Activity) {
        val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val wv = WebView(activity).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
            addJavascriptInterface(object {
                @JavascriptInterface
                fun onTextCopied(txt: String) {
                    val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("SmartNote", txt))
                }
                @JavascriptInterface
                fun getClipboardText(): String {
                    val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    return cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                }
            }, "AndroidNoteBridge")
            loadUrl("file:///android_asset/smart_note.html")
        }
        dialog.setContentView(wv)
        dialog.show()
    }
}
