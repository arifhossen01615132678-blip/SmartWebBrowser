package com.smart.webbrowser

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.URLUtil
import android.widget.*
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object SmartDownloadManager {

    data class DownloadItem(
        val id: Long,
        val fileName: String,
        val url: String,
        val file: File,
        var progress: Int = 0,
        var speedText: String = "0 KB/s",
        var status: String = "Downloading", // Downloading, Paused, Completed, Failed
        var isPaused: Boolean = false,
        var isCancelled: Boolean = false
    )

    val downloads = mutableListOf<DownloadItem>()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun startInAppDownload(context: Context, isBn: Boolean, url: String, contentDisp: String?, mime: String?) {
        val name = URLUtil.guessFileName(url, contentDisp, mime)
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!dir.exists()) dir.mkdirs()
        val outFile = File(dir, name)

        val item = DownloadItem(System.currentTimeMillis(), name, url, outFile)
        downloads.add(0, item)
        Toast.makeText(context, if (isBn) "ইন-অ্যাপ ডাউনলোড শুরু: $name" else "Downloading: $name", Toast.LENGTH_SHORT).show()
        runDownloadThread(item)
    }

    private fun runDownloadThread(item: DownloadItem) {
        Thread {
            try {
                val existingBytes = if (item.file.exists()) item.file.length() else 0L
                val conn = (URL(item.url).openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", SmartProFeatures.WINDOWS_11_UA)
                    if (existingBytes > 0) setRequestProperty("Range", "bytes=$existingBytes-")
                    connectTimeout = 15000
                    readTimeout = 15000
                }
                val code = conn.responseCode
                val isAppend = (code == 206 && existingBytes > 0)
                val totalLen = conn.contentLengthLong + if (isAppend) existingBytes else 0L

                val input = conn.inputStream
                val output = FileOutputStream(item.file, isAppend)
                val buf = ByteArray(8192)
                var downloaded = if (isAppend) existingBytes else 0L
                var lastTime = System.currentTimeMillis()
                var bytesSinceLast = 0L

                while (true) {
                    if (item.isCancelled) { item.status = "Cancelled"; break }
                    if (item.isPaused) { item.status = "Paused"; break }
                    val read = input.read(buf)
                    if (read == -1) {
                        item.progress = 100
                        item.status = "Completed"
                        item.speedText = "Done"
                        break
                    }
                    output.write(buf, 0, read)
                    downloaded += read
                    bytesSinceLast += read

                    val now = System.currentTimeMillis()
                    if (now - lastTime >= 700) {
                        val kbps = (bytesSinceLast / 1024.0) / ((now - lastTime) / 1000.0)
                        item.speedText = String.format("%.1f KB/s", kbps)
                        if (totalLen > 0) item.progress = ((downloaded * 100) / totalLen).toInt().coerceIn(0, 100)
                        lastTime = now
                        bytesSinceLast = 0L
                    }
                }
                output.flush(); output.close(); input.close()
            } catch (_: Exception) {
                if (!item.isPaused && !item.isCancelled) item.status = "Failed"
            }
        }.start()
    }
    fun showDownloadManagerSheet(activity: MainActivity, isBn: Boolean) {
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#14161B"))
            setPadding(28, 26, 28, 28)
        }

        val header = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(activity).apply {
            text = if (isBn) "স্মার্ট ডাউনলোড ম্যানেজার (IDM)" else "Smart Download Manager"
            setTextColor(Color.WHITE); textSize = 16.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(activity).apply {
            text = if (isBn) "সব মুছুন" else "Clear All"
            setTextColor(Color.parseColor("#F87171")); textSize = 13f; setPadding(12, 6, 6, 6)
            setOnClickListener { downloads.clear(); dialog.dismiss() }
        })
        root.addView(header)

        val listContainer = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 16, 0, 8) }
        val scroll = ScrollView(activity).apply { addView(listContainer) }
        root.addView(scroll)

        var isOpen = true
        dialog.setOnDismissListener { isOpen = false }

        fun refreshList() {
            if (!isOpen) return
            listContainer.removeAllViews()
            if (downloads.isEmpty()) {
                listContainer.addView(TextView(activity).apply {
                    text = if (isBn) "কোনো ডাউনলোড তালিকা নেই" else "No downloads yet"
                    setTextColor(Color.parseColor("#94A3B8")); textSize = 14f; setPadding(0, 30, 0, 30)
                })
                return
            }
            downloads.forEach { item ->
                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = SmartProFeatures.makeMinimalCard("#1D2028", 12f)
                    setPadding(22, 18, 22, 18)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                }
                card.addView(TextView(activity).apply {
                    text = item.fileName; setTextColor(Color.WHITE); textSize = 13.5f; maxLines = 1
                })
                card.addView(TextView(activity).apply {
                    text = "${item.status} • ${item.progress}% • ${item.speedText}"
                    setTextColor(Color.parseColor("#60A5FA")); textSize = 12f; setPadding(0, 6, 0, 8)
                })
                val pb = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100; progress = item.progress
                }
                card.addView(pb)

                val actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 10, 0, 0) }
                if (item.status == "Completed") {
                    actions.addView(TextView(activity).apply {
                        text = if (isBn) "▶ ফাইল খুলুন" else "▶ Open File"
                        setTextColor(Color.parseColor("#34D399")); textSize = 13f
                        setOnClickListener {
                            try {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.fromFile(item.file), "*/*")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                activity.startActivity(intent)
                            } catch (_: Exception) {
                                Toast.makeText(activity, "Saved in Downloads folder", Toast.LENGTH_SHORT).show()
                            }
                        }
                    })
                } else {
                    actions.addView(TextView(activity).apply {
                        text = if (item.isPaused) (if (isBn) "▶ Resume" else "▶ Resume") else (if (isBn) "❚❚ Pause" else "❚❚ Pause")
                        setTextColor(Color.parseColor("#FBBF24")); textSize = 13f; setPadding(0, 0, 24, 0)
                        setOnClickListener {
                            if (item.isPaused) { item.isPaused = false; item.status = "Downloading"; runDownloadThread(item) }
                            else { item.isPaused = true; item.status = "Paused" }
                        }
                    })
                }
                card.addView(actions)
                listContainer.addView(card)
            }
            mainHandler.postDelayed({ refreshList() }, 800)
        }

        refreshList()
        dialog.setContentView(root)
        dialog.show()
    }
}
