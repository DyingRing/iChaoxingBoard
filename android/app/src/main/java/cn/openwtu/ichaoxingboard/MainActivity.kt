package cn.openwtu.ichaoxingboard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.openwtu.ichaoxingboard.data.AccountInfo
import cn.openwtu.ichaoxingboard.data.TaskItem
import cn.openwtu.ichaoxingboard.service.AutomationService
import cn.openwtu.ichaoxingboard.ui.LoginScreen
import cn.openwtu.ichaoxingboard.ui.TodayScreen
import cn.openwtu.ichaoxingboard.ui.TasksScreen
import cn.openwtu.ichaoxingboard.ui.CoursesScreen
import cn.openwtu.ichaoxingboard.ui.CalendarScreen
import cn.openwtu.ichaoxingboard.ui.AutomationScreen
import cn.openwtu.ichaoxingboard.ui.SettingsScreen
import cn.openwtu.ichaoxingboard.ui.MoreScreen
import cn.openwtu.ichaoxingboard.ui.VerificationActivity
import cn.openwtu.ichaoxingboard.ui.formatDate
import cn.openwtu.ichaoxingboard.ui.theme.AppTheme
import cn.openwtu.ichaoxingboard.ui.theme.BrandIndigo
import cn.openwtu.ichaoxingboard.ui.theme.BrandIndigoSoft
import cn.openwtu.ichaoxingboard.ui.theme.BrandAmber
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AppTheme { AppRoot() } }
    }
}

