package cn.openwtu.ichaoxingboard.data

import cn.openwtu.ichaoxingboard.App
import cn.openwtu.ichaoxingboard.ai.AiCallContext
import cn.openwtu.ichaoxingboard.ai.AiClient
import cn.openwtu.ichaoxingboard.chaoxing.AuthException
import cn.openwtu.ichaoxingboard.chaoxing.ChaoxingClient
import cn.openwtu.ichaoxingboard.chaoxing.ParsedCourse
import cn.openwtu.ichaoxingboard.chaoxing.TimetableData
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class SyncReport(val tasks: Int, val chapters: Int, val warnings: List<String>)

class AppRepository(private val app: App) {
    val db: AppDatabase = app.db
    val config: AppConfig = app.config
    val secure: SecureStore = app.secure
    var client: ChaoxingClient = ChaoxingClient(config.loadCookies())
        private set
    val ai = AiClient(db, config, app.filesDir)
    private val syncMutex = Mutex()
    private val actionMutex = Mutex()

    private val _interaction = MutableStateFlow<InteractionRequest?>(null)
    val interaction: StateFlow<InteractionRequest?> = _interaction.asStateFlow()
    private val interactionWaiters = ConcurrentHashMap<Long, CompletableDeferred<InteractionResult>>()
    private val externalScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun requestInteraction(request: InteractionRequest): InteractionResult {
        val id = System.nanoTime()
        val req = request.copy(id = id)
        val deferred = CompletableDeferred<InteractionResult>()
        interactionWaiters[id] = deferred
        _interaction.value = req
        return try {
            deferred.await()
        } finally {
            interactionWaiters.remove(id)
            if (_interaction.value?.id == id) _interaction.value = null
        }
    }

    fun submitInteraction(result: InteractionResult) {
        val current = _interaction.value ?: return
        interactionWaiters.remove(current.id)?.complete(result)
        _interaction.value = null
    }

    fun dismissInteraction() {
        val current = _interaction.value ?: return
        interactionWaiters.remove(current.id)?.cancel()
        _interaction.value = null
    }

    fun importCookies(cookieString: String) {
        val merged = client.cookies.toMutableMap()
        for (pair in cookieString.split(';')) {
            val idx = pair.indexOf('=')
            if (idx > 0) merged[pair.substring(0, idx).trim()] = pair.substring(idx + 1).trim()
        }
        client.setCookies(merged)
        config.saveCookies(client.cookies)
    }

    suspend fun login(username: String, password: String): LoginResult {
        val result = client.login(username, password)
        if (result.ok) {
            config.username = username
            config.password = password
            config.saveCookies(client.cookies)
            config.lastLoginAt = Instant.now().toString()
        }
        return result
    }

    fun logout() {
        config.clearAccount()
        client.setCookies(emptyMap())
    }

    val account: AccountInfo
        get() = config.account

