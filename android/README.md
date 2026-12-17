# 课序 Android（独立版）

这是 `iChaoxingBoard` 的原生 Android 独立应用，位于 `master` 仓库的 `android/` 目录，不依赖桌面端 Node 服务或局域网后端。

## 架构

- **界面**：Kotlin + Jetpack Compose，Material 3。
- **后端**：全部在 App 内用 Kotlin 重写：
  - `data/`：SQLite 数据库、Android Keystore 加密凭据库、配置与同步仓库
  - `chaoxing/`：学习通 OkHttp 会话、登录、课程/作业/考试/章节/课表解析、字体解码
  - `ai/`：OpenAI 兼容接口、图片题多模态、答案规范化、AI 思考记录
  - `automation/`：章节任务、章节测验、逐题作业、考试自动作答与交卷
  - `service/`：前台服务、后台同步/提醒/自动化队列、通知渠道
- **凭据**：账号、Cookie、AI Key、通知密钥使用 Android Keystore AES-GCM 加密，保存在本机；不使用网络后端。
- **数据**：所有业务数据保存在 App 私有 SQLite，不依赖桌面端 `data/` 目录，也不导入旧数据库。

## 功能概览

- 底部导航：5 个手机端入口（今日/任务/课程/日历/我的），悬浮圆角底栏，自动/设置收纳到“我的”，含待办与未读角标、系统返回键逻辑
- 今日工作台：渐变 Hero 卡片、统计磁贴、今日重点、今日安排、课表、最近完成与消息
- 任务收件箱：筛选标签、任务卡片、新建任务、置顶/忽略/完成、AI 自动化入口
- 课程：课程进度卡片、课程排名、自动排程开关、章节任务与一键自动处理
- 日历：月历网格、按日查看、手动添加/删除学习时段
- 自动化：章节视频/文档/阅读/直播/测验、逐题作业、考试逐题作答与交卷
- AI：图片题多模态、答案规范化、Pro 独立复查作业草稿、思考记录
- 通知：Android 本地通知、Server酱、企业微信、Qmsg、Webhook、SMTP 邮件
- 后台：前台服务保持同步、提醒与自动化运行

## 验证码、滑块、手机验证

自动化遇到验证时不会直接终止为“需要人工”：

1. 任务进入 `awaiting_interaction` 状态；
2. App 弹出全屏 WebView，把学习通会话 Cookie 注入真实 Chaoxing 页面；
3. 用户在页面内完成滑块、验证码、手机验证或登录；
4. WebView 自动检测或点击“完成，继续”后，把当前 URL、HTML、Cookie 回传；
5. 自动化任务继续执行；考试入口进入答题页时会把题面 HTML 交给后端继续逐题作答。

如果页面自动检测失败，始终保留“完成，继续”按钮作为兜底，不会进入不可恢复的“需要人工”死状态。

## 构建

环境要求：

- JDK 17
- Android SDK Platform 34、Build-Tools 34.0.0
- Gradle 8.7（或使用仓库内 wrapper）

```bash
cd android
./gradlew :app:assembleRelease
```

如果本机未设置环境变量：

```bash
export JAVA_HOME=/home/test19124/android-toolchain/jdk17
export ANDROID_HOME=/home/test19124/android-toolchain/sdk
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
```

产物：

```text
android/app/build/outputs/apk/release/app-release.apk
```

## 签名

本地 Release keystore 位于：

```text
android/local-signing/release.jks
android/local-signing/keystore.properties
```

该目录被 `.gitignore` 忽略，不会进入版本库。密码由脚本随机生成并保存在本机属性文件中；以后升级同一应用必须保留这两个文件，否则无法覆盖安装旧版本。

- applicationId：`cn.openwtu.ichaoxingboard`
- 最低系统：Android 10（API 29）
- 目标系统：Android 14（API 34）

## 发布记录

Android 源码已和桌面端统一维护在 `master` 基线；旧的原生后端分支与 WebView 远程壳方案不再作为开发基线。
