package cn.openwtu.ichaoxingboard.automation

import cn.openwtu.ichaoxingboard.chaoxing.ChapterJob
import cn.openwtu.ichaoxingboard.chaoxing.CoursePoint
import cn.openwtu.ichaoxingboard.chaoxing.HomeworkQuestion
import cn.openwtu.ichaoxingboard.chaoxing.HomeworkWork
import cn.openwtu.ichaoxingboard.chaoxing.OptionItem
import cn.openwtu.ichaoxingboard.chaoxing.ParsedExamQuestion
import cn.openwtu.ichaoxingboard.chaoxing.ParsedExamNotes
import cn.openwtu.ichaoxingboard.chaoxing.ExamOption
import cn.openwtu.ichaoxingboard.chaoxing.FontDecoder
import cn.openwtu.ichaoxingboard.chaoxing.ParsedQuestion
import cn.openwtu.ichaoxingboard.chaoxing.QuizParsed
import cn.openwtu.ichaoxingboard.chaoxing.cleanText
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.json.JSONObject
import java.net.URL

private const val IMAGE_BASE = "https://mooc1.chaoxing.com/mooc-ans/"

fun normalizeImageUrl(src: String): String? {
    val raw = src.trim()
    if (raw.isEmpty() || raw.startsWith("javascript:", true)) return null
    if (raw.startsWith("data:image/", true)) return raw
    if (raw.startsWith("data:", true)) return null
    val url = if (raw.startsWith("//")) "https:$raw" else raw
    return runCatching {
        val resolved = URL(URL(IMAGE_BASE), url).toString()
        if (resolved.startsWith("http://") || resolved.startsWith("https://")) resolved else null
    }.getOrNull()
}

fun extractImageUrls(root: Element): List<String> {
    val out = LinkedHashSet<String>()
    for (img in root.select("img")) {
        val w = img.attr("width").toIntOrNull() ?: 0
        val h = img.attr("height").toIntOrNull() ?: 0
        if ((w in 1..16) || (h in 1..16)) continue
        val src = img.attr("data-src").ifBlank { img.attr("data-original").ifBlank { img.attr("src") } }
        normalizeImageUrl(src)?.let { out.add(it) }
    }
    for (el in root.select("[style*=url]")) {
        Regex("""url\(["']?([^"')]+)["']?\)""").findAll(el.attr("style")).forEach {
            normalizeImageUrl(it.groupValues[1])?.let { url -> out.add(url) }
        }
    }
    return out.take(8)
}

