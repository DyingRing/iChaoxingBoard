package cn.openwtu.ichaoxingboard

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Android 端只是桌面 Web 工作台的壳：
 * - 不在手机里复制同步/自动化/AI 后端
 * - 通过可配置地址加载桌面后端提供的同一套 React 前端与 API
 */
class MainActivity : Activity() {
    private var webView: WebView? = null
    private var baseUrl: String = ""
    private val prefs by lazy { getSharedPreferences("ichaoxing_shell", MODE_PRIVATE) }
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#F6F4EE")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        val saved = prefs.getString("server_url", "").orEmpty()
        if (saved.isBlank()) showSetup("") else showWeb(saved)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radiusDp: Int, strokeColor: Int? = null, strokeDp: Int = 1): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeColor != null) setStroke(dp(strokeDp), strokeColor)
        }
    }

    private fun showSetup(prefill: String, message: String? = null) {
        webView?.destroy()
        webView = null
        baseUrl = ""
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F6F4EE"))
            setPadding(dp(22), dp(28), dp(22), dp(28))
        }
        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mark = TextView(this).apply {
            text = "课"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setBackground(rounded(Color.parseColor("#4054D6"), 14))
            layoutParams = LinearLayout.LayoutParams(dp(50), dp(50))
        }
        brandRow.addView(mark)
        val brandText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        brandText.addView(TextView(this).apply {
            text = "课序"
            textSize = 25f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#1D2433"))
        })
        brandText.addView(TextView(this).apply {
            text = "Android 前端壳 · 桌面后端运行"
            textSize = 12f
            setTextColor(Color.parseColor("#697386"))
        })
        brandRow.addView(brandText)
        root.addView(brandRow)

        root.addView(TextView(this).apply {
            text = "连接桌面工作台"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#1D2433"))
            setPadding(0, dp(28), 0, dp(6))
        })
        root.addView(TextView(this).apply {
            text = "手机只负责展示和触摸操作，数据、同步、AI 与自动化都在电脑上的同一个后端运行。"
            textSize = 13f
            setTextColor(Color.parseColor("#697386"))
            setLineSpacing(0f, 1.25f)
        })

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackground(rounded(Color.parseColor("#FFFDF9"), 24, Color.parseColor("#E6E0D4")))
            setPadding(dp(18), dp(18), dp(18), dp(18))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(22)
            }
        }
        card.addView(TextView(this).apply {
            text = "桌面后端地址"
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#1D2433"))
        })
        val input = EditText(this).apply {
            hint = "http://192.168.1.100:8787"
            setText(prefill)
            setTextColor(Color.parseColor("#1D2433"))
            setHintTextColor(Color.parseColor("#9AA2B1"))
            textSize = 15f
            isSingleLine = true
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
            setBackground(rounded(Color.parseColor("#F6F4EE"), 14, Color.parseColor("#E6E0D4")))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        }
        card.addView(input)

        val status = TextView(this).apply {
            text = message.orEmpty()
            textSize = 12f
            setTextColor(Color.parseColor("#C44B67"))
            setPadding(0, dp(10), 0, dp(4))
            visibility = if (message.isNullOrBlank()) View.GONE else View.VISIBLE
        }
        val connect = Button(this).apply {
            text = "连接桌面后端"
            textSize = 14f
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setBackground(rounded(Color.parseColor("#4054D6"), 14))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) }
        }
        connect.setOnClickListener {
            val normalized = normalizeUrl(input.text.toString())
            if (normalized == null) {
                status.visibility = View.VISIBLE
                status.text = "请输入以 http:// 或 https:// 开头的桌面地址"
                return@setOnClickListener
            }
            connect.isEnabled = false
            connect.text = "正在连接…"
            status.visibility = View.VISIBLE
            status.setTextColor(Color.parseColor("#697386"))
            status.text = "正在检查 $normalized/api/health"
            executor.execute {
                val error = verifyBackend(normalized)
                runOnUiThread {
                    if (error == null) {
                        prefs.edit().putString("server_url", normalized).apply()
                        showWeb(normalized)
                    } else {
                        connect.isEnabled = true
                        connect.text = "连接桌面后端"
                        status.setTextColor(Color.parseColor("#C44B67"))
                        status.text = error
                    }
                }
            }
        }
        card.addView(status)
        card.addView(connect)
        root.addView(card)

        root.addView(TextView(this).apply {
            text = "启动方式\n在电脑项目目录执行：\nHOST=0.0.0.0 PORT=8787 ./start.sh\n\n手机和电脑连接同一 Wi-Fi，填写电脑的局域网 IP 和端口。默认只监听 127.0.0.1，供 Android 访问时需要显式开启 HOST=0.0.0.0。"
            textSize = 12f
            setTextColor(Color.parseColor("#697386"))
            setLineSpacing(0f, 1.35f)
            setPadding(0, dp(18), 0, 0)
        })

        val scroll = ScrollView(this).apply { isFillViewport = true }
        scroll.addView(root)
        setContentView(scroll)
        setupView = scroll
    }

    private var setupView: View? = null

    private fun normalizeUrl(raw: String): String? {
        val value = raw.trim().trimEnd('/')
        if (value.isBlank()) return null
        val withScheme = if (value.startsWith("http://") || value.startsWith("https://")) value else "http://$value"
        return runCatching { URL(withScheme).toString().trimEnd('/') }.getOrNull()
    }

    private fun verifyBackend(base: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL("$base/api/health").openConnection() as HttpURLConnection
            connection.connectTimeout = 6000
            connection.readTimeout = 6000
            connection.requestMethod = "GET"
            val code = connection.responseCode
            if (code !in 200..299) return "桌面后端返回 HTTP $code，请确认地址和端口"
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (!body.contains("\"ok\"")) return "返回内容不是课序后端，请确认端口是否正确"
            null
        } catch (e: Exception) {
            "连接失败：${e.message ?: "请检查局域网和防火墙"}"
        } finally {
            connection?.disconnect()
        }
    }

    private fun showWeb(url: String) {
        baseUrl = url
        setupView = null
        val view = WebView(this)
        webView = view
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            javaScriptCanOpenWindowsAutomatically = false
            allowFileAccess = false
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            builtInZoomControls = false
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            setSupportZoom(false)
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(view, true)
        }
        view.webChromeClient = WebChromeClient()
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val host = uri.host.orEmpty()
                val backendHost = runCatching { Uri.parse(baseUrl).host }.getOrNull().orEmpty()
                val inApp = host == backendHost || host == "127.0.0.1" || host == "localhost" ||
                    host == "chaoxing.com" || host.endsWith(".chaoxing.com")
                if (inApp) return false
                return openExternal(uri)
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                if (request?.isForMainFrame == true) {
                    val html = """
                        <html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>
                        <body style="font-family:sans-serif;background:#f6f4ee;color:#1d2433;padding:32px;line-height:1.7">
                        <h2>暂时连不上桌面后端</h2>
                        <p>请确认电脑已经运行课序后端，手机和电脑在同一局域网，并且启动时使用了 HOST=0.0.0.0。</p>
                        <p style="color:#697386;font-size:13px">${error?.description ?: ""}</p>
                        <button onclick="location.href='$baseUrl'" style="padding:12px 18px;border:0;border-radius:12px;background:#4054d6;color:white;font-size:15px">重新连接</button>
                        <p style="color:#697386;font-size:12px;margin-top:24px">按系统返回键可以切换桌面后端地址。</p>
                        </body></html>
                    """.trimIndent()
                    view?.loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", null)
                }
            }
        }
        view.setDownloadListener(DownloadListener { url, _, _, _, _ -> openExternal(Uri.parse(url)) })
        setContentView(view)
        view.loadUrl(baseUrl)
    }

    private fun openExternal(uri: Uri): Boolean {
        return try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
            true
        } catch (_: Exception) {
            Toast.makeText(this, "没有可打开此链接的应用", Toast.LENGTH_SHORT).show()
            true
        }
    }

    private fun showRootMenu() {
        AlertDialog.Builder(this)
            .setTitle("课序")
            .setItems(arrayOf("刷新页面", "切换桌面服务器", "退出应用")) { _, which ->
                when (which) {
                    0 -> webView?.reload()
                    1 -> showSetup(baseUrl.ifBlank { prefs.getString("server_url", "").orEmpty() })
                    2 -> finish()
                }
            }
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val view = webView
        if (view != null && view.canGoBack()) {
            view.goBack()
            return
        }
        showRootMenu()
    }

    override fun onDestroy() {
        webView?.destroy()
        executor.shutdownNow()
        super.onDestroy()
    }
}
