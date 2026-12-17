package cn.openwtu.ichaoxingboard.chaoxing

import cn.openwtu.ichaoxingboard.data.TimetableLesson
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CN_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

fun cleanText(value: String?): String {
    if (value.isNullOrBlank()) return ""
    return Jsoup.parseBodyFragment(value).text().replace('\u00a0', ' ').replace(Regex("\\s+"), " ").trim()
}

private fun parseLocalDateTime(raw: String): String? {
    val s = raw.trim().replace('年', '-').replace('月', '-').replace('日', ' ').replace('/', '-').replace('.', '-')
        .replace('：', ':').replace('时', ':').replace("分", "")
        .replace(Regex("\\s+"), " ").trim()
    val m = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})(?:\\s+(\\d{1,2}):?(\\d{1,2})?)?").find(s) ?: return null
    return runCatching {
        val date = LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        val hour = m.groupValues[4].toIntOrNull() ?: 23
        val minute = m.groupValues[5].toIntOrNull() ?: 59
        date.atTime(LocalTime.of(hour, minute)).atZone(CN_ZONE).toInstant().toString()
    }.getOrNull()
}

fun parseDeadline(text: String?): String? {
    if (text.isNullOrBlank()) return null
    val cleaned = cleanText(text)
    val full = Regex("20\\d{2}[-/.年]\\d{1,2}[-/.月]\\d{1,2}日?(?:[ T]+(?:\\d{1,2})[:：时](?:\\d{1,2})(?:[:：分]\\d{1,2})?)?")
    val candidates = mutableListOf<Pair<Int, String>>()
    for (m in full.findAll(cleaned)) {
        val iso = parseLocalDateTime(m.value)
        if (iso != null) candidates.add(m.range.first to iso)
    }
    if (candidates.isEmpty()) {
        val md = Regex("(?<!\\d)(\\d{1,2})[-/月](\\d{1,2})日?\\s+(\\d{1,2})[:：](\\d{1,2})")
        val now = Instant.now()
        val year = now.atZone(CN_ZONE).year
        for (m in md.findAll(cleaned)) {
            var iso = parseLocalDateTime("$year-${m.groupValues[1]}-${m.groupValues[2]} ${m.groupValues[3]}:${m.groupValues[4]}")
            if (iso != null && Instant.parse(iso).isBefore(now.minusSeconds(180L * 86400))) {
                iso = parseLocalDateTime("${year + 1}-${m.groupValues[1]}-${m.groupValues[2]} ${m.groupValues[3]}:${m.groupValues[4]}")
            }
            if (iso != null) candidates.add(m.range.first to iso)
        }
    }
    if (candidates.isEmpty()) return null
    fun score(item: Pair<Int, String>): Int {
        val window = cleaned.substring(maxOf(0, item.first - 18), item.first).lowercase()
        return when {
            Regex("截止|截至|deadline").containsMatchIn(window) -> 3
            Regex("结束|expire|endtime").containsMatchIn(window) -> 1
            else -> 0
        }
    }
    val max = candidates.maxOf { score(it) }
    val pool = if (max > 0) candidates.filter { score(it) == max } else candidates
    return pool.sortedByDescending { it.second }.firstOrNull()?.second
}

fun extractDeadlineFromHtml(html: String): DeadlineInfo {
    val text = cleanText(html)
    val dateExpr = "((?:20\\d{2}[-/.年])?\\d{1,2}[-/.月]\\d{1,2}日?\\s*\\d{1,2}[:：]\\d{1,2})"
    val startMatch = Regex("(?:开始时间|考试开始)[:：]?\\s*$dateExpr").find(text)
    val endMatch = Regex("(?:截止时间|结束时间)[:：]?\\s*$dateExpr").find(text)
    var startAt = startMatch?.groupValues?.get(1)?.let { parseDeadline(it) }
    var deadline = endMatch?.groupValues?.get(1)?.let { parseDeadline(it) }
    val compact = html.replace(Regex("\\s+"), " ")
    if (deadline == null) {
        val m = Regex("(?:endTime|end_time|deadline|examEndTime)[\"']?\\s*[:=]\\s*[\"']?(\\d{10,13})").find(compact)
        if (m != null) deadline = timestampToIso(m.groupValues[1].toLong())
    }
    if (startAt == null) {
        val m = Regex("(?:startTime|start_time|examStartTime)[\"']?\\s*[:=]\\s*[\"']?(\\d{10,13})").find(compact)
        if (m != null) startAt = timestampToIso(m.groupValues[1].toLong())
    }
    if (deadline == null) deadline = parseDeadline(text)
    return DeadlineInfo(startAt, deadline)
}

private fun timestampToIso(value: Long): String = Instant.ofEpochMilli(if (value < 1_000_000_000_000L) value * 1000 else value).toString()