    suspend fun syncAll(): SyncReport = syncMutex.withLock {
        if (client.cookies.isEmpty()) {
            val cached = config.loadCookies()
            if (cached.isNotEmpty()) client.setCookies(cached)
        }
        if (client.cookies.isEmpty()) throw AuthException("尚未登录学习通")
        val runId = db.insertSyncRun()
        val warnings = mutableListOf<String>()
        try {
            val courses = client.fetchCourses()
            val courseIds = mutableSetOf<String>()
            val courseMap = mutableMapOf<String, Pair<ParsedCourse, String>>()
            val colors = listOf("#1B4DFF", "#E4572E", "#14806A", "#7A4AE2", "#C78700", "#B33B72", "#296F9A", "#4C7A34")
            for (c in courses) {
                val id = "cx:course:${c.courseId}:${c.classId}"
                val color = colors[(c.courseId.hashCode() and Int.MAX_VALUE) % colors.size]
                db.upsertCourse(Course(
                    id = id, sourceId = c.courseId, classId = c.classId, name = c.name, teacher = c.teacher,
                    cpi = c.cpi, enc = c.enc, color = color,
                ))
                courseIds.add(id)
                courseMap["${c.courseId}:${c.classId}"] = c to id
            }
            db.hideMissingCourses(courseIds)

            var taskCount = 0
            val seenWorkExams = mutableSetOf<String>()
            try {
                val mobileTasks = client.fetchWorkAndExam()
                for (t in mobileTasks) {
                    val pending = if (t.kind == "homework") isPendingHomework(t.status) else isPendingExam(t.status)
                    val completed = if (t.kind == "homework") isCompletedHomework(t.status) else isCompletedExam(t.status)
                    if (!pending && !completed) continue
                    val coursePair = courseMap["${t.courseId}:${t.classId}"] ?: findCourseByHint(courses, t.courseName)?.let { courseMap["${it.courseId}:${it.classId}"] }
                    val detail = runCatching { client.fetchTaskDetail(t.detailUrl) }.getOrElse {
                        warnings.add("读取${if (t.kind == "exam") "考试" else "作业"}详情失败：${t.title}（${it.message}）")
                        null
                    }
                    val task = TaskItem(
                        id = "cx:${t.sourceId}", sourceId = t.sourceId, kind = t.kind, subtype = t.kind,
                        courseId = coursePair?.second, courseName = coursePair?.first?.name ?: t.courseName.ifEmpty { "未知课程" },
                        title = t.title, status = t.status,
                        description = if (completed && detail != null) detail.rawText.take(300) else "",
                        deadline = detail?.deadline, startAt = detail?.startAt, completed = completed,
                        completedAt = if (completed) detail?.completedAt else null, score = if (completed) detail?.score else null,
                        estimatedMinutes = if (t.kind == "exam") 90 else 45, url = t.detailUrl, detailUrl = t.detailUrl,
                        raw = JSONObject().put("sourceId", t.sourceId).toString(),
                    )
                    db.upsertTask(task)
                    seenWorkExams.add(task.id)
                    taskCount++
                }
                db.deleteMissingTasks(listOf("homework", "exam"), seenWorkExams)
            } catch (e: Exception) {
                warnings.add("作业/考试列表同步失败：${e.message}")
            }

            var chapterCount = 0
            for ((course, courseId) in courseMap.values) {
                try {
                    val points = client.fetchCoursePoints(course)
                    val currentCourse = db.getCourse(courseId)
                    if (currentCourse != null) {
                        val done = points.count { it.completed }
                        db.updateCourse(currentCourse.copy(
                            taskTotal = points.size, taskDone = done,
                            progress = if (points.isNotEmpty()) done.toDouble() / points.size else 0.0,
                        ))
                    }
                    db.deactivateCourseTasks(courseId, "chapter")
                    for (point in points) {
                        if (point.completed || point.locked) continue
                        val sourceId = "chapter:${course.courseId}:${point.id}"
                        db.upsertTask(TaskItem(
                            id = "cx:$sourceId", sourceId = sourceId, kind = "chapter", subtype = "chapter",
                            courseId = courseId, courseName = course.name, title = point.title,
                            description = "${point.hint} · ${point.jobCount} 个任务点", status = point.hint,
                            estimatedMinutes = (point.jobCount * 20).coerceIn(15, 120),
                            url = "https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/studentcourse?courseid=${course.courseId}&clazzid=${course.classId}&cpi=${course.cpi}&ut=s",
                            raw = JSONObject().put("id", point.id).toString(),
                        ))
                        chapterCount++
                    }
                } catch (e: Exception) {
                    warnings.add("${course.name} 章节同步失败：${e.message}")
                }
                try {
                    val activities = client.fetchActivities(course)
                    db.deactivateCourseTasks(courseId, "activity")
                    for (a in activities) {
                        if (a.status == 2 || a.endAt <= System.currentTimeMillis() - 24 * 3600_000) continue
                        val sourceId = "activity:${course.classId}:${a.id}"
                        db.upsertTask(TaskItem(
                            id = "cx:$sourceId", sourceId = sourceId, kind = "activity", subtype = a.type,
                            courseId = courseId, courseName = course.name,
                            title = a.title, status = if (a.status == 1) "进行中" else "未开始",
                            startAt = if (a.startAt > 0) Instant.ofEpochMilli(a.startAt).toString() else null,
                            deadline = if (a.endAt > 0) Instant.ofEpochMilli(a.endAt).toString() else null,
                            estimatedMinutes = 15, url = taskUrlForCourse(course),
                            raw = JSONObject().put("id", a.id).put("endAt", a.endAt).toString(),
                        ))
                    }
                } catch (e: Exception) {
                    warnings.add("${course.name} 课堂活动同步失败：${e.message}")
                }
                try {
                    val ranking = client.fetchCourseRanking(course)
                    if (ranking != null) db.updateCourseRanking(courseId, ranking.rank, ranking.total)
                } catch (e: Exception) {
                    warnings.add("${course.name} 排名同步失败：${e.message}")
                }
                try {
                    val notices = client.fetchNotices(course)
                    db.deactivateCourseTasks(courseId, "notice")
                    for (n in notices) {
                        val sourceId = "notice:${course.classId}:${n.id}"
                        val created = db.upsertTask(TaskItem(
                            id = "cx:$sourceId", sourceId = sourceId, kind = "notice", subtype = "notice",
                            courseId = courseId, courseName = course.name, title = n.title,
                            status = "通知", estimatedMinutes = 5, url = n.url, detailUrl = n.url,
                        ))
                        if (created && config.general.syncNotices) notify("info", "新课程通知", "${course.name}：${n.title}")
                    }
                } catch (e: Exception) {
                    warnings.add("${course.name} 通知同步失败：${e.message}")
                }
            }

            runCatching {
                val table = client.fetchTimetable()
                db.replaceTimetable(table.lessons)
            }.onFailure { warnings.add("课表同步失败：${it.message}") }

            if (config.general.autoPlanEnabled) runCatching { buildPlan() }
            db.updateSyncRun(runId, JSONObject().apply {
                put("tasks", taskCount + chapterCount); put("chapters", chapterCount); put("warnings", warnings.toString())
            }.toString())
            db.insertActivity("sync", "同步完成：${taskCount + chapterCount} 个任务，${warnings.size} 条提示")
            SyncReport(taskCount + chapterCount, chapterCount, warnings)
        } catch (e: Exception) {
            db.updateSyncRun(runId, "{}", e.message)
            throw e
        }
    }

