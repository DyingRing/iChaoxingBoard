package cn.openwtu.ichaoxingboard.automation

import cn.openwtu.ichaoxingboard.chaoxing.ChaoxingClient
import cn.openwtu.ichaoxingboard.chaoxing.ChapterCards
import cn.openwtu.ichaoxingboard.chaoxing.ChapterJob
import cn.openwtu.ichaoxingboard.chaoxing.CoursePoint
import cn.openwtu.ichaoxingboard.chaoxing.HomeworkQuestion
import cn.openwtu.ichaoxingboard.chaoxing.HomeworkWork
import cn.openwtu.ichaoxingboard.chaoxing.ParsedCourse
import cn.openwtu.ichaoxingboard.chaoxing.ParsedQuestion
import cn.openwtu.ichaoxingboard.chaoxing.cleanText
import cn.openwtu.ichaoxingboard.ai.normalizeAnswer
import cn.openwtu.ichaoxingboard.data.AiConfig
import cn.openwtu.ichaoxingboard.data.AppRepository
import cn.openwtu.ichaoxingboard.data.AutomationJob
import cn.openwtu.ichaoxingboard.data.Course
import cn.openwtu.ichaoxingboard.data.InteractionRequest
import cn.openwtu.ichaoxingboard.data.InteractionResult
import cn.openwtu.ichaoxingboard.data.TaskItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant

class AutomationEngine(internal val repo: AppRepository) {
    private val db = repo.db
    internal val client: ChaoxingClient get() = repo.client

    internal fun log(jobId: Long, line: String) {
        db.updateJob(jobId, message = line.take(180), logLine = line)
    }

    internal fun progress(jobId: Long, value: Int) {
        db.updateJob(jobId, progress = value.coerceIn(0, 100))
    }

    suspend fun processNext(): Boolean {
        val job = db.listJobs(500).filter { it.status == "queued" }.minByOrNull { it.id } ?: return false
        db.updateJob(job.id, status = "running", message = "执行中", progress = 0)
        log(job.id, "开始执行")
        var lastResult: InteractionResult? = null
        var interactionTries = 0
        while (true) {
            try {
                processJob(job, lastResult)
                db.updateJob(job.id, status = "completed", progress = 100, message = "已完成")
                log(job.id, "任务完成")
                repo.notify("success", "自动化完成", job.title, job.taskId)
                if (repo.config.general.autoPlanEnabled) runCatching { repo.buildPlan() }
                return true
            } catch (e: AwaitingSubmit) {
                db.updateJob(job.id, status = "awaiting_submit", message = e.message ?: "等待手动提交")
                log(job.id, "等待手动提交：${e.message}")
                repo.notify("info", "答案已保存，等待手动提交", "${job.title}：${e.message}", job.taskId)
                return true
            } catch (e: HumanInteractionRequired) {
                if (interactionTries++ >= 4) {
                    db.updateJob(job.id, status = "awaiting_interaction", message = "等待用户在页面完成验证")
                    return true
                }
                log(job.id, "需要页面交互：${e.detail}")
                db.updateJob(job.id, status = "awaiting_interaction", message = e.detail.take(180))
                val result = repo.requestInteraction(InteractionRequest(
                    id = System.nanoTime(), jobId = job.id, taskId = job.taskId, kind = e.kind,
                    title = e.title, url = e.url, message = e.detail,
                ))
                lastResult = result
                importInteraction(result)
                if (result.recognized) {
                    val task = job.taskId?.let { db.getTask(it) }
                    if (task == null || task.completed) {
                        db.updateJob(job.id, status = "completed", progress = 100, message = "已通过页面完成")
                        return true
                    }
                    db.updateJob(job.id, status = "running", message = "继续执行")
                    continue
                }
                // 用户确认但页面没有给出可自动识别的状态：先同步一次，再重试当前作业。
                runCatching { repo.syncAll() }
                val task = job.taskId?.let { db.getTask(it) }
                if (task?.completed == true) {
                    db.updateJob(job.id, status = "completed", progress = 100, message = "已通过页面完成")
                    return true
                }
                db.updateJob(job.id, status = "queued", message = "已返回，等待继续自动化")
                return true
            } catch (e: ManualRequired) {
                val task = job.taskId?.let { db.getTask(it) }
                val url = task?.url?.ifBlank { task.detailUrl }.orEmpty()
                if (url.isNotEmpty() && interactionTries++ < 2) {
                    log(job.id, "进入页面处理：${e.message}")
                    db.updateJob(job.id, status = "awaiting_interaction", message = (e.message ?: "需要在页面完成").take(180))
                    val result = repo.requestInteraction(InteractionRequest(
                        id = System.nanoTime(), jobId = job.id, taskId = job.taskId,
                        kind = "task", title = task?.title ?: job.title, url = url,
                        message = e.message ?: "",
                    ))
                    lastResult = result
                    importInteraction(result)
                    runCatching { repo.syncAll() }
                    if (job.taskId != null && db.getTask(job.taskId)?.completed == true) {
                        db.updateJob(job.id, status = "completed", progress = 100, message = "已通过页面完成")
                        return true
                    }
                    db.updateJob(job.id, status = "running", message = "继续执行")
                    continue
                }
                db.updateJob(job.id, status = "awaiting_interaction", message = (e.message ?: "需要在页面完成").take(180))
                log(job.id, "等待页面处理：${e.message}")
                return true
            } catch (e: Exception) {
                if (e is CancellationException) {
                    db.updateJob(job.id, status = "queued", message = "已取消验证，等待重新执行")
                    return true
                }
                db.updateJob(job.id, status = "failed", message = (e.message ?: "执行失败").take(300))
                log(job.id, "执行失败：${e.message}")
                repo.notify("error", "自动处理失败", "${job.title}：${e.message}", job.taskId)
                return true
            }
        }
    }

