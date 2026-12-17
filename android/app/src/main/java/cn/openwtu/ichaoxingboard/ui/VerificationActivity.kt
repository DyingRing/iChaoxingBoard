package cn.openwtu.ichaoxingboard.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import cn.openwtu.ichaoxingboard.App
import cn.openwtu.ichaoxingboard.data.InteractionResult
import cn.openwtu.ichaoxingboard.ui.theme.AppTheme
import org.json.JSONObject
import org.json.JSONTokener

@OptIn(ExperimentalMaterial3Api::class)
class VerificationActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private var finished = false
    private var mode = "interaction"
    private var kind = "task"
    private var initialUrl = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initialUrl = intent.getStringExtra("url") ?: "https://i.chaoxing.com"
        mode = intent.getStringExtra("mode") ?: "interaction"
        kind = intent.getStringExtra("kind") ?: "task"
        val title = intent.getStringExtra("title") ?: "学习通页面"
        setContent {
            AppTheme {
                var loading by remember { mutableStateOf(true) }
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text(title, maxLines = 1) },
                            navigationIcon = {
                                IconButton(onClick = { cancelAndFinish() }) { Icon(Icons.Default.Close, contentDescription = "关闭") }
                            },
                        )
                    },
                    bottomBar = {
                        Column {
                            Text(
                                if (mode == "interaction") "完成页面上的验证/操作后，若未自动识别，请点下方按钮继续。" else "完成登录或验证后点下方按钮返回。",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                            Button(
                                onClick = { captureAndFinish(true) },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            ) { Text("完成，继续") }
                        }
                    },
                ) { padding ->
                    AndroidView(
                        factory = { context ->
                            val view = WebView(context).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                injectCookies()
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        loading = false
                                        super.onPageFinished(view, url)
                                        maybeAutoFinish(url ?: initialUrl)
                                    }
                                }
                                loadUrl(initialUrl)
                            }
                            webView = view
                            view
                        },
                        modifier = Modifier.fillMaxSize().padding(padding),
                    )
                }
            }
        }
    }

    private fun injectCookies() {
        val cookies = App.instance.repository.client.cookies
        val manager = CookieManager.getInstance()
        for (host in listOf("https://chaoxing.com", "https://mooc1.chaoxing.com", "https://mooc1-api.chaoxing.com", "https://passport2.chaoxing.com", "https://i.chaoxing.com", "https://mooc2-ans.chaoxing.com")) {
            for ((name, value) in cookies) {
                runCatching { manager.setCookie(host, "$name=$value; Domain=.chaoxing.com; Path=/") }
            }
        }
        manager.flush()
    }

    private fun collectCookies(url: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        val manager = CookieManager.getInstance()
        val urls = listOf(url, "https://chaoxing.com", "https://mooc1.chaoxing.com", "https://mooc1-api.chaoxing.com", "https://passport2.chaoxing.com", "https://i.chaoxing.com", "https://mooc2-ans.chaoxing.com")
        for (u in urls) {
            val raw = manager.getCookie(u) ?: continue
            for (part in raw.split(';')) {
                val idx = part.indexOf('='); if (idx > 0) out[part.substring(0, idx).trim()] = part.substring(idx + 1).trim()
            }
        }
        return out
    }

    private fun maybeAutoFinish(url: String) {
        if (finished || webView == null) return
        webView.evaluateJavascript(
            "(function(){return JSON.stringify({url:location.href,html:document.documentElement.outerHTML,hasForm:!!document.querySelector('#submitTest'),host:location.hostname});})()"
        ) { raw ->
            val data = parseEval(raw) ?: return@evaluateJavascript
            val hasForm = data.optBoolean("hasForm", false)
            val host = data.optString("host", "")
            if (mode == "interaction" && hasForm) {
                // 考试入口滑块完成后页面会进入带 #submitTest 的答题页；把页面状态交给后端继续。
                finishWith(data.optString("url", url), data.optString("html", ""), true)
            } else if (mode == "login" && (host == "i.chaoxing.com" || host.endsWith(".chaoxing.com") && !host.startsWith("passport2"))) {
                // 登录成功跳转后自动返回；仍保留底部按钮作为兜底。
                finishWith(data.optString("url", url), data.optString("html", ""), true)
            }
        }
    }

    private fun captureAndFinish(recognized: Boolean) {
        if (finished || webView == null) return
        webView.evaluateJavascript(
            "(function(){return JSON.stringify({url:location.href,html:document.documentElement.outerHTML});})()"
        ) { raw ->
            val data = parseEval(raw)
            finishWith(data?.optString("url", webView.url ?: initialUrl) ?: (webView.url ?: initialUrl), data?.optString("html", "") ?: "", recognized)
        }
    }

    private fun parseEval(raw: String?): JSONObject? {
        if (raw == null) return null
        return runCatching {
            val value = JSONTokener(raw).nextValue()
            val text = when (value) {
                is String -> value
                is JSONObject -> value.toString()
                else -> raw.trim('"')
            }
            JSONObject(text)
        }.getOrNull()
    }

    private fun finishWith(url: String, html: String, recognized: Boolean) {
        if (finished) return
        finished = true
        val cookies = collectCookies(url)
        if (mode == "interaction") {
            App.instance.repository.submitInteraction(InteractionResult(url, html, cookies, recognized))
        } else if (mode == "login") {
            setResult(Activity.RESULT_OK, Intent().putExtra("cookiesJson", JSONObject(cookies).toString()).putExtra("url", url))
        }
        finish()
    }

    override fun onDestroy() {
        if (!finished && mode == "interaction") {
            runCatching { App.instance.repository.dismissInteraction() }
        }
        super.onDestroy()
        runCatching { CookieManager.getInstance().flush() }
    }

    private fun cancelAndFinish() {
        finished = true
        if (mode == "interaction") runCatching { App.instance.repository.dismissInteraction() }
        finish()
    }
}
