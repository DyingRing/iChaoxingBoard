package cn.openwtu.ichaoxingboard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.system.Os
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 前台服务：把同一份 Node 后端复制到应用私有目录并在本地 127.0.0.1:8787 运行。
 * 这样手机端和桌面端共享一套 server/ 与 web/ 代码，Android 只是兼容壳。
 */
class NodeService : Service() {
    private val started = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        startNodeThread()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RETRY) startNodeThread()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startNodeThread() {
        if (!started.compareAndSet(false, true)) return
        state = STATE_STARTING
        lastError = null
        Thread({
            try {
                startNodeBackend()
                if (state == STATE_STARTING) state = STATE_EXITED
            } catch (error: Throwable) {
                state = STATE_FAILED
                lastError = error.message ?: "Node 后端启动失败"
                Log.e(TAG, "embedded Node failed", error)
            } finally {
                started.set(false)
            }
        }, "node-backend").start()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(CHANNEL_ID, "本地 Node 后端", NotificationManager.IMPORTANCE_LOW)
            channel.description = "课序本地后端与自动化服务"
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("课序")
            .setContentText("本地 Node 后端运行中")
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
    }

    private fun startNodeBackend() {
        val projectDir = File(filesDir, "nodejs-project")
        val dataDir = File(filesDir, "node-data").apply { mkdirs() }
        try {
            Log.i(TAG, "copying node project assets to ${projectDir.absolutePath}")
            projectDir.deleteRecursively()
            copyAssetFolder("nodejs-project", projectDir)
            val mainJs = File(projectDir, "main.js")
            if (!mainJs.exists()) throw IllegalStateException("main.js 未打包进 APK")

            Os.setenv("STUDY_DATA_DIR", dataDir.absolutePath, true)
            Os.setenv("STUDY_WEB_DIST", File(projectDir, "web").absolutePath, true)
            Os.setenv("HOME", dataDir.absolutePath, true)
            Os.setenv("TMPDIR", cacheDir.absolutePath, true)
            Os.setenv("HOST", "127.0.0.1", true)
            Os.setenv("PORT", PORT.toString(), true)
            Os.setenv("NODE_PATH", projectDir.absolutePath, true)
            Os.setenv("DESKTOP_NOTIFY", "0", true)

            Log.i(TAG, "starting embedded Node backend on 127.0.0.1:$PORT")
            val code = NodeRunner.startNodeWithArguments(arrayOf("node", mainJs.absolutePath))
            Log.i(TAG, "embedded Node exited with code $code")
            if (code != 0) throw IllegalStateException("Node 后端异常退出（退出码 $code）")
        } catch (error: Throwable) {
            state = STATE_FAILED
            lastError = error.message ?: "Node 后端启动失败"
            throw error
        }
    }

    private fun copyAssetFolder(assetPath: String, target: File) {
        val children = assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            target.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
            return
        }
        target.mkdirs()
        for (child in children) {
            copyAssetFolder("$assetPath/$child", File(target, child))
        }
    }

    companion object {
        const val PORT = 8787
        const val ACTION_RETRY = "cn.openwtu.ichaoxingboard.action.RETRY_NODE"
        const val STATE_STOPPED = "stopped"
        const val STATE_STARTING = "starting"
        const val STATE_EXITED = "exited"
        const val STATE_FAILED = "failed"

        @Volatile var state: String = STATE_STOPPED
            private set

        @Volatile var lastError: String? = null
            private set

        private const val TAG = "ChaoxingNode"
        private const val CHANNEL_ID = "node_backend"
        private const val NOTIFICATION_ID = 1
    }
}
