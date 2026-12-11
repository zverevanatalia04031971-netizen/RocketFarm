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
    private val bg = Color.rgb(15, 17, 24)
    private val panel = Color.rgb(27, 31, 42)
    private val accent = Color.rgb(111, 92, 255)
    private lateinit var root: LinearLayout
    private lateinit var address: EditText
    private lateinit var status: TextView
    private lateinit var pageProgress: android.widget.ProgressBar
    private var incognito = false
    private val tabs = mutableListOf<WebView>()
    private var currentTab = 0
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bookmarks.addAll(readStringList("bookmarks"))
        history.addAll(readStringList("history"))
        buildUi()
        addTab(homeUrl)
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(10, 8, 10, 6)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = TextView(this).apply {
            text = "ROCKETFARM"
            setTextColor(Color.WHITE)
            textSize = 19f
            setPadding(4, 4, 4, 8)
        }
        header.addView(brand, LinearLayout.LayoutParams(0, 42, 1f))
        header.addView(makeButton("⚙") { showSettings() }, LinearLayout.LayoutParams(48, 42))
        root.addView(header)

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(panel)
            setPadding(7, 3, 7, 3)
        }
        address = EditText(this).apply {
            hint = "Поиск или адрес сайта"
            setHintTextColor(Color.LTGRAY)
            setTextColor(Color.WHITE)
            textSize = 15f
            maxLines = 1
            imeOptions = EditorInfo.IME_ACTION_GO
            setBackgroundColor(Color.TRANSPARENT)
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_DONE) {
                    navigate(text.toString()); true
                } else false
            }
        }
        bar.addView(address, LinearLayout.LayoutParams(0, 48, 1f))
        bar.addView(makeButton("GO") { navigate(address.text.toString()) })
        root.addView(bar)

        pageProgress = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            pageProgress = 0
            visibility = View.GONE
        }
        root.addView(pageProgress, LinearLayout.LayoutParams(-1, 3))

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val controls = listOf<Pair<String, () -> Unit>>(
            "←" to { if (web.canGoBack()) web.goBack() },
            "→" to { if (web.canGoForward()) web.goForward() },
            "＋" to { addTab(homeUrl) },
            "Закл." to { addBookmark() },
            "Вкладки" to { showTabs() },
            "⋮" to { showMenu() }
        )
        controls.forEach { (label, action) ->
            actions.addView(makeButton(label, action), LinearLayout.LayoutParams(0, 44, 1f))
        }
        root.addView(actions)

        status = TextView(this).apply {
            text = "Готов к работе"
            setTextColor(Color.LTGRAY)
            textSize = 11f
            setPadding(4, 3, 4, 3)
        }
        root.addView(status)
        setContentView(root)
    }

    private fun makeButton(label: String, action: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 12f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(panel)
            cornerRadius = 12f
        }
        setPadding(8, 0, 8, 0)
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun createWebView(): WebView = WebView(this).apply {
        setBackgroundColor(Color.WHITE)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.loadsImagesAutomatically = true
        settings.blockNetworkImage = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.textZoom = prefs.getInt("textZoom", 100).coerceIn(80, 150)
        settings.cacheMode = if (incognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
        settings.saveFormData = !incognito
        settings.allowFileAccess = false
        settings.allowContentAccess = false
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
                    url.startsWith("https://") || url.startsWith("http://") || url.startsWith("https://appassets.androidplatform.net/assets/") -> false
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
                    pageProgress.visibility = View.VISIBLE
                    pageProgress.pageProgress = 0
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (view === web) {
                    address.setText(url ?: "")
                    status.text = if (incognito) "Приватный режим · история не сохраняется" else "Страница загружена"
                    pageProgress.visibility = View.GONE
                    if (!incognito && url != null && url.startsWith("http")) addHistory(url)
                    if (url?.startsWith(homeUrl) == true) {
                        val action = searchBase().substringBefore("?")
                        val parameter = if ((prefs.getString("searchEngine", "Google") ?: "Google") == "Яндекс") "text" else "q"
                        val script = "(function(){var f=document.querySelector('form');var i=f&&f.querySelector('input');if(f&&i){f.action='${action}';i.name='${parameter}';}})();"
                        view.evaluateJavascript(script, null)
                    }
                }
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                super.onReceivedError(view, request, error)
                if (view === web && request?.isForMainFrame == true) {
                    pageProgress.visibility = View.GONE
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
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (view === web) {
                    pageProgress.pageProgress = newProgress
                    pageProgress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                }
            }
        }
        setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val request = DownloadManager.Request(Uri.parse(url))
                    .setMimeType(mimeType)
                    .addRequestHeader("User-Agent", userAgent)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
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
        tabs.add(view)
        currentTab = tabs.lastIndex
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        updateTabStatus()
        view.loadUrl(url)
    }

    private fun switchTab(index: Int) {
        if (index !in tabs.indices || index == currentTab) return
        val old = web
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
        status.text = "Вкладка ${currentTab + 1} из ${tabs.size}" + if (incognito) " · приватно" else ""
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
        val items = arrayOf("Закладки", "История", "Перевести страницу", "Приватный режим: ${if (incognito) "ВКЛ" else "ВЫКЛ"}", "Загрузки", "На главную", "Настройки")
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK).setTitle("RocketFarm").setItems(items) { _, which ->
            when (which) {
                0 -> showBookmarks()
                1 -> showHistory()
                2 -> translatePage()
                3 -> toggleIncognito()
                4 -> openDownloads()
                5 -> web.loadUrl(homeUrl)
                6 -> showSettings()
            }
        }.show()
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
        val names = engines.keys.toTypedArray()
        val current = prefs.getString("searchEngine", "Google") ?: "Google"
                        val selectedIndex = engineNames.indexOf(selectedEngine).coerceAtLeast(0)
                        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                            .setTitle("Поисковая система")
                            .setSingleChoiceItems(engineNames, selectedIndex) { choiceDialog, index ->
                                prefs.edit().putString("searchEngine", engineNames[index]).apply()
                                Toast.makeText(this, "Поиск: ${engineNames[index]}", Toast.LENGTH_SHORT).show()
                                choiceDialog.dismiss()
                            }
                            .setNegativeButton("Отмена", null)
                            .show()
                    }
                    1 -> {
                        val sizes = arrayOf("80%", "90%", "100%", "110%", "120%", "130%", "150%")
                        val values = intArrayOf(80, 90, 100, 110, 120, 130, 150)
                        val currentZoom = prefs.getInt("textZoom", 100)
                        val selectedZoom = values.indexOf(currentZoom).coerceAtLeast(2)
                        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                            .setTitle("Размер текста")
                            .setSingleChoiceItems(sizes, selectedZoom) { choiceDialog, index ->
                                prefs.edit().putInt("textZoom", values[index]).apply()
                                tabs.forEach { it.settings.textZoom = values[index] }
                                choiceDialog.dismiss()
                            }
                            .setNegativeButton("Отмена", null)
                            .show()
                    }
                    2 -> {
                        tabs.forEach { it.clearCache(true) }
                        Toast.makeText(this, "Кэш очищен", Toast.LENGTH_SHORT).show()
                    }
                    3 -> {
                        history.clear()
                        saveStringList("history", history)
                        tabs.forEach { it.clearHistory() }
                        Toast.makeText(this, "История очищена", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Закрыть", null)
            .create()
        dialog.show()
    }

    private fun translatePage() {
        val currentUrl = web.url
        if (currentUrl.isNullOrBlank() || !currentUrl.startsWith("http")) {
            Toast.makeText(this, "Сначала открой сайт", Toast.LENGTH_SHORT).show()
            return
        }
        web.loadUrl("https://translate.google.com/translate?sl=auto&tl=ru&u=${Uri.encode(currentUrl)}")
    }

    private fun toggleIncognito() {
        incognito = !incognito
        tabs.forEach { tab ->
            tab.settings.cacheMode = if (incognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            tab.settings.saveFormData = !incognito
            if (incognito) {
                tab.clearHistory()
                tab.clearCache(true)
            }
        }
        if (incognito) {
            history.clear()
            saveStringList("history", history)
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            status.text = "Приватный режим включён"
        } else {
            status.text = "Приватный режим выключен"
        }
        updateTabStatus()
        Toast.makeText(
            this,
            if (incognito) "Приватный режим включён" else "Приватный режим выключен",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun openDownloads() {
        try {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
        } catch (_: Exception) {
            Toast.makeText(this, "Не удалось открыть загрузки", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onPause() {
        tabs.forEach { it.onPause() }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (tabs.isNotEmpty()) web.onResume()
    }

    override fun onDestroy() {
        tabs.forEach {
            (it.parent as? ViewGroup)?.removeView(it)
            it.stopLoading()
            it.destroy()
        }
        tabs.clear()
        super.onDestroy()
    }
}