private data class NavItem(val key: String, val label: String, val icon: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot() {
    val context = LocalContext.current
    val app = App.instance
    val repo = app.repository
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf(repo.account) }
    var refresh by remember { mutableIntStateOf(0) }
    var syncing by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf("today") }
    var selectedTask by remember { mutableStateOf<TaskItem?>(null) }

    fun notify(message: String) { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    fun changed() { refresh++ }

    val activityLauncher = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val cookiesJson = result.data?.getStringExtra("cookiesJson")
        if (!cookiesJson.isNullOrBlank()) {
            runCatching { org.json.JSONObject(cookiesJson) }.getOrNull()?.let { obj ->
                val map = mutableMapOf<String, String>()
                for (key in obj.keys()) map[key] = obj.optString(key)
                repo.client.setCookies(map)
                repo.config.saveCookies(map)
                repo.config.lastLoginAt = java.time.Instant.now().toString()
                account = repo.account
                notify("学习通登录已导入")
                scope.launch { runCatching { repo.syncAll() }.onFailure { notify(it.message ?: "同步失败") }; changed() }
            }
        }
        changed()
    }

    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun openWebLogin() {
        activityLauncher.launch(Intent(context, VerificationActivity::class.java).apply {
            putExtra("mode", "login")
            putExtra("kind", "login")
            putExtra("title", "学习通登录 / 验证")
            putExtra("url", "https://passport2.chaoxing.com/login?fid=&newversion=true&refer=https%3A%2F%2Fi.chaoxing.com")
        })
    }

    fun openBrowse(url: String, title: String) {
        activityLauncher.launch(Intent(context, VerificationActivity::class.java).apply {
            putExtra("mode", "browse")
            putExtra("title", title)
            putExtra("url", url)
        })
    }

    val interaction by repo.interaction.collectAsState()
    LaunchedEffect(interaction?.id) {
        val request = interaction ?: return@LaunchedEffect
        activityLauncher.launch(Intent(context, VerificationActivity::class.java).apply {
            putExtra("mode", "interaction")
            putExtra("kind", request.kind)
            putExtra("title", request.title)
            putExtra("url", request.url)
        })
    }

    LaunchedEffect(account.bound) {
        if (account.bound) {
            AutomationService.start(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun syncNow() {
        if (syncing) return
        syncing = true
        scope.launch {
            try {
                val report = repo.syncAll()
                notify("同步完成：${report.tasks} 个任务" + if (report.warnings.isNotEmpty()) "，${report.warnings.size} 条提示" else "")
                account = repo.account
            } catch (e: Exception) {
                notify(e.message ?: "同步失败")
                if (e is cn.openwtu.ichaoxingboard.chaoxing.AuthException) account = AccountInfo(false, repo.config.username)
            } finally { syncing = false; changed() }
        }
    }

    fun enqueue(task: TaskItem, kind: String? = null) {
        if (task.completed) { notify("任务已完成"); return }
        repo.enqueueTask(task.id, kind ?: task.kind)
        AutomationService.start(context)
        notify("已加入自动化队列")
        changed()
    }

    if (!account.bound) {
        LoginScreen(
            repo = repo,
            onLoggedIn = {
                account = repo.account
                AutomationService.start(context)
                scope.launch { runCatching { repo.syncAll() }.onFailure { notify(it.message ?: "同步失败") }; changed() }
            },
            onOpenWeb = { openWebLogin() },
        )
        return
    }

    val navItems = listOf(
        NavItem("today", "今日", "⌂"), NavItem("tasks", "任务", "☰"), NavItem("courses", "课程", "▤"),
        NavItem("calendar", "日历", "◷"), NavItem("more", "我的", "⋯"),
    )
    val bottomKey = if (page == "automation" || page == "settings") "more" else page
    val pageTitle = when (page) {
        "today" -> "今日"; "tasks" -> "任务"; "courses" -> "课程"; "calendar" -> "日历"
        "more" -> "我的"; "automation" -> "自动化队列"; "settings" -> "设置"; else -> "学习工作台"
    }
    val badgeTasks = remember(refresh) { repo.db.listTasks().count { !it.completed } }
    val badgeUnread = remember(refresh) { repo.db.listNotifications(50).count { it.readAt == null } }
    BackHandler(enabled = page != "today") {
        page = when (page) {
            "automation", "settings" -> "more"
            "more" -> "today"
            else -> "today"
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(12.dp), color = BrandIndigo, modifier = Modifier.padding(end = 8.dp)) {
                            Text("课", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                        }
                        Column {
                            Text("课序", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text(pageTitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = {
                    if (page == "automation" || page == "settings") {
                        Surface(onClick = { page = "more" }, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.padding(start = 8.dp, end = 4.dp)) {
                            Text("←", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                actions = {
                    Surface(onClick = { syncNow() }, enabled = !syncing, shape = RoundedCornerShape(50), color = BrandIndigoSoft, modifier = Modifier.padding(end = 12.dp)) {
                        Text(if (syncing) "同步中…" else "↻ 同步", color = BrandIndigo, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                },
            )
        },
        bottomBar = {
            MobileBottomBar(
                items = navItems, selectedKey = bottomKey,
                badges = mapOf("tasks" to badgeTasks, "more" to badgeUnread),
                onSelect = { page = it },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (page) {
                "today" -> TodayScreen(repo, refresh, onNavigate = { page = it }, onTask = { selectedTask = it }, onAuto = { enqueue(it) }, onChanged = { changed() })
                "tasks" -> TasksScreen(repo, refresh, onTask = { selectedTask = it }, onAuto = { enqueue(it) }, onChanged = { changed() })
                "courses" -> CoursesScreen(repo, refresh, onTask = { selectedTask = it }, onAuto = { enqueue(it) }, onChanged = { changed() })
                "calendar" -> CalendarScreen(repo, refresh, onTask = { selectedTask = it }, onChanged = { changed() })
                "more" -> MoreScreen(repo, refresh, onOpenAutomation = { page = "automation" }, onOpenSettings = { page = "settings" }, onChanged = { changed() })
                "automation" -> AutomationScreen(repo, refresh, onBrowse = { url, title -> openBrowse(url, title) }, onChanged = { changed() })
                "settings" -> SettingsScreen(
                    repo, refresh,
                    onLoggedOut = { account = repo.account; page = "today" },
                    onOpenWeb = { openWebLogin() },
                    onOpenAutomation = { page = "automation" },
                    onChanged = { changed() },
                )
            }
        }
    }

    selectedTask?.let { task ->
        TaskDetailDialog(
            task = task, repo = repo,
            onDismiss = { selectedTask = null },
            onChanged = { changed(); selectedTask = repo.db.getTask(task.id) },
            onAuto = { kind -> enqueue(task, kind) },
            onBrowse = { url, title -> openBrowse(url, title) },
        )
    }
}

@Composable
private fun MobileBottomBar(
    items: List<NavItem>, selectedKey: String,
    badges: Map<String, Int>, onSelect: (String) -> Unit,
) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (item in items) {
                    val selected = item.key == selectedKey
                    val badge = badges[item.key] ?: 0
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(20.dp))
                            .clickable { onSelect(item.key) }
                            .padding(vertical = if (selected) 7.dp else 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(width = 42.dp, height = 30.dp).clip(RoundedCornerShape(50))
                                    .background(if (selected) BrandIndigoSoft else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(item.icon, color = if (selected) BrandIndigo else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            }
                            if (badge > 0) {
                                Surface(
                                    shape = CircleShape, color = BrandAmber,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 0.dp, end = 1.dp),
                                ) {
                                    Text(
                                        if (badge > 99) "99+" else badge.toString(), color = Color.White,
                                        fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(1.dp))
                        Text(
                            item.label,
                            color = if (selected) BrandIndigo else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskDetailDialog(
    task: TaskItem, repo: cn.openwtu.ichaoxingboard.data.AppRepository,
    onDismiss: () -> Unit, onChanged: () -> Unit,
    onAuto: (String?) -> Unit, onBrowse: (String, String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(task.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                Text("${task.kindLabel} · ${task.courseName}", style = MaterialTheme.typography.bodyMedium)
                Text("状态：${task.status.ifEmpty { if (task.completed) "已完成" else "未完成" }}", style = MaterialTheme.typography.bodySmall)
                Text("截止：${formatDate(task.deadline)}", style = MaterialTheme.typography.bodySmall)
                if (task.score != null) Text("成绩：${task.score}", style = MaterialTheme.typography.bodySmall)
                if (task.description.isNotBlank()) Text(task.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { repo.updateTask(task.id, completed = !task.completed); onChanged() }) { Text(if (task.completed) "恢复未完成" else "标记完成") }
                    TextButton(onClick = { repo.updateTask(task.id, pinned = !task.pinned); onChanged() }) { Text(if (task.pinned) "取消置顶" else "置顶") }
                }
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    if (!task.completed && task.kind in listOf("chapter", "homework", "exam")) {
                        Button(onClick = { onAuto(null) }) { Text(if (task.kind == "exam") "AI 自动考试" else if (task.kind == "homework") "AI 作答" else "自动章节") }
                    }
                    if (!task.completed && task.kind == "homework") {
                        TextButton(onClick = { onAuto("homework_submit") }) { Text("提交草稿") }
                        TextButton(onClick = { onAuto("homework_check") }) { Text("检查草稿") }
                    }
                }
                val url = task.url.ifBlank { task.detailUrl }
                if (url.isNotBlank()) TextButton(onClick = { onBrowse(url, task.title) }) { Text("打开学习通页面") }
                val traces = remember(task.id) { repo.db.listTraces(task.id, 5) }
                if (traces.isNotEmpty()) {
                    Text("AI 思考记录（最近 ${traces.size} 条）", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                    for (trace in traces.take(3)) {
                        Text("[${trace.mode}] ${trace.questionTitle.take(40)} → ${trace.answer ?: "无"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
