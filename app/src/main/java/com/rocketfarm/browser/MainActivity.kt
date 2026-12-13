package com.rocketfarm.browser

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.Patterns
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebResourceError
import android.webkit.WebResourceResponse
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import org.json.JSONArray
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

class MainActivity : Activity() {
    private val bg = Color.rgb(7, 18, 39)
    private val panel = Color.rgb(17, 34, 63)
    private val accent = Color.rgb(102, 190, 220)
    private lateinit var root: LinearLayout
    private lateinit var address: EditText
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private var incognito = false
    private var desktopMode = false
    private var readerMode = false
    private var immersiveMode = false
    private val tabs = mutableListOf<WebView>()
    private var currentTab = 0
    private var fileChooserCallback: android.webkit.ValueCallback<Array<Uri>>? = null
    private val wallpaperRequestCode = 4107
    private val bookmarks = mutableListOf<String>()
    private val history = mutableListOf<String>()
    private val prefs by lazy { getSharedPreferences("rocketfarm", MODE_PRIVATE) }
    private val assetLoader by lazy {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
    }
    private val homeUrl = "https://appassets.androidplatform.net/assets/home.html"

    private val engines = linkedMapOf(
        "Google" to "https://www.google.com/search?q=",
        "Bing" to "https://www.bing.com/search?q=",
        "DuckDuckGo" to "https://duckduckgo.com/?q=",
        "Яндекс" to "https://yandex.com/search/?text=",
        "Brave Search" to "https://search.brave.com/search?q="
    )

    private val web: WebView
        get() = tabs[currentTab]

    // Invoke Android View setters reflectively to avoid Kotlin synthetic-property
    // resolution differences between Kotlin/Android Gradle plugin versions.
    private fun setProgressBarVisibility(value: Int) {
        progress.javaClass.getMethod("setVisibility", Int::class.javaPrimitiveType).invoke(progress, value)
    }

    private fun setProgressBarValue(value: Int) {
        progress.javaClass.getMethod("setProgress", Int::class.javaPrimitiveType).invoke(progress, value)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bookmarks.addAll(readStringList("bookmarks"))
        history.addAll(readStringList("history"))
        desktopMode = prefs.getBoolean("desktopDefault", false)
        buildUi()
        addTab(homeUrl)
    }