fun parseQuizQuestions(html: String): QuizParsed {
    val doc = Jsoup.parse(html)
    val hasSecret = Regex("id=[\"']cxSecretStyle[\"']", RegexOption.IGNORE_CASE).containsMatchIn(html)
    fun decodeText(value: String): String = if (hasSecret) FontDecoder.decode(html, value).text else value
    val form = doc.selectFirst("form") ?: throw ManualRequired("未找到答题表单")
    val reviewAnswers = form.select(".correctAnswerBx .answerCon, .myAnswerBx .answerCon").count { cleanText(it.text()).isNotEmpty() }
    if (reviewAnswers > 0) throw ManualRequired("该测验已提交并显示答案，学习通不允许在这里重复提交")
    val fields = linkedMapOf<String, String>()
    for (input in form.select("input[name]")) {
        val name = input.attr("name")
        if (name.isNotEmpty() && !name.contains("answer")) fields[name] = input.attr("value")
    }
    val answers = linkedMapOf<String, String>()
    val questions = mutableListOf<ParsedQuestion>()
    val typeMap = mapOf("0" to "single", "1" to "multiple", "2" to "completion", "3" to "judgement", "4" to "shortanswer")
    val typeToCode = mapOf("single" to "0", "multiple" to "1", "completion" to "2", "judgement" to "3", "shortanswer" to "4", "unknown" to "")
    fun detectType(label: String, classText: String, code: String): String {
        if (label.contains("多选")) return "multiple"
        if (label.contains("单选")) return "single"
        if (label.contains("判断")) return "judgement"
        if (label.contains("填空")) return "completion"
        if (Regex("简答|问答|程序题|编程题").containsMatchIn(label)) return "shortanswer"
        typeMap[code]?.let { return it }
        if (Regex("ans-[a-z]+").containsMatchIn(classText)) return "single"
        return "unknown"
    }
    var nodes = form.select("div.TiMu.singleQuesId")
    if (nodes.isEmpty()) nodes = form.select("div.singleQuesId")
    for (node in nodes) {
        val isNewLayout = node.hasClass("TiMu")
        val id = node.attr("data").ifBlank { node.selectFirst(".TiMu")?.attr("data") ?: "" }
        var typeCode = if (isNewLayout) "" else (node.selectFirst("div.TiMu")?.attr("data") ?: "")
        val titleEl = node.selectFirst("div.Zy_TItle")
        val label = decodeText(cleanText(titleEl?.selectFirst(".colorShallow, .newZy_TItle")?.text() ?: ""))
        if (!isNewLayout && typeCode.isEmpty()) typeCode = node.selectFirst("div.TiMu")?.attr("data") ?: ""
        val images = mutableListOf<String>()
        titleEl?.let { images.addAll(extractImageUrls(it)) }
        val rawTitle = decodeText(cleanText(titleEl?.text() ?: ""))
        val title = rawTitle.ifEmpty { if (images.isNotEmpty()) "第 ${questions.size + 1} 题（图片题）" else "" }
        val type = detectType(label.ifEmpty { title }, node.attr("class"), typeCode)
        if (typeCode.isEmpty()) typeCode = typeToCode[type] ?: ""
        val options = mutableListOf<String>()
        for (li in node.select("ul li")) {
            val t = decodeText(cleanText(li.attr("aria-label").ifBlank { li.text() }))
            if (t.isNotEmpty()) options.add(t)
            images.addAll(extractImageUrls(li))
        }
        options.sort()
        if (id.isEmpty()) continue
        questions.add(ParsedQuestion(id, type, title, options, images.distinct().take(8)))
        for (input in node.select("input[name*=answer], textarea[name*=answer], select[name*=answer]")) {
            val name = input.attr("name")
            if (name.contains(id) && name !in answers) answers[name] = input.attr("value")
        }
        if (typeCode.isNotEmpty()) answers["answertype$id"] = typeCode
        if ("answer$id" !in answers) answers["answer$id"] = ""
    }
    fields["answerwqbid"] = questions.joinToString("") { "${it.id}," }
    return QuizParsed(fields, questions, answers)
}

fun parseHomeworkPage(html: String): HomeworkQuestion {
    val doc = Jsoup.parse(html)
    val hasSecret = Regex("id=[\"']cxSecretStyle[\"']", RegexOption.IGNORE_CASE).containsMatchIn(html)
    fun decodeText(value: String): String = if (hasSecret) FontDecoder.decode(html, value).text else value
    val formEl = doc.selectFirst("#submitTest") ?: throw ManualRequired("作业页没有找到作答表单")
    val qtypeCode = doc.selectFirst("#questionDataType")?.attr("value") ?: ""
    val qtype = when (qtypeCode) {
        "0" -> "single"; "1" -> "multiple"; "3" -> "judgement"
        else -> throw ManualRequired("当前作业是暂不支持的题型（type=$qtypeCode），需要人工作答")
    }
    val qid = doc.selectFirst("#questionId")?.attr("value") ?: ""
    val index = (doc.selectFirst("#index")?.attr("value") ?: "0").toIntOrNull() ?: 0
    val countText = cleanText(doc.selectFirst(".spancard b")?.text() ?: "")
    val total = Regex("(\\d+)\\s*/\\s*(\\d+)").find(countText)?.groupValues?.get(2)?.toIntOrNull() ?: 0
    if (qid.isEmpty() || total == 0) throw ManualRequired("无法识别当前作业的题号或总题数")
    val titleEl = doc.selectFirst(".timuStyle")
    val images = mutableListOf<String>()
    titleEl?.let { images.addAll(extractImageUrls(it)) }
    val rawTitle = decodeText(cleanText(titleEl?.text() ?: ""))
    val options = mutableListOf<OptionItem>()
    for (el in doc.select(".Answer")) {
        if (qtype == "judgement") {
            val marker = el.selectFirst(".check") ?: continue
            val value = marker.attr("data").lowercase()
            if (value != "true" && value != "false") continue
            val letter = marker.text().trim().uppercase().ifEmpty { if (value == "true") "A" else "B" }
            val text = decodeText(cleanText(el.text())).replace(Regex("^${Regex.escape(letter)}\\s*"), "").trim()
            options.add(OptionItem(letter, text, value))
        } else {
            val marker = el.selectFirst(if (qtype == "multiple") ".dxcheck" else ".choose") ?: continue
            val letter = marker.attr("orichoice").uppercase()
            if (letter.isEmpty()) continue
            val text = decodeText(cleanText(el.text())).replace(Regex("^${Regex.escape(letter)}\\s*"), "").trim()
            options.add(OptionItem(letter, text))
        }
        images.addAll(extractImageUrls(el))
    }
    if (options.size < 2) throw ManualRequired("未解析到作业选项")
    val title = rawTitle.ifEmpty { if (images.isNotEmpty()) "第 ${index + 1} 题（图片题）" else "" }
    val answerInput = formEl.selectFirst(".answerInput") ?: throw ManualRequired("未找到当前题的答案字段")
    val answerField = answerInput.attr("name").ifBlank { answerInput.attr("id") }
    if (answerField.isEmpty()) throw ManualRequired("未找到当前题的答案字段")
    val savedAnswer = answerInput.attr("value").trim()
    val form = linkedMapOf<String, String>()
    for (input in formEl.select("input[name]")) {
        val name = input.attr("name")
        if (name.isNotEmpty() && name != answerField) form[name] = input.attr("value")
    }
    val work = HomeworkWork(
        courseId = doc.selectFirst("#courseId")?.attr("value") ?: "",
        classId = doc.selectFirst("#classId")?.attr("value") ?: "",
        workId = doc.selectFirst("#workRelationId")?.attr("value") ?: "",
        workAnswerId = doc.selectFirst("#workRelationAnswerId")?.attr("value") ?: "",
        knowledgeid = doc.selectFirst("#knowledgeid")?.attr("value") ?: "",
        enc = doc.selectFirst("#enc")?.attr("value") ?: "",
    )
    return HomeworkQuestion(index, total, qid, qtype, title, options, images.distinct().take(8), savedAnswer, answerField, form, work)
}

