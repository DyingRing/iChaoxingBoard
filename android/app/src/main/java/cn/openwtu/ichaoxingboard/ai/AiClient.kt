package cn.openwtu.ichaoxingboard.ai

import android.content.ContentValues
import android.util.Base64
import cn.openwtu.ichaoxingboard.chaoxing.ChaoxingClient
import cn.openwtu.ichaoxingboard.chaoxing.ParsedQuestion
import cn.openwtu.ichaoxingboard.data.AiConfig
import cn.openwtu.ichaoxingboard.data.AppConfig
import cn.openwtu.ichaoxingboard.data.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit

data class AiCallContext(
    val jobId: Long? = null,
    val taskId: String? = null,
    val taskTitle: String = "",
    val modelOverride: String? = null,
)

class AiClient(
    private val db: AppDatabase,
    private val config: AppConfig,
    private val filesDir: File,
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    fun isConfigured(): Boolean = config.ai.let { it.enabled && it.apiKey.isNotBlank() && it.endpoint.isNotBlank() }

    suspend fun askAi(
        questions: List<ParsedQuestion>,
        client: ChaoxingClient?,
        mode: String = "answer",
        ctx: AiCallContext = AiCallContext(),
    ): Map<String, String> {
        val cfg = config.ai
        if (!cfg.enabled || cfg.apiKey.isBlank() || cfg.endpoint.isBlank()) {
            throw IllegalStateException("自动答题需要 AI，但尚未配置 AI 接口")
        }
        val endpoint = cfg.endpoint.trimEnd('/')
        val model = ctx.modelOverride ?: cfg.model.ifEmpty { "deepseek-flash" }
        val out = linkedMapOf<String, String>()
        val groups = mutableListOf<List<ParsedQuestion>>()
        var textBatch = mutableListOf<ParsedQuestion>()
        for (q in questions) {
            if (q.images.isNotEmpty()) {
                if (textBatch.isNotEmpty()) { groups.add(textBatch); textBatch = mutableListOf() }
                groups.add(listOf(q))
            } else textBatch.add(q)
        }
        if (textBatch.isNotEmpty()) groups.add(textBatch)

        for (group in groups) {
            val started = System.currentTimeMillis()
            val imageDataUrls = mutableListOf<String>()
            val imageFiles = mutableListOf<String>()
            val traceImages = mutableMapOf<String, JSONArray>()
            val payloadQuestions = JSONArray()
            for (q in group) {
                val loaded = mutableListOf<String>()
                val qTraceImages = JSONArray()
                var failed = 0
                for (url in q.images.take(6)) {
                    try {
                        val dataUrl = questionImageDataUrl(client, url)
                        val file = saveTraceImage(dataUrl)
                        loaded.add(dataUrl); imageFiles.add(file)
                        qTraceImages.put(JSONObject().put("url", url).put("file", file))
                    } catch (_: Exception) { failed++ }
                }
                if (q.images.isNotEmpty() && loaded.isEmpty()) throw IllegalStateException("题目含图片，但图片下载失败或格式/大小不支持")
                traceImages[q.id] = qTraceImages
                val startIndex = imageDataUrls.size
                imageDataUrls.addAll(loaded)
                val obj = JSONObject()
                    .put("id", q.id).put("type", q.type)
                    .put("title", q.title.ifEmpty { "（图片题）" })
                    .put("options", JSONArray(if (q.options.isEmpty()) listOf("（选项以图片为准）") else q.options))
                if ((mode == "review" || mode == "arbitrate") && q.draftAnswer != null) obj.put("draftAnswer", q.draftAnswer)
                if (mode == "arbitrate" && q.candidateAnswer != null) obj.put("candidateAnswer", q.candidateAnswer)
                if (q.images.isNotEmpty()) {
                    val idx = JSONArray(); for (i in loaded.indices) idx.put(startIndex + i)
                    obj.put("imageIndexes", idx)
                    if (failed > 0) obj.put("imageLoadFailed", failed)
                }
                payloadQuestions.put(obj)
            }
            var userText = payloadQuestions.toString()
            if (imageDataUrls.isNotEmpty()) userText += "\n\n已附带 ${imageDataUrls.size} 张题目图片，图片按 imageIndexes 的顺序排列（第一张编号为 0）。请查看图片里的题干、选项和公式后再作答。"
            val userContent: Any = if (imageDataUrls.isEmpty()) userText else JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", userText))
                for (url in imageDataUrls) put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", url).put("detail", "high")))
            }
            val base = JSONObject()
                .put("model", model).put("temperature", 0.1)
                .put("thinking", JSONObject().put("type", "enabled"))
                .put("messages", JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", buildSystemPrompt(mode)))
                    put(JSONObject().put("role", "user").put("content", userContent))
                })
            val response = callWithJsonFallback(endpoint, cfg.apiKey, base)
            val json = response.json
            val message = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message") ?: JSONObject()
            val rawContent = message.opt("content")?.let { value ->
                when (value) {
                    is String -> value
                    is JSONArray -> (0 until value.length()).joinToString("") { i -> value.optJSONObject(i)?.optString("text", "") ?: value.optString(i) }
                    else -> value.toString()
                }
            } ?: ""
            val content = rawContent.replace(Regex("```json|```", RegexOption.IGNORE_CASE), "").trim()
            val reasoning = message.optString("reasoning_content", "")
            val finishReason = json.optJSONArray("choices")?.optJSONObject(0)?.optString("finish_reason")
            val usage = json.optJSONObject("usage") ?: JSONObject()
            val usedModel = json.optString("model", model)
            var parsed: Any? = parseJsonOrArray(content)
            val parsedItems = mutableListOf<JSONObject>()
            when (parsed) {
                is JSONArray -> for (i in 0 until parsed.length()) parsed.optJSONObject(i)?.let { parsedItems.add(it) }
                is JSONObject -> {
                    val answers = parsed.optJSONArray("answers")
                    if (answers != null) {
                        for (i in 0 until answers.length()) answers.optJSONObject(i)?.let { parsedItems.add(it) }
                    } else if (parsed.has("id") && parsed.has("answer")) parsedItems.add(parsed)
                }
            }
            val parseError = if (parsedItems.isEmpty()) "AI 返回内容不是可解析的 JSON：${content.take(160)}" else null
            val answerById = parsedItems.associate { it.optString("id") to it.optString("answer") }
            val duration = System.currentTimeMillis() - started
            val traceRequest = base.toString()
            val traceResponse = json.toString()
            for (q in group) {
                val values = ContentValues().apply {
                    put("job_id", ctx.jobId); put("task_id", ctx.taskId); put("task_title", ctx.taskTitle); put("mode", mode)
                    put("question_index", q.index); put("question_id", q.id); put("question_type", q.type)
                    put("question_title", q.title); put("options_json", JSONArray(q.options).toString())
                    put("images_json", traceImages[q.id]?.toString() ?: "[]")
                    put("draft_answer", q.draftAnswer); put("answer", answerById[q.id]); put("raw_answer", answerById[q.id])
                    put("model", usedModel); put("reasoning", reasoning); put("content", rawContent)
                    put("request_json", traceRequest); put("response_json", traceResponse)
                    put("usage_json", usage.toString()); put("finish_reason", finishReason); put("error", parseError)
                    put("created_at", Instant.now().toString()); put("duration_ms", duration)
                }
                db.insertTrace(values)
            }
            if (parsedItems.isEmpty()) {
                if (mode == "review") continue
                throw IllegalStateException(parseError ?: "AI 返回内容无法解析")
            }
            for (item in parsedItems) {
                val id = item.optString("id"); val ans = item.optString("answer")
                if (id.isNotEmpty() && item.has("answer")) out[id] = ans
            }
        }
        return out
    }

    private data class HttpJson(val status: Int, val text: String, val json: JSONObject)

    private suspend fun callWithJsonFallback(endpoint: String, apiKey: String, base: JSONObject): HttpJson = withContext(Dispatchers.IO) {
        fun call(useJsonFormat: Boolean): HttpJson {
            val payload = JSONObject(base.toString())
            if (useJsonFormat) payload.put("response_format", JSONObject().put("type", "json_object"))
            val req = Request.Builder().url("$endpoint/chat/completions")
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            val res = http.newCall(req).execute()
            val text = res.body?.string() ?: ""
            val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            return HttpJson(res.code, text, json)
        }
        var result = call(true)
        if (result.status == 400) result = call(false)
        if (result.status !in 200..299) throw IllegalStateException("AI 接口返回 HTTP ${result.status}：${result.text.take(180)}")
        result
    }

    private fun parseJsonOrArray(text: String): Any? {
        runCatching { return JSONObject(text) }
        runCatching { return JSONArray(text) }
        val obj = Regex("\\{[\\s\\S]*\\}").find(text)?.value
        val arr = Regex("\\[[\\s\\S]*\\]").find(text)?.value
        runCatching { if (arr != null) return JSONArray(arr) }
        runCatching { if (obj != null) return JSONObject(obj) }
        return null
    }

    suspend fun answerQuestion(
        question: ParsedQuestion,
        client: ChaoxingClient?,
        ctx: AiCallContext = AiCallContext(),
        allowedValues: List<String> = question.options.mapIndexed { i, _ -> ('A' + i).toString() },
    ): String {
        val mode = if (question.type == "multiple") "multiple" else "answer"
        fun normalized(raw: String) = normalizeAnswer(raw, question.type, allowedValues)
        var answer = normalized(askAi(listOf(question), client, mode, ctx)[question.id] ?: "")
        if (answer.isEmpty()) answer = normalized(askAi(listOf(question), client, mode, ctx)[question.id] ?: "")
        if (question.type == "multiple" && answer.length < 2) {
            val retry = normalized(askAi(listOf(question), client, mode, ctx)[question.id] ?: "")
            if (retry.length >= 2) answer = retry else if (retry.length == 1) answer = retry
        }
        return answer
    }

    private suspend fun questionImageDataUrl(client: ChaoxingClient?, url: String): String {
        if (url.startsWith("data:image/")) {
            if (url.length > 5 * 1024 * 1024) throw IllegalArgumentException("图片过大")
            return url
        }
        if (client == null) throw IllegalStateException("缺少可下载图片的登录会话")
        val bin = client.fetchBinary(url)
        if (bin.bytes.size > 4 * 1024 * 1024) throw IllegalArgumentException("图片过大")
        if (!bin.contentType.startsWith("image/")) throw IllegalArgumentException("图片格式不支持")
        return "data:${bin.contentType};base64,${Base64.encodeToString(bin.bytes, Base64.NO_WRAP)}"
    }

    private fun saveTraceImage(dataUrl: String): String {
        val match = Regex("^data:image/([a-zA-Z0-9.+-]+);base64,(.+)$").find(dataUrl) ?: return ""
        val rawType = match.groupValues[1].lowercase()
        val ext = when (rawType) { "jpeg" -> "jpg"; "svg+xml" -> "svg"; else -> rawType }
        val bytes = Base64.decode(match.groupValues[2], Base64.NO_WRAP)
        val dir = File(filesDir, "ai-traces/media").apply { mkdirs() }
        val filename = "${java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }}.$ext"
        val file = java.io.File(dir, filename)
        if (!file.exists()) file.writeBytes(bytes)
        return "ai-traces/media/$filename"
    }

}

fun normalizeAnswer(raw: String, type: String, allowedValues: List<String> = emptyList()): String {
    val text = raw.trim()
    if (text.isEmpty()) return ""
    if (type == "completion" || type == "shortanswer" || type == "unknown") return text
    if (type == "judgement") {
        if (Regex("^(true|对|正确|是|√|1|a)(?:[。.,，、\\s]|$)", RegexOption.IGNORE_CASE).containsMatchIn(text)) return "true"
        if (Regex("^(false|错|错误|否|×|0|b)(?:[。.,，、\\s]|$)", RegexOption.IGNORE_CASE).containsMatchIn(text)) return "false"
        return ""
    }
    val allowed = allowedValues.map { it.uppercase() }.filter { it.length == 1 && it[0] in 'A'..'Z' }.toSet()
    val letters = text.uppercase().toList().filter { it in 'A'..'Z' && it.toString() in allowed }.distinct()
    return if (type == "multiple") letters.sorted().joinToString("") else (letters.firstOrNull()?.toString() ?: "")
}
