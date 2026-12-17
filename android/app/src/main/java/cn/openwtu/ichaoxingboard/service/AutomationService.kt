package cn.openwtu.ichaoxingboard.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.content.ContextCompat
import cn.openwtu.ichaoxingboard.App
import cn.openwtu.ichaoxingboard.automation.AutomationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.Duration

class AutomationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var worker: Job? = null
    private var lastSync = 0L
    private val sentReminders = mutableSetOf<String>()

    override fun onCreate() {
        super.onCreate()
        val notification = androidx.core.app.NotificationCompat.Builder(this, App.CHANNEL_SERVICE)
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentTitle("课序正在后台运行")
            .setContentText("同步、提醒与自动化服务运行中")
            .setOngoing(true)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_LOW)
            .build()
        startForeground(8801, notification)
        worker = scope.launch {
            val repo = App.instance.repository
            val engine = AutomationEngine(repo)
            while (isActive) {
                try {
                    val handled = engine.processNext()
                    if (!handled) {
                        val now = System.currentTimeMillis()
                        if (repo.config.general.autoSyncEnabled && now - lastSync >= repo.config.general.syncIntervalMinutes * 60_000L && repo.account.bound) {
                            lastSync = now
                            runCatching { repo.syncAll() }
                        }
                        checkReminders(repo, engine)
                        delay(3000)
                    }
                } catch (e: Exception) {
                    delay(5000)
                }
            }
        }
    }

    private suspend fun checkReminders(repo: cn.openwtu.ichaoxingboard.data.AppRepository, engine: AutomationEngine) {
        val now = Instant.now()
        val offsets = repo.config.general.reminderOffsetsMinutes
        for (task in repo.db.listTasks()) {
            if (task.completed) continue
            val deadline = task.deadline?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: continue
            val diffMinutes = Duration.between(now, deadline).toMinutes()
            for (offset in offsets) {
                if (diffMinutes in 0..offset && diffMinutes >= offset - 1) {
                    val key = "${task.id}:$offset"
                    if (sentReminders.add(key)) {
                        val label = when (offset) { 4320 -> "3 天"; 1440 -> "1 天"; 180 -> "3 小时"; 60 -> "1 小时"; else -> "$offset 分钟" }
                        repo.notify("warning", "任务即将截止", "${task.title} · 还有${label}", task.id)
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, AutomationService::class.java)) }
        }
        fun wake(context: Context) = start(context)
    }
}