    private fun importInteraction(result: InteractionResult) {
        val merged = client.cookies.toMutableMap()
        merged.putAll(result.cookies)
        client.setCookies(merged)
        repo.config.saveCookies(client.cookies)
    }

    private suspend fun processJob(job: AutomationJob, lastResult: InteractionResult? = null) {
        val task = job.taskId?.let { db.getTask(it) } ?: throw ManualRequired("任务不存在")
        when {
            job.kind == "chapter" || task.kind == "chapter" -> runChapterJob(job, task)
            job.kind == "homework_submit" -> submitHomeworkDraft(job, task)
            job.kind == "homework_check" -> checkHomeworkDraft(job, task)
            job.kind == "homework" || task.kind == "homework" -> processHomework(job, task)
            task.kind == "exam" -> processExam(job, task, lastResult)
            task.kind == "activity" || task.kind == "live" -> throw ManualRequired("课堂活动/直播签到需要实时操作，请在页面完成")
            else -> throw ManualRequired("该类型暂未配置自动处理器")
        }
    }

    private fun courseToParsed(course: Course): ParsedCourse = ParsedCourse(
        courseId = course.sourceId, classId = course.classId, name = course.name, teacher = course.teacher,
        cpi = course.cpi, enc = course.enc,
    )

    private fun md5(text: String): String = MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    private suspend fun runChapterJob(job: AutomationJob, task: TaskItem) {
        val course = task.courseId?.let { db.getCourse(it) } ?: throw ManualRequired("课程不存在")
        val parsedCourse = courseToParsed(course)
        val pointId = runCatching { JSONObject(task.raw).optString("id") }.getOrDefault("").ifEmpty {
            Regex("^chapter:[^:]+:(.*)$").find(task.sourceId)?.groupValues?.get(1) ?: ""
        }
        if (pointId.isEmpty()) throw ManualRequired("章节任务缺少知识点 ID")
        progress(job.id, 10)
        val cards = client.fetchChapterJobs(parsedCourse, pointId)
        if (cards.notOpen) throw ManualRequired("章节尚未开放")
        if (cards.emptyPage) {
            if (completeEmptyChapter(parsedCourse, pointId)) { log(job.id, "空页面章节已确认完成"); db.markTaskCompleted(task.id); return }
            throw ManualRequired("空页面章节提交后学习通仍未标记完成，请在页面完成")
        }
        if (cards.jobs.isEmpty()) {
            if (completeEmptyChapter(parsedCourse, pointId)) { log(job.id, "空页面章节已确认完成"); db.markTaskCompleted(task.id); return }
            throw ManualRequired("章节没有可自动处理的任务点，请在页面完成")
        }
        log(job.id, "发现 ${cards.jobs.size} 个待处理任务点")
        var processed = 0
        val blockers = mutableListOf<String>()
        for (chapterJob in cards.jobs) {
            val label = "${chapterJob.type} · ${chapterJob.name}"
            log(job.id, "开始处理 $label")
            try {
                when (chapterJob.type) {
                    "video", "audio" -> processVideo(job, course, chapterJob)
                    "document" -> processDocument(course, chapterJob)
                    "read" -> processRead(course, chapterJob, cards.defaults)
                    "live" -> processLive(course, chapterJob)
                    "work" -> processQuiz(job, course, chapterJob, cards.defaults)
                    else -> throw ManualRequired("暂不支持的任务点类型：$label")
                }
                processed++
                progress(job.id, 15 + (processed * 75 / cards.jobs.size))
            } catch (e: Exception) {
                if (e is HumanInteractionRequired) throw e
                blockers.add("$label（${e.message}）")
                log(job.id, "等待页面处理：$label — ${e.message}")
                processed++
            }
        }
        val points = client.fetchCoursePoints(parsedCourse)
        val point = points.firstOrNull { it.id == pointId }
        if (point?.completed == true) { log(job.id, "学习通已确认章节完成"); db.markTaskCompleted(task.id); return }
        throw ManualRequired("章节任务未全部完成：${blockers.joinToString("；").take(220)}")
    }

