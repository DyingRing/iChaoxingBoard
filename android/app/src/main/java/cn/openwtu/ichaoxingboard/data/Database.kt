package cn.openwtu.ichaoxingboard.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import java.time.Instant

private fun nowIso(): String = Instant.now().toString()

private fun Cursor.text(name: String): String = getStringOrNull(getColumnIndexOrThrow(name)) ?: ""
private fun Cursor.nullableText(name: String): String? = getStringOrNull(getColumnIndexOrThrow(name))
private fun Cursor.intOrNull(name: String): Int? = if (getColumnIndexOrThrow(name).let { isNull(it) }) null else getInt(getColumnIndexOrThrow(name))
private fun Cursor.longOrNull(name: String): Long? = if (getColumnIndexOrThrow(name).let { isNull(it) }) null else getLong(getColumnIndexOrThrow(name))
private fun Cursor.doubleOrNull(name: String): Double? = if (getColumnIndexOrThrow(name).let { isNull(it) }) null else getDouble(getColumnIndexOrThrow(name))
private fun Cursor.getIntDefault(name: String): Int = if (isNull(getColumnIndexOrThrow(name))) 0 else getInt(getColumnIndexOrThrow(name))
private fun Cursor.getStringOrNull(index: Int): String? = if (isNull(index)) null else getString(index)
private fun Cursor.bool(name: String): Boolean = getIntDefault(name) != 0