fun parseTaskResultFromHtml(html: String): TaskResultInfo {
    val text = cleanText(html)
    var score: Double? = null
    val patterns = listOf(
        Regex("(?:最终成绩|最终得分)\\s*[：:]?\\s*(\\d+(?:\\.\\d+)?)\\s*分?"),
        Regex("(?:本次成绩|本次得分)\\s*[：:]?\\s*(\\d+(?:\\.\\d+)?)\\s*分?"),
        Regex("(?:作业报告|学习报告)\\s*[：:]?\\s*(\\d+(?:\\.\\d+)?)\\s*分"),
        Regex("(?:我的成绩|作业成绩|考试成绩|总成绩|成绩|得分)\\s*[：:]?\\s*(\\d+(?:\\.\\d+)?)\\s*分?"),
    )
    for (pattern in patterns) {
        val m = pattern.find(text)
        if (m != null) { score = m.groupValues[1].toDoubleOrNull(); break }
    }
    val submitted = Regex("(?:提交时间|交卷时间|完成时间)\\s*[：:]\\s*(20\\d{2}[-/.年]\\d{1,2}[-/.月]\\d{1,2}日?\\s+\\d{1,2}[:：]\\d{1,2})").find(text)
    return TaskResultInfo(score, submitted?.groupValues?.get(1)?.let { parseDeadline(it) })
}

fun parseCourseList(json: JSONObject): List<ParsedCourse> {
    val out = mutableListOf<ParsedCourse>()
    val seen = mutableSetOf<String>()
    val channels = json.optJSONArray("channelList") ?: return out
    for (i in 0 until channels.length()) {
        val channel = channels.optJSONObject(i) ?: continue
        val content = channel.optJSONObject("content") ?: continue
        val course = content.optJSONObject("course") ?: continue
        val data = course.optJSONArray("data") ?: continue
        for (j in 0 until data.length()) {
            val item = data.optJSONObject(j) ?: continue
            val courseId = item.optString("id").trim()
            val classId = content.optString("id", item.optString("classid")).trim()
            if (courseId.isEmpty() || classId.isEmpty()) continue
            if (!seen.add("$courseId:$classId")) continue
            out.add(ParsedCourse(
                courseId = courseId, classId = classId,
                name = item.optString("name", content.optString("name", "未命名课程")),
                teacher = item.optString("teacherfactor", ""), cpi = content.optString("cpi", ""),
                enc = content.optString("enc", ""), coverUrl = item.optString("imageurl", ""),
            ))
        }
    }
    return out
}

fun parseCoursePoints(html: String): List<CoursePoint> {
    val doc = Jsoup.parse(html)
    val out = mutableListOf<CoursePoint>()
    for (el in doc.select("div.chapter_unit li div[id^=cur]")) {
        val id = el.id().removePrefix("cur")
        if (id.isEmpty()) continue
        val title = cleanText(el.selectFirst("a.clicktitle")?.text() ?: el.selectFirst(".clicktitle")?.attr("title") ?: "")
        if (title.isEmpty()) continue
        val jobCount = el.selectFirst("input.knowledgeJobCount")?.attr("value")?.toIntOrNull() ?: 1
        val hint = cleanText(el.selectFirst("span.bntHoverTips")?.text() ?: "")
        val locked = hint.contains("解锁") || el.text().contains("需解锁")
        val completed = hint.contains("已完成") || el.select(".orange, .complete, .icon_Completed").isNotEmpty()
        out.add(CoursePoint(id, title, jobCount, completed, locked, hint.ifEmpty { if (completed) "已完成" else "未完成" }))
    }
    return out
}

private fun parseMArg(html: String): JSONObject? {
    val inline = html.replace(Regex("\\s+"), " ")
    val regex = Regex("mArg\\s*=\\s*\\{")
    var match = regex.find(inline)
    while (match != null) {
        val start = match.range.first + match.value.length - 1
        var depth = 0
        var inString = false
        var quote = '\u0000'
        var escaped = false
        var i = start
        while (i < inline.length) {
            val ch = inline[i]
            if (inString) {
                if (escaped) escaped = false
                else if (ch == '\\') escaped = true
                else if (ch == quote) inString = false
                i++
                continue
            }
            if (ch == '"' || ch == '\'') { inString = true; quote = ch; i++; continue }
            if (ch == '{') depth++
            if (ch == '}') {
                depth--
                if (depth == 0) {
                    val slice = inline.substring(start, i + 1)
                    val parsed = runCatching { JSONObject(slice) }.getOrNull()
                    if (parsed != null && parsed.optJSONArray("attachments") != null) return parsed
                    break
                }
            }
            i++
        }
        match = regex.find(inline, match.range.last + 1)
    }
    return null
}