    private suspend fun completeEmptyChapter(course: ParsedCourse, pointId: String): Boolean {
        val query = "courseId=${enc(course.courseId)}&clazzid=${enc(course.classId)}&chapterId=${enc(pointId)}&cpi=${enc(course.cpi)}&verificationcode=&mooc2=1&microTopicId=0&editorPreview=0"
        val referer = "https://mooc1.chaoxing.com/mooc-ans/mycourse/studentstudy?chapterId=$pointId&courseId=${course.courseId}&clazzid=${course.classId}&cpi=${course.cpi}&mooc2=1"
        repeat(3) {
            runCatching { client.request("https://mooc1.chaoxing.com/mooc-ans/mycourse/studentstudyAjax?$query", headers = mapOf("Referer" to referer)) }
            delay(900)
            val points = runCatching { client.fetchCoursePoints(course) }.getOrDefault(emptyList())
            if (points.any { it.id == pointId && it.completed }) return true
        }
        return false
    }

    private suspend fun processVideo(job: AutomationJob, course: Course, chapterJob: ChapterJob) {
        if (chapterJob.objectid.isEmpty()) throw ManualRequired("视频任务缺少 objectid")
        val fid = client.cookies["fid"] ?: ""
        val infoRes = client.request(
            "https://mooc1.chaoxing.com/ananas/status/${chapterJob.objectid}?k=${enc(fid)}&flag=normal",
            headers = mapOf("Referer" to "https://mooc1.chaoxing.com/ananas/modules/video/index.html", "Origin" to "https://mooc1.chaoxing.com"),
        )
        val info = runCatching { JSONObject(infoRes.text) }.getOrElse { throw ManualRequired("视频状态接口返回异常") }
        if (info.optString("status") != "success") throw ManualRequired("视频状态不可用：${info.optString("status")}")
        val duration = info.optLong("duration", 0).coerceAtLeast(1)
        val dtoken = info.optString("dtoken", "")
        var playTime = (chapterJob.raw.optJSONObject("property")?.optLong("playTime", 0) ?: 0) / 1000
        playTime = playTime.coerceAtMost(duration)
        val cpi = course.cpi
        val otherInfo = chapterJob.otherinfo.ifEmpty { chapterJob.raw.optJSONObject("property")?.optString("otherInfo", "") ?: "" }
        val dtype = if (chapterJob.type == "audio") "Audio" else "Video"
        suspend fun logProgress(seconds: Long): Boolean {
            val uid = client.uid
            val encStr = md5("[${course.classId}][$uid][${chapterJob.jobid}][${chapterJob.objectid}][${seconds * 1000}][d_yHJ!\$pdA~5][${duration * 1000}][0_$duration]")
            val params = "clazzId=${enc(course.classId)}&playingTime=$seconds&duration=$duration&clipTime=0_$duration&objectId=${enc(chapterJob.objectid)}&otherInfo=${enc(otherInfo)}&courseId=${enc(course.sourceId)}&jobid=${enc(chapterJob.jobid)}&userid=${enc(uid)}&isdrag=3&view=pc&enc=$encStr&dtype=$dtype&rt=1&_t=${System.currentTimeMillis()}"
            val res = client.request("https://mooc1.chaoxing.com/mooc-ans/multimedia/log/a/${enc(cpi)}/${enc(dtoken)}?$params", headers = mapOf("Referer" to "https://mooc1.chaoxing.com/ananas/modules/video/index.html", "Origin" to "https://mooc1.chaoxing.com"))
            val json = runCatching { JSONObject(res.text) }.getOrNull() ?: return false
            return json.optBoolean("isPassed", false) || json.optBoolean("pass", false)
        }
        if (logProgress(duration)) return
        var waited = 0L
        while (playTime < duration) {
            playTime = (playTime + 45).coerceAtMost(duration)
            progress(job.id, 20 + ((playTime.toDouble() / duration) * 75).toInt())
            if (logProgress(playTime)) return
            waited += 45
            if (waited > 1800 && playTime < duration) throw ManualRequired("视频服务端未确认完成，请在页面播放")
            delay(1500)
        }
        if (!logProgress(duration)) throw ManualRequired("视频进度上报后仍未通过")
    }

