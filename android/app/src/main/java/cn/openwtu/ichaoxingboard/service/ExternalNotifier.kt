package cn.openwtu.ichaoxingboard.service

import cn.openwtu.ichaoxingboard.data.NotificationConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.Properties
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

object ExternalNotifier {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun send(config: NotificationConfig, title: String, body: String) {
        val jsonType = "application/json; charset=utf-8".toMediaType()
        val formType = "application/x-www-form-urlencoded; charset=utf-8".toMediaType()
        if (config.serverChanKey.isNotBlank()) {
            runCatching {
                val req = Request.Builder().url("https://sctapi.ftqq.com/${config.serverChanKey.trim()}.send")
                    .post("title=${java.net.URLEncoder.encode(title, "UTF-8")}&desp=${java.net.URLEncoder.encode(body, "UTF-8")}".toRequestBody(formType)).build()
                http.newCall(req).execute().close()
            }
        }
        if (config.wecomWebhook.isNotBlank()) {
            runCatching {
                val payload = JSONObject().put("msgtype", "text").put("text", JSONObject().put("content", "$title\n$body")).toString()
                val req = Request.Builder().url(config.wecomWebhook.trim()).post(payload.toRequestBody(jsonType)).build()
                http.newCall(req).execute().close()
            }
        }
        if (config.qmsgKey.isNotBlank()) {
            runCatching {
                val req = Request.Builder().url("https://qmsg.zendee.cn/send/${config.qmsgKey.trim()}")
                    .post("msg=${java.net.URLEncoder.encode("$title\n$body", "UTF-8")}".toRequestBody(formType)).build()
                http.newCall(req).execute().close()
            }
        }
        if (config.webhook.isNotBlank()) {
            runCatching {
                val payload = JSONObject().put("title", title).put("body", body).toString()
                val req = Request.Builder().url(config.webhook.trim()).post(payload.toRequestBody(jsonType)).build()
                http.newCall(req).execute().close()
            }
        }
        if (config.emailEnabled && config.emailHost.isNotBlank() && config.emailUser.isNotBlank() && config.emailTo.isNotBlank()) {
            runCatching {
                val props = Properties().apply {
                    put("mail.smtp.host", config.emailHost.trim())
                    put("mail.smtp.port", config.emailPort.toString())
                    put("mail.smtp.auth", "true")
                    put("mail.smtp.connectiontimeout", "10000")
                    put("mail.smtp.timeout", "15000")
                    if (config.emailSecure) {
                        put("mail.smtp.ssl.enable", "true")
                        put("mail.smtp.socketFactory.port", config.emailPort.toString())
                        put("mail.smtp.socketFactory.class", "javax.net.ssl.SSLSocketFactory")
                    } else {
                        put("mail.smtp.starttls.enable", "true")
                    }
                }
                val session = Session.getInstance(props, object : Authenticator() {
                    override fun getPasswordAuthentication() = PasswordAuthentication(config.emailUser.trim(), config.emailPass)
                })
                val message = MimeMessage(session).apply {
                    setFrom(InternetAddress(config.emailUser.trim()))
                    setRecipients(Message.RecipientType.TO, InternetAddress.parse(config.emailTo.trim()))
                    setSubject(title, "UTF-8")
                    setText(body, "UTF-8")
                }
                Transport.send(message)
            }
        }
    }
}
