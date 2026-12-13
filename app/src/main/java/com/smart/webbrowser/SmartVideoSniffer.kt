package com.smart.webbrowser

import android.annotation.SuppressLint
import android.webkit.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class SmartVideoSniffer(
    private val webView: WebView,
    private val onVideoFound: (DetectedVideo) -> Unit
) {
    private val detectedUrls = HashSet<String>()
    private val executor = Executors.newCachedThreadPool()

    private val snifferJs = """
        (function() {
            if (window.hasSmartVideoSniffer) return;
            window.hasSmartVideoSniffer = true;
            function notify(u) {
                try {
                    if (!u || typeof u !== 'string') return;
                    const full = new URL(u, window.location.href).href;
                    if (full.startsWith('http')) AndroidSniffer.onJsUrlDetected(full);
                } catch(e) {}
            }
            const oFetch = window.fetch;
            window.fetch = async function(...a) {
                notify(typeof a[0] === 'string' ? a[0] : (a[0] && a[0].url));
                return oFetch.apply(this, a);
            };
            const oOpen = XMLHttpRequest.prototype.open;
            XMLHttpRequest.prototype.open = function(m, u) { notify(u); return oOpen.apply(this, arguments); };
            function scanRoot(root) {
                if (!root) return;
                root.querySelectorAll('video, source').forEach(el => { notify(el.src); notify(el.currentSrc); });
                root.querySelectorAll('*').forEach(el => { if (el.shadowRoot) scanRoot(el.shadowRoot); });
            }
            setInterval(() => scanRoot(document), 1500);
        })();
    """.trimIndent()
        @SuppressLint("SetJavaScriptEnabled")
    fun attachToWebView() {
        webView.settings.mediaPlaybackRequiresUserGesture = false
        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun onJsUrlDetected(url: String) = checkAndVerifyUrl(url)
        }, "AndroidSniffer")
    }

    fun onPageStarted(view: WebView?) { detectedUrls.clear(); view?.evaluateJavascript(snifferJs, null) }
    fun onPageFinished(view: WebView?) { view?.evaluateJavascript(snifferJs, null) }
    fun onInterceptRequest(req: WebResourceRequest?) { req?.url?.toString()?.let { checkAndVerifyUrl(it) } }

    private fun checkAndVerifyUrl(url: String) {
        if (detectedUrls.contains(url)) return
        val low = url.lowercase()
        if (low.contains(".ts?") || low.endsWith(".ts") || low.contains(".m4s")) return
        if (low.contains(".mp4") || low.contains(".m3u8") || low.contains(".webm") || low.contains(".mpd") || low.contains(".mkv")) {
            emitVideo(url, "video/stream"); return
        }
        if (low.contains("stream") || low.contains("video") || low.contains("play") || low.contains("cdn")) {
            executor.execute { verifyMimeType(url) }
        }
    }

    private fun verifyMimeType(videoUrl: String) {
        try {
            val conn = (URL(videoUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; connectTimeout = 3000
                setRequestProperty("Range", "bytes=0-1")
                setRequestProperty("User-Agent", webView.settings.userAgentString)
            }
            val ct = conn.contentType?.lowercase() ?: ""
            conn.disconnect()
            if (ct.startsWith("video/") || ct.contains("mpegurl") || ct.contains("dash+xml")) emitVideo(videoUrl, ct)
        } catch (_: Exception) {}
    }

    private fun emitVideo(url: String, mime: String) {
        if (!detectedUrls.add(url)) return
        webView.post {
            val page = webView.url ?: ""
            val cookies = CookieManager.getInstance().getCookie(page) ?: ""
            onVideoFound(DetectedVideo(url, webView.title ?: "Detected Video", mime, page, webView.settings.userAgentString, cookies))
        }
    }

}
