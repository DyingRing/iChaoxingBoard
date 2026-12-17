package cn.openwtu.ichaoxingboard

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import cn.openwtu.ichaoxingboard.data.AppConfig
import cn.openwtu.ichaoxingboard.data.AppDatabase
import cn.openwtu.ichaoxingboard.data.AppRepository
import cn.openwtu.ichaoxingboard.data.SecureStore

class App : Application() {
    lateinit var db: AppDatabase
        private set
    lateinit var secure: SecureStore
        private set
    lateinit var config: AppConfig
        private set
    lateinit var repository: AppRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        db = AppDatabase(this)
        secure = SecureStore(this)
        config = AppConfig(db, secure)
        repository = AppRepository(this)
        cn.openwtu.ichaoxingboard.chaoxing.FontDecoder.init(this)
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_REMINDER, "学习提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "任务截止提醒和同步通知"
                }
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_SERVICE, "后台自动化", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "保持同步、提醒和自动化在后台运行"
                }
            )
        }
    }

    companion object {
        const val CHANNEL_REMINDER = "study_reminders"
        const val CHANNEL_SERVICE = "automation_service"
        lateinit var instance: App
            private set
    }
}