class AppDatabase(context: Context) : SQLiteOpenHelper(context.applicationContext, "study.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL("""
            CREATE TABLE settings (
              key TEXT PRIMARY KEY,
              value TEXT NOT NULL,
              updated_at TEXT NOT NULL
            )
        """)
        db.execSQL("""
            CREATE TABLE courses (
              id TEXT PRIMARY KEY,
              source TEXT NOT NULL DEFAULT 'chaoxing',
              source_id TEXT NOT NULL,
              class_id TEXT NOT NULL,
              name TEXT NOT NULL,
              teacher TEXT DEFAULT '',
              cpi TEXT DEFAULT '',
              enc TEXT DEFAULT '',
              color TEXT DEFAULT '#1B4DFF',
              task_total INTEGER NOT NULL DEFAULT 0,
              task_done INTEGER NOT NULL DEFAULT 0,
              progress REAL NOT NULL DEFAULT 0,
              auto_plan_enabled INTEGER NOT NULL DEFAULT 0,
              course_rank INTEGER,
              rank_total INTEGER,
              hidden INTEGER NOT NULL DEFAULT 0,
              synced_at TEXT,
              raw TEXT DEFAULT '',
              UNIQUE(source, source_id, class_id)
            )
        """)
        db.execSQL("""
            CREATE TABLE tasks (
              id TEXT PRIMARY KEY,
              source TEXT NOT NULL DEFAULT 'chaoxing',
              source_id TEXT NOT NULL,
              kind TEXT NOT NULL,
              subtype TEXT DEFAULT '',
              course_id TEXT,
              course_name TEXT DEFAULT '',
              title TEXT NOT NULL,
              description TEXT DEFAULT '',
              status TEXT DEFAULT '',
              score REAL,
              deadline TEXT,
              start_at TEXT,
              completed INTEGER NOT NULL DEFAULT 0,
              completed_at TEXT,
              completion_source TEXT DEFAULT 'source',
              active INTEGER NOT NULL DEFAULT 1,
              ignored INTEGER NOT NULL DEFAULT 0,
              pinned INTEGER NOT NULL DEFAULT 0,
              priority INTEGER NOT NULL DEFAULT 0,
              estimated_minutes INTEGER NOT NULL DEFAULT 45,
              url TEXT DEFAULT '',
              detail_url TEXT DEFAULT '',
              parent_id TEXT,
              raw TEXT DEFAULT '',
              first_seen_at TEXT NOT NULL,
              last_seen_at TEXT NOT NULL,
              synced_at TEXT NOT NULL,
              UNIQUE(source, source_id)
            )
        """)
        db.execSQL("CREATE INDEX idx_tasks_deadline ON tasks(deadline)")
        db.execSQL("CREATE INDEX idx_tasks_active ON tasks(active, completed, ignored)")
        db.execSQL("""
            CREATE TABLE timetable (
              id TEXT PRIMARY KEY,
              course_name TEXT NOT NULL,
              teacher TEXT DEFAULT '',
              room TEXT DEFAULT '',
              day_of_week INTEGER NOT NULL,
              start_period INTEGER NOT NULL,
              end_period INTEGER NOT NULL,
              start_time TEXT NOT NULL,
              end_time TEXT NOT NULL,
              weeks TEXT DEFAULT '[]',
              campus TEXT DEFAULT ''
            )
        """)
        db.execSQL("""
            CREATE TABLE time_blocks (
              id TEXT PRIMARY KEY,
              task_id TEXT,
              title TEXT NOT NULL,
              kind TEXT NOT NULL DEFAULT 'study',
              start_at TEXT NOT NULL,
              end_at TEXT NOT NULL,
              minutes INTEGER NOT NULL,
              status TEXT NOT NULL DEFAULT 'planned',
              locked INTEGER NOT NULL DEFAULT 0,
              source TEXT NOT NULL DEFAULT 'auto',
              explanation TEXT DEFAULT '',
              created_at TEXT NOT NULL,
              updated_at TEXT NOT NULL
            )
        """)
        db.execSQL("""
            CREATE TABLE sync_runs (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              mode TEXT NOT NULL DEFAULT 'full',
              status TEXT NOT NULL DEFAULT 'running',
              started_at TEXT NOT NULL,
              finished_at TEXT,
              stats TEXT DEFAULT '{}',
              error TEXT
            )
        """)
        db.execSQL("""
            CREATE TABLE automation_jobs (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              task_id TEXT,
              kind TEXT NOT NULL,
              title TEXT NOT NULL,
              status TEXT NOT NULL DEFAULT 'queued',
              progress INTEGER NOT NULL DEFAULT 0,
              message TEXT DEFAULT '',
              log TEXT DEFAULT '',
              attempts INTEGER NOT NULL DEFAULT 0,
              created_at TEXT NOT NULL,
              started_at TEXT,
              finished_at TEXT
            )
        """)
        db.execSQL("""
            CREATE TABLE notifications (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              level TEXT NOT NULL DEFAULT 'info',
              title TEXT NOT NULL,
              body TEXT DEFAULT '',
              task_id TEXT,
              created_at TEXT NOT NULL,
              read_at TEXT,
              meta TEXT DEFAULT '{}'
            )
        """)
        db.execSQL("""
            CREATE TABLE activity_log (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              type TEXT NOT NULL,
              message TEXT NOT NULL,
              created_at TEXT NOT NULL
            )
        """)
        db.execSQL("""
            CREATE TABLE ai_traces (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              job_id INTEGER,
              task_id TEXT,
              task_title TEXT,
              mode TEXT NOT NULL DEFAULT 'answer',
              question_index INTEGER,
              question_id TEXT,
              question_type TEXT,
              question_title TEXT,
              options_json TEXT DEFAULT '[]',
              images_json TEXT DEFAULT '[]',
              draft_answer TEXT,
              answer TEXT,
              raw_answer TEXT,
              model TEXT,
              reasoning TEXT DEFAULT '',
              content TEXT DEFAULT '',
              request_json TEXT DEFAULT '',
              response_json TEXT DEFAULT '',
              usage_json TEXT DEFAULT '{}',
              finish_reason TEXT,
              error TEXT,
              created_at TEXT NOT NULL,
              duration_ms INTEGER
            )
        """)
        db.execSQL("CREATE INDEX idx_ai_traces_task ON ai_traces(task_id, id)")
        db.execSQL("""
            CREATE TABLE ai_transcriptions (
              task_id TEXT NOT NULL,
              question_id TEXT NOT NULL,
              image_fingerprint TEXT NOT NULL,
              transcription TEXT NOT NULL,
              model TEXT,
              created_at TEXT NOT NULL,
              updated_at TEXT NOT NULL,
              PRIMARY KEY (task_id, question_id, image_fingerprint)
            )
        """)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun getSetting(key: String): String? {
        readableDatabase.rawQuery("SELECT value FROM settings WHERE key = ?", arrayOf(key)).use { c ->
            return if (c.moveToFirst()) c.getString(0) else null
        }
    }

    fun setSetting(key: String, value: String) {
        val values = ContentValues().apply {
            put("key", key); put("value", value); put("updated_at", nowIso())
        }
        writableDatabase.insertWithOnConflict("settings", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun upsertCourse(course: Course, syncedAt: String = nowIso()): String {
        val id = if (course.id.isNotBlank()) course.id else "cx:course:${course.sourceId}:${course.classId}"
        val values = ContentValues().apply {
            put("id", id)
            put("source", "chaoxing")
            put("source_id", course.sourceId)
            put("class_id", course.classId)
            put("name", course.name)
            put("teacher", course.teacher)
            put("cpi", course.cpi)
            put("enc", course.enc)
            put("color", course.color)
            put("task_total", course.taskTotal)
            put("task_done", course.taskDone)
            put("progress", course.progress)
            put("auto_plan_enabled", if (course.autoPlanEnabled) 1 else 0)
            put("course_rank", course.courseRank)
            put("rank_total", course.rankTotal)
            put("hidden", 0)
            put("synced_at", syncedAt)
        }
        writableDatabase.insertWithOnConflict("courses", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        return id
    }

    fun listCourses(includeHidden: Boolean = false): List<Course> {
        val sql = "SELECT * FROM courses ${if (includeHidden) "" else "WHERE hidden = 0"} ORDER BY name"
        readableDatabase.rawQuery(sql, null).use { c ->
            val list = mutableListOf<Course>()
            while (c.moveToNext()) {
                list.add(Course(
                    id = c.text("id"), sourceId = c.text("source_id"), classId = c.text("class_id"),
                    name = c.text("name"), teacher = c.text("teacher"), cpi = c.text("cpi"),
                    enc = c.text("enc"), color = c.text("color"), taskTotal = c.getIntDefault("task_total"),
                    taskDone = c.getIntDefault("task_done"), progress = c.getDouble(c.getColumnIndexOrThrow("progress")),
                    autoPlanEnabled = c.bool("auto_plan_enabled"), courseRank = c.intOrNull("course_rank"),
                    rankTotal = c.intOrNull("rank_total"),
                ))
            }
            return list
        }
    }

    fun getCourse(id: String): Course? = listCourses(true).firstOrNull { it.id == id }

    fun updateCourse(course: Course) {
        val values = ContentValues().apply {
            put("name", course.name); put("teacher", course.teacher); put("cpi", course.cpi); put("enc", course.enc)
            put("color", course.color); put("task_total", course.taskTotal); put("task_done", course.taskDone)
            put("progress", course.progress); put("auto_plan_enabled", if (course.autoPlanEnabled) 1 else 0)
            put("course_rank", course.courseRank); put("rank_total", course.rankTotal)
        }
        writableDatabase.update("courses", values, "id = ?", arrayOf(course.id))
    }

    fun updateCourseRanking(id: String, rank: Int, total: Int?) {
        val values = ContentValues().apply {
            put("course_rank", rank); put("rank_total", total)
        }
        writableDatabase.update("courses", values, "id = ?", arrayOf(id))
    }

    fun hideMissingCourses(ids: Collection<String>) {
        writableDatabase.beginTransaction()
        try {
            if (ids.isNotEmpty()) {
                val placeholders = ids.joinToString(",") { "?" }
                writableDatabase.execSQL("UPDATE courses SET hidden = 1 WHERE hidden = 0 AND id NOT IN ($placeholders)", ids.toTypedArray())
            } else {
                writableDatabase.execSQL("UPDATE courses SET hidden = 1 WHERE hidden = 0")
            }
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
    }

    fun upsertTask(task: TaskItem): Boolean {
        val existing = readableDatabase.rawQuery("SELECT id FROM tasks WHERE source = 'chaoxing' AND source_id = ?", arrayOf(task.sourceId)).use { it.moveToFirst() }
        val id = task.id.ifBlank { "cx:${task.kind}:${task.sourceId}" }
        val now = nowIso()
        val values = ContentValues().apply {
            put("id", id); put("source", "chaoxing"); put("source_id", task.sourceId); put("kind", task.kind)
            put("subtype", task.subtype); put("course_id", task.courseId); put("course_name", task.courseName)
            put("title", task.title); put("description", task.description); put("status", task.status)
            put("score", task.score); put("deadline", task.deadline); put("start_at", task.startAt)
            put("completed", if (task.completed) 1 else 0); put("completed_at", task.completedAt)
            put("active", if (task.active) 1 else 0); put("ignored", if (task.ignored) 1 else 0)
            put("pinned", if (task.pinned) 1 else 0); put("priority", task.priority)
            put("estimated_minutes", task.estimatedMinutes); put("url", task.url); put("detail_url", task.detailUrl)
            put("raw", task.raw); put("last_seen_at", now); put("synced_at", now)
            put("first_seen_at", now); put("completion_source", "source")
        }
        writableDatabase.insertWithOnConflict("tasks", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        if (task.completed) {
            writableDatabase.execSQL("UPDATE automation_jobs SET status='superseded', message='任务已完成，历史提示自动关闭', finished_at=COALESCE(finished_at, ?) WHERE task_id=? AND status IN ('manual_required','failed','cancelled','awaiting_interaction')", arrayOf(now, id))
        }
        return !existing
    }

    fun getTask(id: String): TaskItem? = listTasks(true).firstOrNull { it.id == id }

    fun listTasks(includeAll: Boolean = false): List<TaskItem> {
        val where = if (includeAll) "" else "WHERE active = 1 AND ignored = 0"
        readableDatabase.rawQuery("SELECT * FROM tasks $where ORDER BY (completed = 0) DESC, pinned DESC, COALESCE(deadline, '9999')", null).use { c ->
            val list = mutableListOf<TaskItem>()
            while (c.moveToNext()) {
                list.add(TaskItem(
                    id = c.text("id"), sourceId = c.text("source_id"), kind = c.text("kind"), subtype = c.text("subtype"),
                    courseId = c.nullableText("course_id"), courseName = c.text("course_name"), title = c.text("title"),
                    description = c.text("description"), status = c.text("status"), score = c.doubleOrNull("score"),
                    deadline = c.nullableText("deadline"), startAt = c.nullableText("start_at"), completed = c.bool("completed"),
                    completedAt = c.nullableText("completed_at"), active = c.bool("active"), ignored = c.bool("ignored"),
                    pinned = c.bool("pinned"), priority = c.getIntDefault("priority"), estimatedMinutes = c.getIntDefault("estimated_minutes"),
                    url = c.text("url"), detailUrl = c.text("detail_url"), raw = c.text("raw"),
                ))
            }
            return list
        }
    }

    fun updateTaskFlags(id: String, completed: Boolean? = null, pinned: Boolean? = null, ignored: Boolean? = null) {
        val values = ContentValues().apply {
            if (completed != null) { put("completed", if (completed) 1 else 0); put("completed_at", if (completed) nowIso() else null) }
            if (pinned != null) put("pinned", if (pinned) 1 else 0)
            if (ignored != null) put("ignored", if (ignored) 1 else 0)
        }
        if (values.size() > 0) writableDatabase.update("tasks", values, "id = ?", arrayOf(id))
    }

    fun deactivateCourseTasks(courseId: String, kind: String) {
        writableDatabase.execSQL(
            "UPDATE tasks SET active = 0 WHERE source = 'chaoxing' AND kind = ? AND course_id = ? AND active = 1",
            arrayOf(kind, courseId),
        )
    }

    fun markTaskCompleted(id: String, source: String = "automation") {
        val values = ContentValues().apply {
            put("completed", 1); put("completed_at", nowIso()); put("completion_source", source); put("active", 0)
        }
        writableDatabase.update("tasks", values, "id = ?", arrayOf(id))
    }

    fun countTasks(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM tasks WHERE active = 1 AND ignored = 0 AND completed = 0", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun deleteMissingTasks(kinds: Collection<String>, seenIds: Collection<String>) {
        val kindPlaceholders = kinds.joinToString(",") { "?" }
        val sql = if (seenIds.isEmpty()) "UPDATE tasks SET active = 0 WHERE kind IN ($kindPlaceholders)"
        else "UPDATE tasks SET active = 0 WHERE kind IN ($kindPlaceholders) AND id NOT IN (${seenIds.joinToString(",") { "?" }})"
        val args = (kinds + if (seenIds.isEmpty()) emptyList() else seenIds).toTypedArray()
        writableDatabase.execSQL(sql, args)
    }

    fun replaceTimetable(lessons: List<TimetableLesson>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("timetable", null, null)
            for (lesson in lessons) {
                val values = ContentValues().apply {
                    put("id", lesson.id); put("course_name", lesson.courseName); put("teacher", lesson.teacher)
                    put("room", lesson.room); put("day_of_week", lesson.dayOfWeek); put("start_period", lesson.startPeriod)
                    put("end_period", lesson.endPeriod); put("start_time", lesson.startTime); put("end_time", lesson.endTime)
                    put("weeks", JSONArray(lesson.weeks).toString()); put("campus", lesson.campus)
                }
                writableDatabase.insert("timetable", null, values)
            }
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
    }

    fun listTimetable(): List<TimetableLesson> {
        readableDatabase.rawQuery("SELECT * FROM timetable ORDER BY day_of_week, start_period", null).use { c ->
            val list = mutableListOf<TimetableLesson>()
            while (c.moveToNext()) {
                val weeks = mutableListOf<Int>()
                runCatching { val arr = JSONArray(c.text("weeks")); for (i in 0 until arr.length()) weeks.add(arr.optInt(i)) }
                list.add(TimetableLesson(
                    id = c.text("id"), courseName = c.text("course_name"), teacher = c.text("teacher"), room = c.text("room"),
                    dayOfWeek = c.getIntDefault("day_of_week"), startPeriod = c.getIntDefault("start_period"),
                    endPeriod = c.getIntDefault("end_period"), startTime = c.text("start_time"), endTime = c.text("end_time"),
                    weeks = weeks, campus = c.text("campus"),
                ))
            }
            return list
        }
    }

    fun listBlocks(start: String? = null, end: String? = null): List<TimeBlock> {
        val where = if (start != null && end != null) "WHERE b.end_at > ? AND b.start_at < ?" else ""
        val args = if (start != null && end != null) arrayOf(start, end) else null
        val sql = """SELECT b.*, t.title AS task_title, t.course_name AS course_name
            FROM time_blocks b LEFT JOIN tasks t ON t.id = b.task_id $where ORDER BY b.start_at"""
        readableDatabase.rawQuery(sql, args).use { c ->
            val list = mutableListOf<TimeBlock>()
            while (c.moveToNext()) {
                list.add(TimeBlock(
                    id = c.text("id"), taskId = c.nullableText("task_id"), title = c.text("title"), kind = c.text("kind"),
                    startAt = c.text("start_at"), endAt = c.text("end_at"), minutes = c.getIntDefault("minutes"),
                    status = c.text("status"), locked = c.bool("locked"), source = c.text("source"),
                    explanation = c.text("explanation"), taskTitle = c.nullableText("task_title"), courseName = c.nullableText("course_name"),
                ))
            }
            return list
        }
    }

    fun replaceAutoBlocks(blocks: List<TimeBlock>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("time_blocks", "source = 'auto' AND locked = 0 AND status = 'planned'", null)
            for (b in blocks) {
                val values = ContentValues().apply {
                    put("id", b.id); put("task_id", b.taskId); put("title", b.title); put("kind", b.kind)
                    put("start_at", b.startAt); put("end_at", b.endAt); put("minutes", b.minutes); put("status", b.status)
                    put("locked", if (b.locked) 1 else 0); put("source", b.source); put("explanation", b.explanation)
                    put("created_at", nowIso()); put("updated_at", nowIso())
                }
                writableDatabase.insertWithOnConflict("time_blocks", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
    }

    fun insertBlock(block: TimeBlock) {
        val values = ContentValues().apply {
            put("id", block.id); put("task_id", block.taskId); put("title", block.title); put("kind", block.kind)
            put("start_at", block.startAt); put("end_at", block.endAt); put("minutes", block.minutes); put("status", block.status)
            put("locked", if (block.locked) 1 else 0); put("source", block.source); put("explanation", block.explanation)
            put("created_at", nowIso()); put("updated_at", nowIso())
        }
        writableDatabase.insertWithOnConflict("time_blocks", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteBlock(id: String) { writableDatabase.delete("time_blocks", "id = ?", arrayOf(id)) }

    fun insertJob(taskId: String?, kind: String, title: String): Long {
        val values = ContentValues().apply {
            put("task_id", taskId); put("kind", kind); put("title", title); put("status", "queued")
            put("progress", 0); put("message", "排队中"); put("created_at", nowIso())
        }
        return writableDatabase.insert("automation_jobs", null, values)
    }

    fun updateJob(id: Long, status: String? = null, progress: Int? = null, message: String? = null, logLine: String? = null) {
        val current = getJob(id)
        val values = ContentValues().apply {
            if (status != null) {
                put("status", status)
                if (status == "running") put("started_at", current?.startedAt ?: nowIso())
                if (status in setOf("completed", "failed", "manual_required", "awaiting_submit", "awaiting_interaction", "cancelled", "superseded")) {
                    put("finished_at", nowIso())
                }
            }
            if (progress != null) put("progress", progress.coerceIn(0, 100))
            if (message != null) put("message", message)
            if (logLine != null) put("log", ((current?.log ?: "") + logLine + "\n").takeLast(12000))
        }
        if (values.size() > 0) writableDatabase.update("automation_jobs", values, "id = ?", arrayOf(id.toString()))
    }

    fun listJobs(limit: Int = 100): List<AutomationJob> {
        readableDatabase.rawQuery("SELECT * FROM automation_jobs ORDER BY id DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            val list = mutableListOf<AutomationJob>()
            while (c.moveToNext()) {
                list.add(AutomationJob(
                    id = c.getLong(c.getColumnIndexOrThrow("id")), taskId = c.nullableText("task_id"),
                    kind = c.text("kind"), title = c.text("title"), status = c.text("status"),
                    progress = c.getIntDefault("progress"), message = c.text("message"), log = c.text("log"),
                    attempts = c.getIntDefault("attempts"), createdAt = c.text("created_at"),
                    startedAt = c.nullableText("started_at"), finishedAt = c.nullableText("finished_at"),
                ))
            }
            return list
        }
    }

    fun getJob(id: Long): AutomationJob? = listJobs(1000).firstOrNull { it.id == id }

    fun updateJobStatusByTask(taskId: String, from: Collection<String>, status: String, message: String) {
        if (from.isEmpty()) return
        writableDatabase.execSQL(
            "UPDATE automation_jobs SET status=?, message=?, finished_at=COALESCE(finished_at, ?) WHERE task_id=? AND status IN (${from.joinToString(",") { "'$it'" }})",
            arrayOf(status, message, nowIso(), taskId),
        )
    }

    fun insertNotification(level: String, title: String, body: String, taskId: String? = null) {
        val values = ContentValues().apply {
            put("level", level); put("title", title); put("body", body); put("task_id", taskId); put("created_at", nowIso())
        }
        writableDatabase.insert("notifications", null, values)
    }

    fun listNotifications(limit: Int = 100): List<AppNotification> {
        readableDatabase.rawQuery("SELECT * FROM notifications ORDER BY id DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            val list = mutableListOf<AppNotification>()
            while (c.moveToNext()) {
                list.add(AppNotification(
                    id = c.getLong(c.getColumnIndexOrThrow("id")), level = c.text("level"), title = c.text("title"),
                    body = c.text("body"), taskId = c.nullableText("task_id"), createdAt = c.text("created_at"),
                    readAt = c.nullableText("read_at"),
                ))
            }
            return list
        }
    }

    fun markNotificationsRead(ids: List<Long>? = null) {
        val now = nowIso()
        if (ids.isNullOrEmpty()) {
            writableDatabase.execSQL("UPDATE notifications SET read_at = ? WHERE read_at IS NULL", arrayOf(now))
        } else {
            for (id in ids) writableDatabase.execSQL("UPDATE notifications SET read_at = ? WHERE id = ?", arrayOf(now, id.toString()))
        }
    }

    fun insertSyncRun(mode: String = "full"): Long {
        val values = ContentValues().apply { put("mode", mode); put("status", "running"); put("started_at", nowIso()) }
        return writableDatabase.insert("sync_runs", null, values)
    }

    fun updateSyncRun(id: Long, stats: String, error: String? = null) {
        val values = ContentValues().apply {
            put("status", if (error == null) "completed" else "failed"); put("finished_at", nowIso())
            put("stats", stats); put("error", error)
        }
        writableDatabase.update("sync_runs", values, "id = ?", arrayOf(id.toString()))
    }

    fun latestSyncRun(): SyncRun? {
        readableDatabase.rawQuery("SELECT * FROM sync_runs ORDER BY id DESC LIMIT 1", null).use { c ->
            if (!c.moveToFirst()) return null
            return SyncRun(
                id = c.getLong(c.getColumnIndexOrThrow("id")), mode = c.text("mode"), status = c.text("status"),
                startedAt = c.text("started_at"), finishedAt = c.nullableText("finished_at"),
                stats = c.text("stats"), error = c.nullableText("error"),
            )
        }
    }

    fun insertActivity(type: String, message: String) {
        val values = ContentValues().apply { put("type", type); put("message", message); put("created_at", nowIso()) }
        writableDatabase.insert("activity_log", null, values)
    }

    fun insertTrace(values: ContentValues) { writableDatabase.insert("ai_traces", null, values) }

    fun listTraces(taskId: String? = null, limit: Int = 100): List<AiTrace> {
        val args = if (taskId != null) arrayOf(taskId, limit.toString()) else arrayOf(limit.toString())
        val sql = "SELECT * FROM ai_traces ${if (taskId != null) "WHERE task_id = ?" else ""} ORDER BY id DESC LIMIT ?"
        readableDatabase.rawQuery(sql, args).use { c ->
            val list = mutableListOf<AiTrace>()
            while (c.moveToNext()) {
                list.add(AiTrace(
                    id = c.getLong(c.getColumnIndexOrThrow("id")), jobId = c.longOrNull("job_id"), taskId = c.nullableText("task_id"),
                    taskTitle = c.text("task_title"), mode = c.text("mode"), questionIndex = c.intOrNull("question_index"),
                    questionId = c.nullableText("question_id"), questionType = c.text("question_type"),
                    questionTitle = c.text("question_title"), optionsJson = c.text("options_json"),
                    imagesJson = c.text("images_json"), draftAnswer = c.nullableText("draft_answer"),
                    answer = c.nullableText("answer"), rawAnswer = c.nullableText("raw_answer"),
                    model = c.text("model"), reasoning = c.text("reasoning"), content = c.text("content"),
                    requestJson = c.text("request_json"), responseJson = c.text("response_json"),
                    usageJson = c.text("usage_json"), finishReason = c.nullableText("finish_reason"),
                    error = c.nullableText("error"), createdAt = c.text("created_at"), durationMs = c.longOrNull("duration_ms"),
                ))
            }
            return list
        }
    }

    fun closeDb() { close() }
}
