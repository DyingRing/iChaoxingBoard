package cn.openwtu.ichaoxingboard.data

import org.json.JSONArray
import org.json.JSONObject

class AppConfig(private val db: AppDatabase, private val secure: SecureStore) {
    var ai: AiConfig
        get() = runCatching {
            val obj = JSONObject(secure.getString("ai") ?: "{}")
            AiConfig(
                enabled = obj.optBoolean("enabled", false),
                endpoint = obj.optString("endpoint", "https://api.deepseek.com"),
                apiKey = obj.optString("apiKey", ""),
                model = obj.optString("model", "deepseek-flash"),
                autoSubmit = obj.optBoolean("autoSubmit", false),
            )
        }.getOrDefault(AiConfig())
        set(value) {
            secure.putString("ai", JSONObject().apply {
                put("enabled", value.enabled); put("endpoint", value.endpoint); put("apiKey", value.apiKey)
                put("model", value.model); put("autoSubmit", value.autoSubmit)
            }.toString())
        }

    var notifications: NotificationConfig
        get() = runCatching {
            val obj = JSONObject(secure.getString("notifications") ?: "{}")
            NotificationConfig(
                androidEnabled = obj.optBoolean("androidEnabled", true),
                serverChanKey = obj.optString("serverChanKey", ""),
                wecomWebhook = obj.optString("wecomWebhook", ""),
                qmsgKey = obj.optString("qmsgKey", ""),
                qmsgType = obj.optString("qmsgType", "qq"),
                webhook = obj.optString("webhook", ""),
                emailEnabled = obj.optBoolean("emailEnabled", false),
                emailHost = obj.optString("emailHost", ""),
                emailPort = obj.optInt("emailPort", 465),
                emailSecure = obj.optBoolean("emailSecure", true),
                emailUser = obj.optString("emailUser", ""),
                emailPass = obj.optString("emailPass", ""),
                emailTo = obj.optString("emailTo", ""),
                quietStart = obj.optString("quietStart", "23:00"),
                quietEnd = obj.optString("quietEnd", "07:00"),
            )
        }.getOrDefault(NotificationConfig())
        set(value) {
            secure.putString("notifications", JSONObject().apply {
                put("androidEnabled", value.androidEnabled); put("serverChanKey", value.serverChanKey)
                put("wecomWebhook", value.wecomWebhook); put("qmsgKey", value.qmsgKey); put("qmsgType", value.qmsgType)
                put("webhook", value.webhook); put("quietStart", value.quietStart); put("quietEnd", value.quietEnd)
                put("emailEnabled", value.emailEnabled); put("emailHost", value.emailHost)
                put("emailPort", value.emailPort); put("emailSecure", value.emailSecure)
                put("emailUser", value.emailUser); put("emailPass", value.emailPass); put("emailTo", value.emailTo)
            }.toString())
        }

    var general: GeneralConfig
        get() = runCatching {
            val obj = JSONObject(db.getSetting("general") ?: "{}")
            val offsets = mutableListOf<Int>()
            obj.optJSONArray("reminderOffsetsMinutes")?.let { for (i in 0 until it.length()) offsets.add(it.optInt(i)) }
            GeneralConfig(
                autoSyncEnabled = obj.optBoolean("autoSyncEnabled", true),
                autoPlanEnabled = obj.optBoolean("autoPlanEnabled", true),
                syncNotices = obj.optBoolean("syncNotices", true),
                syncIntervalMinutes = obj.optInt("syncIntervalMinutes", 30).coerceIn(5, 240),
                reminderOffsetsMinutes = offsets.ifEmpty { listOf(4320, 1440, 180, 60) },
            )
        }.getOrDefault(GeneralConfig())
        set(value) {
            db.setSetting("general", JSONObject().apply {
                put("autoSyncEnabled", value.autoSyncEnabled)
                put("autoPlanEnabled", value.autoPlanEnabled)
                put("syncNotices", value.syncNotices)
                put("syncIntervalMinutes", value.syncIntervalMinutes)
                put("reminderOffsetsMinutes", JSONArray(value.reminderOffsetsMinutes))
            }.toString())
        }

    var username: String
        get() = secure.getString("account.username") ?: ""
        set(value) = secure.putString("account.username", value)

    var password: String
        get() = secure.getString("account.password") ?: ""
        set(value) = secure.putString("account.password", value)

    var lastLoginAt: String?
        get() = db.getSetting("account.lastLoginAt")
        set(value) { if (value != null) db.setSetting("account.lastLoginAt", value) }

    fun saveCookies(cookies: Map<String, String>) {
        secure.putString("account.cookies", JSONObject(cookies).toString())
    }

    fun loadCookies(): Map<String, String> {
        val raw = secure.getString("account.cookies") ?: return emptyMap()
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val out = mutableMapOf<String, String>()
        for (key in obj.keys()) out[key] = obj.optString(key)
        return out
    }

    fun clearAccount() {
        secure.remove("account.password"); secure.remove("account.cookies")
        secure.remove("account.username"); db.setSetting("account.lastLoginAt", "")
    }

    val account: AccountInfo
        get() = AccountInfo(bound = loadCookies().isNotEmpty() || password.isNotBlank(), username = username, lastLoginAt = lastLoginAt)
}