fun parseExamNotes(html: String): ParsedExamNotes? {
    val doc = Jsoup.parse(html)
    val answerId = doc.selectFirst("#answerId")?.attr("value") ?: ""
    val button = doc.selectFirst("#startBtn")
    val jump = button?.attr("data")?.ifBlank { button.attr("href") } ?: ""
    if (answerId.isEmpty() || jump.isEmpty()) return null
    return ParsedExamNotes(
        answerId = answerId, jumpTpl = jump,
        captchaCheck = doc.selectFirst("#captchaCheck")?.attr("value") ?: "0",
        captchaId = doc.selectFirst("#captchaCaptchaId")?.attr("value") ?: "",
    )
}

fun parseExamQuestionPage(html: String, pageUrl: String): ParsedExamQuestion? {
    val doc = Jsoup.parse(html)
    val hasSecret = Regex("id=[\"']cxSecretStyle[\"']", RegexOption.IGNORE_CASE).containsMatchIn(html)
    fun decodeText(value: String): String = if (hasSecret) FontDecoder.decode(html, value).text else value
    val form = doc.selectFirst("form#submitTest") ?: return null
    val fields = mutableListOf<Pair<String, String>>()
    for (input in form.select("input[name]")) fields.add(input.attr("name") to input.attr("value"))
    val fd = fields.toMap()
    val qid = fd["questionId"] ?: return null
    val stem = decodeText(cleanText(doc.selectFirst("h3.mark_name")?.text() ?: ""))
    val options = mutableListOf<ExamOption>()
    for (span in doc.select("span[data][qid]")) {
        val value = span.attr("data")
        if (value.isEmpty()) continue
        var option = span.nextElementSibling()
        while (option != null && !(option.hasClass("answer_p"))) option = option.nextElementSibling()
        if (option == null) option = span.parent()?.selectFirst("div.answer_p")
        val text = decodeText(cleanText(option?.text() ?: span.text()))
        options.add(ExamOption(value, text))
    }
    val total = Regex("题量\\s*[:：]\\s*(\\d+)").find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    return ParsedExamQuestion(
        pageUrl, fields, fd, qid, fd["type$qid"] ?: "", fd["typeName$qid"] ?: "", stem,
        options, extractImageUrls(form), total,
        fd["remainTime"] ?: "", fd["encLastUpdateTime"] ?: "", fd["enc"] ?: "",
    )
}
