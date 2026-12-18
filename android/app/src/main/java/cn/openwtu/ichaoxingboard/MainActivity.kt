package cn.openwtu.ichaoxingboard

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL

/**
 * Android 壳只做一件事：启动本机 Node 后端，并用 WebView 打开同一套 Web 前端。
 * 业务、数据库、AI、自动化和通知全部在嵌入的 Node server 中，不再复制到 Kotlin。
 */
class MainActivity : Activity() {
    private var webView: WebView? = null
    private var statusView: TextView? = null
    private var retryButton: Button? = null
    private var destroyed = false
    private val baseUrl = "http://127.0.0.1:${NodeService.PORT}"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#F6F4EE")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
        showLoading()
        startBackend()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun showLoading() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F6F4EE"))
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }
        root.addView(TextView(this).apply {
            text = "课序"
            textSize = 30f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(Color.parseColor("#4054D6"))
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "Android 壳 · 内嵌 Node 后端"
            textSize = 13f
            setTextColor(Color.parseColor("#697386"))
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(22))
        })
        statusView = TextView(this).apply {
            text = "正在启动本地 Node 后端…"
            textSize = 14f
            setTextColor(Color.parseColor("#1D2433"))
            gravity = Gravity.CENTER
        }
        root.addView(statusView)
        retryButton = Button(this).apply {
            text = "重试"
            visibility = View.GONE
            isAllCaps = false
            setOnClickListener { retryBackend() }
        }
        root.addView(retryButton)
        setContentView(root)
    }

    private fun startBackend() {
        val intent = Intent(this, NodeService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        pollBackend()
    }

    private fun retryBackend() {
        retryButton?.visibility = View.GONE
        statusView?.text = "正在重新启动本地 Node 后端…"
        val intent = Intent(this, NodeService::class.java).setAction(NodeService.ACTION_RETRY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        pollBackend()
    }

    private fun pollBackend() {
        Thread(Runnable {
            var ready = false
            var failure: String? = null
            for (i in 0 until 180) {
                if (destroyed || webView != null) return@Runnable
                if (NodeService.state == NodeService.STATE_FAILED || NodeService.state == NodeService.STATE_EXITED) {
                    failure = NodeService.lastError ?: "Node 后端未保持运行"
                    break
                }
                var connection: HttpURLConnection? = null
                try {
                    connection = URL("$baseUrl/api/health").openConnection() as HttpURLConnection
                    connection.connectTimeout = 800
                    connection.readTimeout = 800
                    connection.requestMethod = "GET"
                    val code = connection.responseCode
                    val body = if (code in 200..299) connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } else ""
                    if (code in 200..299 && body.contains("\"ok\"")) {
                        ready = true
                        break
                    }
                } catch (_: Throwable) {
                    // 后端线程仍在启动，继续轮询。
                } finally {
                    connection?.disconnect()
                }
                try { Thread.sleep(250) } catch (_: InterruptedException) { return@Runnable }
            }
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                if (ready) {
                    showWeb()
                } else {
                    statusView?.text = failure ?: "本地后端启动超时，请再试一次"
                    retryButton?.visibility = View.VISIBLE
                }
            }
        }, "node-healthcheck").start()
    }

    private fun showWeb() {
        if (destroyed || webView != null) return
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
                val inApp = host == "127.0.0.1" || host == "localhost" ||
                    host == "chaoxing.com" || host.endsWith(".chaoxing.com")
                if (inApp) return false
                return openExternal(uri)
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                if (request?.isForMainFrame == true) {
                    val html = """
                        <html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>
                        <body style="font-family:sans-serif;background:#f6f4ee;color:#1d2433;padding:32px;line-height:1.7">
                        <h2>前端暂时没有响应</h2>
                        <p>本地 Node 后端可能仍在启动，稍等几秒后重试。</p>
                        <p style="color:#697386;font-size:13px">${error?.description ?: ""}</p>
                        <button onclick="location.href='$baseUrl/'" style="padding:12px 18px;border:0;border-radius:12px;background:#4054d6;color:white;font-size:15px">重新加载</button>
                        </body></html>
                    """.trimIndent()
                    view?.loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", null)
                }
            }
        }
        view.setDownloadListener(DownloadListener { url, _, _, _, _ -> openExternal(Uri.parse(url)) })
        setContentView(view)
        view.loadUrl("$baseUrl/")
    }

    private fun openExternal(uri: Uri): Boolean {
        return try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
            true
        } catch (_: Throwable) {
            Toast.makeText(this, "没有可打开此链接的应用", Toast.LENGTH_SHORT).show()
            true
        }
    }

    private fun showRootMenu() {
        AlertDialog.Builder(this)
            .setTitle("课序")
            .setItems(arrayOf("刷新页面", "退出应用")) { _, which ->
                when (which) {
                    0 -> webView?.reload()
                    1 -> {
                        stopService(Intent(this, NodeService::class.java))
                        finish()
                    }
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
        if (view != null) showRootMenu() else finish()
    }

    override fun onDestroy() {
        destroyed = true
        webView?.destroy()
        webView = null
        super.onDestroy()
    }
}
