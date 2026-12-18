# 课序 Android 兼容壳（内嵌 Node 后端）

Android 端不再是第二套业务实现，而是桌面代码的兼容壳：

- **一套后端**：`server/` 的 Node/TypeScript 后端；
- **一套前端**：`web/` 的 React + Vite 前端；
- **Android 壳**：`android/` 中使用 nodejs-mobile 的 Node 24.22.1 LTS 完整运行时把打包后的 Node 后端跑在手机本机 `127.0.0.1:8787`，WebView 加载同一套前端；
- **桌面部署**：直接运行仓库根目录的 `./start.sh`，与 Android 共用代码和 API，但各自使用本机数据。

## 架构

- `scripts/build-android-node.mjs` 用 esbuild 把 `server/src/index.ts` 打包成 `android/app/src/main/assets/nodejs-project/main.js`，同时复制 `web/dist` 和字体映射表。
- `scripts/prepare-android-node-runtime.sh` 下载 `fogtape/nodejs-mobile` v24.22.1-0 **full** Android 运行时（full 才包含 `node:sqlite`，lite 不包含），提取 `libnode.so`（arm64-v8a）和 Node 头文件。
- `NodeService`（Android 14+ `specialUse` 前台服务，大内存模式）把 assets 复制到 `filesDir/nodejs-project`，设置 `STUDY_DATA_DIR` 等环境变量，通过 JNI 启动 `node main.js`；记录 starting/exited/failed 状态，Activity 可发起 `ACTION_RETRY` 重试。
- `MainActivity` 等待 `/api/health` 后，用全屏 WebView 打开 `http://127.0.0.1:8787/`。
- 数据目录：`filesDir/node-data`（SQLite、vault.enc、密钥），应用升级保留。
- 桌面端与 Android 端统一使用 `node:sqlite`，不再维护 Node 18 / `sql.js` 兼容层。

## 构建

环境要求：

- JDK 17
- Android SDK Platform 34、Build-Tools 34.0.0
- Android NDK `27.3.13750724`、CMake `3.22.1`（Node 24 头文件需要 C++20）
- Gradle 8.7
- 首次构建需要网络下载 Node 24 移动运行时（约 108 MB）和 npm 依赖

```bash
# 在仓库根目录
npm ci
npm run android:apk
```

或者分步：

```bash
npm run build                         # 构建 React 前端
npm run android:node                  # 打包 Node 后端与前端资源
npm run android:runtime               # 下载 nodejs-mobile libnode.so 与头文件
cd android && ./gradlew :app:assembleRelease
```

如果系统没有设置环境变量：

```bash
export JAVA_HOME=/home/test19124/android-toolchain/jdk17
export ANDROID_HOME=/home/test19124/android-toolchain/sdk
export PATH="$JAVA_HOME/bin:/home/test19124/android-toolchain/gradle/bin:$ANDROID_HOME/platform-tools:$PATH"
```

产物：

```text
android/app/build/outputs/apk/release/app-release.apk
```

## 运行时说明

- 首次启动会弹出通知权限请求（Android 13+），`NodeService` 以前台服务保持 Node 后端存活。
- 本地 API 固定为 `http://127.0.0.1:8787`；WebView 不访问外部桌面地址。
- 学习通扫码/验证码页面会在 WebView 内打开；站外链接交给系统浏览器。
- 返回键：WebView 有历史时后退，否则弹出“刷新页面 / 退出应用”。
- 清理数据：系统设置中清除应用数据会同时清除本机 `study.db`、凭据和配置。
- 默认只打包 `arm64-v8a`；若需 32 位设备需自行补充 `armeabi-v7a` 的 libnode.so 并在 `build.gradle.kts` 中放开 ABI。

## 已知限制

- 当前使用社区维护的 `fogtape/nodejs-mobile` Node 24 LTS 完整运行时；这是预发布构建，需通过后续真机测试确认完整兼容性。
- 高版本 Node 的 `libnode.so` 体积较大，APK 目前约 37 MB；后续可评估剥离调试信息、lite 定制或 ABI 拆分。
- Android 端当前使用 WebView，不做 Compose 原生重写；桌面通知能力（`notify-send`）在手机上关闭，改用页面通知、Server酱/企业微信/Qmsg/Webhook/邮件渠道。
- 需要真机验证 Node 启动、WebView 渲染与学习通扫码/自动化完整链路。

## 签名

本地 Release keystore 位于 `android/local-signing/release.jks` 和 `android/local-signing/keystore.properties`，不进入版本库；升级覆盖安装时保留这两个文件。

- applicationId：`cn.openwtu.ichaoxingboard`
- 最低系统：Android 10（API 29）
- 目标系统：Android 14（API 34）
