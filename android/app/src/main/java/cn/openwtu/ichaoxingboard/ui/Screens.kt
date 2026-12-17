package cn.openwtu.ichaoxingboard.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.openwtu.ichaoxingboard.data.AppRepository
import cn.openwtu.ichaoxingboard.data.Course
import cn.openwtu.ichaoxingboard.data.TaskItem
import cn.openwtu.ichaoxingboard.data.TimetableLesson
import cn.openwtu.ichaoxingboard.data.TimeBlock
import cn.openwtu.ichaoxingboard.ui.theme.BrandAmber
import cn.openwtu.ichaoxingboard.ui.theme.BrandAmberSoft
import cn.openwtu.ichaoxingboard.ui.theme.BrandIndigo
import cn.openwtu.ichaoxingboard.ui.theme.BrandIndigoSoft
import cn.openwtu.ichaoxingboard.ui.theme.BrandMint
import cn.openwtu.ichaoxingboard.ui.theme.BrandMintSoft
import cn.openwtu.ichaoxingboard.ui.theme.BrandRose
import cn.openwtu.ichaoxingboard.ui.theme.BrandRoseSoft
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun toast(context: android.content.Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

private val AsiaZone: ZoneId = ZoneId.of("Asia/Shanghai")

private fun parseUserDeadline(raw: String): String? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    return runCatching {
        val normalized = text.replace('/', '-').replace('：', ':')
        val formatter = DateTimeFormatter.ofPattern("yyyy-M-d H:mm")
        val dateTime = LocalDateTime.parse(normalized, formatter)
        dateTime.atZone(AsiaZone).toInstant().toString()
    }.getOrNull()
}

@Composable
fun LoginScreen(repo: AppRepository, onLoggedIn: () -> Unit, onOpenWeb: () -> Unit) {
    val context = LocalContext.current
    var username by remember { mutableStateOf(repo.config.username) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFF5F3ED), Color(0xFFE9EDFF), Color(0xFFF7F5EF)))),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 36.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundGlyph("课", BrandIndigo, Color.White, 52.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("课序", style = MaterialTheme.typography.headlineMedium, color = BrandIndigo)
                    Text("独立 Android 学习工作台", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("欢迎回来", style = MaterialTheme.typography.titleLarge)
                    Text("登录后把作业、考试、课程章节和日程收进一个工作台。数据只保存在这台手机上。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(username, { username = it }, label = { Text("学习通账号") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                    OutlinedTextField(password, { password = it }, label = { Text("密码") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                    Button(onClick = {
                        if (username.isBlank() || password.isBlank()) { toast(context, "请输入账号和密码"); return@Button }
                        busy = true
                        scope.launch {
                            val result = runCatching { repo.login(username.trim(), password) }.getOrElse {
                                cn.openwtu.ichaoxingboard.data.LoginResult(false, it.message ?: "登录失败")
                            }
                            busy = false
                            if (result.ok) { toast(context, "登录成功"); onLoggedIn() }
                            else {
                                toast(context, result.message)
                                if (result.needsInteraction) onOpenWeb()
                            }
                        }
                    }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White) else Text("登录学习通", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(onClick = onOpenWeb, modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(14.dp)) {
                        Text("页面登录 / 验证码 / 手机验证")
                    }
                }
            }
            Text("遇到滑块或手机验证时，App 会直接打开真实学习通页面，完成验证后自动回到工作台。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
        }
    }
}

