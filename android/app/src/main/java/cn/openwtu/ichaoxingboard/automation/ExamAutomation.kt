package cn.openwtu.ichaoxingboard.automation

import cn.openwtu.ichaoxingboard.chaoxing.ExamOption
import cn.openwtu.ichaoxingboard.chaoxing.ParsedExamQuestion
import cn.openwtu.ichaoxingboard.chaoxing.ParsedQuestion
import cn.openwtu.ichaoxingboard.chaoxing.cleanText
import cn.openwtu.ichaoxingboard.data.AutomationJob
import cn.openwtu.ichaoxingboard.data.InteractionRequest
import cn.openwtu.ichaoxingboard.data.InteractionResult
import cn.openwtu.ichaoxingboard.data.TaskItem
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.time.Duration

private const val EXAM_BASE = "https://mooc1.chaoxing.com"

private data class ExamSession(
    val courseId: String,
    val classId: String,
    val examId: String,
    val cpi: String,
    val openc: String,
    var lu: String,
    var rt: String,
    var enc: String,
    var referer: String,
    val enterAt: Long,
)

private fun encExam(v: String): String = URLEncoder.encode(v, "UTF-8")

private fun examQuestionType(page: ParsedExamQuestion): String {
    val values = page.options.map { it.value.lowercase() }
    if (page.typeName.contains("多选") || page.qtypeCode == "1") return "multiple"
    if (page.typeName.contains("判断") || page.qtypeCode == "3" || values.contains("true") || values.contains("false")) return "judgement"
    if (page.typeName.contains("填空") || page.qtypeCode == "2") return "completion"
    if (Regex("简答|问答|论述|主观").containsMatchIn(page.typeName) || page.qtypeCode == "4") return "shortanswer"
    return "single"
}

private fun examOptionsForAi(page: ParsedExamQuestion, type: String): List<String> {
    if (type == "completion" || type == "shortanswer") return emptyList()
    return page.options.mapIndexed { i, option ->
        val label = ('A' + i).toString()
        val fallback = when (option.value) { "true" -> "对"; "false" -> "错"; else -> option.value }
        "$label、${option.text.ifEmpty { fallback }}"
    }
}

private fun answerToExamValue(page: ParsedExamQuestion, type: String, answer: String): String {
    if (type == "judgement") {
        val raw = if (answer == "true") "true" else if (answer == "false") "false" else answer
        if (page.options.any { it.value == raw }) return raw
        val byText = if (raw == "true")
            page.options.firstOrNull { Regex("^(对|正确|是|√|true)$", RegexOption.IGNORE_CASE).matches(it.text.trim()) || Regex("^(true|对|正确)$", RegexOption.IGNORE_CASE).matches(it.value.trim()) }
        else page.options.firstOrNull { Regex("^(错|错误|否|×|false)$", RegexOption.IGNORE_CASE).matches(it.text.trim()) || Regex("^(false|错|错误)$", RegexOption.IGNORE_CASE).matches(it.value.trim()) }
        return byText?.value ?: raw
    }
    if (type == "completion" || type == "shortanswer") return answer
    val selected = answer.uppercase().mapNotNull { ch -> page.options.getOrNull(ch - 'A')?.value }
    return if (type == "multiple") selected.sorted().joinToString("") else selected.firstOrNull().orEmpty()
}