    private suspend fun processDocument(course: Course, chapterJob: ChapterJob) {
        val knowledgeId = Regex("nodeId_(.*?)-").find(chapterJob.otherinfo)?.groupValues?.get(1) ?: ""
        val params = "jobid=${enc(chapterJob.jobid)}&knowledgeid=${enc(knowledgeId)}&courseid=${enc(course.sourceId)}&clazzid=${enc(course.classId)}&jtoken=${enc(chapterJob.jtoken)}&_dc=${System.currentTimeMillis()}"
        val res = client.request("https://mooc1.chaoxing.com/ananas/job/document?$params")
        if (res.status >= 400) throw ManualRequired("文档任务提交失败（HTTP ${res.status}）")
    }

    private suspend fun processRead(course: Course, chapterJob: ChapterJob, defaults: JSONObject) {
        val params = "jobid=${enc(chapterJob.jobid)}&knowledgeid=${enc(defaults.optString("knowledgeid", ""))}&jtoken=${enc(chapterJob.jtoken)}&courseid=${enc(course.sourceId)}&clazzid=${enc(course.classId)}"
        val res = client.request("https://mooc1.chaoxing.com/ananas/job/readv2?$params")
        if (res.status >= 400) throw ManualRequired("阅读任务提交失败（HTTP ${res.status}）")
    }

    private suspend fun processLive(course: Course, chapterJob: ChapterJob) {
        val prop = chapterJob.raw.optJSONObject("property") ?: JSONObject()
        val streamName = prop.optString("streamName", "")
        val vdoid = prop.optString("vdoid", "")
        if (streamName.isEmpty() || vdoid.isEmpty() || client.uid.isEmpty()) throw ManualRequired("直播任务参数不完整")
        val url = "https://zhibo.chaoxing.com/saveTimePc?streamName=${enc(streamName)}&vdoid=${enc(vdoid)}&userId=${enc(client.uid)}&isStart=0&t=${System.currentTimeMillis()}&courseId=${enc(course.sourceId)}"
        val res = client.request(url, headers = mapOf("Referer" to "https://mooc1.chaoxing.com/ananas/modules/live/index.html?v=2022-1214-1139"))
        if (res.text.trim() != "@success") throw ManualRequired("直播时长提交未确认")
    }

