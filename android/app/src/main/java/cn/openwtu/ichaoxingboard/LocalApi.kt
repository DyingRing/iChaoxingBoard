package cn.openwtu.ichaoxingboard

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/** 访问本机 127.0.0.1:8787 Node 后端的轻量 HTTP 工具。 */
object LocalApi {
    private const val BASE = "http://127.0.0.1:${NodeService.PORT}"

    fun get(path: String, timeoutMs: Int = 2500): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("Accept", "application/json")
                NodeService.bridgeToken.takeIf { it.isNotBlank() }?.let { setRequestProperty("X-Study-Bridge-Token", it) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
            }.orEmpty()
            if (code in 200..299) body else null
        } catch (_: Throwable) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    fun postJson(path: String, body: JSONObject, timeoutMs: Int = 4000): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                NodeService.bridgeToken.takeIf { it.isNotBlank() }?.let { setRequestProperty("X-Study-Bridge-Token", it) }
            }
            val payload = body.toString().toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(payload.size)
            connection.outputStream.use { it.write(payload) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
            }.orEmpty()
            if (code in 200..299) text else null
        } catch (_: Throwable) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}