internal suspend fun AutomationEngine.processExam(job: AutomationJob, task: TaskItem, lastResult: InteractionResult? = null) {
    val url = URL(task.url.ifEmpty { task.detailUrl })
    val course = task.courseId?.let { repo.db.getCourse(it) }
    val query = { key: String -> Regex("[?&]$key=([^&]+)").find(url.query ?: "")?.groupValues?.get(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") } ?: "" }
    val courseId = query("courseId").ifEmpty { course?.sourceId.orEmpty() }
    val classId = query("classId").ifEmpty { query("clazzId").ifEmpty { course?.classId.orEmpty() } }
    val examId = query("taskrefId").ifEmpty { query("examId").ifEmpty { task.sourceId.removePrefix("exam:") } }
    val cpi = query("cpi").ifEmpty { course?.cpi.orEmpty() }
    if (courseId.isEmpty() || classId.isEmpty() || examId.isEmpty()) throw ManualRequired("考试任务缺少 courseId / classId / examId")
    val now = System.currentTimeMillis()
    task.startAt?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }?.let {
        if (it > now) throw ManualRequired("考试尚未开始")
    }
    task.deadline?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }?.let {
        if (it < now) throw ManualRequired("考试已截止")
    }

    log(job.id, "打开考试入口，读取考试说明")
    progress(job.id, 4)
    val notesUrl = "$EXAM_BASE/exam-ans/exam/test/examcode/examnotes?courseId=${encExam(courseId)}&classId=${encExam(classId)}&examId=${encExam(examId)}&cpi=${encExam(cpi)}"
    var first: ParsedExamQuestion? = null
    var referral = notesUrl
    var openc = ""
    if (lastResult != null && parseExamQuestionPage(lastResult.html, lastResult.url) != null) {
        first = parseExamQuestionPage(lastResult.html, lastResult.url)
        referral = lastResult.url
        openc = Regex("[?&]openc=([0-9a-f]+)", RegexOption.IGNORE_CASE).find(lastResult.url)?.groupValues?.get(1) ?: ""
        syncCookies(lastResult)
        log(job.id, "已从页面验证结果继续考试")
    } else {
        val notesRes = client.request(notesUrl)
        val notes = parseExamNotes(notesRes.text)
        if (notes == null) {
            val message = cleanText(notesRes.text).take(160)
            throw ManualRequired("考试入口不可进入：${message.ifEmpty { "未找到 startBtn/answerId" }}")
        }
        if (notes.captchaCheck == "1") {
            log(job.id, "考试入口需要滑块验证，打开页面供用户完成")
            val result = repo.requestInteraction(InteractionRequest(
                id = System.nanoTime(), jobId = job.id, taskId = task.id, kind = "exam_captcha",
                title = task.title, url = notesUrl, message = "请完成考试入口的滑块或手机验证，页面进入答题页后会自动继续",
            ))
            syncCookies(result)
            first = parseExamQuestionPage(result.html, result.url)
                ?: throw ManualRequired("页面验证已完成，但未检测到考试答题页，请确认已进入第一题后继续")
            referral = result.url
            openc = Regex("[?&]openc=([0-9a-f]+)", RegexOption.IGNORE_CASE).find(result.url)?.groupValues?.get(1) ?: ""
        } else {
            val checkUrl = "$EXAM_BASE/exam-ans/exam/test/examcheck?view=json&answerId=${encExam(notes.answerId)}&examId=${encExam(examId)}&classId=${encExam(classId)}&courseId=${encExam(courseId)}&cpi=${encExam(cpi)}&code=&sdlkey=&facekey=&captchavalidate=&_signcode="
            val check = client.request(checkUrl, headers = mapOf("Referer" to notesUrl, "X-Requested-With" to "XMLHttpRequest"))
            val checkJson = runCatching { JSONObject(check.text) }.getOrNull()
            if (checkJson?.optBoolean("status") != true || checkJson.optString("enc").isEmpty()) {
                throw ManualRequired("考试入口校验失败：${checkJson?.optString("msg") ?: cleanText(check.text).take(160)}")
            }
            val jump = URL(URL(notesUrl), notes.jumpTpl)
            val enc = checkJson.optString("enc")
            val target = if (jump.query?.contains("enc=?") == true) jump.toString().replace("enc=?", "enc=${encExam(enc)}") else "$jump&enc=${encExam(enc)}"
            val firstRes = client.request(target, headers = mapOf("Referer" to notesUrl))
            first = parseExamQuestionPage(firstRes.text, target) ?: throw ManualRequired("考试答题页解析失败：未找到题目表单")
            referral = target
            openc = Regex("[?&]openc=([0-9a-f]+)", RegexOption.IGNORE_CASE).find(target)?.groupValues?.get(1) ?: ""
        }
    }
    val page0 = first ?: throw ManualRequired("考试答题页解析失败")
    val session = ExamSession(courseId, classId, examId, cpi, openc, page0.encLastUpdateTime, page0.remainTime, page0.enc, referral, System.currentTimeMillis())
    log(job.id, "考试已进入，共 ${page0.total.takeIf { it > 0 } ?: "?"} 题，剩余 ${page0.remainTime.ifEmpty { "?" }} 秒")
    val autoSubmit = repo.config.ai.autoSubmit
    var page: ParsedExamQuestion? = page0
    var index = 0
    var lastPage: ParsedExamQuestion? = null
    while (page != null) {
        if (index > 500) throw ManualRequired("考试题目数量异常，已停止")
        index++
        val type = examQuestionType(page)
        val options = examOptionsForAi(page, type)
        val allowed = when (type) {
            "judgement" -> listOf("true", "false")
            "completion", "shortanswer" -> emptyList()
            else -> page.options.indices.map { ('A' + it).toString() }
        }
        val aiQ = ParsedQuestion(page.qid, type, page.stem.ifEmpty { "第 $index 题（考试）" }, options, page.images, index = index)
        log(job.id, "第 $index/${page0.total.takeIf { it > 0 } ?: "?"} 题：${page.stem.take(60)}")
        val answer = repo.ai.answerQuestion(aiQ, client, cn.openwtu.ichaoxingboard.ai.AiCallContext(job.id, task.id, task.title), allowed)
        if (answer.isEmpty()) throw ManualRequired("第 $index 题 AI 未能给出答案")
        val examAnswer = answerToExamValue(page, type, answer)
        var saved: SaveResult? = null
        for (retry in 0..2) {
            val result = saveExamPage(session, page, true, examAnswer)
            saved = result
            if (result.status == "success") break
            if (Regex("时间已用完|已提交").containsMatchIn(result.message)) throw ManualRequired("第 $index 题保存失败：${result.message}")
            if (retry < 2) delay(1500)
        }
        if (saved == null || saved.status != "success") throw ManualRequired("第 $index 题答案保存失败：${saved?.message ?: "未知响应"}")
        lastPage = page
        progress(job.id, (5 + (index * 80 / maxOf(page0.total, index))).coerceAtMost(85))
        if (page0.total > 0 && index >= page0.total) break
        delay(850)
        page = fetchExamQuestion(session, index)
        if (page == null) {
            if (page0.total > 0) throw ManualRequired("第 ${index + 1} 题拉取失败，答案仍保留在学习通草稿中")
            break
        }
    }
    val targetPage = lastPage ?: throw ManualRequired("考试没有可提交的题目")
    if (!autoSubmit) throw AwaitingSubmit("考试答案已逐题保存为草稿，等待手动交卷")
    log(job.id, "全部题目作答完成，正在交卷")
    submitExam(job, session, targetPage, index)
    progress(job.id, 100)
    repo.db.markTaskCompleted(task.id)
    log(job.id, "考试完成：共作答 $index 题并已交卷")
}

