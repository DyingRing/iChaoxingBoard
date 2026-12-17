package cn.openwtu.ichaoxingboard.chaoxing

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import cn.openwtu.ichaoxingboard.data.LoginResult
import cn.openwtu.ichaoxingboard.data.TimetableLesson
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class ChaoxingException(message: String, val status: Int? = null) : Exception(message)
class AuthException(message: String, val needsInteraction: Boolean = true) : Exception(message)

data class HttpResult(
    val status: Int,
    val finalUrl: String,
    val text: String,
    val contentType: String = "",
)

data class BinaryData(val bytes: ByteArray, val contentType: String)

/**
 * 独立 Android 版学习通会话：不使用任何桌面后端。
 * Cookie 保存在内存，登录/验证完成后由上层写入 SecureStore。
 */
class ChaoxingClient(
    initialCookies: Map<String, String> = emptyMap(),
    private val minIntervalMs: Long = 320,
) {
    val cookies: MutableMap<String, String> = initialCookies.toMutableMap()
    var uid: String = cookies["_uid"] ?: cookies["UID"] ?: ""
        private set
    private var lastRequestAt = 0L

    private val http = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun setCookies(values: Map<String, String>) {
        cookies.clear(); cookies.putAll(values)
        uid = cookies["_uid"] ?: cookies["UID"] ?: uid
    }

    fun cookieHeader(): String = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    private fun absorbCookies(lines: List<String>) {
        for (line in lines) {
            val pair = line.substringBefore(';')
            val idx = pair.indexOf('=')
            if (idx > 0) cookies[pair.substring(0, idx).trim()] = pair.substring(idx + 1).trim()
        }
        uid = cookies["_uid"] ?: cookies["UID"] ?: uid
    }

    private suspend fun throttle() {
        val wait = lastRequestAt + minIntervalMs - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        lastRequestAt = System.currentTimeMillis()
    }

    suspend fun request(
        url: String,
        method: String = "GET",
        form: Map<String, String>? = null,
        headers: Map<String, String> = emptyMap(),
        mobile: Boolean = false,
        allowRedirect: Boolean = true,
        maxRedirects: Int = 6,
        timeoutMs: Long = 30_000,
    ): HttpResult = withContext(Dispatchers.IO) {
        var currentUrl = url
        var currentMethod = method.uppercase()
        var currentForm = form
        for (redirect in 0..(if (allowRedirect) maxRedirects else 0)) {
            throttle()
            val requestBuilder = Request.Builder().url(currentUrl)
                .header("User-Agent", if (mobile) UA_MOBILE else UA_DESKTOP)
                .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
            val cookie = cookieHeader(); if (cookie.isNotEmpty()) requestBuilder.header("Cookie", cookie)
            headers.forEach { (k, v) -> requestBuilder.header(k, v) }
            if (currentMethod == "POST") {
                val encoded = currentForm?.entries?.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" } ?: ""
                requestBuilder.post(encoded.toRequestBody("application/x-www-form-urlencoded; charset=UTF-8".toMediaType()))
            }
            val call = http.newCall(requestBuilder.build())
            val response = runCatching { call.execute() }
                .getOrElse { throw ChaoxingException("请求学习通失败：${it.message}") }
            val res = response
            absorbCookies(res.headers("Set-Cookie"))
            val code = res.code
            if (code in listOf(301, 302, 303, 307, 308)) {
                if (!allowRedirect || redirect >= maxRedirects) {
                    val type = res.header("content-type") ?: ""
                    res.close()
                    return@withContext HttpResult(code, currentUrl, "", type)
                }
                val location = res.header("Location") ?: throw ChaoxingException("学习通返回无 Location 的重定向（$code）", code)
                res.close()
                currentUrl = java.net.URL(java.net.URL(currentUrl), location).toString()
                if (code == 303) { currentMethod = "GET"; currentForm = null }
                if (currentUrl.contains("passport2.chaoxing.com") && !url.contains("passport2")) {
                    throw AuthException("学习通登录已失效，需要重新验证")
                }
                continue
            }
            if (code == 429) throw ChaoxingException("学习通限流（429），请稍后再试", 429)
            if (code >= 500) throw ChaoxingException("学习通服务异常（HTTP $code）", code)
            val type = res.header("content-type") ?: ""
            val body = res.body?.bytes() ?: ByteArray(0)
            val text = String(body, Charsets.UTF_8)
            res.close()
            return@withContext HttpResult(code, currentUrl, text, type)
        }
        throw ChaoxingException("重定向次数过多")
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    suspend fun login(username: String, password: String): LoginResult {
        cookies.clear(); uid = ""
        val loginPage = "https://passport2.chaoxing.com/login?fid=&newversion=true&refer=https%3A%2F%2Fi.chaoxing.com"
        runCatching { request(loginPage) }
        val form = linkedMapOf(
            "uname" to username,
            "password" to encryptPassword(password),
            "fid" to "-1",
            "refer" to "https%3A%2F%2Fi.chaoxing.com",
            "t" to "true",
            "forbidotherlogin" to "0",
            "validate" to "",
            "doubleFactorLogin" to "0",
            "independentId" to "0",
        )
        val res = try {
            request(
                "https://passport2.chaoxing.com/fanyalogin", method = "POST", form = form,
                headers = mapOf("Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8", "X-Requested-With" to "XMLHttpRequest"),
                allowRedirect = false, maxRedirects = 0,
            )
        } catch (e: AuthException) {
            return LoginResult(false, "登录需要验证码或安全验证", needsInteraction = true, interactionUrl = loginPage)
        }
        val payload = runCatching { JSONObject(res.text) }.getOrNull()
            ?: return LoginResult(false, "登录需要验证码或安全验证", needsInteraction = true, interactionUrl = loginPage)
        val ok = payload.opt("status")?.toString()?.lowercase() in listOf("true", "1")
        if (!ok) {
            val msg = payload.optString("msg", payload.optString("msg2", payload.optString("message", "账号或密码不正确")))
            return LoginResult(false, "学习通登录失败：$msg", needsInteraction = true, interactionUrl = loginPage)
        }
        runCatching { request("https://i.chaoxing.com/base") }
        uid = cookies["_uid"] ?: cookies["UID"] ?: ""
        if (uid.isEmpty()) {
            runCatching { request("https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1", allowRedirect = false) }
            uid = cookies["_uid"] ?: cookies["UID"] ?: ""
        }
        if (uid.isEmpty() && cookies.isEmpty()) return LoginResult(false, "登录成功但未获取到会话 Cookie", true, loginPage)
        return LoginResult(true, "登录成功")
    }

    companion object {
        private const val UA_DESKTOP = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val UA_MOBILE = "Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val AES_KEY = "u2oh6Vu^HWe4_AES"

        fun encryptPassword(password: String): String {
            val key = SecretKeySpec(AES_KEY.toByteArray(Charsets.UTF_8), "AES")
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.ENCRYPT_MODE, key, IvParameterSpec(AES_KEY.toByteArray(Charsets.UTF_8)))
            return Base64.encodeToString(cipher.doFinal(password.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        }
    }

    suspend fun validateSession(): Boolean {
        return try {
            val res = request("https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1", allowRedirect = false)
            res.status < 300 && (res.text.contains("channelList") || res.text.contains("\"course\""))
        } catch (_: Exception) { false }
    }

    suspend fun fetchCourses(): List<ParsedCourse> {
        val res = request("https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1", allowRedirect = false)
        if (res.status >= 300) throw AuthException("学习通登录已失效，需要重新登录")
        val json = runCatching { JSONObject(res.text) }.getOrElse { throw ChaoxingException("课程列表接口返回格式异常") }
        val courses = parseCourseList(json)
        if (courses.isEmpty() && !validateSession()) throw AuthException("学习通登录已失效，需要重新登录")
        return courses
    }

    suspend fun fetchCoursePoints(course: ParsedCourse): List<CoursePoint> {
        val url = "https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/studentcourse?courseid=${enc(course.courseId)}&clazzid=${enc(course.classId)}&cpi=${enc(course.cpi.ifEmpty { "0" })}&ut=s"
        val res = request(url)
        if (res.text.contains("passport2.chaoxing.com")) throw AuthException("学习通登录已失效，需要重新登录")
        return parseCoursePoints(res.text)
    }

    suspend fun fetchChapterJobs(course: ParsedCourse, knowledgeId: String): ChapterCards {
        val allJobs = mutableListOf<ChapterJob>()
        var defaults = JSONObject()
        for (num in 0..3) {
            val url = "https://mooc1.chaoxing.com/mooc-ans/knowledge/cards?clazzid=${enc(course.classId)}&courseid=${enc(course.courseId)}&knowledgeid=${enc(knowledgeId)}&ut=s&cpi=${enc(course.cpi.ifEmpty { "0" })}&v=2025-0424-1038-3&mooc2=1&num=$num"
            val res = request(url)
            val parsed = parseChapterCards(res.text)
            if (parsed.notOpen) return parsed
            if (parsed.jobs.isEmpty() && num == 0 && parsed.emptyPage) return ChapterCards(emptyList(), JSONObject(), false, true)
            for (key in parsed.defaults.keys()) defaults.put(key, parsed.defaults.opt(key))
            for (job in parsed.jobs) {
                if (allJobs.none { it.type == job.type && it.jobid == job.jobid }) allJobs.add(job)
            }
        }
        return ChapterCards(allJobs, defaults, false, false)
    }

    suspend fun fetchWorkAndExam(): List<ParsedMobileTask> {
        val works = request("https://mooc1-api.chaoxing.com/work/stu-work")
        val exams = request("https://mooc1-api.chaoxing.com/exam-ans/exam/phone/examcode")
        return parseWorkList(works.text) + parseExamList(exams.text)
    }

    suspend fun fetchTaskDetail(detailUrl: String): TaskDetailInfo {
        val res = request(detailUrl)
        val dates = extractDeadlineFromHtml(res.text)
        val result = parseTaskResultFromHtml(res.text)
        return TaskDetailInfo(dates.startAt, dates.deadline, result.score, result.completedAt, cleanText(res.text).take(2000))
    }

    suspend fun openCourse(course: ParsedCourse): Map<String, String> {
        val url = "https://mooc1.chaoxing.com/visit/stucoursemiddle?courseid=${enc(course.courseId)}&clazzid=${enc(course.classId)}&vc=1&cpi=${enc(course.cpi.ifEmpty { "0" })}"
        val res = request(url)
        fun pick(pattern: String, fallback: String): String = Regex(pattern, RegexOption.IGNORE_CASE).find(res.text)?.groupValues?.get(1) ?: fallback
        return mapOf(
            "url" to res.finalUrl,
            "enc" to pick("enc\\s*:\\s*['\"]([0-9a-f]{16,})['\"]", "").ifEmpty { pick("[?&]enc=([0-9a-f]{16,})", "") },
            "openc" to pick("openc\\s*:\\s*['\"]([0-9a-f]{16,})['\"]", "").ifEmpty { pick("[?&]openc=([0-9a-f]{16,})", "") },
            "cpi" to pick("cpi\\s*:\\s*['\"](\\d+)['\"]", course.cpi).ifEmpty { course.cpi },
        )
    }

    suspend fun fetchTimetable(): TimetableData {
        val base = "https://kb.chaoxing.com/curriculum/getMyLessons"
        val seedRes = request(base)
        val seed = runCatching { JSONObject(seedRes.text) }.getOrElse { throw ChaoxingException("课表接口返回格式异常") }
        val result = seed.opt("result")?.toString()
        if (result != "1" && result != "true") throw ChaoxingException("课表接口返回失败：${seed.optString("msg", "未知错误")}")
        val cur = seed.optJSONObject("data")?.optJSONObject("curriculum") ?: JSONObject()
        val maxWeek = cur.optInt("maxWeek", 25).coerceIn(1, 60)
        val currentWeek = cur.optInt("currentWeek", 1).coerceAtLeast(1)
        val all = mutableListOf<TimetableLesson>()
        all.addAll(parseCurriculum(seed, null).lessons)
        for (week in 1..maxWeek) {
            val res = request("$base?week=$week&curTime=${System.currentTimeMillis()}")
            val json = runCatching { JSONObject(res.text) }.getOrNull() ?: continue
            val r = json.opt("result")?.toString()
            if (r == "1" || r == "true") all.addAll(parseCurriculum(json, week).lessons)
        }
        val termStart = cur.optLong("firstWeekDate", 0L)
        return TimetableData(
            termStart = if (termStart > 0) java.time.Instant.ofEpochMilli(termStart).toString() else null,
            currentWeek = currentWeek, maxWeek = maxWeek, lessons = mergeTimetable(all),
        )
    }

    suspend fun fetchActivities(course: ParsedCourse): List<ParsedActivity> {
        val url = "https://mobilelearn.chaoxing.com/v2/apis/active/student/activelist?fid=0&courseId=${enc(course.courseId)}&classId=${enc(course.classId)}&showNotStartedActive=0&_=${System.currentTimeMillis()}"
        val res = runCatching { request(url, mobile = true) }.getOrNull() ?: return emptyList()
        val json = runCatching { JSONObject(res.text) }.getOrNull() ?: return emptyList()
        val arr = json.optJSONObject("data")?.optJSONArray("activeList") ?: return emptyList()
        val out = mutableListOf<ParsedActivity>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optString("id")
            if (id.isEmpty()) continue
            out.add(ParsedActivity(
                id = id,
                title = item.optString("nameOne").ifEmpty { item.optString("nameTwo").ifEmpty { item.optString("nameFour", "课堂活动 $id") } },
                type = item.optString("nameOne").ifEmpty { item.optString("type", "activity") },
                status = item.optInt("status", 0), startAt = item.optLong("startTime", 0), endAt = item.optLong("endTime", 0),
            ))
        }
        return out
    }

    suspend fun fetchNotices(course: ParsedCourse): List<ParsedNotice> {
        val opened = openCourse(course)
        val query = "courseId=${enc(course.courseId)}&classId=${enc(course.classId)}&ut=s&enc=${enc(opened["enc"] ?: "")}&cpi=${enc(opened["cpi"] ?: course.cpi)}&openc=${enc(opened["openc"] ?: "")}"
        val res = runCatching {
            request("https://mooc1.chaoxing.com/mooc-ans/schoolCourseInfo/getNotifyList?$query", headers = mapOf("Referer" to (opened["url"] ?: "https://mooc1.chaoxing.com/"), "X-Requested-With" to "XMLHttpRequest"))
        }.getOrNull() ?: return emptyList()
        val doc = org.jsoup.Jsoup.parse(res.text)
        val out = mutableListOf<ParsedNotice>()
        for (a in doc.select("a[href]")) {
            val title = cleanText(a.text())
            val href = a.attr("href")
            if (title.length < 3 || Regex("查看|更多|返回|登录").containsMatchIn(title)) continue
            if (!Regex("notify|detail|info|view", RegexOption.IGNORE_CASE).containsMatchIn(href)) continue
            val url = runCatching { java.net.URL(java.net.URL("https://mooc1.chaoxing.com/"), href).toString() }.getOrNull() ?: continue
            val id = java.security.MessageDigest.getInstance("SHA-1").digest("$title:$url".toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
            if (out.none { it.id == id }) out.add(ParsedNotice(id, title, url))
        }
        return out.take(30)
    }

    suspend fun fetchCourseRanking(course: ParsedCourse): RankingInfo? {
        val mainUrl = "https://mooc1.chaoxing.com/visit/stucoursemiddle?courseid=${enc(course.courseId)}&clazzid=${enc(course.classId)}&vc=1&cpi=${enc(course.cpi.ifEmpty { "0" })}"
        val main = request(mainUrl)
        val mainDoc = org.jsoup.Jsoup.parse(main.text)
        var statHref = ""
        for (a in mainDoc.select("a[href]")) {
            val href = a.attr("href")
            if (cleanText(a.text()) == "统计" || href.contains("statistics-std")) { statHref = href; break }
        }
        if (statHref.isEmpty()) statHref = mainDoc.selectFirst("[href*=statistics-std]")?.attr("href") ?: return null
        val statUrl = runCatching { java.net.URL(java.net.URL(main.finalUrl.ifEmpty { "https://mooc1.chaoxing.com" }), statHref).toString() }.getOrNull() ?: return null
        val stats = request(statUrl, headers = mapOf("Referer" to main.finalUrl))
        val statDoc = org.jsoup.Jsoup.parse(stats.text)
        val form = statDoc.selectFirst("#knowledgeform") ?: return null
        val action = form.attr("action").takeIf { it.isNotBlank() } ?: return null
        val actionUrl = runCatching { java.net.URL(java.net.URL(statUrl), action).toString() }.getOrNull() ?: return null
        val params = form.select("input[name]").associate { it.attr("name") to it.attr("value") }.toMutableMap()
        val bodyText = cleanText(statDoc.body().text())
        val total = Regex("学生总人数\\s*[（(]\\s*(\\d+)\\s*[）)]").find(bodyText)?.groupValues?.get(1)?.toIntOrNull()
        params["rank"] = "0"; params["pageSize"] = "30"; params["pageNum"] = "1"
        val query = params.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        val url = actionUrl + (if (actionUrl.contains("?")) "&" else "?") + query
        val dataRes = request(url, headers = mapOf("Referer" to statUrl, "X-Requested-With" to "XMLHttpRequest"))
        val dataDoc = org.jsoup.Jsoup.parse(dataRes.text)
        val info = cleanText(dataDoc.selectFirst("#myinfo")?.attr("value") ?: "")
        if (info.isEmpty()) return null
        val rank = Regex("我的排名\\s*[：:]\\s*(\\d+)\\s*名").find(info)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val pair = Regex("任务完成数\\s*[：:]\\s*(\\d+)\\s*/\\s*(\\d+)").find(info)
        fun num(pattern: String): Int? = Regex(pattern).find(info)?.groupValues?.get(1)?.toIntOrNull()
        return RankingInfo(
            rank = rank, total = total,
            taskDone = pair?.groupValues?.get(1)?.toIntOrNull(), taskTotal = pair?.groupValues?.get(2)?.toIntOrNull(),
            discussions = num("讨论数\\s*[：:]\\s*(\\d+)"), visits = num("章节学习次数\\s*[：:]\\s*(\\d+)"),
            studyDays = num("学习天数\\s*[：:]\\s*(\\d+)"),
        )
    }

    suspend fun fetchBinary(url: String): BinaryData = withContext(Dispatchers.IO) {
        var currentUrl = url
        for (redirect in 0..4) {
            throttle()
            val builder = Request.Builder().url(currentUrl)
                .header("User-Agent", UA_DESKTOP)
                .header("Accept", "image/avif,image/webp,image/png,image/svg+xml,image/*,*/*;q=0.8")
                .header("Referer", "https://mooc1.chaoxing.com/")
            val cookie = cookieHeader(); if (cookie.isNotEmpty()) builder.header("Cookie", cookie)
            val response = runCatching { http.newCall(builder.build()).execute() }
                .getOrElse { throw ChaoxingException("图片下载失败：${it.message}") }
            val res = response
            absorbCookies(res.headers("Set-Cookie"))
            if (res.code in listOf(301, 302, 303, 307, 308)) {
                val location = res.header("Location") ?: throw ChaoxingException("图片重定向缺少地址", res.code)
                res.close()
                currentUrl = java.net.URL(java.net.URL(currentUrl), location).toString(); continue
            }
            if (res.code >= 400) throw ChaoxingException("图片下载失败（HTTP ${res.code}）", res.code)
            val bytes = res.body?.bytes() ?: ByteArray(0)
            if (bytes.size > 8 * 1024 * 1024) throw ChaoxingException("题目图片超过 8MB 限制")
            val type = (res.header("content-type") ?: "").substringBefore(';').trim().lowercase()
            res.close()
            return@withContext BinaryData(bytes, type.ifEmpty { sniffImageType(bytes) })
        }
        throw ChaoxingException("图片重定向次数过多")
    }

    private fun sniffImageType(bytes: ByteArray): String {
        fun startsWith(vararg b: Int): Boolean = bytes.size >= b.size && b.indices.all { (bytes[it].toInt() and 0xff) == b[it] }
        return when {
            startsWith(0x89, 0x50, 0x4e, 0x47) -> "image/png"
            startsWith(0xff, 0xd8, 0xff) -> "image/jpeg"
            startsWith(0x47, 0x49, 0x46) -> "image/gif"
            startsWith(0x52, 0x49, 0x46, 0x46) -> "image/webp"
            startsWith(0x42, 0x4d) -> "image/bmp"
            else -> "application/octet-stream"
        }
    }
}