    private fun buildUi() {
        window.statusBarColor = Color.rgb(5, 14, 31)
        window.navigationBarColor = Color.rgb(5, 14, 31)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(8, 24, 49), Color.rgb(7, 15, 34)))
            setPadding(10, 8, 10, 6)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = TextView(this).apply {
            text = "❄  ROCKETFARM"
            setTextColor(Color.rgb(235, 248, 255))
            textSize = 18f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            letterSpacing = 0.08f
            setPadding(8, 4, 4, 8)
        }
        header.addView(brand, LinearLayout.LayoutParams(0, 42, 1f))
        header.addView(makeButton("⚙") { showSettings() }, LinearLayout.LayoutParams(48, 42))
        root.addView(header)

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.rgb(17, 37, 69))
                cornerRadius = 18f
                setStroke(1, Color.rgb(61, 111, 151))
            }
            setPadding(9, 4, 7, 4)
            elevation = 3f
        }
        address = EditText(this).apply {
            hint = "Поиск или адрес сайта"
            setHintTextColor(Color.LTGRAY)
            setTextColor(Color.WHITE)
            textSize = 15f
            maxLines = 1
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(false)
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(10, 0, 8, 0)
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_DONE) {
                    navigate(text.toString()); true
                } else false
            }
        }
        bar.addView(address, LinearLayout.LayoutParams(0, 48, 1f))
        bar.addView(makeButton("GO") { navigate(address.text.toString()) })
        root.addView(bar)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, 3))

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val controls = listOf<Pair<String, () -> Unit>>(
            "‹" to { if (web.canGoBack()) web.goBack() },
            "›" to { if (web.canGoForward()) web.goForward() },
            "↻" to { web.reload() },
            "+" to { addTab(homeUrl) },
            "★" to { addBookmark() },
            "↓" to { showDownloads() },
            "▦" to { showTabs() },
            "⋮" to { showMenu() }
        )
        controls.forEach { (label, action) ->
            actions.addView(makeButton(label, action), LinearLayout.LayoutParams(0, 44, 1f))
        }
        root.addView(actions)

        status = TextView(this).apply {
            text = "❄  Готов к работе"
            setTextColor(Color.rgb(190, 220, 240))
            textSize = 11f
            setPadding(8, 7, 8, 7)
            background = GradientDrawable().apply {
                setColor(Color.rgb(13, 29, 54))
                cornerRadius = 12f
                setStroke(1, Color.rgb(39, 74, 111))
            }
        }
        root.addView(status)
        setContentView(root)
    }

    private fun makeButton(label: String, action: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = if (label.length > 2) 11f else 17f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        setTextColor(Color.rgb(235, 248, 255))
        background = GradientDrawable().apply {
            setColor(Color.rgb(20, 43, 76))
            cornerRadius = 14f
            setStroke(1, Color.rgb(54, 91, 132))
        }
        setPadding(9, 0, 9, 0)
        minimumHeight = 42
        elevation = 2f
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun createWebView(): WebView = WebView(this).apply {
        setBackgroundColor(Color.WHITE)
        settings.javaScriptEnabled = prefs.getBoolean("javascript", true)
        settings.domStorageEnabled = prefs.getBoolean("domStorage", true)
        settings.loadsImagesAutomatically = prefs.getBoolean("images", true)
        settings.blockNetworkImage = !prefs.getBoolean("images", true)
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.mediaPlaybackRequiresUserGesture = prefs.getBoolean("mediaGesture", true)
        settings.setSupportMultipleWindows(false)
        CookieManager.getInstance().setAcceptCookie(prefs.getBoolean("cookies", true))
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, prefs.getBoolean("thirdPartyCookies", false))
        settings.setSupportZoom(prefs.getBoolean("zoom", true))
        settings.builtInZoomControls = prefs.getBoolean("zoom", true)
        settings.displayZoomControls = prefs.getBoolean("zoomButtons", false)
        settings.textZoom = prefs.getInt("textZoom", 100).coerceIn(80, 150)
        settings.cacheMode = when {
            incognito -> WebSettings.LOAD_NO_CACHE
            prefs.getBoolean("turbo", false) -> WebSettings.LOAD_CACHE_ELSE_NETWORK
            else -> WebSettings.LOAD_DEFAULT
        }
        settings.saveFormData = !incognito && prefs.getBoolean("saveForms", true)
        settings.javaScriptCanOpenWindowsAutomatically = prefs.getBoolean("popups", false)
        settings.useWideViewPort = prefs.getBoolean("wideViewport", true)
        settings.loadWithOverviewMode = prefs.getBoolean("overview", true)
        if (prefs.getBoolean("darkWeb", false) && WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            WebSettingsCompat.setForceDark(settings, WebSettingsCompat.FORCE_DARK_ON)
        }
        settings.databaseEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(settings, true)
        }
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val actualRequest = request ?: return null
                return assetLoader.shouldInterceptRequest(actualRequest.url)
                    ?: super.shouldInterceptRequest(view, actualRequest)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return when {
                    url.startsWith("rocketfarm://") -> {
                        when (Uri.parse(url).host) {
                            "bookmarks" -> showBookmarks()
                            "history" -> showHistory()
                            "downloads" -> openDownloads()
                            "settings" -> showSettings()
                        }
                        true
                    }
                    url.startsWith("https://") || url.startsWith("http://") -> false
                    url.startsWith("mailto:") || url.startsWith("tel:") -> {
                        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {
                            Toast.makeText(this@MainActivity, "Нет приложения для этой ссылки", Toast.LENGTH_SHORT).show()
                        }
                        true
                    }
                    else -> true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                if (view === web) {
                    address.setText(url ?: "")
                    status.text = if (incognito) "Приватный режим · загрузка…" else "Загрузка…"
                    setProgressBarVisibility(View.VISIBLE)
                    setProgressBarValue(0)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (view === web) {
                    address.setText(url ?: "")
                    status.text = if (incognito) "Приватный режим · история не сохраняется" else (view.title?.takeIf { it.isNotBlank() }?.take(34) ?: "Страница загружена")
                    setProgressBarVisibility(View.GONE)
                    if (!incognito && url != null && url.startsWith("http")) addHistory(url)
                    if (url?.startsWith(homeUrl) == true) {
                        val action = searchBase().substringBefore("?")
                        val parameter = if ((prefs.getString("searchEngine", "Google") ?: "Google") == "Яндекс") "text" else "q"
                        val script = "(function(){var f=document.querySelector('form');var i=f&&f.querySelector('input');var saved=null;try{saved=localStorage.getItem('rf_engine')}catch(e){}if(f&&i){f.action=saved||'${action}';i.name=(f.action.indexOf('yandex')>=0?'text':'q');}})();"
                        view.evaluateJavascript(script, null)
                    }
                }
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                super.onReceivedError(view, request, error)
                if (view === web && request?.isForMainFrame == true) {
                    setProgressBarVisibility(View.GONE)
                    status.text = "Не удалось загрузить страницу. Проверь интернет и попробуй обновить."
                }
            }

            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                super.onReceivedHttpError(view, request, errorResponse)
                if (view === web && request?.isForMainFrame == true) {
                    status.text = "Сайт ответил ошибкой HTTP ${errorResponse?.statusCode ?: "неизвестно"}"
                }
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                val crashed = view ?: return true
                val index = tabs.indexOf(crashed)
                if (index >= 0) {
                    val wasCurrent = index == currentTab
                    (crashed.parent as? ViewGroup)?.removeView(crashed)
                    tabs.removeAt(index)
                    crashed.destroy()
                    if (tabs.isEmpty()) {
                        currentTab = 0
                        addTab(homeUrl)
                    } else {
                        if (index < currentTab) currentTab--
                        else if (index == currentTab) currentTab = index.coerceAtMost(tabs.lastIndex)
                        if (wasCurrent) {
                            val replacement = web
                            (replacement.parent as? ViewGroup)?.removeView(replacement)
                            root.addView(replacement, LinearLayout.LayoutParams(-1, 0, 1f))
                            replacement.loadUrl(homeUrl)
                        }
                    }
                    updateTabStatus()
                    Toast.makeText(this@MainActivity, "Вкладка перезапущена после сбоя WebView", Toast.LENGTH_LONG).show()
                } else {
                    (crashed.parent as? ViewGroup)?.removeView(crashed)
                    crashed.destroy()
                }
                return true
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: android.webkit.ValueCallback<Array<Uri>>?,
                fileChooserParams: WebChromeClient.FileChooserParams?
            ): Boolean {
                fileChooserCallback?.onReceiveValue(null)
                fileChooserCallback = filePathCallback
                return try {
                    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "image/*"
                    }
                    startActivityForResult(Intent.createChooser(intent, "Выбрать фон RocketFarm"), wallpaperRequestCode)
                    true
                } catch (_: Exception) {
                    fileChooserCallback?.onReceiveValue(null)
                    fileChooserCallback = null
                    false
                }
            }

            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (view === web) {
                    setProgressBarValue(newProgress)
                    setProgressBarVisibility(if (newProgress in 1..99) View.VISIBLE else View.GONE)
                }
            }
        }
        setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val request = DownloadManager.Request(Uri.parse(url))
                    .setMimeType(mimeType)
                    .addRequestHeader("User-Agent", userAgent)
                    .setAllowedNetworkTypes(if (prefs.getBoolean("downloadWifiOnly", false)) DownloadManager.Request.NETWORK_WIFI else (DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE))
                    .setNotificationVisibility(if (prefs.getBoolean("downloadNotifications", true)) DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED else DownloadManager.Request.VISIBILITY_HIDDEN)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,
                        android.webkit.URLUtil.guessFileName(url, contentDisposition, mimeType))
                (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
                Toast.makeText(this@MainActivity, "Загрузка началась", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(this@MainActivity, "Не удалось начать загрузку", Toast.LENGTH_SHORT).show()
            }
        })
    }

    private fun addTab(url: String) {
        if (tabs.size >= 6) {
            Toast.makeText(this, "Достигнут лимит: 6 вкладок для стабильной работы", Toast.LENGTH_SHORT).show()
            return
        }
        if (tabs.isNotEmpty()) {
            web.onPause()
            root.removeView(web)
        }
        val view = createWebView()
        if (desktopMode) {
            view.settings.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
            view.settings.useWideViewPort = true
            view.settings.loadWithOverviewMode = true
        }
        tabs.add(view)
        currentTab = tabs.lastIndex
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        updateTabStatus()
        view.loadUrl(url)
    }

    private fun switchTab(index: Int) {
        if (index !in tabs.indices || index == currentTab) return
        val old = web
        old.onPause()
        root.removeView(old)
        currentTab = index
        val selected = web
        (selected.parent as? ViewGroup)?.removeView(selected)
        selected.onResume()
        root.addView(selected, LinearLayout.LayoutParams(-1, 0, 1f))
        address.setText(selected.url ?: "")
        updateTabStatus()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        if (tabs.size <= 1) {
            web.loadUrl(homeUrl)
            return
        }
        val removed = tabs.removeAt(index)
        root.removeView(removed)
        removed.stopLoading()
        removed.destroy()
        if (index < currentTab) currentTab--
        else if (index == currentTab) currentTab = (index.coerceAtMost(tabs.lastIndex))
        val selected = web
        (selected.parent as? ViewGroup)?.removeView(selected)
        selected.onResume()
        root.addView(selected, LinearLayout.LayoutParams(-1, 0, 1f))
        address.setText(selected.url ?: "")
        updateTabStatus()
    }

    private fun updateTabStatus() {
        val page = web.title?.takeIf { it.isNotBlank() }?.take(28)
        status.text = (page ?: "Вкладка ${currentTab + 1} из ${tabs.size}") + if (incognito) " · приватно" else ""
    }

    private fun navigate(raw: String) {
        val value = raw.trim()
        if (value.isEmpty()) return
        val target = when {
            value.startsWith("https://", ignoreCase = true) || value.startsWith("http://", ignoreCase = true) -> value
            !value.contains(Regex("\\s")) && Patterns.WEB_URL.matcher("https://$value").matches() -> "https://$value"
            else -> searchBase() + Uri.encode(value)
        }
        try {
            web.loadUrl(target)
            address.setSelection(address.text.length)
        } catch (_: Exception) {
            status.text = "Не удалось открыть адрес"
        }
    }

    private fun searchBase(): String {
        val name = prefs.getString("searchEngine", "Google") ?: "Google"
        return engines[name] ?: engines["Google"]!!
    }

    private fun addBookmark() {
        val url = web.url ?: return
        if (!url.startsWith("http")) return
        if (!bookmarks.contains(url)) bookmarks.add(url)
        saveStringList("bookmarks", bookmarks)
        Toast.makeText(this, "Добавлено в закладки", Toast.LENGTH_SHORT).show()
    }

    private fun addHistory(url: String) {
        if (url == homeUrl || url.startsWith("https://appassets.androidplatform.net/")) return
        if (history.lastOrNull() != url) {
            history.remove(url)
            history.add(url)
            while (history.size > 300) history.removeAt(0)
            saveStringList("history", history)
        }
    }

    private fun readStringList(key: String): List<String> {
        val result = mutableListOf<String>()
        try {
            val array = JSONArray(prefs.getString(key, "[]"))
            for (i in 0 until array.length()) result.add(array.getString(i))
        } catch (_: Exception) { }
        return result
    }

    private fun saveStringList(key: String, values: List<String>) {
        val array = JSONArray()
        values.forEach { array.put(it) }
        prefs.edit().putString(key, array.toString()).apply()
    }

    private fun showTabs() {
        val labels = tabs.mapIndexed { i, tab ->
            val title = tab.title?.takeIf { it.isNotBlank() } ?: tab.url ?: "Новая вкладка"
            (if (i == currentTab) "● " else "") + "${i + 1}. " + title.take(45)
        }.toTypedArray()
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK).setTitle("Вкладки (${tabs.size})")
            .setItems(labels) { _, which -> switchTab(which) }
            .setPositiveButton("Новая вкладка") { _, _ -> addTab(homeUrl) }
            .setNeutralButton("Закрыть текущую") { _, _ -> closeTab(currentTab) }
            .setNegativeButton("Готово", null).show()
    }

    private fun showMenu() {
        val items = arrayOf(
            "Закладки", "История", "Найти на странице", "Копировать ссылку", "Поделиться страницей",
            "Перевести страницу", "Приватный режим: ${if (incognito) "ВКЛ" else "ВЫКЛ"}", "Загрузки",
            "На главную", "Настройки", "Версия для компьютера: ${if (desktopMode) "ВКЛ" else "ВЫКЛ"}",
            "Режим чтения", "Сохранить страницу", "Информация о сайте", "Обновить без кэша",
            "Увеличить масштаб", "Уменьшить масштаб", "Сбросить масштаб", "Увеличить текст",
            "Уменьшить текст", "В начало страницы", "В конец страницы", "Открыть во внешнем браузере",
            "Полноэкранный режим", "Очистить данные текущей вкладки", "JavaScript на вкладке: ${if (web.settings.javaScriptEnabled) "ВКЛ" else "ВЫКЛ"}",
            "Перезагрузить вкладку", "Закрыть текущую вкладку", "Новая вкладка"
        )
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK).setTitle("RocketFarm · инструменты").setItems(items) { _, which ->
            when (which) {
                0 -> showBookmarks(); 1 -> showHistory(); 2 -> findOnPage(); 3 -> copyCurrentUrl()
                4 -> shareCurrentPage(); 5 -> translatePage(); 6 -> toggleIncognito(); 7 -> openDownloads()
                8 -> web.loadUrl(homeUrl); 9 -> showSettings(); 10 -> toggleDesktopMode(); 11 -> toggleReaderMode()
                12 -> savePage(); 13 -> showPageInfo(); 14 -> { web.clearCache(true); web.reload() }
                15 -> web.zoomIn(); 16 -> web.zoomOut(); 17 -> { web.setInitialScale(100); web.reload() }
                18 -> changeTextZoom(10); 19 -> changeTextZoom(-10)
                20 -> web.evaluateJavascript("window.scrollTo({top:0,behavior:'smooth'})", null)
                21 -> web.evaluateJavascript("window.scrollTo({top:document.body.scrollHeight,behavior:'smooth'})", null)
                22 -> openExternal(); 23 -> toggleImmersive(); 24 -> clearCurrentTabData()
                25 -> toggleJavaScript(); 26 -> web.reload(); 27 -> closeTab(currentTab); 28 -> addTab(homeUrl)
            }
        }.show()
    }


    private fun toggleDesktopMode() {
        desktopMode = !desktopMode
        tabs.forEach { tab ->
            tab.settings.userAgentString = if (desktopMode) {
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
            } else WebSettings.getDefaultUserAgent(this)
            tab.settings.useWideViewPort = desktopMode
            tab.settings.loadWithOverviewMode = desktopMode
            tab.reload()
        }
        Toast.makeText(this, if (desktopMode) "Запрошена компьютерная версия" else "Возвращена мобильная версия", Toast.LENGTH_SHORT).show()
    }

    private fun toggleReaderMode() {
        if (readerMode) {
            readerMode = false
            web.reload()
            return
        }
        readerMode = true
        val js = "(function(){var old=document.getElementById('rf-reader-overlay');if(old){old.remove();return;}var title=document.querySelector('h1')?.innerText||document.title;var main=document.querySelector('article,main,[role=main]')||document.body;var text=main.innerText||'';var box=document.createElement('div');box.id='rf-reader-overlay';box.style='position:fixed;inset:0;z-index:2147483647;overflow:auto;background:#f5f1e8;color:#222;padding:7vw 8vw;font:20px/1.7 Georgia,serif;white-space:pre-wrap';var h=document.createElement('h1');h.textContent=title;h.style='font: bold 30px/1.2 Georgia';var p=document.createElement('div');p.textContent=text.slice(0,60000);var b=document.createElement('button');b.textContent='Закрыть режим чтения';b.style='padding:12px;margin:10px 0';b.onclick=function(){box.remove()};box.append(b,h,p);document.body.append(box)})()"
        web.evaluateJavascript(js, null)
    }

    private fun savePage() {
        val name = "rocketfarm_${System.currentTimeMillis()}"
        try {
            val directory = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: filesDir
            web.saveWebArchive(directory.absolutePath + "/" + name + ".mht", false) { path ->
                runOnUiThread { Toast.makeText(this, if (path != null) "Страница сохранена" else "Не удалось сохранить страницу", Toast.LENGTH_LONG).show() }
            }
        } catch (_: Exception) { Toast.makeText(this, "Сохранение этой страницы не поддерживается", Toast.LENGTH_SHORT).show() }
    }

    private fun showPageInfo() {
        val url = web.url ?: "Адрес недоступен"
        val host = try { Uri.parse(url).host ?: "Локальная страница" } catch (_: Exception) { "Неизвестно" }
        val message = "Название: ${web.title ?: "Без названия"}\nДомен: $host\nАдрес: $url\nЗащищённое соединение: ${url.startsWith("https://")}" 
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK).setTitle("Информация о странице").setMessage(message).setPositiveButton("Копировать адрес") { _, _ -> copyCurrentUrl() }.setNegativeButton("Закрыть", null).show()
    }

    private fun changeTextZoom(delta: Int) {
        val value = (web.settings.textZoom + delta).coerceIn(70, 200)
        tabs.forEach { it.settings.textZoom = value }
        prefs.edit().putInt("textZoom", value).apply()
        Toast.makeText(this, "Размер текста: $value%", Toast.LENGTH_SHORT).show()
    }

    private fun openExternal() {
        val url = web.url ?: return
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: Exception) { Toast.makeText(this, "Не найдено приложение для открытия ссылки", Toast.LENGTH_SHORT).show() }
    }

    private fun toggleImmersive() {
        immersiveMode = !immersiveMode
        window.decorView.systemUiVisibility = if (immersiveMode) (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY) else View.SYSTEM_UI_FLAG_VISIBLE
    }

    private fun clearCurrentTabData() {
        web.clearHistory(); web.clearCache(true); web.clearFormData(); web.clearSslPreferences()
        Toast.makeText(this, "История, кэш и формы этой вкладки очищены", Toast.LENGTH_SHORT).show()
    }

    private fun toggleJavaScript() {
        val enabled = !web.settings.javaScriptEnabled
        web.settings.javaScriptEnabled = enabled
        Toast.makeText(this, if (enabled) "JavaScript включён" else "JavaScript отключён для этой вкладки", Toast.LENGTH_SHORT).show()
        web.reload()
    }

    private fun showBookmarks() {
        if (bookmarks.isEmpty()) {
            Toast.makeText(this, "Закладок пока нет", Toast.LENGTH_SHORT).show(); return
        }
        val labels = bookmarks.map { it }.toTypedArray()
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK).setTitle("Закладки")
            .setItems(labels) { _, which -> web.loadUrl(bookmarks[which]) }
            .setPositiveButton("Очистить") { _, _ ->
                bookmarks.clear(); saveStringList("bookmarks", bookmarks)
                Toast.makeText(this, "Закладки очищены", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Готово", null).show()
    }

    private fun showHistory() {
        if (history.isEmpty()) {
            Toast.makeText(this, "История пока пуста", Toast.LENGTH_SHORT).show(); return
        }
        val entries = history.asReversed()
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK).setTitle("История")
            .setItems(entries.toTypedArray()) { _, which -> web.loadUrl(entries[which]) }
            .setPositiveButton("Очистить историю") { _, _ ->
                history.clear(); saveStringList("history", history)
                Toast.makeText(this, "История очищена", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Готово", null).show()
    }

    private fun showSettings() {
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 8, 22, 18)
        }
        scroll.addView(layout)

        fun heading(title: String) {
            layout.addView(TextView(this).apply {
                text = title
                setTextColor(Color.rgb(116, 205, 239))
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, 18, 0, 7)
            })
        }
        fun description(text: String) {
            layout.addView(TextView(this).apply {
                this.text = text
                setTextColor(Color.LTGRAY)
                textSize = 11f
                setPadding(0, 0, 0, 7)
            })
        }
        fun switchRow(title: String, key: String, default: Boolean, onChange: ((Boolean) -> Unit)? = null) {
            val control = Switch(this).apply {
                text = title
                textSize = 13f
                setTextColor(Color.WHITE)
                isChecked = prefs.getBoolean(key, default)
                setPadding(0, 8, 0, 8)
                setOnCheckedChangeListener { _, checked ->
                    prefs.edit().putBoolean(key, checked).apply()
                    onChange?.invoke(checked)
                }
            }
            layout.addView(control, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        fun actionRow(title: String, action: () -> Unit) {
            val button = makeButton(title, action)
            val lp = LinearLayout.LayoutParams(-1, 44)
            lp.setMargins(0, 5, 0, 5)
            layout.addView(button, lp)
        }

        heading("БЫСТРОДЕЙСТВИЕ")
        switchRow("Турборежим", "turbo", false) { enabled -> applyPerformanceSettings(); Toast.makeText(this, if (enabled) "Турборежим включён" else "Обычная загрузка", Toast.LENGTH_SHORT).show() }
        description("Турборежим предпочитает кэшированные ресурсы. На некоторых сайтах содержимое может обновляться не сразу.")
        switchRow("Загружать изображения", "images", true) { applyPerformanceSettings() }
        switchRow("Включить JavaScript", "javascript", true) { enabled -> tabs.forEach { it.settings.javaScriptEnabled = enabled } }
        switchRow("DOM-хранилище сайтов", "domStorage", true) { enabled -> tabs.forEach { it.settings.domStorageEnabled = enabled } }
        switchRow("Плавная прокрутка", "smoothScroll", true)
        switchRow("Автовоспроизведение только после нажатия", "mediaGesture", true) { enabled -> tabs.forEach { it.settings.mediaPlaybackRequiresUserGesture = enabled } }

        heading("ВНЕШНИЙ ВИД И УДОБСТВО")
        switchRow("Компьютерная версия по умолчанию", "desktopDefault", false) { enabled ->
            desktopMode = enabled
            tabs.forEach { tab -> tab.settings.userAgentString = if (enabled) "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36" else WebSettings.getDefaultUserAgent(this); tab.settings.useWideViewPort = enabled; tab.settings.loadWithOverviewMode = enabled }
        }
        switchRow("Широкий макет страниц", "wideViewport", true) { enabled -> tabs.forEach { it.settings.useWideViewPort = enabled } }
        switchRow("Подгонять страницу по ширине", "overview", true) { enabled -> tabs.forEach { it.settings.loadWithOverviewMode = enabled } }
        switchRow("Масштабирование страниц", "zoom", true) { enabled -> tabs.forEach { it.settings.setSupportZoom(enabled); it.settings.builtInZoomControls = enabled } }
        switchRow("Показывать экранные кнопки масштаба", "zoomButtons", false) { enabled -> tabs.forEach { it.settings.displayZoomControls = enabled } }
        switchRow("Тёмный режим сайтов (если поддерживается)", "darkWeb", false) { enabled ->
            if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
                tabs.forEach { WebSettingsCompat.setForceDark(it.settings, if (enabled) WebSettingsCompat.FORCE_DARK_ON else WebSettingsCompat.FORCE_DARK_OFF) }
            } else Toast.makeText(this, "Тёмный режим не поддерживается этой версией WebView", Toast.LENGTH_SHORT).show()
        }

        heading("КОНФИДЕНЦИАЛЬНОСТЬ")
        switchRow("Принимать cookies", "cookies", true) { CookieManager.getInstance().setAcceptCookie(it) }
        switchRow("Сторонние cookies", "thirdPartyCookies", false) { enabled -> tabs.forEach { CookieManager.getInstance().setAcceptThirdPartyCookies(it, enabled) } }
        switchRow("Сохранять данные форм", "saveForms", true) { enabled -> tabs.forEach { it.settings.saveFormData = enabled && !incognito } }
        switchRow("Разрешать всплывающие окна", "popups", false) { enabled -> tabs.forEach { it.settings.javaScriptCanOpenWindowsAutomatically = enabled } }
        switchRow("Очищать историю при запуске приватного режима", "clearOnIncognito", true)

        heading("ЗАГРУЗКА ФАЙЛОВ")
        switchRow("Скачивать только по Wi-Fi", "downloadWifiOnly", false)
        switchRow("Показывать уведомления о загрузках", "downloadNotifications", true)
        description("Безопасный просмотр и блокировка смешанного HTTP/HTTPS-содержимого остаются включёнными.")

        heading("ПОИСК И ТЕКСТ")
        val names = engines.keys.toTypedArray()
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, names)
            setSelection(names.indexOf(prefs.getString("searchEngine", "Google")).coerceAtLeast(0))
        }
        layout.addView(TextView(this).apply { text = "Поисковая система по умолчанию"; setTextColor(Color.WHITE); textSize = 12f })
        layout.addView(spinner)
        val zoomLabel = TextView(this).apply { setTextColor(Color.WHITE); textSize = 12f; setPadding(0, 12, 0, 2) }
        val zoomSeek = SeekBar(this).apply { max = 120; progress = (prefs.getInt("textZoom", 100) - 80).coerceIn(0, 120) }
        fun updateZoomLabel(value: Int) { zoomLabel.text = "Размер текста: ${value + 80}%" }
        updateZoomLabel(zoomSeek.progress)
        zoomSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progressValue: Int, fromUser: Boolean) = updateZoomLabel(progressValue)
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        layout.addView(zoomLabel)
        layout.addView(zoomSeek)

        heading("ЗАГРУЗКИ И ДАННЫЕ")
        actionRow("Открыть скачанные файлы") { showDownloads() }
        actionRow("Очистить кэш браузера") { tabs.forEach { it.clearCache(true) }; Toast.makeText(this, "Кэш очищен", Toast.LENGTH_SHORT).show() }
        actionRow("Очистить историю и cookies") { confirmClearData() }
        actionRow("Сбросить настройки RocketFarm") {
            AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK).setTitle("Сбросить настройки?")
                .setMessage("Все настройки вернутся к исходным значениям. Закладки и история не удаляются.")
                .setPositiveButton("Сбросить") { _, _ -> prefs.edit().clear().apply(); tabs.forEach { it.settings.cacheMode = WebSettings.LOAD_DEFAULT }; showSettings(); Toast.makeText(this, "Настройки сброшены", Toast.LENGTH_SHORT).show() }
                .setNegativeButton("Отмена", null).show()
        }

        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Настройки RocketFarm · 2.2")
            .setView(scroll)
            .setPositiveButton("Сохранить") { _, _ ->
                val zoom = zoomSeek.progress + 80
                prefs.edit().putString("searchEngine", names[spinner.selectedItemPosition]).putInt("textZoom", zoom).apply()
                tabs.forEach { it.settings.textZoom = zoom }
                Toast.makeText(this, "Настройки сохранены", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun applyPerformanceSettings() {
        val turbo = prefs.getBoolean("turbo", false)
        val images = prefs.getBoolean("images", true)
        tabs.forEach { tab ->
            tab.settings.cacheMode = when {
                incognito -> WebSettings.LOAD_NO_CACHE
                turbo -> WebSettings.LOAD_CACHE_ELSE_NETWORK
                else -> WebSettings.LOAD_DEFAULT
            }
            tab.settings.loadsImagesAutomatically = images
            tab.settings.blockNetworkImage = !images
        }
    }

    private fun confirmClearData() {
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK).setTitle("Очистить данные браузера?")
            .setMessage("Будут удалены история, кэш и cookies. Закладки останутся.")
            .setPositiveButton("Очистить") { _, _ ->
                history.clear(); saveStringList("history", history)
                tabs.forEach { it.clearHistory(); it.clearCache(true) }
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                Toast.makeText(this, "Данные браузера очищены", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Отмена", null).show()
    }

    private fun findOnPage() {
        val field = EditText(this).apply {
            hint = "Текст для поиска"
            setSingleLine(true)
            setTextColor(Color.WHITE)
        }
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Найти на странице")
            .setView(field)
            .setPositiveButton("Найти") { _, _ ->
                val query = field.text.toString().trim()
                if (query.isNotEmpty()) web.findAllAsync(query)
            }
            .setNeutralButton("Сбросить") { _, _ -> web.clearMatches() }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun copyCurrentUrl() {
        val url = web.url ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Ссылка", url))
        Toast.makeText(this, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
    }

    private fun shareCurrentPage() {
        val url = web.url ?: return
        val title = web.title?.takeIf { it.isNotBlank() } ?: url
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, url)
        }
        try {
            startActivity(Intent.createChooser(send, "Поделиться страницей"))
        } catch (_: Exception) {
            Toast.makeText(this, "Не удалось открыть меню отправки", Toast.LENGTH_SHORT).show()
        }
    }

    private fun translatePage() {
        val current = web.url ?: return
        if (!current.startsWith("http")) return
        web.loadUrl("https://translate.google.com/translate?sl=auto&tl=ru&u=" + Uri.encode(current))
    }

    private fun toggleIncognito() {
        incognito = !incognito
        val cookies = CookieManager.getInstance()
        if (incognito) {
            if (prefs.getBoolean("clearOnIncognito", true)) cookies.removeAllCookies(null)
            cookies.setAcceptCookie(false)
            tabs.forEach {
                it.clearHistory()
                it.clearCache(true)
                it.settings.cacheMode = WebSettings.LOAD_NO_CACHE
                it.settings.saveFormData = false
            }
            status.text = "Приватный режим · cookies отключены"
        } else {
            cookies.setAcceptCookie(true)
            cookies.removeAllCookies(null)
            cookies.flush()
            tabs.forEach { it.settings.cacheMode = WebSettings.LOAD_DEFAULT }
            status.text = "Обычный режим"
        }
        Toast.makeText(this, if (incognito) "Приватный режим включён" else "Приватный режим выключен", Toast.LENGTH_SHORT).show()
    }

    private fun openDownloads() {
        showDownloads()
    }

    private fun showDownloads() {
        val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 8, 18, 8)
        }
        val scroll = ScrollView(this)
        scroll.addView(container)
        val dialog = AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Скачанные файлы")
            .setView(scroll)
            .setPositiveButton("Системные загрузки") { _, _ ->
                try { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
                catch (_: Exception) { Toast.makeText(this, "Менеджер загрузок недоступен", Toast.LENGTH_SHORT).show() }
            }
            .setNegativeButton("Закрыть", null)
            .setNeutralButton("Обновить", null)
            .create()

        fun loadItems() {
            container.removeAllViews()
            var found = 0
            val query = DownloadManager.Query()
            val cursor = try { manager.query(query) } catch (_: Exception) { null }
            cursor?.use { c ->
                val idCol = c.getColumnIndex(DownloadManager.COLUMN_ID)
                val titleCol = c.getColumnIndex(DownloadManager.COLUMN_TITLE)
                val statusCol = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val bytesCol = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val totalCol = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val mimeCol = c.getColumnIndex(DownloadManager.COLUMN_MEDIA_TYPE)
                while (c.moveToNext()) {
                    found++
                    val id = c.getLong(idCol)
                    val title = if (titleCol >= 0) c.getString(titleCol) ?: "Файл без названия" else "Файл без названия"
                    val state = when (c.getInt(statusCol)) {
                        DownloadManager.STATUS_SUCCESSFUL -> "Готово"
                        DownloadManager.STATUS_RUNNING -> "Скачивается"
                        DownloadManager.STATUS_PENDING -> "В очереди"
                        DownloadManager.STATUS_PAUSED -> "Приостановлено"
                        DownloadManager.STATUS_FAILED -> "Ошибка загрузки"
                        else -> "Неизвестно"
                    }
                    val bytes = if (bytesCol >= 0) c.getLong(bytesCol) else 0L
                    val total = if (totalCol >= 0) c.getLong(totalCol) else -1L
                    val size = if (total > 0) "${bytes / 1024} КБ из ${total / 1024} КБ" else if (bytes > 0) "${bytes / 1024} КБ" else "Размер неизвестен"
                    val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 10, 0, 10) }
                    row.addView(TextView(this).apply { text = title; setTextColor(Color.WHITE); textSize = 14f; maxLines = 2 })
                    row.addView(TextView(this).apply { text = "$state · $size"; setTextColor(Color.LTGRAY); textSize = 11f })
                    val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    actions.addView(makeButton("Открыть") {
                        if (cancellationSafeDownloadStatus(manager, id)) {
                            try {
                                val uri = manager.getUriForDownloadedFile(id)
                                if (uri != null) {
                                    val mime = manager.getMimeTypeForDownloadedFile(id) ?: "application/octet-stream"
                                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                } else Toast.makeText(this@MainActivity, "Файл ещё не готов", Toast.LENGTH_SHORT).show()
                            } catch (_: Exception) { Toast.makeText(this@MainActivity, "Нет приложения для открытия файла", Toast.LENGTH_SHORT).show() }
                        } else Toast.makeText(this@MainActivity, "Загрузка ещё не завершена", Toast.LENGTH_SHORT).show()
                    }, LinearLayout.LayoutParams(0, 40, 1f))
                    actions.addView(makeButton("Удалить") {
                        manager.remove(id)
                        dialog.dismiss()
                        showDownloads()
                    }, LinearLayout.LayoutParams(0, 40, 1f))
                    row.addView(actions)
                    container.addView(row)
                    val line = View(this).apply { setBackgroundColor(Color.rgb(55, 78, 105)) }
                    container.addView(line, LinearLayout.LayoutParams(-1, 1))
                }
            }
            if (found == 0) container.addView(TextView(this).apply {
                text = "Пока ничего не скачано.\nКогда загрузишь файл с сайта, он появится здесь."
                setTextColor(Color.LTGRAY); textSize = 14f; setPadding(4, 24, 4, 24)
            })
        }
        loadItems()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { loadItems() } }
        dialog.show()
    }

    private fun cancellationSafeDownloadStatus(manager: DownloadManager, id: Long): Boolean {
        val cursor = try { manager.query(DownloadManager.Query().setFilterById(id)) } catch (_: Exception) { null } ?: return false
        cursor.use { c ->
            if (!c.moveToFirst()) return false
            val index = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
            return index >= 0 && c.getInt(index) == DownloadManager.STATUS_SUCCESSFUL
        }
    }

    override fun onPause() {
        tabs.forEach { it.onPause() }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        tabs.getOrNull(currentTab)?.onResume()
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == wallpaperRequestCode) {
            val result = if (resultCode == RESULT_OK) {
                data?.data?.let { arrayOf(it) }
            } else null
            fileChooserCallback?.onReceiveValue(result)
            fileChooserCallback = null
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (immersiveMode) { toggleImmersive(); return }
        if (::root.isInitialized && tabs.isNotEmpty() && web.canGoBack()) web.goBack()
        else if (tabs.size > 1) closeTab(currentTab)
        else super.onBackPressed()
    }

    override fun onDestroy() {
        fileChooserCallback?.onReceiveValue(null)
        fileChooserCallback = null
        tabs.forEach { it.stopLoading(); it.destroy() }
        tabs.clear()
        super.onDestroy()
    }
}