    private suspend fun processQuiz(job: AutomationJob, course: Course, chapterJob: ChapterJob, defaults: JSONObject) {
        val workId = chapterJob.jobid.removePrefix("work-")
        val params = "api=1&workId=${enc(workId)}&jobid=${enc(chapterJob.jobid)}&originJobId=${enc(chapterJob.jobid)}&needRedirect=true&skipHeader=true&knowledgeid=${enc(defaults.optString("knowledgeid", ""))}&ktoken=${enc(defaults.optString("ktoken", ""))}&cpi=${enc(defaults.optString("cpi", course.cpi))}&ut=s&clazzId=${enc(course.classId)}&type=&enc=${enc(chapterJob.enc)}&mooc2=1&courseid=${enc(course.sourceId)}"
        val pageRes = client.request("https://mooc1.chaoxing.com/mooc-ans/api/work?$params", headers = mapOf("Referer" to "https://mooc1.chaoxing.com/mooc-ans/mycourse/studentstudy"))
        if (pageRes.text.contains("教师未创建完成该测验")) throw ManualRequired("教师尚未创建完成该测验")
        val parsed = parseQuizQuestions(pageRes.text)
        if (parsed.questions.isEmpty()) throw ManualRequired("未解析到测验题目")
        log(job.id, "测验含 ${parsed.questions.size} 道题，正在请求 AI 作答")
        val aiAnswers = repo.ai.askAi(parsed.questions.mapIndexed { i, q -> q.copy(index = i + 1) }, client, "answer", cn.openwtu.ichaoxingboard.ai.AiCallContext(jobId = job.id, taskId = job.taskId, taskTitle = job.title))
        val submit = linkedMapOf<String, String>()
        submit.putAll(parsed.form); submit.putAll(parsed.answers)
        for (q in parsed.questions) {
            val ans = aiAnswers[q.id]?.trim() ?: throw ManualRequired("AI 未能给出完整答案")
            if (ans.isEmpty() || Regex("^(unknown|无法识别|无法判断|看不清)$", RegexOption.IGNORE_CASE).matches(ans)) throw ManualRequired("AI 未能给出完整答案")
            submit["answer${q.id}"] = ans
        }
        val autoSubmit = repo.config.ai.autoSubmit
        submit["pyFlag"] = if (autoSubmit) "" else "1"
        val res = client.request("https://mooc1.chaoxing.com/mooc-ans/work/addStudentWorkNew", method = "POST", form = submit, headers = mapOf("Referer" to pageRes.finalUrl, "X-Requested-With" to "XMLHttpRequest", "Origin" to "https://mooc1.chaoxing.com"))
        val json = runCatching { JSONObject(res.text) }.getOrNull()
        if (json?.optBoolean("status") != true) {
            val msg = json?.optString("msg") ?: ""
            if (msg.contains("验证") || msg.contains("滑块") || msg.contains("频繁")) throw ManualRequired("测验保存需要验证：$msg")
            throw ManualRequired("测验保存未确认：${msg.ifEmpty { res.text.take(120) }}")
        }
        if (!autoSubmit) throw AwaitingSubmit("章节测验答案已保存为草稿，等待手动提交")
        log(job.id, "章节测验已提交")
    }