private fun isTruthy(value: Any?): Boolean = when (value) {
    is Boolean -> value
    is Number -> value.toInt() != 0
    else -> listOf("true", "1", "yes", "y", "passed").contains(value?.toString()?.lowercase())
}

private fun JSONObject.optStringOrNull(name: String): String? = if (has(name) && !isNull(name)) optString(name) else null

fun parseChapterCards(html: String): ChapterCards {
    if (html.contains("章节未开放")) return ChapterCards(emptyList(), JSONObject(), true, false)
    val mArg = parseMArg(html) ?: return ChapterCards(emptyList(), JSONObject(), false, html.contains("暂无任务点"))
    val defaults = mArg.optJSONObject("defaults") ?: JSONObject()
    val jobs = mutableListOf<ChapterJob>()
    val attachments = mArg.optJSONArray("attachments") ?: JSONArray()
    for (i in 0 until attachments.length()) {
        val card = attachments.optJSONObject(i) ?: continue
        if (isTruthy(card.opt("isPassed"))) continue
        val prop = card.optJSONObject("property") ?: JSONObject()
        var type = card.optString("type", prop.optString("type", "")).lowercase()
        val isLive = type.contains("live") || prop.optStringOrNull("liveId") != null || prop.optStringOrNull("streamName") != null ||
            prop.optString("type", "").lowercase().contains("live") || prop.optString("resourceType", "").lowercase().contains("live")
        type = when {
            isLive -> "live"
            type == "video" -> "video"
            type == "audio" -> "audio"
            type == "document" -> "document"
            type == "workid" -> "work"
            type == "read" -> "read"
            card.isNull("job") -> "read"
            else -> type
        }
        val name = prop.optString("name", prop.optString("title", when (type) {
            "live" -> "直播任务"; "read" -> "阅读任务"; "work" -> "章节测验"; else -> "章节任务"
        }))
        val jobObj = card.optJSONObject("job")
        val jobid = card.optString("jobid", jobObj?.optString("jobid", "") ?: card.optString("id", ""))
        if (jobid.isEmpty() && card.isNull("job") && card.optString("id").isEmpty() && type != "read") continue
        jobs.add(ChapterJob(
            type = type, jobid = jobid, name = name, passed = false,
            objectid = card.optString("objectId", prop.optString("objectid", "")),
            otherinfo = card.optString("otherInfo", card.optString("otherinfo", "")),
            jtoken = card.optString("jtoken", ""), aid = card.optString("aid", ""),
            mid = card.optString("mid", ""), enc = card.optString("enc", ""), raw = card,
        ))
    }
    return ChapterCards(jobs, defaults, false, false)
}

private fun absoluteChaoxing(data: String): String {
    if (data.isEmpty()) return ""
    if (data.startsWith("http://") || data.startsWith("https://")) return data
    return "https://mooc1-api.chaoxing.com${if (data.startsWith("/")) "" else "/"}$data"
}

private fun queryParam(url: String, vararg names: String): String {
    val uri = runCatching { URI(url) }.getOrNull() ?: return ""
    val query = uri.rawQuery ?: return ""
    val map = query.split('&').mapNotNull {
        val idx = it.indexOf('='); if (idx < 0) null else it.substring(0, idx) to it.substring(idx + 1)
    }.toMap()
    for (name in names) map[name]?.let { return java.net.URLDecoder.decode(it, "UTF-8") }
    return ""
}

fun parseWorkList(html: String): List<ParsedMobileTask> {
    val doc = Jsoup.parse(html)
    val out = mutableListOf<ParsedMobileTask>()
    val seen = mutableSetOf<String>()
    for (el in doc.select("li[onclick*=goTask]")) {
        val data = el.attr("data")
        if (data.isEmpty()) continue
        val url = absoluteChaoxing(data)
        val title = cleanText(el.selectFirst("p")?.text() ?: el.selectFirst("[aria-label]")?.attr("aria-label")?.replace(Regex("^作业名称"), "") ?: "未命名作业")
        val status = cleanText(el.selectFirst(".status")?.text() ?: Regex("作业状态([^所]+)").find(el.selectFirst("[aria-label]")?.attr("aria-label") ?: "")?.groupValues?.get(1) ?: "")
        val courseText = cleanText(el.select("div[role=option] > span").last()?.text() ?: "").removePrefix("《").removeSuffix("》")
        val courseId = queryParam(url, "courseId")
        val classId = queryParam(url, "classId", "clazzId")
        var workId = queryParam(url, "workId", "taskrefId", "activeId")
        if (workId.isEmpty()) workId = "$courseId-$title"
        if (!seen.add(workId)) continue
        out.add(ParsedMobileTask("work:$workId", "homework", title, status, courseId, classId, url, courseText))
    }
    return out
}

