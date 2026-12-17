package cn.openwtu.ichaoxingboard.data

data class Course(
    val id: String,
    val sourceId: String,
    val classId: String,
    val name: String,
    val teacher: String = "",
    val cpi: String = "",
    val enc: String = "",
    val color: String = "#1B4DFF",
    val taskTotal: Int = 0,
    val taskDone: Int = 0,
    val progress: Double = 0.0,
    val autoPlanEnabled: Boolean = false,
    val courseRank: Int? = null,
    val rankTotal: Int? = null,
    val pendingCount: Int = 0,
    val completedCount: Int = 0,
    val nextDeadline: String? = null,
)

data class TaskItem(
    val id: String,
    val sourceId: String,
    val kind: String,
    val subtype: String = "",
    val courseId: String? = null,
    val courseName: String = "",
    val title: String,
    val description: String = "",
    val status: String = "",
    val score: Double? = null,
    val deadline: String? = null,
    val startAt: String? = null,
    val completed: Boolean = false,
    val completedAt: String? = null,
    val active: Boolean = true,
    val ignored: Boolean = false,
    val pinned: Boolean = false,
    val priority: Int = 0,
    val estimatedMinutes: Int = 45,
    val url: String = "",
    val detailUrl: String = "",
    val raw: String = "",
) {
    val kindLabel: String
        get() = when (kind) {
            "homework" -> "作业"
            "exam" -> "考试"
            "chapter" -> "章节任务"
            "activity" -> "课堂活动"
            "notice" -> "通知"
            "discussion" -> "讨论"
            "live" -> "直播"
            "todo" -> "待办"
            else -> kind
        }
}

data class TimetableLesson(
    val id: String,
    val courseName: String,
    val teacher: String,
    val room: String,
    val dayOfWeek: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val startTime: String,
    val endTime: String,
    val weeks: List<Int> = emptyList(),
    val campus: String = "",
)

data class TimeBlock(
    val id: String,
    val taskId: String?,
    val title: String,
    val kind: String,
    val startAt: String,
    val endAt: String,
    val minutes: Int,
    val status: String = "planned",
    val locked: Boolean = false,
    val source: String = "auto",
    val explanation: String = "",
    val taskTitle: String? = null,
    val courseName: String? = null,
)

data class AutomationJob(
    val id: Long,
    val taskId: String?,
    val kind: String,
    val title: String,
    val status: String,
    val progress: Int = 0,
    val message: String = "",
    val log: String = "",
    val attempts: Int = 0,
    val createdAt: String = "",
    val startedAt: String? = null,
    val finishedAt: String? = null,
) {
    val statusLabel: String
        get() = when (status) {
            "queued" -> "排队中"
            "running" -> "执行中"
            "completed" -> "已完成"
            "failed" -> "失败"
            "manual_required" -> "需要人工"
            "awaiting_submit" -> "待手动提交"
            "awaiting_interaction" -> "等待验证"
            "cancelled" -> "已取消"
            "superseded" -> "已解决"
            else -> status
        }
}

data class AppNotification(
    val id: Long,
    val level: String,
    val title: String,
    val body: String,
    val taskId: String?,
    val createdAt: String,
    val readAt: String? = null,
)

data class AiConfig(
    val enabled: Boolean = false,
    val endpoint: String = "https://api.deepseek.com",
    val apiKey: String = "",
    val model: String = "deepseek-flash",
    val autoSubmit: Boolean = false,
)

data class NotificationConfig(
    val androidEnabled: Boolean = true,
    val serverChanKey: String = "",
    val wecomWebhook: String = "",
    val qmsgKey: String = "",
    val qmsgType: String = "qq",
    val webhook: String = "",
    val emailEnabled: Boolean = false,
    val emailHost: String = "",
    val emailPort: Int = 465,
    val emailSecure: Boolean = true,
    val emailUser: String = "",
    val emailPass: String = "",
    val emailTo: String = "",
    val quietStart: String = "23:00",
    val quietEnd: String = "07:00",
)

data class GeneralConfig(
    val autoSyncEnabled: Boolean = true,
    val autoPlanEnabled: Boolean = true,
    val syncNotices: Boolean = true,
    val syncIntervalMinutes: Int = 30,
    val reminderOffsetsMinutes: List<Int> = listOf(4320, 1440, 180, 60),
)

data class AccountInfo(
    val bound: Boolean,
    val username: String = "",
    val lastLoginAt: String? = null,
)

data class SyncRun(
    val id: Long,
    val mode: String,
    val status: String,
    val startedAt: String,
    val finishedAt: String? = null,
    val stats: String = "{}",
    val error: String? = null,
)

data class AiTrace(
    val id: Long,
    val jobId: Long?,
    val taskId: String?,
    val taskTitle: String,
    val mode: String,
    val questionIndex: Int?,
    val questionId: String?,
    val questionType: String,
    val questionTitle: String,
    val optionsJson: String,
    val imagesJson: String,
    val draftAnswer: String?,
    val answer: String?,
    val rawAnswer: String?,
    val model: String,
    val reasoning: String,
    val content: String,
    val requestJson: String,
    val responseJson: String,
    val usageJson: String,
    val finishReason: String?,
    val error: String?,
    val createdAt: String,
    val durationMs: Long?,
)

data class DashboardStats(
    val active: Int = 0,
    val overdue: Int = 0,
    val dueToday: Int = 0,
    val due72h: Int = 0,
    val completedToday: Int = 0,
    val courses: Int = 0,
    val unread: Int = 0,
    val todayBlocks: Int = 0,
    val todayClasses: Int = 0,
    val byKind: Map<String, Int> = emptyMap(),
)

data class DashboardData(
    val stats: DashboardStats,
    val focus: List<TaskItem>,
    val upcoming: List<TaskItem>,
    val recentCompleted: List<TaskItem>,
    val todayBlocks: List<TimeBlock>,
    val todayClasses: List<TimetableLesson>,
    val nextDeadline: TaskItem?,
)

data class InteractionRequest(
    val id: Long,
    val jobId: Long?,
    val taskId: String?,
    val kind: String,
    val title: String,
    val url: String,
    val message: String,
    val createdAt: Long = System.currentTimeMillis(),
)

data class InteractionResult(
    val url: String,
    val html: String,
    val cookies: Map<String, String>,
    val recognized: Boolean,
)

data class LoginResult(
    val ok: Boolean,
    val message: String,
    val needsInteraction: Boolean = false,
    val interactionUrl: String? = null,
)