    private suspend fun processHomework(job: AutomationJob, task: TaskItem) {
        val detailUrl = task.url.ifEmpty { task.detailUrl }
        if (detailUrl.isEmpty()) throw ManualRequired("作业缺少详情入口")
        log(job.id, "打开作业详情，寻找逐题作答入口")
        val detail = client.request(detailUrl)
        val rawPath = Regex("['\"](/work/phone/doHomeWork\\?[^'\"]+)['\"]").find(detail.text)?.groupValues?.get(1)
            ?: throw ManualRequired("该任务不是逐题作业页（可能是分组任务或特殊作业），请在页面完成")
        val startUrl = java.net.URL("https://mooc1-api.chaoxing.com/mooc-ans${rawPath.replace("&amp;", "&")}")
        var pageHtml = openHomeworkStart(startUrl.toString(), job).first
        var first = parseHomeworkPage(pageHtml)
        var work = first.work
        if (first.index != 0) {
            pageHtml = client.request(homeworkNextUrl(first.work, 0)).text
            first = parseHomeworkPage(pageHtml); work = first.work
            if (first.index != 0) throw ManualRequired("作业入口仍停在第 ${first.index + 1} 题")
        }
        val autoSubmit = repo.config.ai.autoSubmit
        log(job.id, "共 ${first.total} 题，开始逐题 AI 作答（${if (autoSubmit) "最后一题自动提交" else "全部只保存草稿"}）")
        var q = first
        for (step in 0 until first.total) {
            if (q.index != step) throw ManualRequired("题目顺序异常：期望第 ${step + 1} 题")
            log(job.id, "第 ${step + 1}/${q.total} 题：${q.title.take(40)}")
            val allowed = q.options.map { it.letter }
            var answer = normalizeAnswer(q.savedAnswer, q.qtype, allowed)
            val savedValid = if (q.qtype == "judgement") answer in listOf("true", "false") else if (q.qtype == "multiple") answer.length >= 2 else answer.length == 1
            if (!savedValid) {
                val aiQ = ParsedQuestion("current", q.qtype, q.title, q.options.map { "${it.letter}、${it.text.ifEmpty { "[图片选项]" }}" }, q.images, index = step + 1)
                answer = repo.ai.answerQuestion(aiQ, client, cn.openwtu.ichaoxingboard.ai.AiCallContext(job.id, task.id, task.title), allowed)
            } else log(job.id, "第 ${step + 1} 题已有草稿答案，直接复用")
            if (answer.isEmpty() || (q.qtype == "multiple" && answer.isEmpty()) || (q.qtype == "single" && answer.length != 1)) throw ManualRequired("第 ${step + 1} 题 AI 答案无法匹配选项")
            if (q.qtype == "judgement" && answer !in listOf("true", "false")) throw ManualRequired("第 ${step + 1} 题 AI 答案无法匹配判断题选项")
            val isLast = step == q.total - 1
            val shouldSubmit = isLast && autoSubmit
            val tempSave = if (shouldSubmit) "false" else "true"
            val form = linkedMapOf<String, String>(); form.putAll(q.form); form[q.answerField] = answer; form["tempSave"] = tempSave
            val submitted = client.request("https://mooc1-api.chaoxing.com/mooc-ans/work/phone/doNormalHomeWorkSubmit?tempSave=$tempSave", method = "POST", form = form, headers = mapOf("Referer" to (pageHtml.takeIf { it.isNotEmpty() }?.let { detail.finalUrl } ?: detail.finalUrl), "Origin" to "https://mooc1-api.chaoxing.com", "X-Requested-With" to "XMLHttpRequest"))
            val json = runCatching { JSONObject(submitted.text) }.getOrNull()
            if (json?.optBoolean("status") != true) {
                val msg = json?.optString("msg") ?: ""
                if (msg.contains("验证") || msg.contains("滑块")) throw ManualRequired("作业保存需要验证：$msg")
                throw ManualRequired("作业答案保存失败：${msg.ifEmpty { submitted.text.take(120) }}")
            }
            if (shouldSubmit) { log(job.id, "第 ${step + 1} 题已提交"); db.markTaskCompleted(task.id); return }
            work = work.copy(workAnswerId = json.optString("answerId", work.workAnswerId))
            if (work.workAnswerId.isEmpty()) throw ManualRequired("学习通未返回作答记录 ID")
            progress(job.id, 5 + ((step + 1) * 85 / q.total))
            delay(650)
            pageHtml = client.request(homeworkNextUrl(work, step + 1)).text
            q = parseHomeworkPage(pageHtml)
        }
        throw AwaitingSubmit("全部 ${first.total} 题答案已保存为草稿，等待手动提交")
    }