private suspend fun AutomationEngine.syncCookies(result: InteractionResult) {
    val merged = client.cookies.toMutableMap(); merged.putAll(result.cookies)
    client.setCookies(merged); repo.config.saveCookies(client.cookies)
}

private suspend fun fetchExamQuestion(session: ExamSession, start: Int, client: cn.openwtu.ichaoxingboard.chaoxing.ChaoxingClient): ParsedExamQuestion? {
    val params = "keyboardDisplayRequiresUserAction=1&getTheNextQuestion=1&courseId=${encExam(session.courseId)}&classId=${encExam(session.classId)}&tId=${encExam(session.examId)}&p=1&start=$start&remainTimeParam=${encExam(session.rt)}&relationAnswerLastUpdateTime=${encExam(session.lu)}&enc=${encExam(session.enc)}&monitorStatus=0&monitorOp=-1&examsystem=0&qbanksystem=0&qbankbackurl=&cpi=${encExam(session.cpi)}&openc=${encExam(session.openc)}&newMooc=true&webSnapshotMonitor=0"
    val res = client.request("$EXAM_BASE/exam-ans/exam/test/reVersionTestStartNew?$params", headers = mapOf("Referer" to session.referer))
    val page = parseExamQuestionPage(res.text, res.finalUrl)
    if (page != null) session.referer = res.finalUrl
    return page
}

