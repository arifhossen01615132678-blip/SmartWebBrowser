package com.smart.webbrowser

import android.app.Dialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

object SmartDownloadManager {
    private const val PREF = "smartweb_pro_prefs"
    private const val KEY_LIST = "downloads_history_v2"

    data class DownloadItem(
        val id: Long,
        val fileName: String,
        val url: String,
        val mimeType: String,
        val uriString: String = "",
        val filePath: String = "",
        var progress: Int = 0,
        var speedText: String = "0 KB/s",
        var status: String = "Downloading",
        var isPaused: Boolean = false,
        var isCancelled: Boolean = false
    )

    val downloads = mutableListOf<DownloadItem>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        try {
            val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_LIST, "[]") ?: "[]"
            val arr = JSONArray(raw)
            downloads.clear()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val st = o.optString("status", "Completed")
                val fixedStatus = if (st == "Downloading") "Paused" else st
                downloads.add(
                    DownloadItem(
                        id = o.optLong("id", System.currentTimeMillis()),
                        fileName = o.optString("fileName", "download"),
                        url = o.optString("url"),
                        mimeType = o.optString("mimeType", "*/*"),
                        uriString = o.optString("uriString"),
                        filePath = o.optString("filePath"),
                        progress = o.optInt("progress", 0),
                        speedText = o.optString("speedText", if (fixedStatus == "Completed") "Done" else "Paused"),
                        status = fixedStatus,
                        isPaused = fixedStatus == "Paused",
                        isCancelled = fixedStatus == "Cancelled"
                    )
                )
            }
        } catch (_: Exception) {}
    }

    private fun saveList(context: Context) {
        try {
            val arr = JSONArray()
            downloads.take(60).forEach { d ->
                arr.put(
                    JSONObject()
                        .put("id", d.id)
                        .put("fileName", d.fileName)
                        .put("url", d.url)
                        .put("mimeType", d.mimeType)
                        .put("uriString", d.uriString)
                        .put("filePath", d.filePath)
                        .put("progress", d.progress)
                        .put("speedText", d.speedText)
                        .put("status", d.status)
                )
            }
            context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_LIST, arr.toString()).apply()
        } catch (_: Exception) {}
    }

    fun startInAppDownload(
        context: Context,
        isBn: Boolean,
        url: String,
        contentDisp: String?,
        mime: String?
    ) {
        ensureLoaded(context)
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            Toast.makeText(context, if (isBn) "ডাউনলোডযোগ্য লিংক নয়" else "Unsupported download URL", Toast.LENGTH_SHORT).show()
            return
        }
        val name = URLUtil.guessFileName(url, contentDisp, mime).ifBlank { "file_${System.currentTimeMillis()}" }
        val resolvedMime = mime?.takeIf { it.isNotBlank() && it != "application/octet-stream" } ?: "*/*"
        val item = DownloadItem(
            id = System.currentTimeMillis(),
            fileName = name,
            url = url,
            mimeType = resolvedMime
        )
        downloads.add(0, item)
        saveList(context)
        Toast.makeText(
            context,
            if (isBn) "ইন-অ্যাপ ডাউনলোড শুরু: $name" else "Downloading: $name",
            Toast.LENGTH_SHORT
        ).show()
        runDownloadThread(context.applicationContext, item)
    }

    private fun runDownloadThread(appCtx: Context, item: DownloadItem) {
        Thread {
            var output: OutputStream? = null
            var mediaUri: Uri? = if (item.uriString.isNotEmpty()) Uri.parse(item.uriString) else null
            try {
                var targetUrl = item.url
                var conn: HttpURLConnection? = null
                var redirects = 0
                val cookies = try { CookieManager.getInstance().getCookie(targetUrl).orEmpty() } catch (_: Exception) { "" }
                while (redirects < 5) {
                    val c = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                        setRequestProperty("User-Agent", SmartProFeatures.WINDOWS_11_UA)
                        if (cookies.isNotEmpty()) setRequestProperty("Cookie", cookies)
                        instanceFollowRedirects = false
                        connectTimeout = 15000
                        readTimeout = 20000
                    }
                    val code = c.responseCode
                    if (code in 300..399) {
                        val loc = c.getHeaderField("Location")
                        c.disconnect()
                        if (loc.isNullOrBlank()) break
                        targetUrl = URL(URL(targetUrl), loc).toString()
                        redirects++
                    } else {
                        conn = c
                        break
                    }
                }
                if (conn == null) throw IllegalStateException("Too many redirects")

                val totalLen = conn.contentLengthLong
                val input = conn.inputStream

                val mutableItemIndex = downloads.indexOfFirst { it.id == item.id }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val resolver = appCtx.contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, item.fileName)
                        put(MediaStore.Downloads.MIME_TYPE, item.mimeType)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SmartWeb")
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    mediaUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    if (mediaUri == null) throw IllegalStateException("MediaStore insert failed")
                    output = resolver.openOutputStream(mediaUri)
                    if (mutableItemIndex >= 0) {
                        downloads[mutableItemIndex] = downloads[mutableItemIndex].copy(uriString = mediaUri.toString())
                    }
                } else {
                    val dir = appCtx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: appCtx.filesDir
                    if (!dir.exists()) dir.mkdirs()
                    val outFile = File(dir, item.fileName)
                    output = FileOutputStream(outFile, false)
                    if (mutableItemIndex >= 0) {
                        downloads[mutableItemIndex] = downloads[mutableItemIndex].copy(filePath = outFile.absolutePath)
                    }
                }

                val buf = ByteArray(8192)
                var downloaded = 0L
                var lastTime = System.currentTimeMillis()
                var bytesSinceLast = 0L

                while (true) {
                    if (item.isCancelled) {
                        item.status = "Cancelled"
                        break
                    }
                    if (item.isPaused) {
                        item.status = "Paused"
                        break
                    }
                    val read = input.read(buf)
                    if (read == -1) {
                        item.progress = 100
                        item.status = "Completed"
                        item.speedText = "Done"
                        break
                    }
                    output?.write(buf, 0, read)
                    downloaded += read
                    bytesSinceLast += read

                    val now = System.currentTimeMillis()
                    if (now - lastTime >= 500) {
                        val kbps = (bytesSinceLast / 1024.0) / ((now - lastTime) / 1000.0).coerceAtLeast(0.1)
                        item.speedText = String.format("%.1f KB/s", kbps)
                        if (totalLen > 0) item.progress = ((downloaded * 100) / totalLen).toInt().coerceIn(0, 100)
                        lastTime = now
                        bytesSinceLast = 0L
                    }
                }
                output?.flush()
                output?.close()
                input.close()
                conn.disconnect()

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaUri != null) {
                    if (item.status == "Completed") {
                        val doneValues = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                        appCtx.contentResolver.update(mediaUri, doneValues, null, null)
                    } else if (item.isCancelled) {
                        appCtx.contentResolver.delete(mediaUri, null, null)
                    }
                }
            } catch (_: Exception) {
                try { output?.close() } catch (_: Exception) {}
                if (!item.isPaused && !item.isCancelled) {
                    item.status = "Failed"
                    item.speedText = "Error"
                }
            } finally {
                saveList(appCtx)
            }
        }.start()
    }

    private fun openDownloadedFile(context: Context, item: DownloadItem, isBn: Boolean) {
        try {
            val uri: Uri? = when {
                item.uriString.isNotEmpty() -> Uri.parse(item.uriString)
                item.filePath.isNotEmpty() -> {
                    val f = File(item.filePath)
                    if (f.exists()) FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                    else null
                }
                else -> null
            }
            if (uri == null) {
                Toast.makeText(context, if (isBn) "ফাইল পাওয়া যায়নি" else "File not found", Toast.LENGTH_SHORT).show()
                return
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, item.mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                if (isBn) "Downloads/SmartWeb ফোল্ডারে সেভ আছে" else "Saved in Downloads/SmartWeb",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun showDownloadManagerSheet(activity: MainActivity, isBn: Boolean) {
        ensureLoaded(activity)
        val pal = SmartProFeatures.palette(activity)
        val d = activity.resources.displayMetrics.density
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = SmartProFeatures.makeCard(pal.surface, 22 * d, pal.border, (1.2f * d).toInt())
            setPadding((16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt())
        }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        header.addView(TextView(activity).apply {
            text = if (isBn) "ডাউনলোড ম্যানেজার" else "Download Manager"
            setTextColor(pal.accent)
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(activity).apply {
            text = if (isBn) "সব মুছুন" else "Clear"
            setTextColor(Color.parseColor("#F87171"))
            textSize = 12.5f
            setPadding((10 * d).toInt(), (5 * d).toInt(), (10 * d).toInt(), (5 * d).toInt())
            background = SmartProFeatures.makeCard(Color.parseColor("#18F87171"), 99 * d, Color.parseColor("#44F87171"), (1 * d).toInt())
            setOnClickListener {
                downloads.clear()
                saveList(activity)
                dialog.dismiss()
            }
        })
        header.addView(TextView(activity).apply {
            text = "✕"
            setTextColor(pal.textPrimary)
            textSize = 13f
            setPadding((10 * d).toInt(), (5 * d).toInt(), (10 * d).toInt(), (5 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = (6 * d).toInt()
            }
            background = SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(header)

        val listContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (4 * d).toInt(), 0, (4 * d).toInt())
        }
        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (360 * d).toInt())
            addView(listContainer)
        }
        root.addView(scroll)

        var isOpen = true
        dialog.setOnDismissListener { isOpen = false }

        fun refreshList() {
            if (!isOpen) return
            listContainer.removeAllViews()
            if (downloads.isEmpty()) {
                listContainer.addView(TextView(activity).apply {
                    text = if (isBn) "কোনো ডাউনলোড নেই" else "No downloads yet"
                    setTextColor(pal.textSecondary)
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setPadding(0, (40 * d).toInt(), 0, (40 * d).toInt())
                })
                return
            }
            downloads.toList().forEach { item ->
                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = SmartProFeatures.makeCard(Color.parseColor("#0DFFFFFF"), 14 * d, pal.border, (1 * d).toInt())
                    setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (8 * d).toInt() }
                }
                card.addView(TextView(activity).apply {
                    text = item.fileName
                    setTextColor(pal.textPrimary)
                    textSize = 13.5f
                    maxLines = 1
                })
                card.addView(TextView(activity).apply {
                    text = "${item.status} • ${item.progress}% • ${item.speedText}"
                    setTextColor(pal.accent)
                    textSize = 11.5f
                    setPadding(0, (3 * d).toInt(), 0, (6 * d).toInt())
                })
                val pb = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = item.progress
                }
                card.addView(pb)

                val actions = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, (8 * d).toInt(), 0, 0)
                }
                if (item.status == "Completed") {
                    actions.addView(TextView(activity).apply {
                        text = if (isBn) "খুলুন" else "Open File"
                        setTextColor(pal.accentText)
                        textSize = 12f
                        setPadding((12 * d).toInt(), (5 * d).toInt(), (12 * d).toInt(), (5 * d).toInt())
                        background = SmartProFeatures.makeAccentPill(activity, 99 * d)
                        setOnClickListener { openDownloadedFile(activity, item, isBn) }
                    })
                } else if (item.status == "Downloading" || item.status == "Paused") {
                    actions.addView(TextView(activity).apply {
                        text = if (item.isPaused) "Resume" else "Pause"
                        setTextColor(pal.accent)
                        textSize = 12f
                        setPadding((12 * d).toInt(), (5 * d).toInt(), (12 * d).toInt(), (5 * d).toInt())
                        background = SmartProFeatures.makeCard(pal.card, 99 * d, pal.border, (1 * d).toInt())
                        setOnClickListener {
                            if (item.isPaused) {
                                item.isPaused = false
                                item.status = "Downloading"
                                runDownloadThread(activity.applicationContext, item)
                            } else {
                                item.isPaused = true
                                item.status = "Paused"
                            }
                            saveList(activity)
                        }
                    })
                    actions.addView(TextView(activity).apply {
                        text = "Cancel"
                        setTextColor(Color.parseColor("#F87171"))
                        textSize = 12f
                        setPadding((12 * d).toInt(), (5 * d).toInt(), (12 * d).toInt(), (5 * d).toInt())
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            marginStart = (8 * d).toInt()
                        }
                        background = SmartProFeatures.makeCard(Color.parseColor("#18F87171"), 99 * d, Color.parseColor("#44F87171"), (1 * d).toInt())
                        setOnClickListener {
                            item.isCancelled = true
                            item.status = "Cancelled"
                            saveList(activity)
                        }
                    })
                }
                actions.addView(TextView(activity).apply {
                    text = "×"
                    setTextColor(pal.textSecondary)
                    textSize = 14f
                    setPadding((10 * d).toInt(), (3 * d).toInt(), (10 * d).toInt(), (3 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginStart = (8 * d).toInt()
                    }
                    setOnClickListener {
                        item.isCancelled = true
                        downloads.removeAll { it.id == item.id }
                        saveList(activity)
                    }
                })
                card.addView(actions)
                listContainer.addView(card)
            }
            if (downloads.any { it.status == "Downloading" }) {
                mainHandler.postDelayed({ refreshList() }, 700)
            }
        }

        refreshList()
        dialog.setContentView(root)
        dialog.window?.setLayout((activity.resources.displayMetrics.widthPixels * 0.92f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }
}
