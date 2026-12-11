package com.rocketfarm.browser

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    private val bg = Color.rgb(15, 17, 24)
    private val panel = Color.rgb(27, 31, 42)
    private val accent = Color.rgb(111, 92, 255)
    private lateinit var address: EditText
    private lateinit var web: WebView
    private lateinit var status: TextView
    private var incognito = false
    private val tabs = mutableListOf<WebView>()
    private val bookmarks = mutableListOf<String>()
    private val prefs by lazy { getSharedPreferences("rocketfarm", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bookmarks.addAll(loadBookmarks())
        buildUi()
        web.loadUrl("file:///android_asset/home.html")
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(12, 12, 12, 8)
        }
        val brand = TextView(this).apply {
            text = "ROCKETFARM"
            setTextColor(Color.WHITE); textSize = 19f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 4, 4, 10)
        }
        root.addView(brand, LinearLayout.LayoutParams(-1, 42))

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(panel)
            setPadding(8, 4, 8, 4)
        }
        address = EditText(this).apply {
            hint = "Поиск или адрес сайта"
            setHintTextColor(Color.LTGRAY); setTextColor(Color.WHITE)
            textSize = 15f
            myTextView.maxLines = 1
            imeOptions = EditorInfo.IME_ACTION_GO
            setBackgroundColor(Color.TRANSPARENT)
            setSelectAllOnFocus(false)
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_DONE) {
                    navigate(text.toString()); true
                } else false
            }
        }
        bar.addView(address, LinearLayout.LayoutParams(0, 48, 1f))
        bar.addView(makeButton("GO") { navigate(address.text.toString()) })
        root.addView(bar)

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf(
            "←" to { if (::web.isInitialized && web.canGoBack()) web.goBack() },
            "→" to { if (::web.isInitialized && web.canGoForward()) web.goForward() },
            "＋" to { newTab("https://www.google.com") },
            "Закл." to { addBookmark() },
            "Вкладки" to { showTabs() },
            "⋮" to { showMenu() }
        ).forEach { (label, action) -> actions.addView(makeButton(label, action), LinearLayout.LayoutParams(0, 44, 1f)) }
        root.addView(actions)

        status = TextView(this).apply {
            text = "Готов к работе"
            setTextColor(Color.LTGRAY); textSize = 11f
            setPadding(4, 4, 4, 4)
        }
        root.addView(status)

        web = createWebView()
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun makeButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label; textSize = 11f
            setTextColor(Color.WHITE); setBackgroundColor(panel)
            isAllCaps = false
            setOnClickListener { action() }
        }

    private fun createWebView(): WebView {
        return WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            if (incognito) {
                settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                clearCache(true)
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url?.toString() ?: return false
                    return if (url.startsWith("http://") || url.startsWith("https://")) false
                    else try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))); true } catch (_: Exception) { true }
                }
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    address.setText(url ?: "")
                    status.text = "Загрузка…"
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    status.text = if (incognito) "Приватный режим" else "Страница загружена"
                    address.setText(url ?: "")
                }
            }
            webChromeClient = WebChromeClient()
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
    }

    private fun newTab(url: String) {
        if (::web.isInitialized) {
            (web.parent as? ViewGroup)?.removeView(web)
            if (!web.url.isNullOrBlank()) tabs.add(web) else web.destroy()
        }
        web = createWebView()
        val root = findViewById<LinearLayout>(android.R.id.content)?.getChildAt(0) as? LinearLayout
        root?.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        web.loadUrl(url)
    }

    private fun navigate(raw: String) {
        val value = raw.trim()
        if (value.isEmpty()) return
        val target = when {
            value.startsWith("https://") || value.startsWith("http://") -> value
            value.contains(".") && !value.contains(" ") -> "https://$value"
            else -> "https://www.google.com/search?q=" + Uri.encode(value)
        }
        web.loadUrl(target)
    }

    private fun addBookmark() {
        val url = web.url ?: return
        if (!bookmarks.contains(url)) bookmarks.add(url)
        saveBookmarks()
        Toast.makeText(this, "Добавлено в закладки", Toast.LENGTH_SHORT).show()
    }

    private fun saveBookmarks() {
        val arr = JSONArray()
        bookmarks.forEach { arr.put(it) }
        prefs.edit().putString("bookmarks", arr.toString()).apply()
    }

    private fun loadBookmarks(): List<String> {
        val result = mutableListOf<String>()
        try {
            val arr = JSONArray(prefs.getString("bookmarks", "[]"))
            for (i in 0 until arr.length()) result.add(arr.getString(i))
        } catch (_: Exception) {}
        return result
    }

    private fun showTabs() {
        val options = (listOf("Текущая вкладка") + tabs.mapIndexed { i, _ -> "Вкладка ${i + 1}" }).toTypedArray()
        AlertDialog.Builder(this).setTitle("Вкладки")
            .setItems(options) { _, which ->
                if (which > 0 && which - 1 < tabs.size) {
                    val current = web
                    (current.parent as? ViewGroup)?.removeView(current)
                    tabs.add(current)
                    web = tabs.removeAt(which - 1)
                    val root = findViewById<LinearLayout>(android.R.id.content)?.getChildAt(0) as? LinearLayout
                    root?.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
                    address.setText(web.url ?: "")
                }
            }.setPositiveButton("Новая") { _, _ -> newTab("https://www.google.com") }
            .setNegativeButton("Закрыть", null).show()
    }

    private fun showMenu() {
        val items = arrayOf(
            "Закладки", "Перевести страницу", "Приватный режим: ${if (incognito) "ВКЛ" else "ВЫКЛ"}",
            "Экспорт закладок", "Импорт закладок", "На главную"
        )
        AlertDialog.Builder(this).setTitle("RocketFarm")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showBookmarks()
                    1 -> translatePage()
                    2 -> toggleIncognito()
                    3 -> exportBookmarks()
                    4 -> importBookmarks()
                    5 -> web.loadUrl("file:///android_asset/home.html")
                }
            }.show()
    }

    private fun showBookmarks() {
        if (bookmarks.isEmpty()) {
            Toast.makeText(this, "Закладок пока нет", Toast.LENGTH_SHORT).show(); return
        }
        AlertDialog.Builder(this).setTitle("Закладки")
            .setItems(bookmarks.toTypedArray()) { _, which -> web.loadUrl(bookmarks[which]) }
            .setNegativeButton("Готово", null).show()
    }

    private fun translatePage() {
        val current = web.url ?: return
        web.loadUrl("https://translate.google.com/translate?sl=auto&tl=ru&u=" + Uri.encode(current))
    }

    private fun toggleIncognito() {
        incognito = !incognito
        if (incognito) {
            web.clearHistory(); web.clearCache(true)
            CookieManager.getInstance().removeAllCookies(null)
            status.text = "Приватный режим включён"
        } else status.text = "Обычный режим"
        Toast.makeText(this, if (incognito) "Приватный режим включён" else "Приватный режим выключен", Toast.LENGTH_SHORT).show()
    }

    private fun exportBookmarks() {
        val data = JSONArray()
        bookmarks.forEach { data.put(it) }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "rocketfarm-bookmarks.json")
        }
        startActivityForResult(intent, 101)
        pendingExport = data.toString()
    }
    private var pendingExport: String? = null

    private fun importBookmarks() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"
        }
        startActivityForResult(intent, 102)
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK || data?.data == null) return
        try {
            if (requestCode == 101) {
                contentResolver.openOutputStream(data.data!!)?.use { it.write((pendingExport ?: "[]").toByteArray()) }
                Toast.makeText(this, "Закладки экспортированы", Toast.LENGTH_SHORT).show()
            } else if (requestCode == 102) {
                val text = contentResolver.openInputStream(data.data!!)?.bufferedReader()?.readText() ?: "[]"
                val arr = JSONArray(text)
                for (i in 0 until arr.length()) {
                    val url = arr.getString(i)
                    if (!bookmarks.contains(url)) bookmarks.add(url)
                }
                saveBookmarks()
                Toast.makeText(this, "Закладки импортированы", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Ошибка обработки файла закладок", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::web.isInitialized) web.destroy()
        tabs.forEach { it.destroy() }
        super.onDestroy()
    }
}