    private fun findCourseByHint(courses: List<ParsedCourse>, hint: String): ParsedCourse? {
        val clean = hint.replace(Regex("[《》<>]"), "").replace(Regex("(\\.\\.\\.|…)+$"), "").trim()
        if (clean.length < 3) return null
        return courses.firstOrNull { it.name.contains(clean) || clean.contains(it.name) }
    }

    private fun taskUrlForCourse(course: ParsedCourse): String =
        "https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/studentcourse?courseid=${course.courseId}&clazzid=${course.classId}&cpi=${course.cpi}&ut=s"

    private fun isPendingHomework(status: String): Boolean {
        if (Regex("待批阅|已批阅|已完成|已提交|已交").containsMatchIn(status)) return false
        return Regex("未提交|未交|未完成|待完成|待做|未开始|进行中|未参加").containsMatchIn(status) || status.isEmpty()
    }
    private fun isPendingExam(status: String): Boolean {
        if (Regex("已完成|已结束|已过期|缺考|已交").containsMatchIn(status)) return false
        return Regex("未开始|待考试|待参加|考试中|进行中|待做|未参加").containsMatchIn(status) || status.isEmpty()
    }
    private fun isCompletedHomework(status: String): Boolean = Regex("已完成|已批阅|已批改|已提交|已交").containsMatchIn(status)
    private fun isCompletedExam(status: String): Boolean = Regex("已完成|已交卷|已批改|已结束|缺考").containsMatchIn(status)

    fun buildPlan() {
        val tasks = db.listTasks().filter { !it.completed && it.kind != "notice" }.sortedWith(compareBy({ it.deadline == null }, { it.deadline ?: "9999" }, { it.priority }))
        val blocks = mutableListOf<TimeBlock>()
        val zone = ZoneId.of("Asia/Shanghai")
        val today = LocalDate.now(zone)
        val formatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
        var slot = 0
        for (task in tasks.take(12)) {
            val day = today.plusDays((slot / 2).toLong())
            val start = if (slot % 2 == 0) LocalTime.of(19, 0) else LocalTime.of(20, 45)
            val end = if (slot % 2 == 0) LocalTime.of(20, 30) else LocalTime.of(22, 15)
            val startIso = day.atTime(start).atZone(zone).toOffsetDateTime().format(formatter)
            val endIso = day.atTime(end).atZone(zone).toOffsetDateTime().format(formatter)
            if (task.deadline == null || task.deadline > startIso) {
                blocks.add(TimeBlock(
                    id = "plan:${task.id}:$day:$slot", taskId = task.id, title = task.title, kind = "study",
                    startAt = startIso, endAt = endIso, minutes = java.time.Duration.between(start, end).toMinutes().toInt(),
                    status = "planned", locked = false, source = "auto", explanation = "按截止时间自动安排",
                    taskTitle = task.title, courseName = task.courseName,
                ))
            }
            slot++
        }
        db.replaceAutoBlocks(blocks)
    }