    private suspend fun openHomeworkStart(url: String, job: AutomationJob): Pair<String, HomeworkWork> {
        val res = client.request(url)
        val q = parseHomeworkPage(res.text)
        return res.text to q.work
    }

    private fun homeworkNextUrl(work: HomeworkWork, index: Int): String {
        val qs = "courseId=${enc(work.courseId)}&classId=${enc(work.classId)}&workId=${enc(work.workId)}&workAnswerId=${enc(work.workAnswerId)}&knowledgeid=${enc(work.knowledgeid)}&enc=${enc(work.enc)}&mooc=1&source=0&index=$index&keyboardDisplayRequiresUserAction=1"
        return "https://mooc1-api.chaoxing.com/mooc-ans/work/phone/doHomeWork?$qs"
    }

    private suspend fun submitHomeworkDraft(job: AutomationJob, task: TaskItem) {
        val detail = client.request(task.url.ifEmpty { task.detailUrl })
        val rawPath = Regex("['\"](/work/phone/doHomeWork\\?[^'\"]+)['\"]").find(detail.text)?.groupValues?.get(1)
            ?: throw ManualRequired("该任务不是逐题作业页")
        val res = client.request("https://mooc1-api.chaoxing.com/mooc-ans${rawPath.replace("&amp;", "&")}")
        val q = parseHomeworkPage(res.text)
        val form = linkedMapOf<String, String>(); form.putAll(q.form); form[q.answerField] = q.savedAnswer; form["tempSave"] = "false"
        val submitted = client.request("https://mooc1-api.chaoxing.com/mooc-ans/work/phone/doNormalHomeWorkSubmit?tempSave=false", method = "POST", form = form, headers = mapOf("Referer" to res.finalUrl, "Origin" to "https://mooc1-api.chaoxing.com", "X-Requested-With" to "XMLHttpRequest"))
        val json = runCatching { JSONObject(submitted.text) }.getOrNull()
        if (json?.optBoolean("status") != true) throw ManualRequired("作业提交未确认：${json?.optString("msg") ?: submitted.text.take(120)}")
        db.markTaskCompleted(task.id)
    }

