package cn.openwtu.ichaoxingboard.chaoxing

import cn.openwtu.ichaoxingboard.data.TimetableLesson
import org.json.JSONObject

data class ParsedCourse(
    val courseId: String,
    val classId: String,
    val name: String,
    val teacher: String = "",
    val cpi: String = "",
    val enc: String = "",
    val coverUrl: String = "",
)

data class ParsedMobileTask(
    val sourceId: String,
    val kind: String,
    val title: String,
    val status: String,
    val courseId: String,
    val classId: String,
    val detailUrl: String,
    val courseName: String = "",
)

data class CoursePoint(
    val id: String,
    val title: String,
    val jobCount: Int,
    val completed: Boolean,
    val locked: Boolean,
    val hint: String,
)

data class ChapterJob(
    val type: String,
    val jobid: String,
    val name: String,
    val passed: Boolean = false,
    val objectid: String = "",
    val otherinfo: String = "",
    val jtoken: String = "",
    val aid: String = "",
    val mid: String = "",
    val enc: String = "",
    val raw: JSONObject = JSONObject(),
)

data class ChapterCards(
    val jobs: List<ChapterJob>,
    val defaults: JSONObject,
    val notOpen: Boolean,
    val emptyPage: Boolean,
)

data class DeadlineInfo(val startAt: String? = null, val deadline: String? = null)
data class TaskResultInfo(val score: Double? = null, val completedAt: String? = null)
data class TaskDetailInfo(
    val startAt: String? = null,
    val deadline: String? = null,
    val score: Double? = null,
    val completedAt: String? = null,
    val rawText: String = "",
)

data class TimetableData(
    val termStart: String?,
    val currentWeek: Int,
    val maxWeek: Int,
    val lessons: List<TimetableLesson>,
)

data class RankingInfo(
    val rank: Int,
    val total: Int?,
    val taskDone: Int? = null,
    val taskTotal: Int? = null,
    val discussions: Int? = null,
    val visits: Int? = null,
    val studyDays: Int? = null,
)

data class ParsedQuestion(
    val id: String,
    val type: String,
    val title: String,
    val options: List<String> = emptyList(),
    val images: List<String> = emptyList(),
    val draftAnswer: String? = null,
    val candidateAnswer: String? = null,
    val index: Int = 0,
)

data class QuizParsed(
    val form: Map<String, String>,
    val questions: List<ParsedQuestion>,
    val answers: Map<String, String>,
)

data class HomeworkQuestion(
    val index: Int,
    val total: Int,
    val qid: String,
    val qtype: String,
    val title: String,
    val options: List<OptionItem>,
    val images: List<String>,
    val savedAnswer: String,
    val answerField: String,
    val form: Map<String, String>,
    val work: HomeworkWork,
)

data class OptionItem(val letter: String, val text: String, val value: String = "")

data class HomeworkWork(
    val courseId: String,
    val classId: String,
    val workId: String,
    val workAnswerId: String,
    val knowledgeid: String,
    val enc: String,
)

data class ParsedExamNotes(
    val answerId: String,
    val jumpTpl: String,
    val captchaCheck: String,
    val captchaId: String = "",
)

data class ExamOption(val value: String, val text: String)

data class ParsedExamQuestion(
    val pageUrl: String,
    val fields: List<Pair<String, String>>,
    val fd: Map<String, String>,
    val qid: String,
    val qtypeCode: String,
    val typeName: String,
    val stem: String,
    val options: List<ExamOption>,
    val images: List<String>,
    val total: Int,
    val remainTime: String,
    val encLastUpdateTime: String,
    val enc: String,
)

data class ParsedActivity(
    val id: String,
    val title: String,
    val type: String,
    val status: Int,
    val startAt: Long,
    val endAt: Long,
)

data class ParsedNotice(
    val id: String,
    val title: String,
    val url: String,
)