private suspend fun AutomationEngine.fetchExamQuestion(session: ExamSession, start: Int): ParsedExamQuestion? =
    fetchExamQuestion(session, start, client)

private data class SaveResult(val status: String, val message: String, val submitted: Boolean)

private suspend fun AutomationEngine.saveExamPage(session: ExamSession, page: ParsedExamQuestion, tempSave: Boolean, answer: String? = null): SaveResult {
    val params = "classId=${encExam(page.fd["classId"] ?: session.classId)}&courseId=${encExam(page.fd["courseId"] ?: session.courseId)}&testPaperId=${encExam(page.fd["testPaperId"] ?: session.examId)}&testUserRelationId=${encExam(page.fd["testUserRelationId"] ?: "")}&cpi=${encExam(page.fd["cpi"] ?: session.cpi)}&tempSave=$tempSave&pos=&version=1"
    val form = linkedMapOf<String, String>()
    for ((key, original) in page.fields) {
        var value = original
        if (key == "tempSave") value = tempSave.toString()
        if (answer != null && (key == "answer${page.qid}" || key == "answers${page.qid}")) value = answer
        form[key] = value
    }
    if (answer != null) {
        val key = if (page.fields.any { it.first == "answer${page.qid}" }) "answer${page.qid}" else "answers${page.qid}"
        if (page.fields.none { it.first == key }) form[key] = answer
    }
    val res = client.request("$EXAM_BASE/exam-ans/exam/test/reVersionSubmitTestNew?$params", method = "POST", form = form, headers = mapOf("Referer" to page.pageUrl, "X-Requested-With" to "XMLHttpRequest"))
    val json = runCatching { JSONObject(res.text) }.getOrNull()
    val status = json?.optString("status") ?: ""
    val message = json?.optString("msg") ?: res.text.take(180)
    if (status == "success") {
        val parts = json?.optString("data")?.split("|") ?: emptyList()
        if (parts.size == 3) { session.lu = parts[0]; session.rt = parts[1]; session.enc = parts[2] }
    }
    val submitted = status in listOf("submitted", "forceSubmitted") || message.contains("提交成功")
    return SaveResult(status, message, submitted)
}

private suspend fun AutomationEngine.submitExam(job: AutomationJob, session: ExamSession, page: ParsedExamQuestion, index: Int) {
    var current = page
    for (attempt in 0..2) {
        val result = saveExamPage(session, current, false)
        if (result.submitted) { log(job.id, "考试已交卷"); return }
        if (Regex("10\\s*分钟").containsMatchIn(result.message)) {
            val wait = (605_000 - (System.currentTimeMillis() - session.enterAt)).coerceAtLeast(60_000)
            log(job.id, "服务端限制进入 10 分钟内禁止交卷，等待 ${wait / 1000} 秒")
            delay(wait)
            current = fetchExamQuestion(session, maxOf(0, index - 1)) ?: current
            continue
        }
        throw ManualRequired("交卷未成功：${result.message.ifEmpty { result.status }}")
    }
    throw ManualRequired("交卷重试后仍未成功")
}