    fun dashboard(): DashboardData {
        val tasks = db.listTasks()
        val now = Instant.now()
        val zone = ZoneId.of("Asia/Shanghai")
        val today = LocalDate.now(zone)
        val todayStart = today.atStartOfDay(zone).toInstant().toString()
        val todayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toString()
        val active = tasks.filter { !it.completed && !it.ignored }.sortedWith(compareBy({ it.deadline == null }, { it.deadline ?: "9999" }, { -it.pinned.compareTo(false) }))
        val overdue = active.count { it.deadline != null && it.deadline < now.toString() }
        val dueToday = active.count { it.deadline != null && it.deadline in todayStart..todayEnd }
        val due72 = active.count { it.deadline != null && it.deadline <= now.plusSeconds(72 * 3600).toString() }
        val completedToday = tasks.count { it.completed && it.completedAt != null && it.completedAt >= todayStart.substring(0, 10) }
        val blocks = db.listBlocks(now.toString(), now.plusSeconds(14 * 86400).toString())
        val todayBlocks = blocks.filter { it.startAt >= todayStart && it.startAt < todayEnd }
        val lessons = db.listTimetable().filter { it.dayOfWeek == today.dayOfWeek.value }
        val byKind = active.groupingBy { it.kind }.eachCount()
        val notifications = db.listNotifications(100)
        return DashboardData(
            stats = DashboardStats(
                active = active.size, overdue = overdue, dueToday = dueToday, due72h = due72,
                completedToday = completedToday, courses = db.listCourses().size,
                unread = notifications.count { it.readAt == null }, todayBlocks = todayBlocks.size,
                todayClasses = lessons.size, byKind = byKind,
            ),
            focus = active.take(6), upcoming = active.drop(6).take(10),
            recentCompleted = tasks.filter { it.completed }.sortedByDescending { it.completedAt ?: "" }.take(5),
            todayBlocks = todayBlocks, todayClasses = lessons, nextDeadline = active.firstOrNull { it.deadline != null },
        )
    }

    fun courseTasks(courseId: String): List<TaskItem> = db.listTasks().filter { it.courseId == courseId }

    fun updateTask(id: String, completed: Boolean? = null, pinned: Boolean? = null, ignored: Boolean? = null) {
        db.updateTaskFlags(id, completed, pinned, ignored)
    }

    fun addManualTask(title: String, deadlineIso: String?): String {
        val id = "manual:${UUID.randomUUID()}"
        db.upsertTask(TaskItem(
            id = id, sourceId = id, kind = "todo", subtype = "manual", title = title,
            deadline = deadlineIso, estimatedMinutes = 45, raw = "{}",
        ))
        return id
    }

    fun setCourseAutoPlan(courseId: String, enabled: Boolean) {
        val course = db.getCourse(courseId) ?: return
        db.updateCourse(course.copy(autoPlanEnabled = enabled))
    }

    fun addManualBlock(title: String, startIso: String, endIso: String) {
        val minutes = runCatching {
            java.time.Duration.between(Instant.parse(startIso), Instant.parse(endIso)).toMinutes().toInt().coerceAtLeast(1)
        }.getOrDefault(60)
        db.insertBlock(TimeBlock(
            id = "manual:${UUID.randomUUID()}", taskId = null, title = title, kind = "study",
            startAt = startIso, endAt = endIso, minutes = minutes, status = "planned",
            locked = true, source = "manual", explanation = "手动安排",
        ))
    }

    fun deleteBlock(id: String) = db.deleteBlock(id)

    fun enqueueTask(taskId: String, kind: String? = null, title: String? = null): Long {
        val task = db.getTask(taskId)
        val jobKind = kind ?: task?.kind ?: "todo"
        val id = db.insertJob(taskId, jobKind, title ?: task?.title ?: "自动处理任务")
        cn.openwtu.ichaoxingboard.service.AutomationService.wake(app)
        return id
    }

    fun notify(level: String, title: String, body: String, taskId: String? = null) {
        db.insertNotification(level, title, body, taskId)
        cn.openwtu.ichaoxingboard.service.Notifications.show(app, level, title, body, taskId)
        val cfg = config.notifications
        externalScope.launch { cn.openwtu.ichaoxingboard.service.ExternalNotifier.send(cfg, title, body) }
    }

    suspend fun testAi() {
        ai.askAi(
            listOf(cn.openwtu.ichaoxingboard.chaoxing.ParsedQuestion("test", "single", "1 + 1 = ?", listOf("A、1", "B、2"))),
            client, "answer", AiCallContext(taskTitle = "AI 连接测试"),
        )
    }

    suspend fun refreshAsNeeded() {
        if (config.general.autoSyncEnabled && account.bound) runCatching { syncAll() }
    }
}