    private suspend fun checkHomeworkDraft(job: AutomationJob, task: TaskItem) {
        val detailUrl = task.url.ifEmpty { task.detailUrl }
        if (detailUrl.isEmpty()) throw ManualRequired("作业缺少详情入口")
        val detail = client.request(detailUrl)
        val rawPath = Regex("['\"](/work/phone/doHomeWork\\?[^'\"]+)['\"]").find(detail.text)?.groupValues?.get(1)
            ?: throw ManualRequired("该任务不是逐题作业页")
        val startUrl = "https://mooc1-api.chaoxing.com/mooc-ans${rawPath.replace("&amp;", "&")}"
        var pageHtml = client.request(startUrl).text
        var q = parseHomeworkPage(pageHtml)
        if (q.index != 0) {
            pageHtml = client.request(homeworkNextUrl(q.work, 0)).text
            q = parseHomeworkPage(pageHtml)
            if (q.index != 0) throw ManualRequired("作业入口仍停在第 ${q.index + 1} 题")
        }
        log(job.id, "读取已有草稿，准备交给 Pro 独立复查")
        val questions = mutableListOf<HomeworkQuestion>()
        val drafts = mutableListOf<String>()
        var work = q.work
        for (step in 0 until q.total) {
            if (q.index != step) throw ManualRequired("读取草稿顺序异常：期望第 ${step + 1} 题，页面显示第 ${q.index + 1} 题")
            val letters = q.options.map { it.letter }
            val normalized = normalizeAnswer(q.savedAnswer, q.qtype, letters)
            val valid = if (q.qtype == "judgement") normalized in listOf("true", "false") else if (q.qtype == "multiple") normalized.length >= 2 else normalized.length == 1
            val draft = if (valid) normalized else ""
            questions.add(q); drafts.add(draft)
            val json = saveHomeworkAnswer(q, if (valid) normalized else q.savedAnswer, true, detail.finalUrl)
            work = work.copy(workAnswerId = json.optString("answerId", work.workAnswerId))
            progress(job.id, 10 + ((step + 1) * 25 / q.total))
            if (step < q.total - 1) {
                pageHtml = client.request(homeworkNextUrl(work, step + 1)).text
                q = parseHomeworkPage(pageHtml)
            }
        }
        val reviewComments = repo.ai.askAi(
            questions.mapIndexed { i, item ->
                ParsedQuestion(
                    id = "q$i", type = item.qtype, title = item.title,
                    options = item.options.map { "${it.letter}、${it.text.ifEmpty { "[图片选项]" }}" },
                    images = item.images, draftAnswer = drafts[i], index = i + 1,
                )
            },
            client, "review",
            cn.openwtu.ichaoxingboard.ai.AiCallContext(job.id, task.id, task.title, modelOverride = "deepseek-v4-pro"),
        )
        // 重新打开第一页，只把有变化的答案写回草稿，始终保持未提交。
        pageHtml = client.request(startUrl).text
        q = parseHomeworkPage(pageHtml)
        work = q.work
        if (q.index != 0) {
            pageHtml = client.request(homeworkNextUrl(work, 0)).text
            q = parseHomeworkPage(pageHtml); work = q.work
        }
        var changed = 0
        for (step in 0 until q.total) {
            if (q.index != step) throw ManualRequired("写回草稿顺序异常：期望第 ${step + 1} 题")
            val letters = q.options.map { it.letter }
            val old = drafts.getOrElse(step) { "" }
            val proposed = normalizeAnswer(reviewComments["q$step"] ?: "", q.qtype, letters)
            val validProposal = if (q.qtype == "judgement") proposed in listOf("true", "false") else if (q.qtype == "multiple") proposed.length >= 2 else proposed.length == 1
            val finalAnswer = if (validProposal && proposed != old) proposed else old
            if (finalAnswer != old) { changed++; log(job.id, "第 ${step + 1} 题草稿 ${old.ifEmpty { "空" }} → $finalAnswer") }
            val json = saveHomeworkAnswer(q, finalAnswer.ifEmpty { q.savedAnswer }, true, detail.finalUrl)
            work = work.copy(workAnswerId = json.optString("answerId", work.workAnswerId))
            progress(job.id, 45 + ((step + 1) * 45 / q.total))
            if (step < q.total - 1) {
                pageHtml = client.request(homeworkNextUrl(work, step + 1)).text
                q = parseHomeworkPage(pageHtml)
            }
        }
        throw AwaitingSubmit("作业草稿已由 Pro 复查，修正 $changed 题，等待手动提交")
    }

    private suspend fun saveHomeworkAnswer(q: HomeworkQuestion, answer: String, tempSave: Boolean, referer: String): JSONObject {
        val form = linkedMapOf<String, String>()
        form.putAll(q.form)
        form[q.answerField] = answer
        form["tempSave"] = if (tempSave) "true" else "false"
        val res = client.request(
            "https://mooc1-api.chaoxing.com/mooc-ans/work/phone/doNormalHomeWorkSubmit?tempSave=${if (tempSave) "true" else "false"}",
            method = "POST", form = form,
            headers = mapOf("Referer" to referer, "Origin" to "https://mooc1-api.chaoxing.com", "X-Requested-With" to "XMLHttpRequest"),
        )
        val json = runCatching { JSONObject(res.text) }.getOrNull()
        if (json?.optBoolean("status") != true) throw ManualRequired("作业答案保存失败：${json?.optString("msg") ?: res.text.take(120)}")
        return json
    }
}