@Composable
fun TodayScreen(
    repo: AppRepository, refreshKey: Int, onNavigate: (String) -> Unit,
    onTask: (TaskItem) -> Unit, onAuto: (TaskItem) -> Unit, onChanged: () -> Unit,
) {
    val data = remember(refreshKey) { repo.dashboard() }
    val notifications = remember(refreshKey) { repo.db.listNotifications(8) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF3F55D6), Color(0xFF687CFF), Color(0xFF9EA9FF))))
                .padding(20.dp),
        ) {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("今日工作台", color = Color.White.copy(alpha = 0.84f), style = MaterialTheme.typography.labelMedium)
                    Pill("本地数据", Color.White.copy(alpha = 0.18f), Color.White)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    if (data.stats.active > 0) "今天有 ${data.stats.active} 件小事，\n慢慢来，一件件完成。" else "今天没有待办，\n可以安排一点自己的节奏。",
                    color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))
                Text("${dateLabel()} · 课程 ${data.stats.courses} 门 · 今日安排 ${data.stats.todayBlocks} 项", color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroChip("待办", data.stats.active.toString())
                    HeroChip("今日截止", data.stats.dueToday.toString())
                    HeroChip("已逾期", data.stats.overdue.toString())
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("任务", data.stats.active.toString(), Modifier.weight(1f), BrandIndigo, "未完成")
            StatCard("课程", data.stats.courses.toString(), Modifier.weight(1f), BrandMint, "已同步")
            StatCard("未读", data.stats.unread.toString(), Modifier.weight(1f), BrandAmber, "通知")
        }
        SectionTitle("今日重点", "按截止时间和置顶排序", "全部任务") { onNavigate("tasks") }
        if (data.focus.isEmpty()) EmptyState("✓", "今天很清爽", "没有待办任务，去“同步”看看学习通有没有新内容。")
        for (task in data.focus) TaskCard(task, onClick = { onTask(task) }, onToggle = { repo.updateTask(task.id, completed = !task.completed); onChanged() }, onAuto = { onAuto(task) })
        if (data.upcoming.isNotEmpty()) {
            SectionTitle("接下来", "未来 72 小时与更晚的任务")
            for (task in data.upcoming.take(8)) TaskCard(task, onClick = { onTask(task) }, onAuto = { onAuto(task) })
        }
        if (data.todayBlocks.isNotEmpty()) {
            SectionTitle("今日安排", "${data.todayBlocks.size} 个学习时段")
            for (block in data.todayBlocks) BlockCard(block)
        }
        if (data.todayClasses.isNotEmpty()) {
            SectionTitle("今日课程", "按课表显示")
            for (lesson in data.todayClasses) LessonCard(lesson)
        }
        if (notifications.isNotEmpty()) {
            SectionTitle("消息", "${notifications.size} 条最近通知", "全部已读") { repo.db.markNotificationsRead(); onChanged() }
            for (n in notifications.take(4)) {
                AppCard(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (n.readAt == null) BrandAmber else MaterialTheme.colorScheme.outline))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(n.title, style = MaterialTheme.typography.titleSmall)
                            Text(n.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (data.recentCompleted.isNotEmpty()) {
            SectionTitle("最近完成", "已提交或已有成绩")
            for (task in data.recentCompleted) TaskCard(task, onClick = { onTask(task) }, onToggle = { repo.updateTask(task.id, completed = !task.completed); onChanged() }, showAuto = false)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { onNavigate("automation") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("查看自动化队列与执行日志") }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun HeroChip(label: String, value: String) {
    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.15f)).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(value, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(alpha = 0.78f), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun BlockCard(block: TimeBlock) {
    AppCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(54.dp)) {
                Text(formatTime(block.startAt), style = MaterialTheme.typography.titleMedium, color = BrandIndigo)
                Text(formatTime(block.endAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(Modifier.width(3.dp).height(38.dp).clip(RoundedCornerShape(50)).background(if (block.source == "manual") BrandAmber else BrandIndigo))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(block.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                Text("${block.courseName.orEmpty()}${if (block.courseName.isNullOrBlank()) "" else " · "}${block.minutes} 分钟${if (block.source == "manual") " · 手动" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LessonCard(lesson: TimetableLesson) {
    AppCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundGlyph("课", BrandIndigoSoft, BrandIndigo, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(lesson.courseName, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                Text("第 ${lesson.startPeriod}-${lesson.endPeriod} 节 · ${lesson.startTime}-${lesson.endTime}${if (lesson.room.isNotBlank()) " · ${lesson.room}" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun TasksScreen(repo: AppRepository, refreshKey: Int, onTask: (TaskItem) -> Unit, onAuto: (TaskItem) -> Unit, onChanged: () -> Unit) {
    var filter by remember { mutableStateOf("pending") }
    var showNew by remember { mutableStateOf(false) }
    val all = remember(refreshKey) { repo.db.listTasks() }
    val tasks = all.filter {
        when (filter) {
            "pending" -> !it.completed
            "completed" -> it.completed
            "homework" -> it.kind == "homework"
            "exam" -> it.kind == "exam"
            "chapter" -> it.kind == "chapter"
            else -> true
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((key, label) in listOf("pending" to "待办", "completed" to "已完成", "homework" to "作业", "exam" to "考试", "chapter" to "章节", "all" to "全部")) {
                    FilterChip(
                        selected = filter == key, onClick = { filter = key }, label = { Text(label) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandIndigo, selectedLabelColor = Color.White),
                        border = null,
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("任务收件箱", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${tasks.size} 项", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (tasks.isEmpty()) EmptyState("○", "这里暂时没有任务", "切换筛选条件，或点击右下角新建一个任务。")
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 90.dp)) {
                items(tasks, key = { it.id }) { task ->
                    TaskCard(task, onClick = { onTask(task) }, onToggle = { repo.updateTask(task.id, completed = !task.completed); onChanged() }, onAuto = { onAuto(task) })
                }
            }
        }
        FloatingActionButton(
            onClick = { showNew = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            containerColor = BrandIndigo, contentColor = Color.White, shape = CircleShape,
        ) { Text("＋", fontSize = 24.sp, fontWeight = FontWeight.Bold) }
    }
    if (showNew) NewTaskDialog(repo, onDismiss = { showNew = false }, onSaved = { showNew = false; onChanged() })
}

@Composable
private fun NewTaskDialog(repo: AppRepository, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var deadline by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text("新建任务") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("任务标题") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                OutlinedTextField(deadline, { deadline = it }, label = { Text("截止时间（yyyy-MM-dd HH:mm，可空）") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (title.isBlank()) return@TextButton
                val iso = parseUserDeadline(deadline)
                repo.addManualTask(title.trim(), iso)
                onSaved()
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun CoursesScreen(repo: AppRepository, refreshKey: Int, onTask: (TaskItem) -> Unit, onAuto: (TaskItem) -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    var selectedId by remember { mutableStateOf<String?>(null) }
    val courses = remember(refreshKey) { repo.db.listCourses() }
    val selected = courses.firstOrNull { it.id == selectedId }
    if (selected == null) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("我的课程", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${courses.size} 门", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (courses.isEmpty()) EmptyState("▤", "还没有课程", "点击顶部“同步”从学习通读取课程和任务。")
            for (c in courses) {
                val tasks = remember(refreshKey, c.id) { repo.db.listTasks().filter { it.courseId == c.id } }
                val pending = tasks.count { !it.completed }
                AppCard(Modifier.fillMaxWidth().padding(vertical = 6.dp), onClick = { selectedId = c.id }) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RoundGlyph(c.name.take(1), BrandIndigoSoft, BrandIndigo, 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.name, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                                Text("${c.teacher.ifBlank { "未填写教师" }} · 待办 $pending 项", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Pill("${(c.progress * 100).toInt()}%", BrandMintSoft, BrandMint)
                        }
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(progress = { c.progress.toFloat() }, modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(50)), color = BrandIndigo, trackColor = BrandIndigoSoft)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            CourseMetric("章节进度", c.taskDone, c.taskTotal)
                            CourseMetric("待办", pending, null)
                            if (c.courseRank != null) CourseMetric("排名", c.courseRank, c.rankTotal)
                        }
                    }
                }
            }
        }
    } else {
        val tasks = remember(refreshKey, selected.id) { repo.db.listTasks().filter { it.courseId == selected.id } }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { selectedId = null }) { Text("← 全部课程") }
            }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(Color(0xFF3F55D6), Color(0xFF7A8CFF)))).padding(20.dp)) {
                Column {
                    Text(selected.name, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("${selected.teacher} · 进度 ${(selected.progress * 100).toInt()}%", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        HeroChip("待办", tasks.count { !it.completed }.toString())
                        HeroChip("已完成章节", selected.taskDone.toString())
                        HeroChip("总章节", selected.taskTotal.toString())
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("自动排程", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Switch(checked = selected.autoPlanEnabled, onCheckedChange = { repo.setCourseAutoPlan(selected.id, it); onChanged() })
            }
            Button(onClick = {
                var n = 0
                for (t in tasks) if (t.kind == "chapter" && !t.completed) { repo.enqueueTask(t.id, "chapter"); n++ }
                toast(context, if (n == 0) "没有待处理的章节" else "已加入 $n 个章节任务")
                onChanged()
            }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("自动处理未完成章节") }
            SectionTitle("课程任务", "${tasks.size} 项")
            for (task in tasks.sortedWith(compareBy({ it.completed }, { it.deadline ?: "9999" }))) {
                TaskCard(task, onClick = { onTask(task) }, onToggle = { repo.updateTask(task.id, completed = !task.completed); onChanged() }, onAuto = { onAuto(task) })
            }
        }
    }
}

@Composable
private fun CourseMetric(label: String, value: Int, total: Int?) {
    Column {
        Text(if (total != null) "$value/$total" else value.toString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun CalendarScreen(repo: AppRepository, refreshKey: Int, onTask: (TaskItem) -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val zone = AsiaZone
    var month by remember { mutableStateOf(YearMonth.now(zone)) }
    var selectedDay by remember { mutableStateOf(LocalDate.now(zone)) }
    var showAdd by remember { mutableStateOf(false) }
    val tasks = remember(refreshKey) { repo.db.listTasks().filter { !it.completed && it.deadline != null } }
    val blocks = remember(refreshKey) { repo.db.listBlocks(month.atDay(1).atStartOfDay(zone).toInstant().toString(), month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toString()) }
    val lessons = remember(refreshKey) { repo.db.listTimetable() }
    fun dateOf(iso: String?): LocalDate? = iso?.let { runCatching { Instant.parse(it).atZone(zone).toLocalDate() }.getOrNull() }
    val first = month.atDay(1)
    val offset = first.dayOfWeek.value - 1
    val days = (0 until offset).map { null as LocalDate? } + (1..month.lengthOfMonth()).map { month.atDay(it) as LocalDate? }
    val rows = days.chunked(7)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
        TextViewHeader()
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { month = month.minusMonths(1) }) { Text("‹") }
                    Text(month.format(DateTimeFormatter.ofPattern("yyyy 年 M 月")), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { month = month.plusMonths(1) }) { Text("›") }
                }
                Row(Modifier.fillMaxWidth()) {
                    for (d in listOf("一", "二", "三", "四", "五", "六", "日")) Text(d, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(4.dp))
                for (row in rows) {
                    Row(Modifier.fillMaxWidth()) {
                        for (day in row) {
                            if (day == null) {
                                Box(Modifier.weight(1f).aspectRatio(1f))
                            } else {
                                val hasTask = tasks.any { dateOf(it.deadline) == day }
                                val hasBlock = blocks.any { dateOf(it.startAt) == day }
                                val hasLesson = lessons.any { it.dayOfWeek == day.dayOfWeek.value }
                                val selected = day == selectedDay
                                Box(
                                    Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) BrandIndigo else Color.Transparent)
                                        .clickable { selectedDay = day },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(day.dayOfMonth.toString(), color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            if (hasTask) Box(Modifier.size(4.dp).clip(CircleShape).background(if (selected) Color.White else BrandAmber))
                                            if (hasBlock) Box(Modifier.size(4.dp).clip(CircleShape).background(if (selected) Color.White else BrandIndigo))
                                            if (hasLesson) Box(Modifier.size(4.dp).clip(CircleShape).background(if (selected) Color.White else BrandMint))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        SectionTitle("${selectedDay.monthValue} 月 ${selectedDay.dayOfMonth} 日 ${selectedDay.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.CHINA)}", "学习安排与截止任务", "添加安排") { showAdd = true }
        val dayTasks = tasks.filter { dateOf(it.deadline) == selectedDay }
        val dayBlocks = blocks.filter { dateOf(it.startAt) == selectedDay }
        val dayLessons = lessons.filter { it.dayOfWeek == selectedDay.dayOfWeek.value }
        if (dayTasks.isEmpty() && dayBlocks.isEmpty() && dayLessons.isEmpty()) EmptyState("◷", "这一天目前没有安排", "可以点右上角添加一个学习时段。")
        for (block in dayBlocks) {
            AppCard(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(52.dp)) {
                        Text(formatTime(block.startAt), style = MaterialTheme.typography.titleSmall, color = BrandIndigo)
                        Text(formatTime(block.endAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(block.title, style = MaterialTheme.typography.titleSmall)
                        Text("${block.minutes} 分钟${if (block.source == "manual") " · 手动安排" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { repo.deleteBlock(block.id); onChanged() }) { Text("删除") }
                }
            }
        }
        for (lesson in dayLessons) LessonCard(lesson)
        for (task in dayTasks) TaskCard(task, onClick = { onTask(task) }, showAuto = false)
        if (dayTasks.isEmpty() && dayBlocks.isNotEmpty()) Text("当天没有截止任务", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
        if (showAdd) NewBlockDialog(selectedDay, onDismiss = { showAdd = false }, onSaved = { showAdd = false; onChanged() }, repo = repo)
    }
}

@Composable
private fun TextViewHeader() {
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Text("日历", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("按月查看截止任务、课程与学习时段", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NewBlockDialog(day: LocalDate, onDismiss: () -> Unit, onSaved: () -> Unit, repo: AppRepository) {
    var title by remember { mutableStateOf("学习安排") }
    var start by remember { mutableStateOf("19:00") }
    var end by remember { mutableStateOf("20:30") }
    AlertDialog(
        onDismissRequest = onDismiss, shape = RoundedCornerShape(24.dp),
        title = { Text("添加学习安排") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("日期：$day", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(title, { title = it }, label = { Text("标题") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(start, { start = it }, label = { Text("开始 HH:mm") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp))
                    OutlinedTextField(end, { end = it }, label = { Text("结束 HH:mm") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val startIso = runCatching { day.atTime(LocalTime.parse(start)).atZone(AsiaZone).toInstant().toString() }.getOrNull()
                val endIso = runCatching { day.atTime(LocalTime.parse(end)).atZone(AsiaZone).toInstant().toString() }.getOrNull()
                if (title.isNotBlank() && startIso != null && endIso != null && endIso > startIso) {
                    repo.addManualBlock(title.trim(), startIso, endIso); onSaved()
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun AutomationScreen(repo: AppRepository, refreshKey: Int, onBrowse: (String, String) -> Unit, onChanged: () -> Unit) {
    val jobs = remember(refreshKey) { repo.db.listJobs(100) }
    val counts = jobs.groupingBy { it.status }.eachCount()
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("自动化队列", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("验证码、滑块、手机验证会在内嵌 WebView 中打开，完成后自动继续；失败时保留“完成，继续”兜底。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("执行中", ((counts["running"] ?: 0) + (counts["queued"] ?: 0)).toString(), Modifier.weight(1f), BrandIndigo, "队列")
            StatCard("等待验证", (counts["awaiting_interaction"] ?: 0).toString(), Modifier.weight(1f), BrandAmber, "交互")
            StatCard("已完成", (counts["completed"] ?: 0).toString(), Modifier.weight(1f), BrandMint, "成功")
        }
        if (jobs.isEmpty()) EmptyState("⚙", "还没有自动化任务", "在任务卡片点“AI”或课程页点“自动处理未完成章节”。")
        for (job in jobs) {
            val task = job.taskId?.let { repo.db.getTask(it) }
            AppCard(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(job.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2)
                            if (task != null) Text("${task.kindLabel} · ${task.courseName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Pill(job.statusLabel, statusColor(job.status).copy(alpha = 0.14f), statusColor(job.status))
                    }
                    if (job.status == "running" || job.status == "queued") {
                        LinearProgressIndicator(progress = { job.progress / 100f }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(6.dp).clip(RoundedCornerShape(50)), color = BrandIndigo, trackColor = BrandIndigoSoft)
                    }
                    if (job.message.isNotBlank()) Text(job.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    if (job.log.isNotBlank()) {
                        val lines = job.log.trim().lines().takeLast(4).joinToString("\n")
                        Text(lines, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).padding(8.dp))
                    }
                    if (job.status in listOf("awaiting_interaction", "manual_required", "failed", "awaiting_submit")) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val url = task?.url?.ifBlank { task.detailUrl }.orEmpty()
                            if (url.isNotBlank()) TextButton(onClick = { onBrowse(url, task?.title ?: job.title) }) { Text("打开页面") }
                            if (job.taskId != null) TextButton(onClick = { repo.enqueueTask(job.taskId, job.kind, job.title); onChanged() }) { Text("重新入队") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MoreScreen(
    repo: AppRepository, refreshKey: Int,
    onOpenAutomation: () -> Unit, onOpenSettings: () -> Unit, onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val tasks = remember(refreshKey) { repo.db.listTasks() }
    val jobs = remember(refreshKey) { repo.db.listJobs(100) }
    val notifications = remember(refreshKey) { repo.db.listNotifications(20) }
    val courses = remember(refreshKey) { repo.db.listCourses() }
    val activeJobs = jobs.count { it.status in listOf("queued", "running", "awaiting_interaction") }
    val waitingJobs = jobs.count { it.status == "awaiting_interaction" }
    val unread = notifications.count { it.readAt == null }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF3F55D6), Color(0xFF7F8DFF))))
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundGlyph(repo.config.username.take(1).ifBlank { "课" }, Color.White.copy(alpha = 0.2f), Color.White, 52.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(repo.config.username.ifBlank { "本地用户" }, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("独立学习工作台 · 数据只在本机", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                }
                Pill("已登录", Color.White.copy(alpha = 0.18f), Color.White)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("待办任务", tasks.count { !it.completed }.toString(), Modifier.weight(1f), BrandIndigo, "未完成")
            StatCard("课程", courses.size.toString(), Modifier.weight(1f), BrandMint, "已同步")
            StatCard("未读", unread.toString(), Modifier.weight(1f), BrandAmber, "消息")
        }
        Text("工作台入口", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        AppCard(Modifier.fillMaxWidth(), onClick = onOpenAutomation) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundGlyph("⚙", BrandAmberSoft, BrandAmber, 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("自动化队列", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            waitingJobs > 0 -> "$waitingJobs 个任务等待页面验证"
                            activeJobs > 0 -> "$activeJobs 个任务正在排队或执行"
                            else -> "章节、作业、考试 AI 自动化"
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (activeJobs > 0) Pill(activeJobs.toString(), BrandAmberSoft, BrandAmber)
                Spacer(Modifier.width(4.dp))
                Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        AppCard(Modifier.fillMaxWidth(), onClick = onOpenSettings) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundGlyph("✦", BrandIndigoSoft, BrandIndigo, 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("设置", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("AI 答题、通知渠道、同步与后台服务", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val summary = remember(refreshKey) { repo.dashboard() }
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("学习概览", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("今日安排 ${summary.stats.todayBlocks} 项", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    OverviewMetric("待办", summary.stats.active.toString(), Modifier.weight(1f))
                    OverviewMetric("今日截止", summary.stats.dueToday.toString(), Modifier.weight(1f))
                    OverviewMetric("已逾期", summary.stats.overdue.toString(), Modifier.weight(1f))
                    OverviewMetric("今日课程", summary.stats.todayClasses.toString(), Modifier.weight(1f))
                }
            }
        }
        if (notifications.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("最近消息", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { repo.db.markNotificationsRead(); onChanged() }) { Text("全部已读") }
            }
            for (n in notifications.take(3)) {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (n.readAt == null) BrandAmber else MaterialTheme.colorScheme.outline))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(n.title, style = MaterialTheme.typography.titleSmall)
                            Text(n.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Text("课序 Android · 独立本地数据 · GPL-3.0-only", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 10.dp))
    }
}

@Composable
private fun OverviewMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SettingsScreen(
    repo: AppRepository, refreshKey: Int, onLoggedOut: () -> Unit,
    onOpenWeb: () -> Unit, onOpenAutomation: () -> Unit, onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ai by remember { mutableStateOf(repo.config.ai) }
    var notifications by remember { mutableStateOf(repo.config.notifications) }
    var general by remember { mutableStateOf(repo.config.general) }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("设置", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        SettingsCard("账号", "◉") {
            Text("当前账号：${repo.config.username.ifEmpty { "未登录" }}", style = MaterialTheme.typography.bodyMedium)
            Text("凭据使用 Android Keystore 加密，仅保存在本机", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                buttonLike("网页登录 / 验证") { onOpenWeb() }
                TextButton(onClick = { repo.logout(); toast(context, "已退出登录"); onLoggedOut() }) { Text("退出登录", color = BrandRose) }
            }
        }
        SettingsCard("AI 答题", "✦") {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("启用 AI 答题", Modifier.weight(1f)); Switch(ai.enabled, { ai = ai.copy(enabled = it) }) }
            OutlinedTextField(ai.endpoint, { ai = ai.copy(endpoint = it) }, label = { Text("接口地址") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            OutlinedTextField(ai.model, { ai = ai.copy(model = it) }, label = { Text("模型") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            OutlinedTextField(ai.apiKey, { ai = ai.copy(apiKey = it) }, label = { Text("API Key（加密保存）") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) { Text("允许 AI 自动提交", Modifier.weight(1f)); Switch(ai.autoSubmit, { ai = ai.copy(autoSubmit = it) }) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { repo.config.ai = ai; toast(context, "AI 配置已保存"); onChanged() }, shape = RoundedCornerShape(13.dp)) { Text("保存") }
                OutlinedButton(enabled = !busy, onClick = {
                    repo.config.ai = ai; busy = true
                    scope.launch { runCatching { repo.testAi() }.onSuccess { toast(context, "AI 连接成功") }.onFailure { toast(context, it.message ?: "AI 连接失败") }; busy = false }
                }, shape = RoundedCornerShape(13.dp)) { Text("测试连接") }
            }
        }
        SettingsCard("通知", "◷") {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Android 通知", Modifier.weight(1f)); Switch(notifications.androidEnabled, { notifications = notifications.copy(androidEnabled = it) }) }
            OutlinedTextField(notifications.serverChanKey, { notifications = notifications.copy(serverChanKey = it) }, label = { Text("Server酱 Key") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            OutlinedTextField(notifications.wecomWebhook, { notifications = notifications.copy(wecomWebhook = it) }, label = { Text("企业微信 Webhook") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            OutlinedTextField(notifications.qmsgKey, { notifications = notifications.copy(qmsgKey = it) }, label = { Text("Qmsg Key") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            OutlinedTextField(notifications.webhook, { notifications = notifications.copy(webhook = it) }, label = { Text("通用 Webhook") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) { Text("邮件通知", Modifier.weight(1f)); Switch(notifications.emailEnabled, { notifications = notifications.copy(emailEnabled = it) }) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(notifications.emailHost, { notifications = notifications.copy(emailHost = it) }, label = { Text("SMTP 主机") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp))
                OutlinedTextField(notifications.emailPort.toString(), { notifications = notifications.copy(emailPort = it.toIntOrNull() ?: 465) }, label = { Text("端口") }, singleLine = true, modifier = Modifier.width(100.dp), shape = RoundedCornerShape(14.dp))
            }
            OutlinedTextField(notifications.emailUser, { notifications = notifications.copy(emailUser = it) }, label = { Text("发件账号") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            OutlinedTextField(notifications.emailPass, { notifications = notifications.copy(emailPass = it) }, label = { Text("SMTP 密码 / 授权码") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            OutlinedTextField(notifications.emailTo, { notifications = notifications.copy(emailTo = it) }, label = { Text("收件邮箱") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) { Text("SSL 直连（465 常用）", Modifier.weight(1f)); Switch(notifications.emailSecure, { notifications = notifications.copy(emailSecure = it) }) }
            Button(onClick = { repo.config.notifications = notifications; toast(context, "通知配置已保存"); onChanged() }, shape = RoundedCornerShape(13.dp)) { Text("保存通知") }
        }
        SettingsCard("同步与排程", "↻") {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("自动同步", Modifier.weight(1f)); Switch(general.autoSyncEnabled, { general = general.copy(autoSyncEnabled = it) }) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("自动排程", Modifier.weight(1f)); Switch(general.autoPlanEnabled, { general = general.copy(autoPlanEnabled = it) }) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("同步通知", Modifier.weight(1f)); Switch(general.syncNotices, { general = general.copy(syncNotices = it) }) }
            OutlinedTextField(general.syncIntervalMinutes.toString(), { general = general.copy(syncIntervalMinutes = it.toIntOrNull() ?: 30) }, label = { Text("同步间隔（分钟）") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            Button(onClick = { repo.config.general = general; toast(context, "同步配置已保存"); onChanged() }, shape = RoundedCornerShape(13.dp)) { Text("保存同步设置") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onOpenAutomation() }, shape = RoundedCornerShape(13.dp)) { Text("自动化队列") }
                OutlinedButton(onClick = { cn.openwtu.ichaoxingboard.service.AutomationService.start(context); toast(context, "后台服务已启动") }, shape = RoundedCornerShape(13.dp)) { Text("启动后台服务") }
            }
        }
        Text("课序 Android · 独立本地数据 · GPL-3.0-only", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
    }
}

@Composable
private fun SettingsCard(title: String, symbol: String, content: @Composable () -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundGlyph(symbol, BrandIndigoSoft, BrandIndigo, 34.dp)
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}

@Composable
private fun buttonLike(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, shape = RoundedCornerShape(13.dp)) { Text(text) }
}
