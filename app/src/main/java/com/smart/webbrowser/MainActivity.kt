package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var bgWallpaper: ImageView
    private lateinit var tabModeBrowser: TextView
    private lateinit var tabModeWebApp: TextView
    private lateinit var tabModeVault: TextView
    private lateinit var btnTabs: TextView
    private lateinit var btnMenu: TextView
    private lateinit var browserUrlBarContainer: LinearLayout
    private lateinit var etBrowserUrl: EditText
    private lateinit var pageProgressBar: ProgressBar
    private lateinit var browserWebContainer: FrameLayout
    private lateinit var browserHomeView: LinearLayout
    private lateinit var bookmarksContainer: LinearLayout
    private lateinit var webAppSection: LinearLayout
    private lateinit var webAppTabStrip: LinearLayout
    private lateinit var webAppWebContainer: FrameLayout
    private lateinit var webAppCreatorView: ScrollView
    private lateinit var etWebAppName: EditText
    private lateinit var etWebAppUrl: EditText
    private lateinit var savedWebAppsList: LinearLayout
    private lateinit var vaultSection: LinearLayout
    private lateinit var etVaultNote: EditText
    private lateinit var vaultItemsContainer: LinearLayout

    private val prefs by lazy { getSharedPreferences("smartweb_prefs", Context.MODE_PRIVATE) }
    private var currentMode = 0
    private var isDesktopMode = false
    private var isAdBlockEnabled = true

    private val browserTabs = mutableListOf<WebView>()
    private var activeBrowserTabIndex = -1

    data class WebAppTab(val name: String, val url: String, val webView: WebView)
    private val activeWebAppTabs = mutableListOf<WebAppTab>()
    private var currentWebAppTabIndex = -1

    private val adHosts = setOf("doubleclick.net", "googlesyndication.com", "googleadservices.com", "adnxs.com", "taboola.com", "outbrain.com")

    private val pickWallpaperLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) saveImageToInternal(uri, "custom_wallpaper.jpg")?.let { loadWallpaper() }
    }

    private val pickVaultPhotoLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) addPhotoToVault(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        bindViews()
        loadWallpaper()
        setupModeSwitcher()
        setupBrowserControls()
        setupWebAppCreator()
        setupVault()
        setupBackNavigation()
        createNewBrowserTab(null)
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }
    private fun bindViews() {
        bgWallpaper = findViewById(R.id.bgWallpaper)
        tabModeBrowser = findViewById(R.id.tabModeBrowser)
        tabModeWebApp = findViewById(R.id.tabModeWebApp)
        tabModeVault = findViewById(R.id.tabModeVault)
        btnTabs = findViewById(R.id.btnTabs)
        btnMenu = findViewById(R.id.btnMenu)
        browserUrlBarContainer = findViewById(R.id.browserUrlBarContainer)
        etBrowserUrl = findViewById(R.id.etBrowserUrl)
        pageProgressBar = findViewById(R.id.pageProgressBar)
        browserWebContainer = findViewById(R.id.browserWebContainer)
        browserHomeView = findViewById(R.id.browserHomeView)
        bookmarksContainer = findViewById(R.id.bookmarksContainer)
        webAppSection = findViewById(R.id.webAppSection)
        webAppTabStrip = findViewById(R.id.webAppTabStrip)
        webAppWebContainer = findViewById(R.id.webAppWebContainer)
        webAppCreatorView = findViewById(R.id.webAppCreatorView)
        etWebAppName = findViewById(R.id.etWebAppName)
        etWebAppUrl = findViewById(R.id.etWebAppUrl)
        savedWebAppsList = findViewById(R.id.savedWebAppsList)
        vaultSection = findViewById(R.id.vaultSection)
        etVaultNote = findViewById(R.id.etVaultNote)
        vaultItemsContainer = findViewById(R.id.vaultItemsContainer)
    }

    private fun loadWallpaper() {
        val file = File(filesDir, "custom_wallpaper.jpg")
        if (file.exists()) bgWallpaper.setImageBitmap(BitmapFactory.decodeFile(file.absolutePath))
    }

    private fun saveImageToInternal(uri: Uri, fileName: String): File? {
        return try {
            val destFile = File(filesDir, fileName)
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output -> input.copyTo(output) }
            }
            destFile
        } catch (e: Exception) { null }
    }

    private fun setupModeSwitcher() {
        tabModeBrowser.setOnClickListener { switchMode(0) }
        tabModeWebApp.setOnClickListener { switchMode(1) }
        tabModeVault.setOnClickListener { switchMode(2) }
    }

    private fun switchMode(mode: Int) {
        currentMode = mode
        val activeBg = ContextCompat.getDrawable(this, R.drawable.bg_glass_pill)?.mutate()
        activeBg?.setTint(Color.parseColor("#3B82F6"))

        tabModeBrowser.background = if (mode == 0) activeBg else null
        tabModeBrowser.setTextColor(if (mode == 0) Color.WHITE else Color.parseColor("#CBD5E1"))
        tabModeWebApp.background = if (mode == 1) activeBg else null
        tabModeWebApp.setTextColor(if (mode == 1) Color.WHITE else Color.parseColor("#CBD5E1"))
        tabModeVault.background = if (mode == 2) activeBg else null
        tabModeVault.setTextColor(if (mode == 2) Color.WHITE else Color.parseColor("#CBD5E1"))

        browserUrlBarContainer.visibility = if (mode == 0) View.VISIBLE else View.GONE
        val currentWeb = browserTabs.getOrNull(activeBrowserTabIndex)
        val hasUrl = !currentWeb?.url.isNullOrEmpty() && currentWeb?.url != "about:blank"
        browserWebContainer.visibility = if (mode == 0 && hasUrl) View.VISIBLE else View.GONE
        browserHomeView.visibility = if (mode == 0 && !hasUrl) View.VISIBLE else View.GONE
        btnTabs.visibility = if (mode == 0) View.VISIBLE else View.GONE

        webAppSection.visibility = if (mode == 1) View.VISIBLE else View.GONE
        vaultSection.visibility = if (mode == 2) View.VISIBLE else View.GONE
        if (mode == 2) renderVaultItems()
    }

    private fun setupBrowserControls() {
        findViewById<TextView>(R.id.btnHome).setOnClickListener {
            browserTabs.getOrNull(activeBrowserTabIndex)?.loadUrl("about:blank")
            etBrowserUrl.setText("")
            browserWebContainer.visibility = View.GONE
            browserHomeView.visibility = View.VISIBLE
            renderBookmarks()
        }
        findViewById<TextView>(R.id.btnReload).setOnClickListener {
            browserTabs.getOrNull(activeBrowserTabIndex)?.reload()
        }
        etBrowserUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                loadInBrowser(etBrowserUrl.text.toString().trim())
                true
            } else false
        }
        btnTabs.setOnClickListener { showBrowserTabsDialog() }
        btnMenu.setOnClickListener { showMainMenuDialog() }
        renderBookmarks()
    }
    private fun loadInBrowser(input: String) {
        if (input.isEmpty()) return
        val url = when {
            input.startsWith("http://") || input.startsWith("https://") -> input
            input.contains(".") && !input.contains(" ") -> "https://$input"
            else -> "https://google.com{Uri.encode(input)}"
        }
        browserHomeView.visibility = View.GONE
        browserWebContainer.visibility = View.VISIBLE
        browserTabs.getOrNull(activeBrowserTabIndex)?.loadUrl(url)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(isWebAppMode: Boolean): WebView {
        return WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                allowFileAccess = true
                allowContentAccess = true
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                if (isDesktopMode) {
                    userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                }
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val reqUrl = request?.url?.toString() ?: return false
                    if (reqUrl.startsWith("http://") || reqUrl.startsWith("https://")) {
                        view?.loadUrl(reqUrl)
                    }
                    return true
                }

                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val host = request?.url?.host ?: return super.shouldInterceptRequest(view, request)
                    if (isAdBlockEnabled && adHosts.any { host.contains(it) }) {
                        return WebResourceResponse("text/plain", "utf-8", "".byteInputStream())
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!isWebAppMode && url != null && url != "about:blank") {
                        etBrowserUrl.setText(url)
                        saveHistory(view?.title ?: url, url)
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    pageProgressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
                    pageProgressBar.progress = newProgress
                }
            }

            setDownloadListener { url, _, _, _, _ ->
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
            }
        }
    }

    private fun createNewBrowserTab(url: String?) {
        val webView = createConfiguredWebView(false)
        browserTabs.add(webView)
        switchBrowserTab(browserTabs.size - 1)
        if (!url.isNullOrEmpty()) loadInBrowser(url)
    }

    private fun switchBrowserTab(index: Int) {
        if (index !in browserTabs.indices) return
        activeBrowserTabIndex = index
        browserWebContainer.removeAllViews()
        val selected = browserTabs[index]
        browserWebContainer.addView(selected)
        btnTabs.text = browserTabs.size.toString()

        val hasUrl = !selected.url.isNullOrEmpty() && selected.url != "about:blank"
        if (currentMode == 0) {
            browserWebContainer.visibility = if (hasUrl) View.VISIBLE else View.GONE
            browserHomeView.visibility = if (!hasUrl) View.VISIBLE else View.GONE
            etBrowserUrl.setText(if (hasUrl) selected.url else "")
        }
    }

    private fun showBrowserTabsDialog() {
        val titles = browserTabs.mapIndexed { idx, wv ->
            "${idx + 1}. ${wv.title?.takeIf { it.isNotBlank() } ?: "New Tab"}"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Browser Tabs (${browserTabs.size})")
            .setItems(titles) { _, which -> switchBrowserTab(which) }
            .setPositiveButton("+ New Tab") { _, _ -> createNewBrowserTab(null) }
            .setNegativeButton("Close Current") { _, _ ->
                if (browserTabs.size > 1) {
                    browserTabs[activeBrowserTabIndex].destroy()
                    browserTabs.removeAt(activeBrowserTabIndex)
                    switchBrowserTab((activeBrowserTabIndex - 1).coerceAtLeast(0))
                }
            }
            .show()
    }

    private fun setupWebAppCreator() {
        findViewById<Button>(R.id.btnLaunchWebApp).setOnClickListener {
            var url = etWebAppUrl.text.toString().trim()
            if (url.isEmpty()) return@setOnClickListener
            if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
            val name = etWebAppName.text.toString().trim().ifEmpty { Uri.parse(url).host ?: "WebApp" }

            saveWebAppItem(name, url)
            etWebAppName.setText("")
            etWebAppUrl.setText("")
            openWebAppInTab(name, url)
        }
        renderSavedWebApps()
        renderWebAppTabStrip()
    }

    private fun openWebAppInTab(name: String, url: String) {
        val existingIndex = activeWebAppTabs.indexOfFirst { it.url == url }
        if (existingIndex != -1) {
            selectWebAppTab(existingIndex)
            return
        }
        val webView = createConfiguredWebView(true)
        webView.loadUrl(url)
        activeWebAppTabs.add(WebAppTab(name, url, webView))
        selectWebAppTab(activeWebAppTabs.size - 1)
    }

    private fun selectWebAppTab(index: Int) {
        currentWebAppTabIndex = index
        renderWebAppTabStrip()
        if (index == -1) {
            webAppCreatorView.visibility = View.VISIBLE
            webAppWebContainer.visibility = View.GONE
            renderSavedWebApps()
        } else if (index in activeWebAppTabs.indices) {
            webAppCreatorView.visibility = View.GONE
            webAppWebContainer.visibility = View.VISIBLE
            webAppWebContainer.removeAllViews()
            webAppWebContainer.addView(activeWebAppTabs[index].webView)
        }
    }

    private fun renderWebAppTabStrip() {
        webAppTabStrip.removeAllViews()
        webAppTabStrip.addView(createTabPill("+ Apps", currentWebAppTabIndex == -1, null) { selectWebAppTab(-1) })

        activeWebAppTabs.forEachIndexed { idx, tab ->
            val pill = createTabPill(tab.name, currentWebAppTabIndex == idx, {
                tab.webView.destroy()
                activeWebAppTabs.removeAt(idx)
                selectWebAppTab((idx - 1).coerceAtLeast(-1))
            }) { selectWebAppTab(idx) }
            webAppTabStrip.addView(pill)
        }
    }
    private fun createTabPill(title: String, isSelected: Boolean, onClose: (() -> Unit)?, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_pill)?.mutate()?.apply {
                if (isSelected) setTint(Color.parseColor("#3B82F6"))
            }
            setPadding(24, 12, 20, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = 12
            }
            setOnClickListener { onClick() }

            addView(TextView(this@MainActivity).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 12f
            })

            if (onClose != null) {
                addView(TextView(this@MainActivity).apply {
                    text = "  ✕"
                    setTextColor(Color.parseColor("#FCA5A5"))
                    textSize = 12f
                    setOnClickListener { onClose() }
                })
            }
        }
    }

    private fun saveWebAppItem(name: String, url: String) {
        val arr = JSONArray(prefs.getString("saved_webapps", "[]"))
        for (i in 0 until arr.length()) {
            if (arr.getJSONObject(i).getString("url") == url) return
        }
        arr.put(JSONObject().put("name", name).put("url", url))
        prefs.edit().putString("saved_webapps", arr.toString()).apply()
    }

    private fun renderSavedWebApps() {
        savedWebAppsList.removeAllViews()
        val arr = JSONArray(prefs.getString("saved_webapps", "[]"))
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.getString("name")
            val url = obj.getString("url")

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_card)
                setPadding(28, 22, 24, 22)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 14
                }
                setOnClickListener { openWebAppInTab(name, url) }
            }

            row.addView(TextView(this).apply {
                text = "📱 $name\n$url"
                setTextColor(Color.WHITE)
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })

            row.addView(TextView(this).apply {
                text = "🗑"
                textSize = 16f
                setPadding(16, 8, 8, 8)
                setOnClickListener {
                    arr.remove(i)
                    prefs.edit().putString("saved_webapps", arr.toString()).apply()
                    renderSavedWebApps()
                }
            })
            savedWebAppsList.addView(row)
        }
    }

    private fun setupVault() {
        findViewById<Button>(R.id.btnSaveNote).setOnClickListener {
            val text = etVaultNote.text.toString().trim()
            if (text.isNotEmpty()) {
                addVaultEntry("text", text, "")
                etVaultNote.setText("")
                renderVaultItems()
            }
        }
        findViewById<Button>(R.id.btnPickVaultImage).setOnClickListener {
            pickVaultPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    private fun addPhotoToVault(uri: Uri) {
        val fileName = "vault_${System.currentTimeMillis()}.jpg"
        val savedFile = saveImageToInternal(uri, fileName) ?: return
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val image = InputImage.fromFilePath(this, Uri.fromFile(savedFile))

        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                val extracted = visionText.text.trim().ifEmpty { "No readable text found in image." }
                addVaultEntry("image", extracted, savedFile.absolutePath)
                if (currentMode == 2) renderVaultItems()
                Toast.makeText(this, "Saved to Vault with OCR text!", Toast.LENGTH_SHORT).show()
            }
            .addOnFailureListener {
                addVaultEntry("image", "Image saved", savedFile.absolutePath)
                if (currentMode == 2) renderVaultItems()
            }
    }

    private fun addVaultEntry(type: String, content: String, imagePath: String) {
        val arr = JSONArray(prefs.getString("vault_items", "[]"))
        val newArr = JSONArray()
        newArr.put(JSONObject().put("type", type).put("content", content).put("path", imagePath))
        for (i in 0 until arr.length()) newArr.put(arr.getJSONObject(i))
        prefs.edit().putString("vault_items", newArr.toString()).apply()
    }
    private fun renderVaultItems() {
        vaultItemsContainer.removeAllViews()
        val arr = JSONArray(prefs.getString("vault_items", "[]"))
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val type = obj.getString("type")
            val content = obj.getString("content")
            val path = obj.optString("path", "")

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_card)
                setPadding(24, 20, 24, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 16
                }
            }

            if (type == "image" && path.isNotEmpty() && File(path).exists()) {
                card.addView(ImageView(this).apply {
                    setImageBitmap(BitmapFactory.decodeFile(path))
                    adjustViewBounds = true
                    maxHeight = 420
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = 14
                    }
                })
            }

            card.addView(TextView(this).apply {
                text = content
                setTextColor(Color.WHITE)
                textSize = 13f
                setTextIsSelectable(true)
            })

            val actionsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, 14, 0, 0)
            }

            actionsRow.addView(TextView(this).apply {
                text = "📋 Copy Text"
                setTextColor(Color.parseColor("#60A5FA"))
                textSize = 12f
                setPadding(16, 8, 24, 8)
                setOnClickListener {
                    val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("VaultText", content))
                    Toast.makeText(this@MainActivity, "Copied!", Toast.LENGTH_SHORT).show()
                }
            })

            actionsRow.addView(TextView(this).apply {
                text = "🗑 Delete"
                setTextColor(Color.parseColor("#F87171"))
                textSize = 12f
                setPadding(16, 8, 8, 8)
                setOnClickListener {
                    if (path.isNotEmpty()) File(path).delete()
                    arr.remove(i)
                    prefs.edit().putString("vault_items", arr.toString()).apply()
                    renderVaultItems()
                }
            })

            card.addView(actionsRow)
            vaultItemsContainer.addView(card)
        }
    }

    private fun showMainMenuDialog() {
        val options = arrayOf(
            "🖼 Set Custom Wallpaper (Gallery)",
            "⭐ Bookmark Current Page",
            "💻 Desktop Mode: ${if (isDesktopMode) "ON" else "OFF"}",
            "🛡 Ad-Blocker: ${if (isAdBlockEnabled) "ON" else "OFF"}",
            "📜 Browser History",
            "🌐 Set as Default Browser"
        )
        AlertDialog.Builder(this)
            .setTitle("SmartWeb Menu")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> pickWallpaperLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    1 -> bookmarkCurrentPage()
                    2 -> {
                        isDesktopMode = !isDesktopMode
                        browserTabs.forEach {
                            it.settings.userAgentString = if (isDesktopMode)
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                            else null
                            it.reload()
                        }
                    }
                    3 -> {
                        isAdBlockEnabled = !isAdBlockEnabled
                        browserTabs.getOrNull(activeBrowserTabIndex)?.reload()
                    }
                    4 -> showHistoryDialog()
                    5 -> startActivity(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                }
            }
            .show()
    }

    private fun bookmarkCurrentPage() {
        val wv = browserTabs.getOrNull(activeBrowserTabIndex) ?: return
        val url = wv.url ?: return
        if (url == "about:blank") return
        val title = wv.title ?: url
        val arr = JSONArray(prefs.getString("bookmarks", "[]"))
        arr.put(JSONObject().put("title", title).put("url", url))
        prefs.edit().putString("bookmarks", arr.toString()).apply()
        renderBookmarks()
        Toast.makeText(this, "Bookmarked!", Toast.LENGTH_SHORT).show()
    }

    private fun renderBookmarks() {
        bookmarksContainer.removeAllViews()
        val raw = prefs.getString("bookmarks", null)
        val arr = if (raw == null) {
            JSONArray().apply {
                put(JSONObject().put("title", "Google").put("url", "google.com"))
                put(JSONObject().put("title", "YouTube").put("url", "youtube.com"))
            }
        } else JSONArray(raw)

        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val title = obj.getString("title")
            val url = obj.getString("url")
            bookmarksContainer.addView(TextView(this).apply {
                text = "🔖  $title"
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(8, 16, 8, 16)
                setOnClickListener { loadInBrowser(url) }
            })
        }
    }

    private fun saveHistory(title: String, url: String) {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val newArr = JSONArray()
        newArr.put(JSONObject().put("title", title).put("url", url))
        for (i in 0 until arr.length().coerceAtMost(30)) newArr.put(arr.getJSONObject(i))
        prefs.edit().putString("history", newArr.toString()).apply()
    }

    private fun showHistoryDialog() {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val items = Array(arr.length()) { i -> arr.getJSONObject(i).getString("title") }
        AlertDialog.Builder(this)
            .setTitle("Recent History")
            .setItems(items) { _, which ->
                switchMode(0)
                loadInBrowser(arr.getJSONObject(which).getString("url"))
            }
            .show()
    }

    @Suppress("DEPRECATION")
    private fun handleIncomingIntent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_VIEW -> {
                intent.dataString?.let { url ->
                    switchMode(0)
                    createNewBrowserTab(url)
                }
            }
            Intent.ACTION_SEND -> {
                if (intent.type?.startsWith("image/") == true) {
                    val imageUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                    if (imageUri != null) {
                        addPhotoToVault(imageUri)
                        switchMode(2)
                    }
                } else if (intent.type == "text/plain") {
                    intent.getStringExtra(Intent.EXTRA_TEXT)?.let { sharedText ->
                        addVaultEntry("text", sharedText, "")
                        switchMode(2)
                        Toast.makeText(this, "Text saved to Vault!", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentMode == 0) {
                    val wv = browserTabs.getOrNull(activeBrowserTabIndex)
                    if (wv != null && wv.canGoBack()) {
                        wv.goBack()
                        return
                    }
                } else if (currentMode == 1 && currentWebAppTabIndex in activeWebAppTabs.indices) {
                    val wv = activeWebAppTabs[currentWebAppTabIndex].webView
                    if (wv.canGoBack()) {
                        wv.goBack()
                        return
                    } else {
                        selectWebAppTab(-1)
                        return
                    }
                }
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
            }
        })
    }
}