fun parseExamList(html: String): List<ParsedMobileTask> {
    val doc = Jsoup.parse(html)
    val out = mutableListOf<ParsedMobileTask>()
    val seen = mutableSetOf<String>()
    for (el in doc.select("li[onclick*=goTask]")) {
        val data = el.attr("data")
        if (data.isEmpty()) continue
        val url = absoluteChaoxing(data)
        val courseId = queryParam(url, "courseId")
        val classId = queryParam(url, "classId", "clazzId")
        val examId = queryParam(url, "taskrefId", "examId")
        if (examId.isEmpty() || !seen.add(examId)) continue
        val title = cleanText(el.selectFirst("dt")?.text() ?: el.selectFirst(".ks_text dt, .ks_text p")?.text() ?: el.attr("title").ifEmpty { "未命名考试" })
        val status = cleanText(el.selectFirst(".ks_state")?.text() ?: Regex("考试状态[：:]([^;；]+)").find(el.attr("aria-label"))?.groupValues?.get(1) ?: "")
        out.add(ParsedMobileTask("exam:$examId", "exam", title, status, courseId, classId, url, ""))
    }
    return out
}

fun parseCurriculum(json: JSONObject, requestedWeek: Int? = null): TimetableData {
    val data = json.optJSONObject("data") ?: JSONObject()
    val cur = data.optJSONObject("curriculum") ?: JSONObject()
    val baseTimes = mutableListOf<String>()
    cur.optJSONArray("lessonTimeConfigArray")?.let { for (i in 0 until it.length()) baseTimes.add(it.optString(i)) }
    val campusTimes = cur.optJSONArray("campusLessonTimeConfigArray")
    val maxWeek = (cur.optInt("maxWeek", 25)).coerceIn(1, 60)
    val currentWeek = cur.optInt("currentWeek", 1).coerceAtLeast(1)
    val lessons = mutableListOf<TimetableLesson>()
    val rows = data.optJSONArray("lessonArray") ?: JSONArray()
    for (i in 0 until rows.length()) {
        val row = rows.optJSONObject(i) ?: continue
        val extend = row.optJSONObject("extend")
        val campus = extend?.optString("campus", "") ?: ""
        var times = baseTimes
        if (campusTimes != null) {
            for (j in 0 until campusTimes.length()) {
                val group = campusTimes.optJSONObject(j) ?: continue
                if (group.optString("name") == campus) {
                    val cfg = group.optJSONArray("timeConfig")
                    if (cfg != null && cfg.length() > 0) {
                        val converted = mutableListOf<String>(); for (k in 0 until cfg.length()) converted.add(cfg.optString(k))
                        times = converted; break
                    }
                }
            }
        }
        val startPeriod = row.optInt("beginNumber", 1).coerceAtLeast(1)
        val length = row.optInt("length", 1).coerceAtLeast(1)
        val endPeriod = startPeriod + length - 1
        val first = times.getOrNull(startPeriod - 1) ?: ""
        val last = times.getOrNull(endPeriod - 1) ?: first
        val startTime = first.substringBefore("-").ifEmpty { "08:00" }
        val endTime = last.substringAfter("-", first.substringAfter("-", startTime)).ifEmpty { startTime }
        val rawWeeks = row.optString("weeks", "").split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it > 0 }
        val week = row.optInt("weeks", requestedWeek ?: currentWeek).takeIf { it > 0 } ?: (requestedWeek ?: currentWeek)
        val day = row.optInt("dayOfWeek", 1).coerceIn(1, 7)
        lessons.add(TimetableLesson(
            id = "${row.optString("lessonId", row.optString("id", "${row.optString("name")}-$startPeriod-$day"))}:$day:$startPeriod:${row.optString("location")}",
            courseName = row.optString("name", row.optString("displayCourseName", "未命名课程")),
            teacher = row.optString("teacherName", ""), room = row.optString("location", row.optString("onlineLocation", row.optString("place", ""))),
            dayOfWeek = day, startPeriod = startPeriod, endPeriod = endPeriod, startTime = startTime, endTime = endTime,
            weeks = rawWeeks.ifEmpty { listOf(week) }, campus = campus,
        ))
    }
    return TimetableData(null, currentWeek, maxWeek, mergeTimetable(lessons))
}

fun mergeTimetable(lessons: List<TimetableLesson>): List<TimetableLesson> {
    val map = LinkedHashMap<String, TimetableLesson>()
    for (lesson in lessons) {
        val key = "${lesson.courseName}|${lesson.teacher}|${lesson.room}|${lesson.dayOfWeek}|${lesson.startPeriod}|${lesson.endPeriod}|${lesson.campus}"
        val existing = map[key]
        if (existing != null) map[key] = existing.copy(weeks = (existing.weeks + lesson.weeks).distinct().sorted())
        else map[key] = lesson.copy(weeks = lesson.weeks.distinct().sorted())
    }
    return map.values.toList()
}
